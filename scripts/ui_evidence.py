#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Collect failure evidence from the emulator into a run output folder."""
from __future__ import annotations

import argparse
import datetime as dt
import re
import subprocess
import sys
from pathlib import Path

import crash_check

APP_PACKAGE = "org.upbox.weatherwidget"
FOCUS_RE = re.compile(
    r"mCurrentFocus|mFocusedApp|mTopFocusedDisplayId|mFocusedWindow|mInputMethodTarget"
)


def _run(adb: str, serial: str, args: list[str], timeout: int = 25) -> tuple[int, bytes, str]:
    try:
        proc = subprocess.run(
            [adb, "-s", serial, *args],
            capture_output=True,
            timeout=timeout,
            check=False,
        )
        return proc.returncode, proc.stdout or b"", proc.stderr.decode("utf-8", "replace")
    except Exception as exc:  # noqa: BLE001
        return 127, b"", f"{type(exc).__name__}: {exc}"


def _write_cmd(
    path: Path, adb: str, serial: str, args: list[str], shell: bool = True
) -> tuple[int, bytes]:
    cmd = ["shell", *args] if shell else args
    rc, stdout, stderr = _run(adb, serial, cmd)
    body = stdout if isinstance(stdout, bytes) else str(stdout).encode()
    if rc != 0 or stderr:
        body += (
            f"\n# command rc={rc}\n# stderr: {stderr}\n".encode()
        )
    path.write_bytes(body)
    return rc, body


def _launcher_package(adb: str, serial: str) -> str:
    rc, out, _ = _run(
        adb, serial, ["shell", "cmd", "role", "get-role-holders", "android.app.role.HOME"]
    )
    if rc == 0 and out:
        for line in out.decode("utf-8", "replace").splitlines():
            package = line.strip().split("/", 1)[0]
            if package:
                return package
    rc, out, _ = _run(
        adb,
        serial,
        [
            "shell", "cmd", "package", "resolve-activity", "--brief",
            "-a", "android.intent.action.MAIN", "-c", "android.intent.category.HOME",
        ],
    )
    if rc == 0 and out:
        for line in reversed(out.decode("utf-8", "replace").splitlines()):
            package = line.strip().split("/", 1)[0]
            if package and " " not in package:
                return package
    return ""


def collect(
    adb: str,
    serial: str,
    out_dir: Path,
    flow: str,
    reason: str,
    launcher_package: str,
) -> Path:
    stamp = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    safe = "".join(ch if ch.isalnum() or ch in "._-" else "_" for ch in flow) or "flow"
    base = out_dir / "evidence"
    target = base / f"{safe}-{stamp}"
    counter = 1
    while target.exists():
        counter += 1
        target = base / f"{safe}-{stamp}-{counter}"
    target.mkdir(parents=True, exist_ok=True)
    launcher = launcher_package or _launcher_package(adb, serial)
    meta = [
        f"flow: {flow}",
        f"reason: {reason}",
        f"time: {dt.datetime.now().isoformat(timespec='seconds')}",
        f"serial: {serial}",
        f"launcher_package: {launcher or '(unknown)'}",
        f"app_package: {APP_PACKAGE}",
    ]
    (target / "meta.txt").write_text("\n".join(meta) + "\n", encoding="utf-8")

    logcat_rc, logcat_bytes = _write_cmd(
        target / "logcat.txt", adb, serial, ["logcat", "-b", "all", "-d", "-v", "threadtime"]
    )
    logcat_text = logcat_bytes.decode("utf-8", "replace")
    deletions = sorted(set(re.findall(
        r"Deleting widget not found in db: appWidgetId=\d+|Removing invalid widget: id=\d+",
        logcat_text,
    )))
    (target / "widget_deletions.txt").write_text(
        ("\n".join(deletions) if deletions else "none") + "\n", encoding="utf-8"
    )
    _write_cmd(target / "dumpsys_window.txt", adb, serial, ["dumpsys", "window"])
    _write_cmd(target / "dumpsys_activity_activities.txt", adb, serial, ["dumpsys", "activity", "activities"])
    exit_lines = ["# dumpsys activity exit-info"]
    crash_lines: list[str] = []
    packages = [("launcher", launcher)]
    for package in crash_check.APP_PACKAGES:
        packages.append(("app" if package == APP_PACKAGE else package, package))
    for label, package in packages:
        if not package:
            exit_lines.append(f"## {label}: unknown package")
            continue
        rc, stdout, stderr = _run(adb, serial, crash_check.exit_info_command(package))
        text = stdout.decode("utf-8", "replace")
        exit_lines.append(f"## {label}: {package} (rc={rc})")
        exit_lines.append(text)
        if stderr:
            exit_lines.append(f"# stderr: {stderr.strip()}")
        crash_lines.extend(
            f"{package}: {line}" for line in crash_check.parse_exit_info(text, 0.0)
        )
    (target / "dumpsys_activity_exit_info.txt").write_text(
        "\n".join(exit_lines) + "\n", encoding="utf-8"
    )
    (target / "exit_info_crashes.txt").write_text(
        ("\n".join(crash_lines) if crash_lines else "none") + "\n",
        encoding="utf-8",
    )
    _write_cmd(target / "dumpsys_activity_oom.txt", adb, serial, ["dumpsys", "activity", "oom"])
    _write_cmd(target / "proc_meminfo.txt", adb, serial, ["cat", "/proc/meminfo"])
    _write_cmd(target / "dumpsys_meminfo.txt", adb, serial, ["dumpsys", "meminfo", "-s"])
    _write_cmd(target / "dumpsys_appwidget.txt", adb, serial, ["dumpsys", "appwidget"])
    role_cmd = "cmd role get-role-holders android.app.role.HOME; dumpsys role"
    _write_cmd(target / "dumpsys_role.txt", adb, serial, [role_cmd])

    rc, png, stderr = _run(adb, serial, ["exec-out", "screencap", "-p"])
    if rc == 0 and png.startswith(b"\x89PNG\r\n\x1a\n"):
        (target / "screenshot.png").write_bytes(png)
    else:
        (target / "screenshot-error.txt").write_text(
            f"screencap rc={rc} bytes={len(png)} stderr={stderr}\n", encoding="utf-8"
        )
    return target


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--adb", required=True)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--out-dir", required=True)
    parser.add_argument("--flow", required=True)
    parser.add_argument("--reason", required=True)
    parser.add_argument("--launcher-package", default="")
    args = parser.parse_args()
    path = collect(
        args.adb, args.serial, Path(args.out_dir), args.flow, args.reason,
        args.launcher_package,
    )
    print(path)
    return 0


if __name__ == "__main__":
    sys.exit(main())
