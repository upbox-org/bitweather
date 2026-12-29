#!/usr/bin/env python3
"""Small localhost helper for Maestro flows that need adb state checks.

Endpoints:
  GET /health
  GET /resume-config
  GET /home-widget                     fix AVD clock, redraw widget, show home page
  GET /settle-screen                   wait until two exact screenshots 300 ms apart match
  GET /scroll-config?swipes=N          reopen ConfigActivity at top and swipe N times
  GET /activity?name=LABEL&expect=SUBSTRING&wait=MS
  GET /breezy-daily                    log first dates of Breezy's raw daily list
  GET /breezy-permission?mode=grant|revoke
  GET /breezy-cold?delay=MS            stop Breezy and hold its next start for MS
  GET /breezy-cold-check               prove that the tap started Breezy and was held
  GET /stays-home?time=MS              fail if anything covers the launcher in MS
  GET /no-crash                       scan logcat for app crashes since clear
  GET /clear-logcat

Only localhost is bound; Maestro's evalScript `http` binding calls it from the
same host. The AVD clock is set to fixed Mon 2026-12-21 21:02 Europe/Berlin
before widget redraws/screenshots; the emulator adbd must be root (the UI test
script runs `adb root`).
"""
from __future__ import annotations

import argparse
import datetime as dt
import json
import re
import sqlite3
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

import screenshots_diff as diff

CONFIG: dict[str, object] = {}
PACKAGE = "org.upbox.weatherwidget"
BREEZY_PACKAGE = "org.breezyweather"
BREEZY_PERMISSION = "org.breezyweather.READ_PROVIDER"
BREEZY_DEBUG_PERMISSION = "org.breezyweather.debug.READ_PROVIDER"
FIXED_CLOCK_COMMAND = "122121022026.00"
FIXED_DATE = dt.date(2026, 12, 21)
EXPECTED_BREEZY_YESTERDAY = FIXED_DATE - dt.timedelta(days=1)
HOME_WIDGET_ATTEMPTS = 4
SETTLE_INTERVAL = 0.3
SETTLE_TIMEOUT = 15.0
BOUNDS_RE = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def _adb_prefix() -> list[str]:
    return [str(CONFIG["adb"]), "-s", str(CONFIG["serial"])]


def _run(args: list[str], timeout: int = 30) -> subprocess.CompletedProcess:
    return subprocess.run(args, capture_output=True, timeout=timeout, check=False)


def _shell(*args: object, timeout: int = 30) -> subprocess.CompletedProcess:
    return _run([*_adb_prefix(), "shell", *[str(a) for a in args]], timeout=timeout)


def _text(proc: subprocess.CompletedProcess) -> str:
    stdout = proc.stdout.decode("utf-8", "replace") if isinstance(proc.stdout, bytes) else proc.stdout
    stderr = proc.stderr.decode("utf-8", "replace") if isinstance(proc.stderr, bytes) else proc.stderr
    return (stdout or "") + (stderr or "")


def log_dir() -> Path:
    path = Path(str(CONFIG["log_dir"]))
    path.mkdir(parents=True, exist_ok=True)
    return path


def fix_clock() -> None:
    """Set AVD wall clock to Mon 2026-12-21 21:02:00 Europe/Berlin."""
    tz = _shell("getprop", "persist.sys.timezone")
    if _text(tz).strip() != "Europe/Berlin":
        _shell("cmd", "alarm", "set-timezone", "Europe/Berlin")
    _shell("settings", "put", "global", "auto_time", "0")
    _shell("settings", "put", "global", "auto_time_zone", "0")
    proc = _shell("date", FIXED_CLOCK_COMMAND)
    if proc.returncode != 0:
        raise RuntimeError(
            f"could not set fixed AVD clock via date {FIXED_CLOCK_COMMAND}: "
            f"{_text(proc).strip()}"
        )


def _log_event(filename: str, message: str) -> None:
    line = f"{dt.datetime.now().isoformat(timespec='seconds')} {message}\n"
    try:
        with (log_dir() / filename).open("a", encoding="utf-8") as log:
            log.write(line)
    except Exception:  # noqa: BLE001
        pass
    print(f"{filename}: {message}", flush=True)


