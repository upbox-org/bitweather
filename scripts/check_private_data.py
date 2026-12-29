#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Fail if tracked files contain private coordinates, paths, emails or secrets."""

from __future__ import annotations

import re
import sqlite3
import subprocess
import sys
from decimal import Decimal, InvalidOperation
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
SQLITE_MAGIC = b"SQLite format 3\x00"

# Short allowlist of public places and their published coordinates.
# Coordinates with three or more decimal places are checked.
PUBLIC_PLACES: dict[str, tuple[str, ...]] = {
    "Berlin, Germany": (
        "52.52", "13.41", "52.52437", "13.41053",
        "52.512604", "13.419517",
    ),
    "Cologne Cathedral, Cologne, Germany": ("50.941278", "6.958281"),
    "Munich, Germany": ("48.1372", "11.5756"),
    "Hamburg, Germany": ("53.5511", "9.9937"),
    "Berlin, New Hampshire, USA": ("44.46867", "-71.18508"),
    "Berlin, New Jersey, USA": ("39.79123", "-74.92905"),
    "Berlin, Wisconsin, USA": ("43.96804", "-88.94345"),
    "Berlin, Maryland, USA": ("38.32262", "-75.21769"),
}
ALLOWED_COORDINATES: dict[Decimal, str] = {
    Decimal(value): place
    for place, values in PUBLIC_PLACES.items()
    for value in values
}
ALLOWED_EMAILS = {"cody@zone38.net"}

HIGH_PRECISION = re.compile(r"(?<![\d.])-?\d{1,3}\.\d{3,}(?!\d)")
COORD_ASSIGN = re.compile(
    r'(?i)(?:lat|latitude|lon|longitude|formatted_id)["\']?\s*[:=]\s*$'
)
COORD_PAIR = re.compile(
    r"(?<![\d.])(-?\d{1,3}\.\d{3,})\s*[,&;]\s*(-?\d{1,3}\.\d{3,})(?![\d.])"
)
PATH_PATTERNS = (
    ("home path", re.compile(r"/(?:home|Users|root)/[A-Za-z0-9._-]+")),
    ("Windows home path", re.compile(r"[A-Za-z]:\\\\Users\\\\[A-Za-z0-9._-]+")),
    ("project path", re.compile(r"/(?:srv)/(?:projects)(?:/[A-Za-z0-9._-]+)*")),
)
EMAIL = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
TOKEN_PATTERNS = (
    ("GitHub token", re.compile(r"gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}")),
    ("cloud API key", re.compile(r"AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{30,}")),
    ("Slack token", re.compile(r"xox[baprs]-[A-Za-z0-9-]{10,}")),
    ("Bearer token", re.compile(r"Bearer\s+[A-Za-z0-9._-]{20,}")),
    ("private key block", re.compile(r"-----BEGIN [A-Z0-9 ]*PRIVATE KEY(?: BLOCK)?-----")),
)


def tracked_files() -> list[Path]:
    proc = subprocess.run(
        ["git", "-C", str(REPO_ROOT), "ls-files", "-z"],
        capture_output=True,
        check=True,
    )
    names = [name for name in proc.stdout.decode("utf-8").split("\0") if name]
    return [REPO_ROOT / name for name in names]


def is_allowed_coordinate(token: str) -> bool:
    try:
        return Decimal(token) in ALLOWED_COORDINATES
    except InvalidOperation:
        return False


def coordinate_violations(line: str) -> list[str]:
    candidates: dict[int, str] = {}
    for match in HIGH_PRECISION.finditer(line):
        prefix = line[max(0, match.start() - 80):match.start()]
        if COORD_ASSIGN.search(prefix):
            candidates[match.start()] = match.group(0)
    for match in COORD_PAIR.finditer(line):
        candidates[match.start(1)] = match.group(1)
        candidates[match.start(2)] = match.group(2)
    result = []
    for position in sorted(candidates):
        token = candidates[position]
        if not is_allowed_coordinate(token):
            result.append(token)
    return result


def general_violations(line: str) -> list[str]:
    found: list[str] = []
    for label, pattern in PATH_PATTERNS:
        for match in pattern.finditer(line):
            found.append(f"{label}: {match.group(0)}")
    for match in EMAIL.finditer(line):
        if match.group(0).lower() not in ALLOWED_EMAILS:
            found.append(f"email address: {match.group(0)}")
    for label, pattern in TOKEN_PATTERNS:
        for match in pattern.finditer(line):
            found.append(f"{label}: {match.group(0)[:80]}")
    return found


def scan_text(
    text: str,
    display_name: str,
    *,
    check_coordinates: bool = True,
) -> list[str]:
    violations: list[str] = []
    for lineno, line in enumerate(text.splitlines(), start=1):
        for item in general_violations(line):
            violations.append(f"{display_name}:{lineno}: {item}")
        if check_coordinates:
            for token in coordinate_violations(line):
                violations.append(
                    f"{display_name}:{lineno}: coordinate with three or more "
                    f"decimals not in the public-places allowlist: {token}"
                )
    return violations


def scan_sqlite(path: Path, relative: str) -> list[str]:
    violations: list[str] = []
    connection = sqlite3.connect(f"file:{path}?mode=ro&immutable=1", uri=True)
    try:
        tables = [
            row[0]
            for row in connection.execute(
                "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name"
            ).fetchall()
        ]
        for table in tables:
            quoted_table = '"' + table.replace('"', '""') + '"'
            columns = [
                row[1]
                for row in connection.execute(f"PRAGMA table_info({quoted_table})").fetchall()
            ]
            if not columns:
                continue
            rows = connection.execute(f"SELECT rowid, * FROM {quoted_table}").fetchall()
            for row in rows:
                rowid = row[0]
                for column, value in zip(columns, row[1:]):
                    if value is None:
                        continue
                    if isinstance(value, bytes):
                        text = value.decode("latin-1")
                    else:
                        text = str(value)
                    location = f"{relative}:1 [sqlite {table} rowid={rowid} column={column}]"
                    for item in general_violations(text):
                        violations.append(f"{location}: {item}")
                    coordinate_text = f"{column} = {text}" if re.search(
                        r"(?i)(lat|lon|formatted_id)", column
                    ) else text
                    for token in coordinate_violations(coordinate_text):
                        violations.append(
                            f"{location}: coordinate with three or more decimals "
                            f"not in the public-places allowlist: {token}"
                        )
    finally:
        connection.close()
    return violations


def main() -> int:
    violations: list[str] = []
    files = tracked_files()
    for path in files:
        relative = str(path.relative_to(REPO_ROOT))
        data = path.read_bytes()
        if data.startswith(SQLITE_MAGIC):
            violations.extend(scan_sqlite(path, relative))
            # Also cover raw SQLite strings for paths, emails and tokens.
            violations.extend(
                scan_text(data.decode("latin-1"), relative, check_coordinates=False)
            )
        else:
            try:
                text = data.decode("utf-8")
            except UnicodeDecodeError:
                text = data.decode("latin-1")
            violations.extend(scan_text(text, relative))
    if violations:
        for item in violations:
            print(f"FAIL: {item}", file=sys.stderr)
        print(
            f"FAIL: {len(violations)} private-data finding(s) in tracked files",
            file=sys.stderr,
        )
        return 1
    print(f"PASS: no private data in {len(files)} tracked files (including SQLite databases)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
