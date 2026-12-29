#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Build the README pictures in docs/images/ from committed screenshots.

Needs Pillow. The widget references are pasted at native pixel size: their
plain background colour is removed exactly (no tolerance) so the drawn sky
shows through, and nothing is scaled or smoothed. The night/day sky is drawn
by this script with plain rectangles and needs no external assets.

Usage:
    python3 scripts/build_readme_images.py
    python3 scripts/build_readme_images.py --check
"""

from __future__ import annotations

import argparse
import io
import math
import random
import sys
from pathlib import Path

try:
    from PIL import Image, ImageChops, ImageDraw, ImageFont
except ImportError:  # pragma: no cover - help text for a missing local tool
    sys.stderr.write(
        "Pillow is required. Install it for your Python, then run:\n"
        "  python3 scripts/build_readme_images.py\n"
    )
    raise SystemExit(2)

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "docs" / "images"
FONT_PATH = ROOT / "app" / "src" / "main" / "assets" / "fonts" / "press_start_2p.ttf"

SKY_STARS = [(220, 233, 255), (155, 184, 220), (255, 231, 168), (127, 164, 204)]
MOON_BASE = (242, 228, 174)
MOON_LIGHT = (255, 243, 200)
MOON_CRATER = (215, 196, 137)

HERO_SOURCE = "screenshots/roborazzi/widget_press-start-2p_5x2_en_standard.png"
STYLE_SOURCES = [
    ("Jersey 15", "screenshots/roborazzi/widget_jersey15_4x2_en_standard.png", False),
    ("Mono icon pack", "screenshots/roborazzi/widget_press-start-2p_5x2_en_style-mono-pack-dark.png", False),
    ("Micro 5", "screenshots/roborazzi/widget_micro5_4x2_en_standard.png", False),
    ("Dark icon pack on a light sky", "screenshots/roborazzi/widget_press-start-2p_5x2_en_style-dark-pack-light.png", False),
]
SETTINGS_SOURCE = "screenshots/maestro/settings_en_de/settings_en_de_settings_en.png"
SETTINGS_CROP = (0, 36, 1080, 1730)


def load_widget(relative_path: str) -> Image.Image:
    """Load a reference widget and make its exact background colour transparent."""
    with Image.open(ROOT / relative_path) as opened:
        rgb = opened.convert("RGB")
    width, height = rgb.size
    corners = {
        rgb.getpixel((0, 0)),
        rgb.getpixel((width - 1, 0)),
        rgb.getpixel((0, height - 1)),
        rgb.getpixel((width - 1, height - 1)),
    }
    if len(corners) != 1:
        raise ValueError(f"{relative_path}: corners do not share one background colour: {corners}")
    background = corners.pop()
    difference = ImageChops.difference(rgb, Image.new("RGB", rgb.size, background))
    red, green, blue = difference.split()
    any_difference = ImageChops.lighter(ImageChops.lighter(red, green), blue)
    alpha = any_difference.point(lambda value: 255 if value != 0 else 0)
    widget = rgb.convert("RGBA")
    widget.putalpha(alpha)
    if widget.getchannel("A").getextrema() != (0, 255):
        raise ValueError(f"{relative_path}: background removal produced partial alpha")
    return widget


def interpolate_color(stops: list[tuple[float, tuple[int, int, int]]], y: int, height: int) -> tuple[int, int, int]:
    position = y / max(1, height - 1)
    for index in range(len(stops) - 1):
        y0, c0 = stops[index]
        y1, c1 = stops[index + 1]
        if position <= y1:
            span = max(1e-9, y1 - y0)
            t = min(1.0, max(0.0, (position - y0) / span))
            return tuple(round(c0[channel] + (c1[channel] - c0[channel]) * t) for channel in range(3))
    return stops[-1][1]


def draw_sky(
    width: int,
    height: int,
    stops: list[tuple[float, tuple[int, int, int]]],
    *,
    seed: int,
    safe_rects: list[tuple[int, int, int, int]],
    stars: bool = True,
    band_height: int = 4,
    moon: tuple[int, int, int] | None = None,
    hills_height: int = 0,
    hills_colors: tuple[tuple[int, int, int], tuple[int, int, int]] = (
        (15, 33, 56),
        (8, 18, 33),
    ),
) -> Image.Image:
    """Draw a pixel-styled sky with optional stars, moon and a low hill line."""
    image = Image.new("RGB", (width, height))
    draw = ImageDraw.Draw(image)
    for y0 in range(0, height, band_height):
        color = interpolate_color(stops, y0, height)
        draw.rectangle((0, y0, width, min(height, y0 + band_height)), fill=color)

    def in_safe_rect(x: int, y: int, margin: int = 0) -> bool:
        for left, top, right, bottom in safe_rects:
            if left - margin <= x <= right + margin and top - margin <= y <= bottom + margin:
                return True
        return False

    if stars:
        rng = random.Random(seed)
        attempts = 0
        placed = 0
        target = max(18, width * height // 9000)
        while placed < target and attempts < target * 30:
            attempts += 1
            x = rng.randrange(2, width - 4) // 2 * 2
            y = rng.randrange(2, int(height * 0.82)) // 2 * 2
            if in_safe_rect(x, y, margin=8) or in_safe_rect(x + 2, y + 2, margin=8):
                continue
            size = 4 if rng.random() < 0.12 else 2
            color = SKY_STARS[rng.randrange(len(SKY_STARS))]
            draw.rectangle((x, y, x + size - 1, y + size - 1), fill=color)
            placed += 1

    if moon is not None:
        cx, cy, radius = moon
        cell = 4
        for gy in range(-radius, radius + 1, cell):
            for gx in range(-radius, radius + 1, cell):
                if gx * gx + gy * gy > radius * radius:
                    continue
                color = MOON_LIGHT if gx + gy < -radius * 0.35 else MOON_BASE
                draw.rectangle(
                    (cx + gx, cy + gy, cx + gx + cell - 1, cy + gy + cell - 1),
                    fill=color,
                )
        for gx, gy in ((-8, -4), (4, 4), (-4, 8)):
            if abs(gx) + 3 < radius and abs(gy) + 3 < radius:
                draw.rectangle((cx + gx, cy + gy, cx + gx + 3, cy + gy + 3), fill=MOON_CRATER)

    if hills_height > 0:
        far_color, near_color = hills_colors
        step = 20
        for column in range(0, width + step, step):
            t = column / max(1, width)
            far = int(hills_height * (0.55 + 0.30 * math.sin(t * 8.0 + seed)))
            near = int(hills_height * (0.30 + 0.20 * math.sin(t * 13.0 + 1.7 + seed)))
            draw.rectangle((column, height - far, column + step - 1, height), fill=far_color)
            draw.rectangle((column, height - near, column + step - 1, height), fill=near_color)
    return image


def draw_pixel_text(
    canvas: Image.Image,
    text: str,
    x: int,
    y: int,
    *,
    size: int = 16,
    color: tuple[int, int, int] = (183, 212, 245),
) -> int:
    """Draw hard-edged pixel text with the bundled Press Start 2P font."""
    font = ImageFont.truetype(str(FONT_PATH), size=size)
    bbox = font.getbbox(text)
    width = bbox[2] - bbox[0]
    height = bbox[3] - bbox[1]
    mask = Image.new("L", (max(1, width), max(1, height)), 0)
    ImageDraw.Draw(mask).text((-bbox[0], -bbox[1]), text, font=font, fill=255)
    mask = mask.point(lambda value: 255 if value >= 128 else 0)
    solid = Image.new("RGB", mask.size, color)
    canvas.paste(solid, (x, y), mask)
    return width


def build_hero() -> Image.Image:
    widget = load_widget(HERO_SOURCE)
    width = max(1280, widget.width + 200)
    height = max(600, widget.height + 180)
    x = (width - widget.width) // 2
    y = (height - widget.height) // 2
    hills_height = 70
    moon_radius = 18
    moon = (width - 52, 46, moon_radius)
    sky = draw_sky(
        width,
        height,
        [
            (0.0, (9, 17, 32)),
            (0.60, (20, 38, 66)),
            (1.0, (38, 60, 92)),
        ],
        seed=11,
        safe_rects=[(x, y, x + widget.width, y + widget.height)],
        moon=moon,
        hills_height=hills_height,
    )
    sky.paste(widget, (x, y), widget)
    return sky


def build_styles() -> Image.Image:
    entries = [(label, load_widget(path)) for label, path, _ in STYLE_SOURCES]
    margin = 20
    gap_x = 20
    label_size = 24
    label_gap = 10
    row_gap = 32
    bottom_pad = 20

    left_width = max(entries[0][1].width, entries[2][1].width)
    right_width = max(entries[1][1].width, entries[3][1].width)
    row_height = max(image.height for _, image in entries)
    width = margin + left_width + gap_x + right_width + margin
    label_band = label_size + label_gap
    row1_label_y = margin
    row1_widget_y = row1_label_y + label_band
    row2_label_y = row1_widget_y + row_height + row_gap
    row2_widget_y = row2_label_y + label_band
    height = row2_widget_y + row_height + bottom_pad

    cells = []
    for index, (label, widget) in enumerate(entries):
        if index % 2 == 0:
            cell_left, cell_width = margin, left_width
        else:
            cell_left, cell_width = margin + left_width + gap_x, right_width
        row = index // 2
        label_y = row1_label_y if row == 0 else row2_label_y
        widget_y = row1_widget_y if row == 0 else row2_widget_y
        widget_x = cell_left + (cell_width - widget.width) // 2
        cells.append((label, widget, cell_left, cell_width, label_y, widget_x, widget_y))

    safe_rects = []
    for label, widget, cell_left, cell_width, label_y, widget_x, widget_y in cells:
        safe_rects.append((widget_x, label_y, widget_x + widget.width, widget_y + widget.height))

    horizon_dark = (row1_widget_y + row_height) / max(1, height - 1)
    horizon_light = row2_label_y / max(1, height - 1)
    sky = draw_sky(
        width,
        height,
        [
            (0.0, (9, 17, 32)),
            (horizon_dark, (28, 52, 86)),
            (horizon_light, (130, 158, 190)),
            (1.0, (168, 193, 222)),
        ],
        seed=23,
        safe_rects=safe_rects,
        stars=False,
        band_height=4,
        moon=None,
        hills_height=18,
        hills_colors=((78, 100, 128), (44, 62, 88)),
    )
    for label, widget, cell_left, cell_width, label_y, widget_x, widget_y in cells:
        dark_row = label_y > row1_widget_y
        label_color = (11, 21, 32) if dark_row else (183, 212, 245)
        draw_pixel_text(sky, label, cell_left, label_y, size=label_size, color=label_color)
        sky.paste(widget, (widget_x, widget_y), widget)
    return sky


def build_settings() -> Image.Image:
    with Image.open(ROOT / SETTINGS_SOURCE) as opened:
        return opened.convert("RGB").crop(SETTINGS_CROP)


def build_all() -> dict[str, Image.Image]:
    return {
        "hero.png": build_hero(),
        "styles.png": build_styles(),
        "settings.png": build_settings(),
    }


def png_bytes(image: Image.Image) -> bytes:
    buffer = io.BytesIO()
    image.save(buffer, format="PNG", optimize=True)
    return buffer.getvalue()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--check",
        action="store_true",
        help="verify that docs/images/ matches the generated pictures without writing files",
    )
    args = parser.parse_args()

    images = build_all()
    if args.check:
        failures = []
        for name, image in images.items():
            path = OUT_DIR / name
            if not path.is_file():
                failures.append(f"missing: {path.relative_to(ROOT)}")
                continue
            with Image.open(path) as existing:
                existing_rgb = existing.convert("RGB")
            generated_rgb = image.convert("RGB")
            if existing_rgb.size != generated_rgb.size or existing_rgb.tobytes() != generated_rgb.tobytes():
                failures.append(f"out of date: {path.relative_to(ROOT)}")
        if failures:
            for failure in failures:
                print(failure)
            print("README pictures are out of date. Run python3 scripts/build_readme_images.py.")
            return 1
        print("README pictures are up to date.")
        return 0

    OUT_DIR.mkdir(parents=True, exist_ok=True)
    for name, image in images.items():
        path = OUT_DIR / name
        path.write_bytes(png_bytes(image))
        print(f"wrote {path.relative_to(ROOT)} ({image.width}x{image.height})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
