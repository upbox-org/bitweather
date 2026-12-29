#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Build or check the launcher widget-list preview drawables.

The two preview images are rendered by the real widget renderer against the
shared example weather in ExampleWeatherImagesTest
(screenshots/example/preview_en.png and preview_de.png). This script copies
them into the Android resource folders or verifies that the committed
resources are pixel-identical and stay below the 60 KB size budget.

Usage:
    python3 scripts/build_widget_previews.py
    python3 scripts/build_widget_previews.py --check
"""

from __future__ import annotations

import argparse
import shutil
import sys
from pathlib import Path

try:
    from PIL import Image
except ImportError:  # pragma: no cover - help text for a missing local tool
    sys.stderr.write(
        "Pillow is required. Install it for your Python, then run:\n"
        "  python3 scripts/build_widget_previews.py --check\n"
    )
    raise SystemExit(2)

ROOT = Path(__file__).resolve().parent.parent
PAIRS = [
    (
        ROOT / "screenshots" / "example" / "preview_en.png",
        ROOT / "app" / "src" / "main" / "res" / "drawable-xxhdpi" / "widget_preview.png",
    ),
    (
        ROOT / "screenshots" / "example" / "preview_de.png",
        ROOT / "app" / "src" / "main" / "res" / "drawable-de-xxhdpi" / "widget_preview.png",
    ),
]
MAX_TOTAL_BYTES = 60 * 1024


def rgba(path: Path) -> tuple[int, int, bytes]:
    with Image.open(path) as opened:
        image = opened.convert("RGBA")
    return image.width, image.height, image.tobytes()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify the committed drawables against the renderer references and size budget",
    )
    args = parser.parse_args()

    if not args.check:
        for source, target in PAIRS:
            if not source.is_file():
                print(f"missing renderer reference: {source.relative_to(ROOT)}")
                return 1
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, target)
            print(
                f"wrote {target.relative_to(ROOT)} "
                f"({Image.open(target).size[0]}x{Image.open(target).size[1]}, "
                f"{target.stat().st_size} bytes)"
            )
        return 0

    failures: list[str] = []
    total_bytes = 0
    checked: dict[Path, tuple[int, int, bytes]] = {}
    for source, target in PAIRS:
        if not source.is_file():
            failures.append(f"missing renderer reference: {source.relative_to(ROOT)}")
            continue
        if not target.is_file():
            failures.append(f"missing committed preview: {target.relative_to(ROOT)}")
            continue
        total_bytes += target.stat().st_size
        source_rgba = rgba(source)
        target_rgba = rgba(target)
        if target_rgba[0:2] != source_rgba[0:2]:
            failures.append(
                f"out of date: {target.relative_to(ROOT)} is {target_rgba[0]}x{target_rgba[1]}, "
                f"expected {source_rgba[0]}x{source_rgba[1]}"
            )
        elif target_rgba[2] != source_rgba[2]:
            failures.append(
                f"out of date: {target.relative_to(ROOT)} differs from "
                f"{source.relative_to(ROOT)}"
            )
        width, height, pixels = target_rgba
        corners = [pixels[3], pixels[(width - 1) * 4 + 3], pixels[((height - 1) * width) * 4 + 3], pixels[(width * height - 1) * 4 + 3]]
        if any(alpha != 0 for alpha in corners):
            failures.append(f"{target.relative_to(ROOT)}: background corners are not transparent")
        checked[target] = target_rgba

    if len(checked) == 2 and checked[PAIRS[0][1]][2] == checked[PAIRS[1][1]][2]:
        failures.append("German preview is identical to the English preview")
    if total_bytes > MAX_TOTAL_BYTES:
        failures.append(
            f"previews total {total_bytes} bytes, more than the {MAX_TOTAL_BYTES} byte budget"
        )

    for _, target in PAIRS:
        if target.is_file():
            print(f"{target.relative_to(ROOT)}: {target.stat().st_size} bytes")
    print(f"total preview PNG bytes: {total_bytes} (budget {MAX_TOTAL_BYTES})")
    if failures:
        for failure in failures:
            print(f"FAIL: {failure}")
        return 1
    print("PASS: widget previews match the renderer references")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
