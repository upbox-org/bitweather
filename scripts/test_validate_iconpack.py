#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline tests for scripts/validate_iconpack.py using the example pack."""

from __future__ import annotations

import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from typing import Callable

ROOT = Path(__file__).resolve().parent.parent
VALIDATOR = ROOT / "scripts" / "validate_iconpack.py"
EXAMPLE = ROOT / "docs" / "examples" / "iconpack-example"
SELECTED: set[str] = set()


def set_pack_json(folder: Path, **overrides: object) -> None:
    path = folder / "pack.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    data.update(overrides)
    path.write_text(json.dumps(data), encoding="utf-8")


def run_case(
    name: str,
    expected_rc: int,
    expected_text: str,
    mutate: Callable[[Path], None] | None = None,
) -> None:
    if SELECTED and name not in SELECTED:
        return
    with tempfile.TemporaryDirectory(prefix="bitweather-pack-test-") as tmp:
        folder = Path(tmp) / "pack"
        shutil.copytree(EXAMPLE, folder)
        if mutate is not None:
            mutate(folder)
        proc = subprocess.run(
            [sys.executable, str(VALIDATOR), str(folder)],
            capture_output=True,
            text=True,
            check=False,
        )
        output = proc.stdout + proc.stderr
        if proc.returncode != expected_rc or expected_text not in output:
            print(f"FAIL {name}: rc={proc.returncode} (expected {expected_rc})")
            print(output)
            raise SystemExit(1)
        print(f"PASS {name}")


def main() -> int:
    for field in ("name", "author", "license"):
        run_case(
            f"{field}_60_chars",
            0,
            "PASS",
            lambda folder, field=field: set_pack_json(folder, **{field: "A" * 60}),
        )
        run_case(
            f"{field}_61_chars",
            1,
            f"{field} has 61 characters; the maximum is 60.",
            lambda folder, field=field: set_pack_json(folder, **{field: "A" * 61}),
        )
        run_case(
            f"{field}_newline",
            1,
            f"{field} contains a line break or control character.",
            lambda folder, field=field: set_pack_json(folder, **{field: "A\nB"}),
        )
        run_case(
            f"{field}_tab",
            1,
            f"{field} contains a line break or control character.",
            lambda folder, field=field: set_pack_json(folder, **{field: "A\tB"}),
        )
    run_case(
        "name_60_emoji",
        0,
        "PASS",
        lambda folder: set_pack_json(folder, name="\U0001F600" * 60),
    )
    run_case(
        "name_61_emoji",
        1,
        "name has 61 characters; the maximum is 60.",
        lambda folder: set_pack_json(folder, name="\U0001F600" * 61),
    )
    print("PASS all icon pack validator tests")
    return 0


if __name__ == "__main__":
    sys.argv = [sys.argv[0]]
    raise SystemExit(main())