def _screen_size() -> tuple[int, int]:
    cached = CONFIG.get("screen_size")
    if isinstance(cached, tuple) and len(cached) == 2:
        return cached  # type: ignore[return-value]
    width = height = 0
    output = _text(_shell("wm", "size", timeout=30))
    for line in output.splitlines():
        match = re.search(r"(?:Physical|Override) size:\s*(\d+)x(\d+)", line)
        if match:
            width, height = (int(match.group(1)), int(match.group(2)))
            break
    CONFIG["screen_size"] = (width, height)
    return width, height


def _ui_hierarchy_xml() -> str:
    remote = "/data/local/tmp/bitweather-window.xml"
    proc = _shell("uiautomator", "dump", remote, timeout=30)
    if proc.returncode != 0:
        return ""
    raw = _run([*_adb_prefix(), "exec-out", "cat", remote], timeout=30)
    if raw.returncode != 0 or not raw.stdout:
        return ""
    return (
        raw.stdout.decode("utf-8", "replace")
        if isinstance(raw.stdout, bytes)
        else str(raw.stdout)
    )


def widget_root_visible(xml_text: str | None = None) -> bool:
    text = _ui_hierarchy_xml() if xml_text is None else xml_text
    if not text:
        return False
    try:
        root = ET.fromstring(text)
    except ET.ParseError:
        return False
    screen_w, screen_h = _screen_size()
    for node in root.iter("node"):
        attrs = node.attrib
        if attrs.get("resource-id") != f"{PACKAGE}:id/widget_root":
            continue
        if attrs.get("visible-to-user") == "false":
            continue
        match = BOUNDS_RE.fullmatch(attrs.get("bounds", "").strip())
        if not match:
            continue
        x1, y1, x2, y2 = (int(v) for v in match.groups())
        if x2 <= x1 or y2 <= y1 or x2 <= 0 or y2 <= 0:
            continue
        if screen_w and screen_h and (x1 >= screen_w or y1 >= screen_h):
            continue
        return True
    return False


def _wait_for_widget(timeout: float = 2.0) -> bool:
    deadline = time.monotonic() + timeout
    while True:
        if widget_root_visible():
            return True
        if time.monotonic() >= deadline:
            return False
        time.sleep(0.2)


def home_widget() -> int:
    fix_clock()
    proc = _shell(
        "am",
        "broadcast",
        "-n",
        f"{PACKAGE}/.debug.FixtureReceiver",
        "-a",
        "org.upbox.weatherwidget.debug.FIXTURE",
        "--ez",
        "redraw",
        "true",
        "--include-stopped-packages",
        timeout=30,
    )
    output = _text(proc)
    if proc.returncode != 0 or "Broadcast completed" not in output:
        raise RuntimeError(f"fixture redraw broadcast failed: {output.strip()}")
    for attempt in range(1, HOME_WIDGET_ATTEMPTS + 1):
        if attempt > 1:
            _log_event(
                "home_widget_attempts.log",
                f"retry attempt {attempt}/{HOME_WIDGET_ATTEMPTS}: "
                f"widget_root was not visible after attempt {attempt - 1}",
            )
        else:
            _log_event(
                "home_widget_attempts.log",
                f"attempt {attempt}/{HOME_WIDGET_ATTEMPTS}: HOME then look",
            )
        _shell("input", "keyevent", "KEYCODE_HOME", timeout=30)
        if _wait_for_widget(timeout=2.0):
            _log_event(
                "home_widget_attempts.log",
                f"widget_root visible on attempt {attempt} after HOME",
            )
            return attempt
        _log_event(
            "home_widget_attempts.log",
            f"attempt {attempt}/{HOME_WIDGET_ATTEMPTS}: "
            "widget_root not visible after HOME; swipe left",
        )
        _shell(
            "input", "swipe", "972", "1200", "108", "1200", "300", timeout=30
        )
        if _wait_for_widget(timeout=2.5):
            _log_event(
                "home_widget_attempts.log",
                f"widget_root visible on attempt {attempt} after swipe",
            )
            return attempt
        _log_event(
            "home_widget_attempts.log",
            f"attempt {attempt}/{HOME_WIDGET_ATTEMPTS}: "
            "widget_root not visible after swipe",
        )
    _log_event(
        "home_widget_attempts.log",
        f"FAIL: widget_root missing after {HOME_WIDGET_ATTEMPTS} attempts",
    )
    raise RuntimeError(
        f"widget_root {PACKAGE}:id/widget_root missing on home screen "
        f"after {HOME_WIDGET_ATTEMPTS} attempts"
    )


