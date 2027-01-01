#!/usr/bin/env python3
"""Small localhost helper for Maestro flows that need adb state checks.

Endpoints:
  GET /health
  GET /resume-config
  GET /home-widget                     set AVD clock, redraw widgets/preview, press HOME only
  GET /redraw-widgets                  set AVD clock and redraw widgets without leaving home
  GET /fresh-launcher                  force-stop launcher, HOME, wait loaded, find widget
  GET /app-page[?align=NAME]           set clock and redraw preview; align settings scroll
  GET /scroll-to?id=NAME               align settings scroll only (no clock, no redraw)
  GET /settle-screen                   wait until two exact screenshots 300 ms apart match
  GET /scroll-config?swipes=N          reopen ConfigActivity at top and swipe N times
  GET /activity?name=LABEL&expect=SUBSTRING&wait=MS
  GET /intent?name=LABEL&expect=SUBSTRING&wait=MS  evidence that a VIEW intent was sent
  GET /drag-widget-settings?name=LABEL   hold and drag widget onto Widget settings
  GET /reinstall-app                   adb install -r of the debug APK under test
  GET /uiautomator-dump?name=LABEL     save a uiautomator XML dump in the logs folder
  GET /breezy-enabled?enabled=1|0      enable or disable the Breezy packages
  GET /breezy-daily                    log first dates of Breezy's raw daily list
  GET /breezy-permission?mode=grant|revoke
  GET /breezy-cold?delay=MS            stop Breezy and hold its next start for MS
  GET /breezy-cold-check               prove that the tap started Breezy and was held
  GET /stays-home?time=MS              fail if anything covers the launcher in MS
  GET /no-crash                       scan logcat and exit-info since flow start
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

import crash_check
import screenshots_diff as diff

CONFIG: dict[str, object] = {}
PACKAGE = "org.upbox.weatherwidget"
BREEZY_PACKAGE = "org.breezyweather"
BREEZY_PERMISSION = "org.breezyweather.READ_PROVIDER"
BREEZY_DEBUG_PERMISSION = "org.breezyweather.debug.READ_PROVIDER"
FIXED_CLOCK_COMMAND = "122121022026.00"
FIXED_DATE = dt.date(2026, 12, 21)
EXPECTED_BREEZY_YESTERDAY = FIXED_DATE - dt.timedelta(days=1)
SETTLE_INTERVAL = 0.3
SETTLE_TIMEOUT = 45.0
# WidgetConfigState.SILENT_WINDOW_MILLIS in seconds.
SILENT_WINDOW = 60.0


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
    # One adb round trip instead of five saves seconds on every home screenshot.
    script = (
        "cmd alarm set-timezone Europe/Berlin; "
        "settings put global auto_time 0; "
        "settings put global auto_time_zone 0; "
        f"date {FIXED_CLOCK_COMMAND}"
    )
    proc = _shell(script, timeout=30)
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


def _broadcast_result(output: str) -> tuple[int, str | None]:
    line = next(
        (line for line in output.splitlines() if "Broadcast completed:" in line),
        "",
    )
    match = re.search(r"result=(-?\d+)", line)
    if not match:
        raise RuntimeError(f"broadcast result missing: {output.strip()}")
    code = int(match.group(1))
    data_match = re.search(r'data="(.*?)"(?:,|$)', line)
    if data_match:
        data = data_match.group(1)
    else:
        data_match = re.search(r"data=([^,\n]*)", line)
        data = data_match.group(1).strip() if data_match else None
    return code, data


def _parse_align_answer(output: str, name: str) -> tuple[int, int]:
    code, data = _broadcast_result(output)
    if code != 0 or not data:
        detail = data if data is not None else f"result={code}"
        raise RuntimeError(f"align {name} failed: {detail}")
    match = re.fullmatch(r"before=(\d+) scrollY=(\d+)", data)
    if not match:
        raise RuntimeError(f"align {name} returned invalid answer: {data}")
    return int(match.group(1)), int(match.group(2))


def _broadcast_align(
    align: str, *, redraw: bool, fix_clock_first: bool
) -> tuple[int, int]:
    if fix_clock_first:
        fix_clock()
    args: list[object] = [
        "am",
        "broadcast",
        "-n",
        f"{PACKAGE}/.debug.FixtureReceiver",
        "-a",
        "org.upbox.weatherwidget.debug.FIXTURE",
    ]
    if redraw:
        args.extend(["--ez", "redraw", "true"])
    args.extend(["--es", "align", align, "--include-stopped-packages"])
    proc = _shell(*args, timeout=30)
    output = _text(proc)
    if proc.returncode != 0 or "Broadcast completed" not in output:
        raise RuntimeError(f"fixture broadcast failed: {output.strip()}")
    return _parse_align_answer(output, align)


def redraw_widgets(align: str | None = None) -> tuple[int, int] | None:
    if align is not None:
        return _broadcast_align(align, redraw=True, fix_clock_first=True)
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
    return None


def _check_double_align(name: str, request) -> None:
    first = request()
    wait_until_still()
    second = request()
    if second[0] != first[1] or second[1] != first[1]:
        raise RuntimeError(
            f"align {name} scroll position moved after settle: "
            f"first scrollY={first[1]} second before={second[0]} scrollY={second[1]}"
        )


def app_page(align: str | None = None) -> None:
    if align is None:
        redraw_widgets()
        return
    _check_double_align(align, lambda: redraw_widgets(align))  # type: ignore[arg-type,return-value]


def scroll_to(target: str) -> None:
    if not target:
        raise ValueError("missing id")
    _check_double_align(
        target,
        lambda: _broadcast_align(target, redraw=False, fix_clock_first=False),
    )

def home_widget() -> None:
    redraw_widgets()
    _shell("input", "keyevent", "KEYCODE_HOME", timeout=30)


def _loader_done_count() -> int:
    proc = _shell("logcat", "-d", "-s", "LoaderTask", timeout=30)
    output = _text(proc)
    if proc.returncode != 0:
        raise RuntimeError(f"logcat LoaderTask failed (rc={proc.returncode}): {output.strip()}")
    return output.count("loading workspace complete")


def fresh_launcher(timeout: float = 30.0) -> str:
    """Rebuild the launcher workspace after the reinstall page offset.

    After `adb install -r` the old launcher workspace kept the resize frame at
    x=1084, offscreen, while both widgets stayed on screen. Force a fresh
    launcher layout on our emulator: stop the launcher, press HOME, wait for a
    new LoaderTask workspace load and widget_root, then let the flow find the
    widget page.
    """
    stop = _shell("am", "force-stop", LAUNCHER_PACKAGE, timeout=30)
    if stop.returncode != 0:
        raise RuntimeError(
            f"launcher force-stop failed (rc={stop.returncode}): {_text(stop).strip()}"
        )
    loaded_before = _loader_done_count()
    home = _shell("input", "keyevent", "KEYCODE_HOME", timeout=30)
    if home.returncode != 0:
        raise RuntimeError(
            f"launcher HOME failed (rc={home.returncode}): {_text(home).strip()}"
        )
    deadline = time.monotonic() + max(0.0, timeout)
    last_error = "launcher not resumed yet"
    while time.monotonic() < deadline:
        top = _top_activity_lines()
        if top and f" {LAUNCHER_PACKAGE}/" in top[0]:
            try:
                loaded = _loader_done_count()
                if loaded <= loaded_before:
                    last_error = "launcher workspace not loaded yet"
                    time.sleep(0.5)
                    continue
                cx, cy = _widget_center()
            except RuntimeError as exc:
                last_error = str(exc)
            else:
                message = f"PASS: fresh launcher layout, widget found at {cx},{cy}"
                (log_dir() / "fresh_launcher.log").write_text(
                    message + "\n", encoding="utf-8"
                )
                return message
        else:
            last_error = f"launcher not resumed: {top[0] if top else 'no top activity'}"
        time.sleep(0.5)
    raise RuntimeError(
        f"fresh launcher did not load widget within {timeout:.0f}s: {last_error}"
    )


def _screencap_png() -> bytes:
    proc = _run([*_adb_prefix(), "exec-out", "screencap", "-p"], timeout=30)
    if proc.returncode != 0 or not proc.stdout:
        raise RuntimeError("screencap failed")
    return proc.stdout if isinstance(proc.stdout, bytes) else bytes(proc.stdout)


def _status_bar_from_displays(dump: str) -> int:
    # Real Android 16 output of `dumpsys window displays` (inside the full
    # `dumpsys window` dump and in the display section alone):
    #   InsetsSource id=a5910000 type=statusBars frame=[0,0][1080,136] ...
    found = re.findall(r"type=statusBars frame=\[0,0\]\[\d+,(\d+)\]", dump)
    return max((int(value) for value in found), default=0)


def _status_bar_from_windows(dump: str) -> int:
    # Fallback for a dump without a statusBars InsetsSource (for example while
    # the emulator is still booting): the StatusBar window block names the
    # same top inset, either on its Frames line or in its providedInsets.
    #   Window #4 Window{26e5bef u0 StatusBar}:
    #     InsetsFrameProvider: {..., type=statusBars, ..., insetsSize=Insets{left=0, top=136, ...}}
    #     Frames: ... frame=[0,0][1080,136] ...
    lines = dump.splitlines()
    for index, line in enumerate(lines):
        if "Window #" not in line or "StatusBar" not in line:
            continue
        block: list[str] = []
        for sub in lines[index + 1:index + 160]:
            if "Window #" in sub:
                break
            block.append(sub)
        for sub in block:
            if "Frames:" not in sub:
                continue
            match = re.search(r"\bframe=\[0,0\]\[\d+,(\d+)\]", sub)
            if match:
                return int(match.group(1))
        for sub in block:
            if "type=statusBars" not in sub:
                continue
            match = re.search(r"insetsSize=Insets\{left=0, top=(\d+),", sub)
            if match and int(match.group(1)) > 0:
                return int(match.group(1))
    return 0


def _status_bar_height() -> int:
    cached = CONFIG.get("status_bar_height")
    if isinstance(cached, int):
        return cached
    height = _status_bar_from_displays(
        _text(_shell("dumpsys", "window", "displays", timeout=30))
    )
    if height == 0:
        height = _status_bar_from_windows(
            _text(_shell("dumpsys", "window", "windows", timeout=30))
        )
    if height == 0:
        raise RuntimeError(
            "could not determine status bar height from dumpsys window"
        )
    CONFIG["status_bar_height"] = height
    return height


def _screen_without_status_bar() -> tuple[int, int, bytes]:
    # Raw pixels: encoding and decoding a PNG takes seconds on a busy machine.
    # Layout: width, height, format and colour space (4 bytes each), then RGBA rows.
    proc = _run([*_adb_prefix(), "exec-out", "screencap"], timeout=30)
    raw = proc.stdout if isinstance(proc.stdout, bytes) else b""
    if proc.returncode != 0 or len(raw) < 16:
        raise RuntimeError("screencap failed")
    width = int.from_bytes(raw[0:4], "little")
    height = int.from_bytes(raw[4:8], "little")
    if width <= 0 or height <= 0 or len(raw) != 16 + width * height * 4:
        raise RuntimeError(f"unexpected raw screencap: {width}x{height}, {len(raw)} bytes")
    top = max(0, min(height, _status_bar_height()))
    if top >= height:
        raise RuntimeError("status bar covers the whole screenshot")
    return width, height - top, raw[16 + top * width * 4:]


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


LAUNCHER_PACKAGE = "app.lawnchair.upbox.debug"
# SecondaryDropTarget ("Widget settings") is the right button of DropTargetBar,
# centred near 68 % width and 11.7 % height; Remove is the left one near 25 %.
DRAG_SETTINGS_X = 0.68
DRAG_SETTINGS_Y = 0.117


def _screen_size() -> tuple[int, int]:
    proc = _shell("wm", "size", timeout=30)
    output = _text(proc)
    if proc.returncode != 0:
        raise RuntimeError(f"wm size failed (rc={proc.returncode}): {output.strip()}")
    matches = re.findall(r"(\d+)x(\d+)", output)
    if not matches:
        raise RuntimeError(f"could not parse wm size: {output.strip()}")
    width, height = matches[-1]
    return int(width), int(height)


def _widget_center() -> tuple[int, int]:
    errors: list[str] = []
    for args in (
        ("dumpsys", "activity", LAUNCHER_PACKAGE),
        ("dumpsys", "activity", "top"),
    ):
        proc = _shell(*args, timeout=30)
        output = _text(proc)
        if proc.returncode != 0:
            errors.append(f"{' '.join(args)}: rc={proc.returncode}")
            continue
        for line in output.splitlines():
            if "widget_root" not in line:
                continue
            for pattern in (
                r"(-?\d+),(-?\d+)-(-?\d+),(-?\d+)",
                r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]",
            ):
                match = re.search(pattern, line)
                if not match:
                    continue
                x1, y1, x2, y2 = (int(v) for v in match.groups())
                if x2 - x1 > 20 and y2 - y1 > 20:
                    return (x1 + x2) // 2, (y1 + y2) // 2
        errors.append(f"{' '.join(args)}: widget_root bounds missing")
    raise RuntimeError("could not locate widget_root bounds: " + "; ".join(errors))


ANIMATION_SCALE_KEYS = (
    "window_animation_scale",
    "transition_animation_scale",
    "animator_duration_scale",
)


def _read_animation_scales() -> dict[str, str]:
    values: dict[str, str] = {}
    for key in ANIMATION_SCALE_KEYS:
        proc = _shell("settings", "get", "global", key, timeout=30)
        output = _text(proc)
        if proc.returncode != 0:
            raise RuntimeError(f"settings get {key} failed (rc={proc.returncode}): {output.strip()}")
        values[key] = output.strip() or "null"
    return values


def _write_animation_scales(values: dict[str, str]) -> None:
    for key, value in values.items():
        if value == "null":
            proc = _shell("settings", "delete", "global", key, timeout=30)
        else:
            proc = _shell("settings", "put", "global", key, value, timeout=30)
        if proc.returncode != 0:
            raise RuntimeError(
                f"settings set {key}={value} failed (rc={proc.returncode}): {_text(proc).strip()}"
            )
    readback = _read_animation_scales()
    if readback != values:
        raise RuntimeError(f"animation scale readback mismatch: wanted {values}, got {readback}")


def _config_activity_in_front() -> bool:
    for line in _top_activity_lines():
        if (
            "org.upbox.weatherwidget/.ConfigActivity" in line
            or "org.upbox.weatherwidget/org.upbox.weatherwidget.ConfigActivity" in line
        ):
            return True
    return False


def _wait_config_front(timeout: float) -> bool:
    deadline = time.monotonic() + max(0.0, timeout)
    while True:
        if _config_activity_in_front():
            return True
        if time.monotonic() >= deadline:
            return False
        time.sleep(0.25)


def drag_widget_settings(name: str) -> str:
    safe = "".join(ch for ch in name if ch.isalnum() or ch in "._-") or "drag"
    before = widget_count()
    width, height = _screen_size()
    cx, cy = _widget_center()
    tx = int(round(width * DRAG_SETTINGS_X))
    ty = int(round(height * DRAG_SETTINGS_Y))
    if tx <= width // 2:
        raise RuntimeError(f"refusing drag target too close to Remove: {tx},{ty}")
    shot_path = log_dir().parent / "screens" / "widget_settings" / "widget_settings_drag.png"
    shot_path.parent.mkdir(parents=True, exist_ok=True)
    log_path = log_dir() / f"{safe}.log"
    old_scales = _read_animation_scales()
    scales_changed = False
    down = False
    up = False
    last_x, last_y = cx, cy

    def send(event: str, x: int, y: int) -> None:
        proc = _shell("input", "motionevent", event, str(x), str(y), timeout=30)
        if proc.returncode != 0:
            raise RuntimeError(
                f"input motionevent {event} failed (rc={proc.returncode}): {_text(proc).strip()}"
            )

    try:
        # QuickstepLauncher cancels a pending reconfigure request if the
        # launcher reaches NORMAL while animations are off. Keep real
        # animations on until ConfigActivity is in front, then restore.
        scales_changed = True
        _write_animation_scales({key: "1" for key in ANIMATION_SCALE_KEYS})
        time.sleep(0.8)
        try:
            down = True
            send("DOWN", cx, cy)
            time.sleep(1.2)
            steps = 12
            for step in range(1, steps + 1):
                x = cx + (tx - cx) * step // steps
                y = cy + (ty - cy) * step // steps
                send("MOVE", x, y)
                last_x, last_y = x, y
                time.sleep(0.05)
            time.sleep(0.3)
            shot_path.write_bytes(_screencap_png())
            send("UP", tx, ty)
            last_x, last_y = tx, ty
            up = True
        finally:
            if down and not up:
                sent = False
                for event in ("UP", "CANCEL"):
                    try:
                        proc = _shell(
                            "input", "motionevent", event, str(last_x), str(last_y), timeout=30
                        )
                        if proc.returncode == 0:
                            sent = True
                            break
                    except Exception:  # noqa: BLE001
                        pass
                if not sent:
                    try:
                        _shell(
                            "input", "motionevent", "CANCEL", str(last_x), str(last_y), timeout=30
                        )
                    except Exception:  # noqa: BLE001
                        pass
        _wait_config_front(float(CONFIG.get("drag_front_timeout", "12")))
    finally:
        if scales_changed:
            try:
                if not _config_activity_in_front():
                    _wait_config_front(float(CONFIG.get("drag_front_timeout", "12")))
            finally:
                _write_animation_scales(old_scales)
    time.sleep(0.6)
    after = widget_count()
    if after != before:
        raise RuntimeError(
            f"widget count changed during drag: {before} -> {after}; Remove may have been hit"
        )
    message = (
        f"PASS: dragged widget from {cx},{cy} to {tx},{ty}; "
        f"widgets unchanged {after}; animation scales restored; screenshot {shot_path.name}"
    )
    log_path.write_text(message + "\n", encoding="utf-8")
    return message


def _append_uiautomator_node(parent: ET.Element, node: dict, index: int) -> None:
    attrs = node.get("attributes", {}) or {}
    content_desc = attrs.get("accessibilityText", attrs.get("content-desc", "")) or ""
    values = {
        "index": str(index),
        "text": attrs.get("text", "") or "",
        "resource-id": attrs.get("resource-id", "") or "",
        "class": attrs.get("class", "") or "",
        "package": attrs.get("package", "") or "",
        "content-desc": content_desc,
        "checkable": attrs.get("checkable", "false") or "false",
        "checked": attrs.get("checked", "false") or "false",
        "clickable": attrs.get("clickable", "false") or "false",
        "enabled": attrs.get("enabled", "true") or "true",
        "focusable": attrs.get("focusable", "false") or "false",
        "focused": attrs.get("focused", "false") or "false",
        "scrollable": attrs.get("scrollable", "false") or "false",
        "long-clickable": attrs.get("long-clickable", "false") or "false",
        "password": attrs.get("password", "false") or "false",
        "selected": attrs.get("selected", "false") or "false",
        "bounds": attrs.get("bounds", "") or "",
    }
    element = ET.SubElement(parent, "node", values)
    for child_index, child in enumerate(node.get("children") or []):
        _append_uiautomator_node(element, child, child_index)


def uiautomator_dump(name: str) -> str:
    """Save Maestro's UiAutomation hierarchy as a uiautomator XML dump.

    Maestro holds the single UiAutomation connection while a flow runs, so the
    shell `uiautomator dump` command cannot connect beside it. An optional
    failing assertion makes Maestro store its hierarchy JSON; this converts the
    newest one into the standard uiautomator XML format in the logs folder.
    """
    safe = "".join(ch for ch in name if ch.isalnum() or ch in "._-") or "dump"
    root = log_dir().parent / "artifacts"
    files = list(root.glob("**/screen-hierarchy/step-*.json"))
    if not files:
        raise RuntimeError(f"no Maestro screen hierarchy under {root}")
    newest = max(files, key=lambda path: path.stat().st_mtime)
    data = json.loads(newest.read_text(encoding="utf-8"))
    xml_root = ET.Element("hierarchy", {"rotation": "0"})
    for child_index, child in enumerate(data.get("children") or []):
        _append_uiautomator_node(xml_root, child, child_index)
    tree = ET.ElementTree(xml_root)
    ET.indent(tree, space="  ")
    target = log_dir() / f"{safe}.xml"
    tree.write(target, encoding="utf-8", xml_declaration=True)
    return f"uiautomator dump saved {target.name} from {newest.name}"


def _top_activity_lines() -> list[str]:
    proc = _shell("dumpsys", "activity", "activities", timeout=30)
    output = _text(proc).replace("\r\n", "\n")
    return [
        line.strip()
        for line in output.splitlines()
        if "topResumedActivity=" in line or "ResumedActivity:" in line
    ]


def reinstall_app() -> str:
    apk = CONFIG.get("apk")
    if not apk:
        raise RuntimeError("helper has no --apk for adb install -r")
    if not Path(str(apk)).is_file():
        raise RuntimeError(f"APK missing: {apk}")
    proc = _run([*_adb_prefix(), "install", "-r", str(apk)], timeout=180)
    output = _text(proc).strip()
    if proc.returncode != 0 or "Success" not in output:
        raise RuntimeError(f"adb install -r failed (rc={proc.returncode}): {output}")
    time.sleep(1.0)
    return output.splitlines()[-1] if output else "Success"


def _package_installed(package: str) -> bool:
    proc = _shell("pm", "path", package, timeout=30)
    output = _text(proc)
    if proc.returncode != 0 and output.strip():
        raise RuntimeError(f"pm path {package} failed (rc={proc.returncode}): {output.strip()}")
    return any(line.startswith("package:") for line in output.splitlines())


def _disabled_packages() -> set[str]:
    proc = _shell("pm", "list", "packages", "-d", timeout=30)
    output = _text(proc)
    if proc.returncode != 0:
        raise RuntimeError(f"pm list packages -d failed (rc={proc.returncode}): {output.strip()}")
    return {
        line[len("package:"):].strip()
        for line in output.splitlines()
        if line.startswith("package:")
    }


def breezy_enabled(enabled: bool) -> str:
    outputs: list[str] = []
    touched: list[str] = []
    for package in (BREEZY_PACKAGE, f"{BREEZY_PACKAGE}.debug"):
        if not _package_installed(package):
            continue
        touched.append(package)
        if enabled:
            proc = _shell("pm", "enable", package, timeout=30)
        else:
            proc = _shell("pm", "disable-user", "--user", "0", package, timeout=30)
        output = _text(proc).strip()
        outputs.append(f"{package}: rc={proc.returncode} {output}")
        if proc.returncode != 0:
            raise RuntimeError(outputs[-1])
    if not touched:
        raise RuntimeError("no Breezy package installed")
    disabled = _disabled_packages()
    for package in touched:
        is_disabled = package in disabled
        if enabled and is_disabled:
            raise RuntimeError(f"{package}: expected enabled, pm list packages -d still lists it")
        if not enabled and not is_disabled:
            raise RuntimeError(f"{package}: expected disabled, pm list packages -d does not list it")
    outputs.append(f"read back: {', '.join(touched)} {'enabled' if enabled else 'disabled'}")
    return "\n".join(outputs)


def _browser_available() -> bool:
    proc = _shell(
        "cmd", "package", "resolve-activity", "--brief",
        "-a", "android.intent.action.VIEW",
        "-d", "https://maps.open-meteo.com/",
        "-c", "android.intent.category.BROWSABLE",
        timeout=30,
    )
    output = _text(proc).strip()
    lines = [line.strip() for line in output.splitlines() if line.strip()]
    if proc.returncode != 0:
        if "no activity" in output.lower():
            return False
        raise RuntimeError(f"resolve browser failed (rc={proc.returncode}): {output}")
    if not lines:
        return False
    candidates = [line for line in lines if "/" in line and not line.startswith("priority=")]
    if candidates:
        return True
    if "no activity" in output.lower():
        return False
    raise RuntimeError(f"could not parse resolve-activity output: {output}")


def _map_expect_detail(expect: str) -> str | None:
    prefix = "https://maps.open-meteo.com/"
    if not expect.startswith(prefix):
        return None
    rest = expect[len(prefix):].split("#", 1)[0]
    query = rest[1:] if rest.startswith("?") else rest
    if query.startswith(("variable=", "time=")):
        return query.split("&", 1)[0]
    return "place"


def _logcat_since_flow_start() -> str:
    args = ["logcat", "-d", "-b", "main,system", "-v", "epoch"]
    start_file = log_dir() / "flow-start-time.txt"
    if start_file.is_file():
        try:
            args.extend(["-T", f"{float(start_file.read_text().strip()):.6f}"])
        except ValueError:
            pass
    proc = _shell(*args, timeout=60)
    output = _text(proc)
    if proc.returncode != 0:
        raise RuntimeError(f"logcat failed (rc={proc.returncode}): {output.strip()}")
    return output


def intent_check(name: str, expect: str, wait_ms: int) -> str:
    if not expect:
        raise RuntimeError("missing expected intent text")
    detail = _map_expect_detail(expect)
    if detail is None:
        raise RuntimeError(f"not an Open-Meteo map link: {expect!r}")
    safe_name = "".join(ch for ch in name if ch.isalnum() or ch in "._-") or "intent"
    path = log_dir() / f"{safe_name}.log"
    deadline = time.monotonic() + max(0, wait_ms) / 1000.0
    while True:
        logcat = _logcat_since_flow_start()
        dumpsys = _text(_shell("dumpsys", "activity", "activities", timeout=30))
        combined = logcat + "\n" + dumpsys
        matches = [
            line for line in combined.splitlines()
            if expect in line or "maps.open-meteo.com" in line
        ]
        map_line = f"map tap: {detail}"
        map_matches = [line for line in logcat.splitlines() if map_line in line]
        short_matches = [
            line for line in logcat.splitlines()
            if "https://maps.open-meteo.com/..." in line
            and ("START " in line or "dat=https://maps.open-meteo.com/..." in line)
        ]
        if expect in combined:
            path.write_text(
                f"PASS: intent contains {expect}\n" + "\n".join(matches[:20]) + "\n",
                encoding="utf-8",
            )
            return f"PASS: intent contains {expect}"
        if map_matches and short_matches:
            path.write_text(
                f"PASS: map tap and shortened START intent for {expect}\n"
                + map_matches[0] + "\n" + short_matches[0] + "\n",
                encoding="utf-8",
            )
            return f"PASS: map tap and shortened START intent for {expect}"
        if not _browser_available():
            if map_matches:
                path.write_text(
                    "PASS: no browser on emulator; expected toast path\n"
                    f"expected link: {expect}\n"
                    + map_matches[0] + "\n",
                    encoding="utf-8",
                )
                return f"PASS: no browser on emulator; expected toast path for {expect}"
        if time.monotonic() >= deadline:
            tail = "\n".join(combined.splitlines()[-40:])
            path.write_text(
                f"FAIL: intent missing {expect}\n" + ("\n".join(matches[:20]) or tail) + "\n",
                encoding="utf-8",
            )
            raise RuntimeError(f"intent did not contain {expect!r}; see {path.name}")
        time.sleep(0.3)


def widget_count() -> int:
    proc = _shell("dumpsys", "appwidget", timeout=30)
    output = _text(proc)
    if proc.returncode != 0:
        raise RuntimeError(f"dumpsys appwidget failed (rc={proc.returncode}): {output.strip()}")
    in_widgets = False
    count = 0
    for line in output.splitlines():
        stripped = line.strip()
        if stripped == "Widgets:":
            in_widgets = True
            continue
        if in_widgets and line and not line[0].isspace() and stripped.endswith(":"):
            break
        if in_widgets and "provider=" in line and "org.upbox.weatherwidget/" in line:
            count += 1
    if not in_widgets:
        raise RuntimeError("dumpsys appwidget has no Widgets section")
    return count


def _device_time() -> float:
    output = _text(_shell("date", "+%s.%N", timeout=30)).strip()
    try:
        return float(output.splitlines()[-1].strip())
    except (ValueError, IndexError) as exc:
        raise RuntimeError(f"could not read device time: {output!r}") from exc


def _events_since(mark: float) -> list[str]:
    proc = _shell("logcat", "-b", "events", "-d", "-v", "epoch", timeout=30)
    output = _text(proc)
    if proc.returncode != 0:
        raise RuntimeError(f"logcat events failed (rc={proc.returncode}): {output.strip()}")
    result: list[str] = []
    for line in output.splitlines():
        parts = line.split()
        if not parts:
            continue
        try:
            timestamp = float(parts[0])
        except ValueError:
            continue
        if timestamp >= mark - 0.05:
            result.append(line)
    return result


def launcher_add_mark(name: str) -> str:
    safe_name = "".join(ch for ch in name if ch.isalnum() or ch in "._-") or "launcher_add"
    before = widget_count()
    mark = _device_time()
    CONFIG.setdefault("launcher_add", {})[safe_name] = {"mark": mark, "count": before}
    return f"marked {safe_name}: widgets={before}"


def launcher_add_check(name: str, wait_ms: int) -> str:
    safe_name = "".join(ch for ch in name if ch.isalnum() or ch in "._-") or "launcher_add"
    state = CONFIG.get("launcher_add", {}).get(safe_name)  # type: ignore[union-attr]
    if not state:
        raise RuntimeError(f"no launcher add mark for {safe_name}")
    path = log_dir() / f"{safe_name}.log"
    deadline = time.monotonic() + max(0, wait_ms) / 1000.0
    front_event = re.compile(
        r"wm_(?:create_activity|restart_activity|new_intent|on_resume_called|set_resumed_activity):"
    )
    widget_config = re.compile(
        r"org\.upbox\.weatherwidget/(?:\.|org\.upbox\.weatherwidget\.)WidgetConfigActivity"
    )
    config = re.compile(
        r"org\.upbox\.weatherwidget/(?:\.|org\.upbox\.weatherwidget\.)ConfigActivity"
    )
    while True:
        count = widget_count()
        events = [
            line for line in _events_since(float(state["mark"]))
            if front_event.search(line)
        ]
        proof = next((line for line in events if widget_config.search(line)), None)
        config_line = next((line for line in events if config.search(line)), None)
        if config_line is not None:
            path.write_text(
                "FAIL: ConfigActivity appeared while adding widget\n" + config_line + "\n",
                encoding="utf-8",
            )
            raise RuntimeError("ConfigActivity appeared while adding widget")
        if count == int(state["count"]) + 1 and proof is not None:
            path.write_text(
                "PASS: one widget added silently, WidgetConfigActivity ran\n"
                f"widgets: {state['count']} -> {count}\n"
                + proof + "\n",
                encoding="utf-8",
            )
            return f"PASS: widgets {state['count']} -> {count}; {proof.strip()}"
        if time.monotonic() >= deadline:
            tail = "\n".join(events[-20:])
            path.write_text(
                "FAIL: launcher add not proven silently\n"
                f"widgets before={state['count']} now={count}\n"
                + tail + "\n",
                encoding="utf-8",
            )
            raise RuntimeError(
                f"launcher add not proven: widgets {state['count']} -> {count}, "
                "WidgetConfigActivity event missing"
            )
        time.sleep(0.3)


def first_settings_call(name: str, wait_ms: int) -> str:
    """Prove that the first "Widget settings" call came within the silent 60 s.

    Compares the same two times as the app: first_seen in its state file and the
    start of WidgetConfigActivity. Only then does an opened ConfigActivity prove
    that the pin callback marked the widget as placed. A clock set back or a slow
    run fails here, because the app then opens the settings without the callback.
    """
    safe_name = "".join(ch for ch in name if ch.isalnum() or ch in "._-") or "settings_call"
    path = log_dir() / f"{safe_name}.log"

    def fail(message: str) -> None:
        path.write_text(f"FAIL: {message}\n", encoding="utf-8")
        raise RuntimeError(message)

    state = _text(_shell("cat", f"/data/data/{PACKAGE}/shared_prefs/widget_config_state.xml"))
    seen = re.findall(r'name="first_seen_(\d+)" value="(\d+)"', state)
    if len(seen) != 1:
        fail(f"expected one first_seen entry, found {len(seen)}: {state.strip()}")
    first_seen = int(seen[0][1]) / 1000.0
    call = re.compile(r"wm_create_activity:.*org\.upbox\.weatherwidget/\S*\.WidgetConfigActivity")
    app_start = re.compile(r"wm_create_activity:.*org\.upbox\.weatherwidget/\S*\.MainActivity")
    deadline = time.monotonic() + max(0, wait_ms) / 1000.0
    while True:
        # The events buffer also holds earlier runs of the flow: count from the last app start.
        events = _events_since(0.0)
        starts = [index for index, line in enumerate(events) if app_start.search(line)]
        calls = [line for line in events[starts[-1]:] if call.search(line)] if starts else []
        if calls or time.monotonic() >= deadline:
            break
        time.sleep(0.3)
    if len(calls) != 1:
        fail(f"expected one WidgetConfigActivity start, found {len(calls)}")
    called = float(calls[0].split()[0])
    now = _device_time()
    if called < first_seen:
        fail(f"clock was set back: call {called:.3f} before first seen {first_seen:.3f}")
    if now - first_seen >= SILENT_WINDOW:
        fail(f"{now - first_seen:.1f} s after the widget was added, too late to prove anything")
    message = f"PASS: first settings call {called - first_seen:.1f} s after the widget was added"
    path.write_text(message + "\n" + calls[0] + "\n", encoding="utf-8")
    return message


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


def _logcat_oldest_reaches(buffer: str, start: float) -> None:
    """Prove that one log buffer still holds a line at or before the flow start.

    Each buffer is queried separately: one can wrap while the other is old, and
    the crash buffer is never evidence that main or system kept the whole flow.
    ui-test.sh clears main and system, then waits until each holds a line after
    the clear before taking the start time, so a cleared buffer still reaches
    the start.
    """
    args = [*_adb_prefix(), "shell", "logcat", "-d", "-b", buffer, "-v", "epoch"]
    try:
        proc = _run(args, timeout=60)
    except Exception as exc:  # noqa: BLE001
        raise RuntimeError(f"logcat {buffer} failed or timed out: {exc}") from exc
    output = (
        proc.stdout.decode("utf-8", "replace")
        if isinstance(proc.stdout, bytes)
        else proc.stdout or ""
    )
    if proc.returncode != 0:
        raise RuntimeError(f"logcat {buffer} failed (rc={proc.returncode}): {output.strip()}")
    timed = crash_check.logcat_lines_with_time(output)
    if not timed:
        raise RuntimeError(
            f"logcat buffer {buffer} does not reach back to flow start "
            f"(cleared without a line?): start={start:.3f} no lines"
        )
    oldest = min(value for value, _line in timed)
    if oldest > start:
        raise RuntimeError(
            f"logcat buffer {buffer} does not reach back to flow start "
            f"(enlarge it with logcat -G 16M): start={start:.3f} oldest_line={oldest:.3f}"
        )


def no_crash() -> dict:
    start_file = log_dir() / "flow-start-time.txt"
    if not start_file.is_file():
        raise RuntimeError("missing flow start time for crash check")
    try:
        start = float(start_file.read_text(encoding="utf-8").strip())
    except ValueError as exc:
        raise RuntimeError("invalid flow start time for crash check") from exc
    for buffer in ("main", "system"):
        _logcat_oldest_reaches(buffer, start)
    logcat_args = [
        *_adb_prefix(), "shell", "logcat", "-d", "-b", "main,system,crash",
        "-T", f"{start:.6f}", "-v", "epoch",
    ]
    try:
        proc = _run(logcat_args, timeout=60)
    except Exception as exc:  # noqa: BLE001
        raise RuntimeError(f"logcat failed or timed out: {exc}") from exc
    output = (
        proc.stdout.decode("utf-8", "replace")
        if isinstance(proc.stdout, bytes)
        else proc.stdout or ""
    )
    if proc.returncode != 0:
        raise RuntimeError(f"logcat failed (rc={proc.returncode}): {output.strip()}")
    if not output.strip():
        raise RuntimeError("logcat returned no lines since flow start")
    timed = crash_check.logcat_lines_with_time(output)
    if not timed:
        raise RuntimeError("logcat returned no timestamped lines since flow start")
    timestamps = [value for value, _line in timed]
    earliest = min(timestamps)
    latest = max(timestamps)
    logcat_hits = crash_check.find_logcat_crashes(output)
    exit_hits: list[str] = []
    for package in crash_check.APP_PACKAGES:
        try:
            exit_proc = _run(
                [*_adb_prefix(), *crash_check.exit_info_command(package)], timeout=30
            )
        except Exception as exc:  # noqa: BLE001
            raise RuntimeError(
                f"dumpsys activity exit-info failed for {package}: {exc}"
            ) from exc
        exit_text = (
            exit_proc.stdout.decode("utf-8", "replace")
            if isinstance(exit_proc.stdout, bytes)
            else exit_proc.stdout or ""
        )
        if exit_proc.returncode != 0:
            raise RuntimeError(
                f"dumpsys activity exit-info failed for {package} "
                f"(rc={exit_proc.returncode}): {exit_text.strip()}"
            )
        if not exit_text.strip():
            raise RuntimeError(
                f"dumpsys activity exit-info returned no lines for {package}"
            )
        exit_hits.extend(
            f"{package}: {hit}"
            for hit in crash_check.parse_exit_info(exit_text, start)
        )
    hits = logcat_hits + exit_hits
    packages = ", ".join(crash_check.APP_PACKAGES)
    path = log_dir() / "widget_taps_nocrash.log"
    if hits:
        path.write_text(
            "FAIL: crash/ANR found since flow start for " + packages + ":\n"
            + "\n---\n".join(hits) + "\n",
            encoding="utf-8",
        )
        return {"ok": False, "hits": hits, "logcat_lines": len(timed)}
    span = latest - earliest
    path.write_text(
        f"PASS: no fatal crash or ANR for {packages} in {len(timed)} logcat lines, "
        f"span {earliest:.3f}..{latest:.3f} ({span:.3f}s); exit-info clean\n",
        encoding="utf-8",
    )
    return {
        "ok": True,
        "logcat_lines": len(timed),
        "first_timestamp": earliest,
        "last_timestamp": latest,
        "packages": list(crash_check.APP_PACKAGES),
    }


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
                home_widget()
                self.send_text(200, "home widget")
                return
            if url.path == "/redraw-widgets":
                redraw_widgets()
                self.send_text(200, "redrawn")
                return
            if url.path == "/fresh-launcher":
                self.send_text(200, fresh_launcher())
                return
            if url.path == "/app-page":
                align = (query.get("align") or [""])[0].strip() or None
                app_page(align)
                self.send_text(
                    200,
                    f"app preview redrawn, align={align}" if align else "app preview redrawn",
                )
                return
            if url.path == "/scroll-to":
                target = (query.get("id") or [""])[0].strip()
                if not target:
                    raise ValueError("missing id")
                scroll_to(target)
                self.send_text(200, f"ConfigActivity aligned to {target}")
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
            if url.path == "/intent":
                name = (query.get("name") or ["intent"])[0]
                expect = (query.get("expect") or [""])[0]
                wait_ms = int((query.get("wait") or ["0"])[0] or "0")
                self.send_text(200, intent_check(name, expect, wait_ms))
                return
            if url.path == "/drag-widget-settings":
                name = (query.get("name") or ["drag"])[0]
                self.send_text(200, drag_widget_settings(name))
                return
            if url.path == "/first-settings-call":
                name = (query.get("name") or ["settings_call"])[0]
                wait_ms = int((query.get("wait") or ["15000"])[0] or "15000")
                self.send_text(200, first_settings_call(name, wait_ms))
                return
            if url.path == "/launcher-add-mark":
                name = (query.get("name") or ["launcher_add"])[0]
                self.send_text(200, launcher_add_mark(name))
                return
            if url.path == "/launcher-add-check":
                name = (query.get("name") or ["launcher_add"])[0]
                wait_ms = int((query.get("wait") or ["15000"])[0] or "15000")
                self.send_text(200, launcher_add_check(name, wait_ms))
                return
            if url.path == "/reinstall-app":
                self.send_text(200, reinstall_app())
                return
            if url.path == "/uiautomator-dump":
                name = (query.get("name") or ["dump"])[0]
                self.send_text(200, uiautomator_dump(name))
                return
            if url.path == "/breezy-enabled":
                enabled = (query.get("enabled") or ["1"])[0] not in ("0", "false", "no")
                self.send_text(200, breezy_enabled(enabled))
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
    parser.add_argument("--apk", default="")
    args = parser.parse_args()
    CONFIG.update(
        serial=args.serial,
        adb=args.adb,
        log_dir=args.log_dir,
        apk=args.apk,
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
