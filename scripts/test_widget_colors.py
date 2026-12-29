#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-test for check_widget_colors.py: clean references pass, 0.999 scaled
capture fails with blended colours."""
from __future__ import annotations

import collections
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_widget_colors as colors  # noqa: E402
import screenshots_diff as diff  # noqa: E402

GOLDENS = ROOT / "screenshots" / "maestro"
CLEAN_REFERENCE = "style_settings/style_settings_preset_amber.png"


def scale_bilinear_099(
    width: int, height: int, rgb: bytes, scale: float = 0.999
) -> bytes:
    def pixel(x: int, y: int) -> tuple[int, int, int]:
        i = (y * width + x) * 3
        return rgb[i], rgb[i + 1], rgb[i + 2]

    counts: collections.Counter = collections.Counter(
        (rgb[i], rgb[i + 1], rgb[i + 2]) for i in range(0, len(rgb), 3)
    )
    wallpaper = max(counts.items(), key=lambda item: (item[1], item[0]))[0]
    out = bytearray(bytes(wallpaper) * (width * height))
    out_w = max(1, round(width * scale))
    out_h = max(1, round(height * scale))
    off_x = (width - out_w) // 2
    off_y = (height - out_h) // 2
    for dy in range(out_h):
        src_y = (dy + 0.5) * height / out_h - 0.5
        y0 = int(math.floor(src_y))
        fy = src_y - y0
        y1 = min(height - 1, max(0, y0 + 1))
        y0 = min(height - 1, max(0, y0))
        for dx in range(out_w):
            src_x = (dx + 0.5) * width / out_w - 0.5
            x0 = int(math.floor(src_x))
            fx = src_x - x0
            x1 = min(width - 1, max(0, x0 + 1))
            x0 = min(width - 1, max(0, x0))
            p00 = pixel(x0, y0)
            p10 = pixel(x1, y0)
            p01 = pixel(x0, y1)
            p11 = pixel(x1, y1)
            target = ((off_y + dy) * width + off_x + dx) * 3
            for c in range(3):
                top = p00[c] * (1 - fx) + p10[c] * fx
                bottom = p01[c] * (1 - fx) + p11[c] * fx
                out[target + c] = int(round(top * (1 - fy) + bottom * fy))
    return bytes(out)


def main() -> int:
    path = GOLDENS / CLEAN_REFERENCE
    if not path.is_file():
        print(f"FAIL: missing clean reference {CLEAN_REFERENCE}")
        return 1
    width, height, rgb = diff.read_png(path)
    bad, total = colors.check_image(CLEAN_REFERENCE, width, height, rgb)
    if bad:
        print(colors.failure_text(CLEAN_REFERENCE, bad, total))
        return 1
    print(f"PASS: clean reference {CLEAN_REFERENCE} has exact colours ({total})")
    scaled = scale_bilinear_099(width, height, rgb)
    if scaled == rgb:
        print("FAIL: scaling by 0.999 produced an unchanged image")
        return 1
    bad, total = colors.check_image(CLEAN_REFERENCE, width, height, scaled)
    if not bad:
        print("FAIL: 0.999 scaled capture was not reported as blended")
        return 1
    print(
        f"PASS: 0.999 scaled capture fails colour check "
        f"({len(bad)} blended of {total} colours)"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