def _screencap_png() -> bytes:
    proc = _run([*_adb_prefix(), "exec-out", "screencap", "-p"], timeout=30)
    if proc.returncode != 0 or not proc.stdout:
        raise RuntimeError("screencap failed")
    return proc.stdout if isinstance(proc.stdout, bytes) else bytes(proc.stdout)


def _status_bar_height() -> int:
    cached = CONFIG.get("status_bar_height")
    if isinstance(cached, int):
        return cached
    height = 0
    dump = _text(_shell("dumpsys", "window", "windows", timeout=30))
    lines = dump.splitlines()
    for index, line in enumerate(lines):
        if "Window #" in line and "StatusBar" in line:
            for sub in lines[index + 1:index + 100]:
                if "Window #" in sub:
                    break
                match = re.search(
                    r"mFrame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", sub
                )
                if match:
                    top, bottom = int(match.group(2)), int(match.group(4))
                    if top == 0 and bottom > 0:
                        height = bottom
                        break
            if height:
                break
    if height == 0:
        xml = _ui_hierarchy_xml()
        if xml:
            try:
                root = ET.fromstring(xml)
            except ET.ParseError:
                root = None
            if root is not None:
                for node in root.iter("node"):
                    rid = node.attrib.get("resource-id", "")
                    if rid in (
                        "com.android.systemui:id/status_bar",
                        "com.android.systemui:id/status_bar_container",
                    ):
                        match = BOUNDS_RE.fullmatch(
                            node.attrib.get("bounds", "").strip()
                        )
                        if match:
                            top, bottom = int(match.group(2)), int(match.group(4))
                            if top == 0 and bottom > 0:
                                height = bottom
                                break
    CONFIG["status_bar_height"] = height
    return height


def _screen_without_status_bar() -> tuple[int, int, bytes]:
    png = _screencap_png()
    width, height, rgb = diff.read_png_bytes(png, "screencap")
    top = max(0, min(height, _status_bar_height()))
    if top >= height:
        raise RuntimeError("status bar covers the whole screenshot")
    return width, height - top, rgb[top * width * 3:]


def wait_until_still(timeout: float = SETTLE_TIMEOUT) -> int:
    """Wait until two exact screenshots at least SETTLE_INTERVAL apart match."""
    started = time.monotonic()
    deadline = started + timeout
    previous: tuple[int, int, bytes] | None = None
    previous_at = 0.0
    comparisons = 0
    while time.monotonic() < deadline:
        if previous is not None:
            wait = previous_at + SETTLE_INTERVAL - time.monotonic()
            if wait > 0:
                time.sleep(wait)
        try:
            current = _screen_without_status_bar()
        except Exception as exc:  # noqa: BLE001
            _log_event("screen_settle.log", f"screencap failed, retrying: {exc}")
            previous = None
            if time.monotonic() >= deadline:
                break
            time.sleep(0.1)
            continue
        now = time.monotonic()
        comparisons += 1
        if (
            previous is not None
            and now - previous_at >= SETTLE_INTERVAL
            and current == previous
        ):
            elapsed = now - started
            _log_event(
                "screen_settle.log",
                f"settled after {comparisons} screencaps in {elapsed:.2f}s",
            )
            return comparisons
        previous = current
        previous_at = now
    _log_event("screen_settle.log", f"FAIL: screen did not settle after {timeout:.1f}s")
    raise RuntimeError("screen did not settle")


