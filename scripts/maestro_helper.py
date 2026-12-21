#!/usr/bin/env python3
"""Small localhost helper for Maestro flows that need adb state checks.

Endpoints:
  GET /health
  GET /resume-config
  GET /home-widget
  GET /activity?name=LABEL&expect=SUBSTRING&wait=MS

/activity runs `adb -s SERIAL shell dumpsys activity activities`, writes the
full output to LOG_DIR/LABEL.dumpsys.txt and returns 200 when the expected
top-resumed activity substring is present, 409 otherwise. Only localhost is
bound; Maestro's evalScript `http` binding calls it from the same host.
"""
from __future__ import annotations

import argparse
import json
import subprocess
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

CONFIG: dict[str, object] = {}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt: str, *args: object) -> None:
        return

    def send_text(self, status: int, body: str) -> None:
        data = body.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self) -> None:  # noqa: N802
        url = urlparse(self.path)
        query = parse_qs(url.query)
        try:
            log_dir = Path(str(CONFIG["log_dir"]))
            log_dir.mkdir(parents=True, exist_ok=True)
            with (log_dir / "helper-requests.log").open("a", encoding="utf-8") as log:
                log.write(self.path + "\n")
        except Exception:  # noqa: BLE001
            pass
        if url.path == "/health":
            self.send_text(200, "ok")
            return
        adb = str(CONFIG["adb"])
        serial = str(CONFIG["serial"])
        if url.path == "/home-widget":
            try:
                subprocess.run(
                    [adb, "-s", serial, "shell", "input", "keyevent", "KEYCODE_HOME"],
                    capture_output=True,
                    text=True,
                    timeout=30,
                    check=False,
                )
                time.sleep(1.0)
                # The widget is pinned on home page 1. A left swipe moves
                # page 0 -> page 1 and is a no-op on the last page.
                subprocess.run(
                    [adb, "-s", serial, "shell", "input", "swipe", "972", "1200", "108", "1200", "300"],
                    capture_output=True,
                    text=True,
                    timeout=30,
                    check=False,
                )
                time.sleep(0.5)
            except Exception as exc:  # noqa: BLE001
                self.send_text(500, f"home widget failed: {exc}")
                return
            self.send_text(200, "home widget")
            return
        if url.path == "/resume-config":
            cmd = [
                adb,
                "-s",
                serial,
                "shell",
                "am",
                "start",
                "-n",
                "org.upbox.weatherwidget/.ConfigActivity",
                "-f",
                "0x30020000",
            ]
            try:
                proc = subprocess.run(
                    cmd,
                    capture_output=True,
                    text=True,
                    timeout=30,
                    check=False,
                )
            except Exception as exc:  # noqa: BLE001
                self.send_text(500, f"adb resume failed: {exc}")
                return
            body = (proc.stdout + proc.stderr).strip()
            if proc.returncode != 0:
                self.send_text(500, f"resume failed: {body}")
                return
            time.sleep(0.3)
            dumpsys = subprocess.run(
                [adb, "-s", serial, "shell", "dumpsys", "activity", "activities"],
                capture_output=True,
                text=True,
                timeout=30,
                check=False,
            )
            output = dumpsys.stdout.replace("\r\n", "\n")
            top_lines = [
                line.strip()
                for line in output.splitlines()
                if "topResumedActivity=" in line or "ResumedActivity:" in line
            ]
            top = top_lines[0] if top_lines else "(no resumed activity line)"
            if dumpsys.returncode != 0 or not any(
                "org.upbox.weatherwidget/.ConfigActivity" in line
                for line in top_lines
            ):
                self.send_text(
                    409,
                    f"resume did not foreground ConfigActivity; {top}; {body}",
                )
                return
            self.send_text(200, top)
            return
        if url.path != "/activity":
            self.send_text(404, "unknown endpoint")
            return
        name = (query.get("name") or ["check"])[0]
        expect = (query.get("expect") or [""])[0]
        wait_ms = int((query.get("wait") or ["0"])[0] or "0")
        safe_name = "".join(
            ch for ch in name if ch.isalnum() or ch in "._-"
        ) or "check"
        log_dir = Path(str(CONFIG["log_dir"]))
        log_dir.mkdir(parents=True, exist_ok=True)
        cmd = [adb, "-s", serial, "shell", "dumpsys", "activity", "activities"]
        deadline = time.monotonic() + max(0, wait_ms) / 1000.0
        while True:
            try:
                proc = subprocess.run(
                    cmd,
                    capture_output=True,
                    text=True,
                    timeout=30,
                    check=False,
                )
            except Exception as exc:  # noqa: BLE001
                self.send_text(500, f"adb dumpsys failed: {exc}")
                return
            output = proc.stdout.replace("\r\n", "\n")
            if proc.stderr.strip():
                output += "\n# stderr:\n" + proc.stderr.replace("\r\n", "\n")
            log_path = log_dir / f"{safe_name}.dumpsys.txt"
            header = f"# adb -s {serial} shell dumpsys activity activities\n"
            log_path.write_text(header + output, encoding="utf-8")
            top_lines = [
                line.strip()
                for line in output.splitlines()
                if "topResumedActivity=" in line or "ResumedActivity:" in line
            ]
            top = top_lines[0] if top_lines else "(no resumed activity line)"
            if proc.returncode != 0:
                self.send_text(
                    500,
                    f"FAIL {safe_name}: adb exited {proc.returncode}; {top}",
                )
                return
            if not expect or any(expect in line for line in top_lines):
                payload = (
                    '{"ok":true,"name":'
                    + json.dumps(safe_name)
                    + ',"top":'
                    + json.dumps(top)
                    + "}"
                )
                self.send_text(200, payload)
                return
            if time.monotonic() >= deadline:
                self.send_text(
                    409,
                    f"FAIL {safe_name}: expected {expect!r}; {top}",
                )
                return
            time.sleep(0.5)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=18765)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--adb", required=True)
    parser.add_argument("--log-dir", required=True)
    args = parser.parse_args()
    CONFIG.update(
        serial=args.serial,
        adb=args.adb,
        log_dir=args.log_dir,
    )
    server = ThreadingHTTPServer(("127.0.0.1", args.port), Handler)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
