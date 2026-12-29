#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Shared crash/ANR parsing for logcat and dumpsys activity exit-info."""
from __future__ import annotations

import datetime as dt
import re

APP_PACKAGES = (
    "org.upbox.weatherwidget",
    "org.breezyweather",
    "org.breezyweather.debug",
)
FAILURE_REASON_CODES = {4, 5, 6}  # CRASH, CRASH_NATIVE, ANR
FAILURE_REASON_NAMES = {"CRASH", "CRASH_NATIVE", "ANR"}

# Real Android 16 exit-info entry:
#   timestamp=2026-12-21 21:02:39.803 pid=5135 realUid=10167 ...
#   process=org.upbox.weatherwidget reason=4 (CRASH) subreason=0 (UNKNOWN)
REASON_RE = re.compile(
    r"\breason=(\d+)\s*\(([^)]+)\)|\breason[=:]\s*(?:\(?\d+\)?\s*)?"
    r"(CRASH_NATIVE|CRASH|ANR)\b",
    re.I,
)
TIMESTAMP_RE = re.compile(
    r"timestamp[=:]\s*(\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}:\d{2}(?:\.\d+)?|\d{9,13}(?:\.\d+)?)",
    re.I,
)
# logcat -v epoch: "<seconds>.<fraction> <pid> <tid> <prio> <tag>: <message>"
LOG_TS_RE = re.compile(
    r"^\s*(\d{9,13}(?:\.\d+)?)\s+\d+\s+\d+\s+[A-Z]\s+\S"
)


def logcat_lines_with_time(text: str) -> list[tuple[float, str]]:
    result: list[tuple[float, str]] = []
    for line in text.splitlines():
        match = LOG_TS_RE.match(line)
        if not match:
            continue
        value = float(match.group(1))
        if value > 1e12:
            value /= 1000.0
        result.append((value, line))
    return result


def find_logcat_crashes(text: str) -> list[str]:
    lines = text.splitlines()
    hits: list[str] = []
    for index, line in enumerate(lines):
        if (
            "FATAL EXCEPTION" in line
            or "E AndroidRuntime:" in line
            or "ANR in " in line
        ):
            window = "\n".join(lines[index:index + 40])
            if any(package in window for package in APP_PACKAGES):
                hits.append(window)
    return hits


def _device_timezone():
    try:
        from zoneinfo import ZoneInfo

        return ZoneInfo("Europe/Berlin")
    except Exception:  # noqa: BLE001
        return dt.timezone(dt.timedelta(hours=1))


def _parse_timestamp(value: str) -> float | None:
    value = value.strip()
    try:
        number = float(value)
        return number / 1000.0 if number > 1e12 else number
    except ValueError:
        pass
    try:
        parsed = dt.datetime.fromisoformat(value.replace(" ", "T"))
        if parsed.tzinfo is None:
            parsed = parsed.replace(tzinfo=_device_timezone())
        return parsed.timestamp()
    except ValueError:
        return None


def reason_fails(reason_code: int | None, reason_name: str | None) -> bool:
    if reason_code is not None and reason_code in FAILURE_REASON_CODES:
        return True
    if reason_name is not None and reason_name.upper() in FAILURE_REASON_NAMES:
        return True
    return False


def parse_exit_info(text: str, since_epoch: float) -> list[str]:
    """Return failing ApplicationExitInfo reason lines at/after since_epoch."""
    failures: list[str] = []
    current_ts: float | None = None
    for line in text.splitlines():
        ts_match = TIMESTAMP_RE.search(line)
        if ts_match:
            current_ts = _parse_timestamp(ts_match.group(1))
        reason_match = REASON_RE.search(line)
        if not reason_match:
            continue
        if reason_match.group(1) is not None:
            code = int(reason_match.group(1))
            name = reason_match.group(2)
        else:
            code = None
            name = reason_match.group(3)
        if reason_fails(code, name) and (
            current_ts is None or current_ts >= since_epoch - 0.5
        ):
            failures.append(line.strip())
        current_ts = None
    return failures


def exit_info_command(package: str) -> list[str]:
    return ["shell", "dumpsys", "activity", "exit-info", package]