def scroll_config(swipes: int) -> None:
    """Reopen ConfigActivity at the top, then apply N fixed drags."""
    fix_clock()
    _shell("am", "force-stop", PACKAGE)
    _shell("am", "start", "-n", f"{PACKAGE}/.ConfigActivity")
    deadline = time.monotonic() + 15.0
    focused = False
    while time.monotonic() < deadline:
        window_dump = _text(_shell("dumpsys", "window", timeout=30))
        for line in window_dump.splitlines():
            if (
                "mCurrentFocus=" in line
                and "org.upbox.weatherwidget/org.upbox.weatherwidget.ConfigActivity" in line
            ):
                focused = True
                break
        if focused:
            break
        time.sleep(0.3)
    if not focused:
        raise RuntimeError("ConfigActivity did not come to the foreground")
    time.sleep(1.5)
    # Slow motionevent drag with a pause before UP: no fling, so each drag
    # scrolls by the same exact number of pixels. Verify each drag changed the
    # screen; retry if the input was swallowed while the activity settled.
    previous = _screencap_png()
    for _ in range(max(0, swipes)):
        moved = False
        for _attempt in range(5):
            _shell("input", "motionevent", "DOWN", "1050", "1500", timeout=30)
            time.sleep(0.2)
            _shell("input", "motionevent", "MOVE", "1050", "1300", timeout=30)
            time.sleep(0.2)
            _shell("input", "motionevent", "MOVE", "1050", "900", timeout=30)
            time.sleep(0.2)
            _shell("input", "motionevent", "MOVE", "1050", "500", timeout=30)
            time.sleep(0.5)
            _shell("input", "motionevent", "UP", "1050", "500", timeout=30)
            time.sleep(1.2)
            current = _screencap_png()
            if current != previous:
                previous = current
                moved = True
                break
            time.sleep(0.8)
        if not moved:
            raise RuntimeError("scroll drag did not move ConfigActivity")
    time.sleep(0.5)


def breezy_daily() -> dict:
    db_dir = log_dir() / "breezy-db"
    db_dir.mkdir(parents=True, exist_ok=True)
    for suffix in ("", "-wal", "-shm"):
        remote = f"/data/data/{BREEZY_PACKAGE}/databases/breezyweather.db{suffix}"
        proc = _run(
            [*_adb_prefix(), "exec-out", "cat", remote],
            timeout=30,
        )
        data = proc.stdout if isinstance(proc.stdout, bytes) else b""
        target = db_dir / f"breezyweather.db{suffix}"
        if proc.returncode == 0 and data:
            target.write_bytes(data)
        elif target.exists():
            target.unlink()
    db_path = db_dir / "breezyweather.db"
    if not db_path.is_file() or db_path.stat().st_size == 0:
        raise RuntimeError("could not read Breezy database (is adbd root?)")
    connection = sqlite3.connect(str(db_path))
    try:
        row = connection.execute(
            "SELECT formatted_id FROM locations ORDER BY list_order LIMIT 1"
        ).fetchone()
        if row is None:
            row = connection.execute(
                "SELECT formatted_id FROM locations LIMIT 1"
            ).fetchone()
        if row is None:
            raise RuntimeError("Breezy database has no locations")
        location_id = row[0]
        millis = [
            int(value[0])
            for value in connection.execute(
                "SELECT date FROM dailys WHERE location_formatted_id = ? ORDER BY date",
                (location_id,),
            ).fetchall()
            if value[0] is not None
        ]
    finally:
        connection.close()
    if not millis:
        raise RuntimeError("Breezy database has no daily rows")

    def local_date(epoch_millis: int) -> str:
        try:
            from zoneinfo import ZoneInfo

            zone = ZoneInfo("Europe/Berlin")
        except Exception:  # noqa: BLE001
            zone = dt.timezone(dt.timedelta(hours=1))
        return dt.datetime.fromtimestamp(epoch_millis / 1000.0, zone).date().isoformat()

    dates = [local_date(value) for value in millis]
    first = dates[0]
    starts_yesterday = first == EXPECTED_BREEZY_YESTERDAY.isoformat()
    lines = [
        f"Breezy location: {location_id}",
        f"Breezy daily dates (first 5): {', '.join(dates[:5])}",
        f"Breezy daily dates count: {len(dates)} (first {dates[0]}, last {dates[-1]})",
        f"Expected yesterday for fixed date {FIXED_DATE.isoformat()}: "
        f"{EXPECTED_BREEZY_YESTERDAY.isoformat()}",
        f"Breezy list starts with yesterday: {'YES' if starts_yesterday else 'NO (case NOT proven on this AVD)'}",
    ]
    (log_dir() / "widget_taps_breezy_daily.log").write_text(
        "\n".join(lines) + "\n", encoding="utf-8"
    )
    return {
        "dates": dates[:5],
        "first": first,
        "expected_yesterday": EXPECTED_BREEZY_YESTERDAY.isoformat(),
        "starts_yesterday": starts_yesterday,
    }


def _top_activity_lines() -> list[str]:
    proc = _shell("dumpsys", "activity", "activities", timeout=30)
    output = _text(proc).replace("\r\n", "\n")
    return [
        line.strip()
        for line in output.splitlines()
        if "topResumedActivity=" in line or "ResumedActivity:" in line
    ]


