#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Build the README pictures in docs/images/ from committed screenshots.

Every picture is composed at native pixel size: reference screenshots are
pasted 1:1 without scaling or smoothing. The night-sky backdrop is drawn by
this script (pixel blocks, no external assets).

Usage:
    ~/tools/bitweather-icons-venv/bin/python scripts/build_readme_images.py
    ~/tools/bitweather-icons-venv/bin/python scripts/build_readme_images.py --check
"""

from __future__ import annotations

import argparse
import io
import math
import random
import sys
from pathlib import Path

try:
    from PIL import Image, ImageDraw, ImageFont
except ImportError:  # pragma: no cover - help text for a missing local tool
    sys.stderr.write(
        "Pillow is required. Run with a Python that has Pillow, for example:\n"
        "  ~/tools/bitweather-icons-venv/bin/python scripts/build_readme_images.py\n"
    )
    raise SystemExit(2)

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "docs" / "images"
FONT_PATH = ROOT / "app" / "src" / "main" / "assets" / "fonts" / "press_start_2p.ttf"

CARD_BORDER = (58, 85, 122)
CARD_RADIUS = 12
LABEL_COLOR = (183, 212, 245)

SKY_TOP = (8, 14, 27)
SKY_BOTTOM = (31, 50, 80)
HILL_BACK = (11, 23, 42)
HILL_FRONT = (8, 17, 32)
STAR_COLORS = [(220, 233, 255), (155, 184, 220), (255, 231, 168), (127, 164, 204)]
MOON_BASE = (242, 228, 174)
MOON_LIGHT = (255, 243, 200)
MOON_CRATER = (215, 196, 137)


def draw_backdrop(
    width: int,
    height: int,
    seed: int,
    moon_xy: tuple[int, int] | None,
    *,
    moon_radius: int = 34,
) -> Image.Image:
    """Draw a deterministic pixel-art night sky with stars, moon and hills."""
    img = Image.new("RGB", (width, height), SKY_TOP)
    draw = ImageDraw.Draw(img)

    # Discrete sky bands.
    bands = 9
    band_height = max(1, (height + bands - 1) // bands)
    for index in range(bands):
        t = index / (bands - 1)
        color = tuple(
            round(SKY_TOP[channel] + (SKY_BOTTOM[channel] - SKY_TOP[channel]) * t)
            for channel in range(3)
        )
        y0 = index * band_height
        draw.rectangle((0, y0, width, min(height, y0 + band_height)), fill=color)

    # Stars on a 2 px grid, upper four fifths of the canvas.
    rng = random.Random(seed)
    star_count = max(40, width * height // 9000)
    for _ in range(star_count):
        x = rng.randrange(2, width - 4) // 2 * 2
        y = rng.randrange(2, int(height * 0.80)) // 2 * 2
        size = 4 if rng.random() < 0.12 else 2
        color = STAR_COLORS[rng.randrange(len(STAR_COLORS))]
        draw.rectangle((x, y, x + size - 1, y + size - 1), fill=color)

    # Pixel moon, cell grid 4 px.
    cell = 4
    if moon_xy is not None:
        radius = moon_radius
        cx, cy = moon_xy
        moon_cells = []
        for gy in range(-radius, radius + 1, cell):
            for gx in range(-radius, radius + 1, cell):
                if gx * gx + gy * gy <= radius * radius:
                    moon_cells.append((gx, gy))
        for gx, gy in moon_cells:
            color = MOON_BASE
            if gx + gy < -radius * 0.35:
                color = MOON_LIGHT
            draw.rectangle(
                (cx + gx, cy + gy, cx + gx + cell - 1, cy + gy + cell - 1),
                fill=color,
            )
        # A few craters.
        crater = 4 if radius < 30 else 7
        for gx, gy in ((-12, -4), (4, 8), (-4, 12), (12, -12)):
            if abs(gx) + crater // 2 < radius and abs(gy) + crater // 2 < radius:
                draw.rectangle((cx + gx, cy + gy, cx + gx + crater, cy + gy + crater), fill=MOON_CRATER)

    # Pixel hills along the bottom, on a 20 px column grid.
    step = 20
    for column in range(0, width + step, step):
        t = column / max(1, width)
        back = 54 + int(26 * (0.5 + 0.5 * math.sin(t * 9.0 + seed)))
        front = 30 + int(18 * (0.5 + 0.5 * math.sin(t * 13.0 + 1.7 + seed)))
        draw.rectangle((column, height - back, column + step - 1, height), fill=HILL_BACK)
        draw.rectangle((column, height - front, column + step - 1, height), fill=HILL_FRONT)

    return img


def paste_card(
    canvas: Image.Image,
    source: Image.Image,
    x: int,
    y: int,
    *,
    radius: int = CARD_RADIUS,
    border: int = 2,
) -> None:
    """Paste a screenshot 1:1 as a rounded card with border and pixel shadow."""
    rgb = source.convert("RGB")
    width, height = rgb.size
    draw = ImageDraw.Draw(canvas)
    # Hard-edged shadow steps, no blur.
    draw.rounded_rectangle(
        (x - border + 2, y - border + 8, x + width + border + 1, y + height + border + 7),
        radius=radius + border,
        fill=(6, 11, 20),
    )
    draw.rounded_rectangle(
        (x - border + 1, y - border + 4, x + width + border, y + height + border + 3),
        radius=radius + border,
        fill=(4, 8, 15),
    )
    # Border then screenshot with rounded mask.
    draw.rounded_rectangle(
        (x - border, y - border, x + width + border - 1, y + height + border - 1),
        radius=radius + border,
        fill=CARD_BORDER,
    )
    mask = Image.new("L", (width, height), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, width - 1, height - 1), radius=radius, fill=255)
    canvas.paste(rgb, (x, y), mask)


def draw_pixel_text(
    canvas: Image.Image,
    text: str,
    x: int,
    y: int,
    *,
    size: int = 16,
    color: tuple[int, int, int] = LABEL_COLOR,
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


def stack_cards(
    items: list[tuple[str, Path]],
    *,
    canvas_width: int,
    seed: int,
    outer_pad: int = 34,
    card_gap: int = 24,
    label_size: int = 16,
) -> Image.Image:
    """Stack labelled screenshot cards vertically on the backdrop."""
    entries = []
    for label, path in items:
        with Image.open(ROOT / path) as opened:
            entries.append((label, opened.convert("RGB")))
    label_height = label_size
    row_height = label_height + 10 + max(image.height for _, image in entries)
    total_height = (
        outer_pad * 2
        + len(entries) * row_height
        + (len(entries) - 1) * card_gap
    )
    moon = (canvas_width - 46, 34)
    canvas = draw_backdrop(
        canvas_width,
        total_height,
        seed,
        moon,
        moon_radius=18,
    )
    y = outer_pad
    for label, image in entries:
        x = (canvas_width - image.width) // 2
        draw_pixel_text(canvas, label, x, y, size=label_size)
        y += label_height + 10
        paste_card(canvas, image, x, y)
        y += image.height + card_gap
    return canvas


def build_hero() -> Image.Image:
    width, height = 1300, 950
    canvas = draw_backdrop(width, height, seed=11, moon_xy=(1220, 170))
    with Image.open(ROOT / "docs" / "screenshots" / "widget-5x3-en.png") as widget:
        image = widget.convert("RGB")
    x = (width - image.width) // 2
    y = (height - image.height) // 2
    paste_card(canvas, image, x, y)
    return canvas


def build_fonts() -> Image.Image:
    return stack_cards(
        [
            ("Press Start 2P", Path("screenshots/roborazzi/widget_press-start-2p_4x2_en_standard.png")),
            ("Micro 5", Path("screenshots/roborazzi/widget_micro5_4x2_en_standard.png")),
            ("Jersey 15", Path("screenshots/roborazzi/widget_jersey15_4x2_en_standard.png")),
        ],
        canvas_width=1000,
        seed=23,
    )


def build_icon_packs() -> Image.Image:
    return stack_cards(
        [
            ("Default pack", Path("screenshots/roborazzi/widget_press-start-2p_5x2_en_standard.png")),
            ("Mono pack", Path("screenshots/roborazzi/widget_press-start-2p_5x2_en_style-mono-pack-dark.png")),
            ("Dark mono pack", Path("screenshots/roborazzi/widget_press-start-2p_5x2_en_style-dark-pack-light.png")),
        ],
        canvas_width=1200,
        seed=37,
    )


def build_settings() -> Image.Image:
    canvas_width = 1200
    with Image.open(
        ROOT / "screenshots" / "maestro" / "settings_en_de" / "settings_en_de_settings_en.png"
    ) as full:
        crop = full.convert("RGB").crop((0, 40, 1080, 1730))
    outer_pad = 34
    canvas_height = crop.height + outer_pad * 2
    canvas = draw_backdrop(canvas_width, canvas_height, seed=41, moon_xy=None)
    x = (canvas_width - crop.width) // 2
    paste_card(canvas, crop, x, outer_pad)
    return canvas


def build_all() -> dict[str, Image.Image]:
    return {
        "hero.png": build_hero(),
        "fonts.png": build_fonts(),
        "icon-packs.png": build_icon_packs(),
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
            if existing_rgb.size != image.size or existing_rgb.tobytes() != image.convert("RGB").tobytes():
                failures.append(f"out of date: {path.relative_to(ROOT)}")
        if failures:
            for failure in failures:
                print(failure)
            print("README pictures are out of date. Run scripts/build_readme_images.py.")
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
