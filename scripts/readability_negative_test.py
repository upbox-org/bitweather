#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Negative tests for the edge readability gate.

The screenshot tests write three deliberately broken widget fixtures into
out/readability-negative (or the directory passed by --root):

  a) default white text with Shadow on a white background,
  b) Outline on text/icons but the main weather icon undecorated on white,
  c) Outline on everything except one single forecast icon undecorated on white.

The edge gate must return a non-zero exit status for each fixture, and for
(b) and (c) the named undecorated icon must be reported as failing.
"""
from __future__ import annotations

import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GATE = ROOT / "scripts" / "readability_report.py"

CASES = (
    ("a", "a-shadow-on-white", "Shadow on white", None),
    ("b", "b-main-icon-undecorated-white", "Outline text, main icon undecorated on white", "currentIcon"),
    ("c", "c-forecast-icon-undecorated-white", "Outline text, one forecast icon undecorated on white", "forecast[0].icon"),
)


def failure_lines(output: str) -> list[str]:
    lines = output.splitlines()
    result: list[str] = []
    for line in lines:
        stripped = line.strip()
        if line.startswith("  ") and ("%" in line and "sides" in line):
            result.append(stripped)
    return result


def main(argv: list[str]) -> int:
    root = ROOT / "out" / "readability-negative"
    if len(argv) == 3 and argv[1] == "--root":
        root = Path(argv[2])
    elif len(argv) != 1:
        raise SystemExit(f"usage: {argv[0]} [--root DIR]")
    if not root.is_dir():
        print(f"FAIL: negative fixture directory missing: {root}")
        print("Run scripts/screenshots.sh verify first to generate the fixtures.")
        return 1
    all_ok = True
    for letter, dirname, description, expected_element in CASES:
        case_dir = root / dirname
        manifest = case_dir / "readability_manifest.json"
        if not case_dir.is_dir() or not manifest.is_file():
            print(f"({letter}) {description}: FAIL (fixture missing: {case_dir})")
            all_ok = False
            continue
        process = subprocess.run(
            [
                sys.executable,
                str(GATE),
                "--goldens",
                str(case_dir),
                "--manifest",
                str(manifest),
                "--allow-partial",
            ],
            capture_output=True,
            text=True,
        )
        output = process.stdout + process.stderr
        failing = failure_lines(output)
        element_reported = (
            expected_element is None
            or any(f"{expected_element} " in line for line in failing)
        )
        only_expected = True
        if expected_element is not None:
            # All other elements must pass, proving the gate scores every
            # element separately and catches exactly the undecorated icon.
            unexpected = [line for line in failing if f"{expected_element} " not in line]
            only_expected = not unexpected
        ok = process.returncode != 0 and element_reported and only_expected
        status = "PASS" if ok else "FAIL"
        print(f"({letter}) {description}: {status} (gate exit {process.returncode})")
        if failing:
            for line in failing[:6]:
                print(f"    gate reported: {line}")
            if len(failing) > 6:
                print(f"    gate reported {len(failing) - 6} more failing element(s)")
        elif output.strip():
            last = output.strip().splitlines()[-1]
            print(f"    gate output: {last}")
        if not ok:
            if process.returncode == 0:
                print("    expected the gate to FAIL, but it returned exit 0")
            if expected_element is not None and not element_reported:
                print(f"    expected failing element {expected_element}")
            if not only_expected:
                print("    unexpected additional failing elements")
            print(output)
            all_ok = False
    if all_ok:
        print("PASS: all three negative readability gate tests failed as required.")
        return 0
    print("FAIL: negative readability gate tests")
    return 1


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