def breezy_permission(mode: str) -> str:
    if mode not in ("grant", "revoke"):
        raise RuntimeError(f"unknown permission mode: {mode}")
    outputs: list[str] = []
    for permission in (BREEZY_PERMISSION, BREEZY_DEBUG_PERMISSION):
        proc = _shell("pm", mode, PACKAGE, permission, timeout=30)
        outputs.append(
            f"pm {mode} {permission} rc={proc.returncode} {_text(proc).strip()}"
        )
        if mode == "grant" and permission == BREEZY_PERMISSION and proc.returncode != 0:
            raise RuntimeError(outputs[-1])
    return "\n".join(outputs)


def breezy_cold(delay_ms: int) -> None:
    """Stop Breezy and hold its next start for delay_ms.

    A loop on the device waits for the new process and stops it with SIGSTOP
    before its ContentProvider can answer. This gives any app version the same
    slow start without a hook in the app. Needs root.
    """
    _shell("am", "force-stop", BREEZY_PACKAGE)
    time.sleep(0.5)
    if _text(_shell("pidof", BREEZY_PACKAGE)).strip():
        raise RuntimeError("Breezy is still running after force-stop")
    _run([*_adb_prefix(), "logcat", "-b", "events", "-c"])
    script = (
        "i=0; until p=$(pidof {package}); do i=$((i+1)); "
        "[ $i -gt 2000 ] && {{ echo TIMEOUT; exit 1; }}; sleep 0.02; done; "
        "kill -STOP $p && echo STOP $EPOCHREALTIME; sleep {seconds}; "
        "kill -CONT $p && echo CONT $EPOCHREALTIME"
    ).format(package=BREEZY_PACKAGE, seconds=delay_ms / 1000)
    with (log_dir() / "breezy_cold.log").open("wb") as log:
        process = subprocess.Popen([*_adb_prefix(), "shell", script], stdout=log, stderr=log)
    CONFIG["breezy_cold"] = (process, delay_ms)
    # adb needs a moment before the loop on the device runs.
    time.sleep(1.0)
    if process.poll() is not None:
        raise RuntimeError("the loop that delays Breezy did not start")


def breezy_cold_check() -> str:
    process, delay_ms = CONFIG["breezy_cold"]  # type: ignore[misc]
    process.wait(timeout=60)
    times = dict(
        line.split() for line in (log_dir() / "breezy_cold.log").read_text().splitlines()
        if len(line.split()) == 2
    )
    if "STOP" not in times or "CONT" not in times:
        raise RuntimeError(f"Breezy was not held: {times}")
    held = round((float(times["CONT"]) - float(times["STOP"])) * 1000)
    events = _text(_shell("logcat", "-b", "events", "-d"))
    starts = [
        line for line in events.splitlines()
        if "am_proc_start" in line and f",{BREEZY_PACKAGE}," in line
    ]
    if held < delay_ms or not starts or "content provider" not in starts[0]:
        raise RuntimeError(f"tap did not start Breezy with a delay: held {held} ms, {starts}")
    line = f"PASS: the tap started Breezy, start held for {held} ms\n{starts[0]}\n"
    with (log_dir() / "widget_tap_cold_proof.log").open("a", encoding="utf-8") as log:
        log.write(line)
    return line


def stays_home(time_ms: int) -> str:
    # With two installed launchers resolve-activity only names the chooser.
    launcher = _text(_shell("cmd", "role", "get-role-holders", "android.app.role.HOME")).strip()
    if not launcher:
        raise RuntimeError("no home app is set")
    deadline = time.monotonic() + time_ms / 1000
    samples = 0
    while time.monotonic() < deadline:
        top = _top_activity_lines()
        if not top or f" {launcher}/" not in top[0]:
            raise RuntimeError(f"launcher {launcher} was covered: {top}")
        samples += 1
        time.sleep(0.3)
    return f"launcher in front in all {samples} samples"


