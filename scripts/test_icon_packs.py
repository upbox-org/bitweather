#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check that the four committed packs equal the generator output.

Regenerates the default colour, white mono, dark mono and example packs into a
temporary directory with scripts/gen_placeholder_icons.py and compares every
file byte for byte with the committed folders. Needs Pillow.

Usage:
    ~/tools/bitweather-icons-venv/bin/python scripts/test_icon_packs.py
"""

from __future__ import annotations

import contextlib
import io
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "scripts"))

import gen_placeholder_icons as gen  # noqa: E402
import gen_symbols23  # noqa: E402

PACKS = (
    (
        "app/src/main/assets/iconpack",
        "bitweather default",
        gen.COLOUR_ART_AUTHOR,
        gen.ART_PALETTE,
        True,
    ),
    (
        "app/src/main/assets/iconpack-mono",
        "bitweather mono",
        "upbox-org",
        gen.mono_palette(gen.PALETTE, gen.MONO_WHITE),
        False,
    ),
    (
        "app/src/main/assets/iconpack-dark",
        "bitweather dark mono",
        "upbox-org",
        gen.mono_palette(gen.PALETTE, gen.MONO_DARK),
        False,
    ),
    (
        "docs/examples/iconpack-example",
        "bitweather example",
        "upbox-org",
        gen.EXAMPLE_PALETTE,
        False,
    ),
)


OPTIONAL_DOCS = {"README", "README.md", "README.txt", "LICENSE", "LICENSE.txt"}


def files(folder: Path, *, ignore_optional_docs: bool = False) -> dict[str, bytes]:
    result = {}
    for path in sorted(folder.rglob("*")):
        if not path.is_file():
            continue
        relative = path.relative_to(folder).as_posix()
        if ignore_optional_docs and relative in OPTIONAL_DOCS:
            continue
        result[relative] = path.read_bytes()
    return result


def main() -> int:
    failures: list[str] = []
    with tempfile.TemporaryDirectory(prefix="bitweather-placeholder-test-") as tmp:
        base = Path(tmp)
        for index, (relative, name, author, palette, art) in enumerate(PACKS):
            generated = base / str(index)
            with contextlib.redirect_stdout(io.StringIO()):
                gen.generate_pack(
                    out_dir=generated,
                    pack_name=name,
                    author=author,
                    license_id="GPL-3.0-or-later",
                    palette=palette,
                    preview=base / f"preview-{index}.png",
                    write_preview=False,
                    art=art,
                )
            committed_dir = ROOT / relative
            if not committed_dir.is_dir():
                failures.append(f"{relative}: missing committed pack folder")
                continue
            expected = files(generated)
            actual = files(committed_dir, ignore_optional_docs=True)
            for path in sorted(set(expected) | set(actual)):
                if path not in actual:
                    failures.append(f"{relative}/{path}: missing")
                elif path not in expected:
                    failures.append(f"{relative}/{path}: extra file")
                elif expected[path] != actual[path]:
                    failures.append(f"{relative}/{path}: differs from generator output")
    syed_dir = ROOT / "app/src/main/assets/iconpack-syed"
    syed_expected = gen_symbols23.pack_files()
    syed_actual = files(syed_dir) if syed_dir.is_dir() else {}
    for path in sorted(set(syed_expected) | set(syed_actual)):
        if path not in syed_actual:
            failures.append(f"app/src/main/assets/iconpack-syed/{path}: missing")
        elif path not in syed_expected:
            failures.append(f"app/src/main/assets/iconpack-syed/{path}: extra file")
        elif syed_expected[path] != syed_actual[path]:
            failures.append(
                f"app/src/main/assets/iconpack-syed/{path}: differs from generator output"
            )
    if failures:
        for failure in failures:
            print(f"FAIL: {failure}")
        print(
            f"FAIL: {len(failures)} pack file(s) differ from the icon pack generators"
        )
        return 1
    print(
        f"PASS: all {len(PACKS) + 1} icon packs equal the icon pack generator output"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