def no_crash() -> dict:
    proc = _run([*_adb_prefix(), "logcat", "-d", "-t", "3000"], timeout=30)
    output = proc.stdout.decode("utf-8", "replace") if isinstance(proc.stdout, bytes) else proc.stdout or ""
    lines = output.splitlines()
    hits: list[str] = []
    for index, line in enumerate(lines):
        if "FATAL EXCEPTION" in line or line.startswith("E AndroidRuntime:") or "ANR in " in line:
            window = "\n".join(lines[index:index + 12])
            if any(
                package in window
                for package in (PACKAGE, BREEZY_PACKAGE, f"{BREEZY_PACKAGE}.debug")
            ):
                hits.append(window)
    path = log_dir() / "widget_taps_nocrash.log"
    if hits:
        path.write_text(
            "FAIL: crash/ANR lines found in logcat:\n" + "\n---\n".join(hits) + "\n",
            encoding="utf-8",
        )
        return {"ok": False, "hits": hits}
    path.write_text(
        f"PASS: no fatal crash or ANR for {PACKAGE} or {BREEZY_PACKAGE} "
        f"in {len(lines)} logcat lines\n",
        encoding="utf-8",
    )
    return {"ok": True, "logcat_lines": len(lines)}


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
            target_log_dir = Path(str(CONFIG["log_dir"]))
            target_log_dir.mkdir(parents=True, exist_ok=True)
            with (target_log_dir / "helper-requests.log").open("a", encoding="utf-8") as log:
                log.write(self.path + "\n")
        except Exception:  # noqa: BLE001
            pass
        if url.path == "/health":
            self.send_text(200, "ok")
            return
        try:
            if url.path == "/home-widget":
                attempts = home_widget()
                self.send_text(200, f"home widget (attempts={attempts})")
                return
            if url.path == "/settle-screen":
                try:
                    comparisons = wait_until_still()
                except Exception as exc:  # noqa: BLE001
                    self.send_text(500, f"FAIL: {exc}")
                    return
                self.send_text(200, f"screen settled ({comparisons} screencaps)")
                return
            if url.path == "/scroll-config":
                swipes = int((query.get("swipes") or ["5"])[0] or "0")
                scroll_config(swipes)
                self.send_text(200, f"ConfigActivity scrolled {swipes} fixed swipe(s)")
                return
            if url.path == "/breezy-daily":
                data = breezy_daily()
                self.send_text(200, json.dumps({"ok": True, **data}))
                return
            if url.path == "/breezy-permission":
                mode = (query.get("mode") or [""])[0]
                try:
                    output = breezy_permission(mode)
                except Exception as exc:  # noqa: BLE001
                    self.send_text(500, f"FAIL permission {mode}: {exc}")
                    return
                self.send_text(200, f"Breezy permission {mode}: {output}")
                return
            if url.path == "/breezy-cold":
                breezy_cold(int((query.get("delay") or ["3000"])[0]))
                self.send_text(200, "Breezy stopped, next start is held")
                return
            if url.path == "/breezy-cold-check":
                self.send_text(200, breezy_cold_check())
                return
            if url.path == "/stays-home":
                self.send_text(200, stays_home(int((query.get("time") or ["5000"])[0])))
                return
            if url.path == "/no-crash":
                result = no_crash()
                if result["ok"]:
                    self.send_text(200, json.dumps({"ok": True, **result}))
                else:
                    self.send_text(500, "FAIL crash/ANR in logcat")
                return
            if url.path == "/clear-logcat":
                _run([*_adb_prefix(), "logcat", "-c"], timeout=30)
                self.send_text(200, "logcat cleared")
                return
        except Exception as exc:  # noqa: BLE001
            self.send_text(500, f"{url.path} failed: {exc}")
            return
        if url.path == "/resume-config":
            cmd = [
                str(CONFIG["adb"]),
                "-s",
                str(CONFIG["serial"]),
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
            dumpsys = _shell("dumpsys", "activity", "activities", timeout=30)
            output = _text(dumpsys).replace("\r\n", "\n")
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
        target_log_dir = Path(str(CONFIG["log_dir"]))
        target_log_dir.mkdir(parents=True, exist_ok=True)
        deadline = time.monotonic() + max(0, wait_ms) / 1000.0
        while True:
            try:
                proc = _shell("dumpsys", "activity", "activities", timeout=30)
            except Exception as exc:  # noqa: BLE001
                self.send_text(500, f"adb dumpsys failed: {exc}")
                return
            output = _text(proc).replace("\r\n", "\n")
            log_path = target_log_dir / f"{safe_name}.dumpsys.txt"
            header = f"# adb -s {CONFIG['serial']} shell dumpsys activity activities\n"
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
