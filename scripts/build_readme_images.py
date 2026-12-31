#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Build the README pictures in docs/images/ from committed screenshots.

Needs Pillow. The widget references are pasted at native pixel size: their
plain background colour is removed exactly (no tolerance) so the drawn sky
shows through, and nothing is scaled or smoothed. The skies are drawn by this
script with plain rectangles and need no external assets.

Usage:
    python3 scripts/build_readme_images.py
    python3 scripts/build_readme_images.py --check
"""

from __future__ import annotations

import argparse
import io
import math
import random
import re
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

try:
    from PIL import Image, ImageChops, ImageColor, ImageDraw, ImageFont
except ImportError:  # pragma: no cover - help text for a missing local tool
    sys.stderr.write(
        "Pillow is required. Install it for your Python, then run:\n"
        "  python3 scripts/build_readme_images.py\n"
    )
    raise SystemExit(2)

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "docs" / "images"
FONT_PATH = ROOT / "app" / "src" / "main" / "assets" / "fonts" / "press_start_2p.ttf"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

STYLE_SOURCES = [
    ("Light, one colour", "screenshots/example/readme_styles_mono_5x2_en.png", "dawn"),
    ("Dark, one colour", "screenshots/example/readme_styles_dark_light_5x2_en.png", "day"),
]

PHONE_PICTURES = (
    "phone-widget.png",
    "phone-press-start-2p.png",
    "phone-micro5.png",
    "phone-large.png",
    "phone-date.png",
)
PHONE_PICTURE_SIZE = (1116, 570)
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
IMAGE_REFERENCE_RE = re.compile(r"(?:!\[[^\]]*\]\(|src=[\"'])(docs/images/[^\"')>\s]+)")

SKY_STARS = [(220, 233, 255), (155, 184, 220), (255, 231, 168), (127, 164, 204)]
MOON_BASE = (242, 228, 174)
MOON_LIGHT = (255, 243, 200)
MOON_CRATER = (215, 196, 137)
SUN_BASE = (255, 214, 102)
SUN_LIGHT = (255, 236, 160)

# The settings screen: title, live preview, Weather section and status.
SETTINGS_SOURCE = "screenshots/maestro/settings_en_de/settings_en_de_settings_en.png"
SETTINGS_CROP = (0, 0, 1080, 2138)

APP_ICON_FILES = ("background", "foreground")

TILE_PADDING = 60
TILE_LABEL_TOP = 16
TILE_LABEL_SIZE = 32
TILE_GAP = 24
TILE_MARGIN = 24


def load_widget(relative_path: str) -> Image.Image:
    """Load a reference widget, keying out an opaque background colour if present."""
    with Image.open(ROOT / relative_path) as opened:
        image = opened.convert("RGBA")
    width, height = image.size
    corners = [
        image.getpixel((0, 0)),
        image.getpixel((width - 1, 0)),
        image.getpixel((0, height - 1)),
        image.getpixel((width - 1, height - 1)),
    ]
    if all(pixel[3] == 0 for pixel in corners):
        if image.getchannel("A").getextrema()[0] < 255:
            return image
        raise ValueError(f"{relative_path}: expected transparent corners")
    if len({pixel[:3] for pixel in corners}) != 1 or any(pixel[3] != 255 for pixel in corners):
        raise ValueError(f"{relative_path}: corners do not share one background colour: {corners}")
    background = corners[0][:3]
    rgb = image.convert("RGB")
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
    stars: int = 0,
    band_height: int = 4,
    moon: tuple[int, int, int] | None = None,
    sun: tuple[int, int, int] | None = None,
    hills_height: int = 0,
    hills_colors: tuple[tuple[int, int, int], tuple[int, int, int]] = (
        (15, 33, 56),
        (8, 18, 33),
    ),
) -> Image.Image:
    """Draw a pixel-styled sky with optional stars, moon, sun and low hills."""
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

    if stars > 0:
        rng = random.Random(seed)
        attempts = 0
        placed = 0
        while placed < stars and attempts < stars * 40:
            attempts += 1
            x = rng.randrange(2, width - 4) // 2 * 2
            y = rng.randrange(2, max(4, int(height * 0.9))) // 2 * 2
            if in_safe_rect(x, y, margin=8) or in_safe_rect(x + 2, y + 2, margin=8):
                continue
            size = 4 if rng.random() < 0.12 else 2
            color = SKY_STARS[rng.randrange(len(SKY_STARS))]
            draw.rectangle((x, y, x + size - 1, y + size - 1), fill=color)
            placed += 1

    def draw_disc(cx: int, cy: int, radius: int, base: tuple[int, int, int], light: tuple[int, int, int]) -> None:
        cell = 4
        for gy in range(-radius, radius + 1, cell):
            for gx in range(-radius, radius + 1, cell):
                if gx * gx + gy * gy > radius * radius:
                    continue
                color = light if gx + gy < -radius * 0.35 else base
                draw.rectangle(
                    (cx + gx, cy + gy, cx + gx + cell - 1, cy + gy + cell - 1),
                    fill=color,
                )

    if moon is not None:
        cx, cy, radius = moon
        draw_disc(cx, cy, radius, MOON_BASE, MOON_LIGHT)
        for gx, gy in ((-8, -4), (4, 4), (-4, 8)):
            if abs(gx) + 3 < radius and abs(gy) + 3 < radius:
                draw.rectangle((cx + gx, cy + gy, cx + gx + 3, cy + gy + 3), fill=MOON_CRATER)

    if sun is not None:
        cx, cy, radius = sun
        draw_disc(cx, cy, radius, SUN_BASE, SUN_LIGHT)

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
    size: int = 24,
    color: tuple[int, int, int] = (255, 255, 255),
) -> tuple[int, int]:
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
    return width, height


def build_styles() -> Image.Image:
    entries = [(label, load_widget(path), kind) for label, path, kind in STYLE_SOURCES]
    tile_width = max(widget.width for _, widget, _ in entries) + 2 * TILE_PADDING
    tile_height = TILE_LABEL_TOP + TILE_LABEL_SIZE + TILE_PADDING + max(
        widget.height for _, widget, _ in entries
    ) + TILE_PADDING
    rows = (len(entries) + 1) // 2
    width = 2 * TILE_MARGIN + 2 * tile_width + TILE_GAP
    height = 2 * TILE_MARGIN + rows * tile_height + (rows - 1) * TILE_GAP
    canvas = Image.new("RGBA", (width, height), (0, 0, 0, 0))

    skies = {
        "night": {
            "stops": [(0.0, (9, 17, 32)), (0.62, (20, 38, 66)), (1.0, (38, 60, 92))],
            "stars": 38,
            "moon": (tile_width - 48, 44, 16),
            "hills": ((17, 34, 58), (9, 19, 35)),
            "label": (220, 233, 255),
            "seed": 23,
        },
        "dusk": {
            "stops": [(0.0, (38, 28, 74)), (0.55, (105, 62, 112)), (0.82, (220, 122, 104)), (1.0, (245, 172, 110))],
            "stars": 22,
            "moon": None,
            "hills": ((54, 38, 76), (29, 24, 55)),
            "label": (255, 232, 205),
            "seed": 29,
        },
        "dawn": {
            "stops": [(0.0, (74, 90, 144)), (0.55, (164, 124, 158)), (0.82, (238, 166, 142)), (1.0, (252, 210, 162))],
            "stars": 10,
            "moon": None,
            "hills": ((86, 82, 128), (54, 54, 96)),
            "label": (255, 244, 230),
            "seed": 31,
        },
        "day": {
            "stops": [(0.0, (112, 168, 224)), (0.65, (158, 202, 238)), (1.0, (202, 226, 245))],
            "stars": 0,
            "sun": (tile_width - 50, 44, 18),
            "hills": ((122, 164, 196), (78, 126, 160)),
            "label": (11, 21, 32),
            "seed": 37,
        },
    }

    for index, (label, widget, kind) in enumerate(entries):
        column = index % 2
        row = index // 2
        tile_x = TILE_MARGIN + column * (tile_width + TILE_GAP)
        tile_y = TILE_MARGIN + row * (tile_height + TILE_GAP)
        widget_x = (tile_width - widget.width) // 2
        widget_y = TILE_LABEL_TOP + TILE_LABEL_SIZE + TILE_PADDING
        assert widget_x >= TILE_PADDING
        assert tile_y + widget_y + widget.height + TILE_PADDING == tile_y + tile_height

        # Measure the label first so stars stay out of the label box.
        font = ImageFont.truetype(str(FONT_PATH), size=TILE_LABEL_SIZE)
        bbox = font.getbbox(label)
        label_box = (24, TILE_LABEL_TOP, 24 + (bbox[2] - bbox[0]), TILE_LABEL_TOP + (bbox[3] - bbox[1]))

        config = skies[kind]
        safe_rects = [
            (widget_x, widget_y, widget_x + widget.width, widget_y + widget.height),
            label_box,
        ]
        tile = draw_sky(
            tile_width,
            tile_height,
            config["stops"],
            seed=config["seed"],
            safe_rects=safe_rects,
            stars=config["stars"],
            band_height=4,
            moon=config.get("moon"),
            sun=config.get("sun"),
            hills_height=TILE_PADDING,
            hills_colors=config["hills"],
        ).convert("RGBA")
        tile.paste(widget, (widget_x, widget_y), widget)
        draw_pixel_text(tile, label, 24, TILE_LABEL_TOP, size=TILE_LABEL_SIZE, color=config["label"])
        canvas.alpha_composite(tile, (tile_x, tile_y))
    return canvas


def build_settings() -> Image.Image:
    source = ROOT / SETTINGS_SOURCE
    crop = SETTINGS_CROP
    with Image.open(source) as opened:
        right = min(opened.width, crop[2])
        bottom = min(opened.height, crop[3])
        return opened.convert("RGB").crop((crop[0], crop[1], right, bottom))


def parse_svg_path(data: str) -> list[list[tuple[float, float]]]:
    tokens = [
        (match.group(1), match.group(2))
        for match in re.finditer(r"([MmLlHhVvZz])|(-?\d+(?:\.\d+)?)", data)
    ]
    polygons: list[list[tuple[float, float]]] = []
    current: list[tuple[float, float]] = []
    x = y = start_x = start_y = 0.0
    command = ""
    index = 0

    def number() -> float:
        nonlocal index
        token = tokens[index]
        if token[0]:
            raise ValueError(f"expected number in path near {data[index:index + 20]!r}")
        index += 1
        return float(token[1])

    while index < len(tokens):
        letter, _ = tokens[index]
        if letter:
            command = letter
            index += 1
            if command in "Zz":
                if current:
                    polygons.append(current)
                    current = []
                x, y = start_x, start_y
                continue
        if command in "Mm":
            nx, ny = number(), number()
            if command == "m":
                nx, ny = x + nx, y + ny
            x, y = nx, ny
            start_x, start_y = x, y
            if current:
                polygons.append(current)
            current = [(x, y)]
            command = "l" if command == "m" else "L"
        elif command in "Hh":
            value = number()
            x = value if command == "H" else x + value
            current.append((x, y))
        elif command in "Vv":
            value = number()
            y = value if command == "V" else y + value
            current.append((x, y))
        elif command in "Ll":
            nx, ny = number(), number()
            if command == "l":
                nx, ny = x + nx, y + ny
            x, y = nx, ny
            current.append((x, y))
        else:
            raise ValueError(f"unsupported path command {command!r}")
    if current:
        polygons.append(current)
    return polygons


def inside_polygons(polygons: list[list[tuple[float, float]]], px: float, py: float) -> bool:
    winding = 0
    for polygon in polygons:
        for (x0, y0), (x1, y1) in zip(polygon, polygon[1:] + polygon[:1]):
            if y0 <= py:
                if y1 > py and (x1 - x0) * (py - y0) - (px - x0) * (y1 - y0) > 0:
                    winding += 1
            elif y1 <= py and (x1 - x0) * (py - y0) - (px - x0) * (y1 - y0) < 0:
                winding -= 1
    return winding != 0


def build_app_icon() -> Image.Image:
    res = ROOT / "app" / "src" / "main" / "res"
    adaptive = ElementTree.parse(res / "mipmap-anydpi-v26" / "ic_launcher.xml").getroot()
    layers: list[list[tuple[str, list[list[tuple[float, float]]]]]] = []
    viewport = 36
    for layer in APP_ICON_FILES:
        element = adaptive.find(layer)
        if element is None:
            raise ValueError(f"ic_launcher.xml has no {layer} layer")
        reference = element.get(f"{ANDROID_NS}drawable", "")
        if not reference.startswith("@drawable/"):
            raise ValueError(f"ic_launcher.xml {layer} has unexpected drawable {reference!r}")
        vector = ElementTree.parse(res / "drawable" / f"{reference.removeprefix('@drawable/')}.xml").getroot()
        viewport = int(float(vector.get(f"{ANDROID_NS}viewportWidth", "36")))
        paths = []
        for path in vector.findall("path"):
            fill = path.get(f"{ANDROID_NS}fillColor", "#000000")
            paths.append((fill, parse_svg_path(path.get(f"{ANDROID_NS}pathData", ""))))
        layers.append(paths)
    visible = round(viewport * 2 / 3)  # 72 of 108 units are visible under launcher masks
    start = (viewport - visible) // 2
    grid = [[(0, 0, 0, 0) for _ in range(visible)] for _ in range(visible)]
    for paths in layers:
        for fill, polygons in paths:
            colour = ImageColor.getrgb(fill) if len(fill) == 7 else (0, 0, 0)
            for row in range(visible):
                for column in range(visible):
                    px = start + column + 0.5
                    py = start + row + 0.5
                    if inside_polygons(polygons, px, py):
                        grid[row][column] = (*colour, 255)
    tiny = Image.new("RGBA", (visible, visible))
    for row in range(visible):
        for column in range(visible):
            tiny.putpixel((column, row), grid[row][column])
    large = tiny.resize((visible * 16, visible * 16), Image.Resampling.NEAREST)
    mask = Image.new("L", large.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        (0, 0, large.width - 1, large.height - 1),
        radius=large.width * 3 // 16,
        fill=255,
    )
    large.putalpha(mask)
    return large.resize((128, 128), Image.Resampling.LANCZOS)


def build_all() -> dict[str, Image.Image]:
    return {
        "app-icon.png": build_app_icon(),
        "styles.png": build_styles(),
        "settings.png": build_settings().convert("RGBA"),
    }


def png_chunks(data: bytes) -> list[str] | None:
    if not data.startswith(PNG_SIGNATURE):
        return None
    chunks = []
    position = len(PNG_SIGNATURE)
    while position < len(data):
        if position + 8 > len(data):
            return None
        length = int.from_bytes(data[position:position + 4], "big")
        chunk_type = data[position + 4:position + 8].decode("ascii", "replace")
        position += 12 + length
        if position > len(data):
            return None
        chunks.append(chunk_type)
    return chunks


def readme_image_references() -> set[str]:
    readme = ROOT / "README.md"
    if not readme.is_file():
        return set()
    text = readme.read_text(encoding="utf-8")
    return {match.group(1) for match in IMAGE_REFERENCE_RE.finditer(text)}


def check_phone_pictures() -> list[str]:
    failures = []
    expected = set(PHONE_PICTURES)
    actual = {path.name for path in OUT_DIR.glob("phone-*.png")} if OUT_DIR.is_dir() else set()
    for name in sorted(actual - expected):
        failures.append(f"unexpected phone picture: docs/images/{name}")
    references = readme_image_references()
    for name in PHONE_PICTURES:
        relative = f"docs/images/{name}"
        path = OUT_DIR / name
        if not path.is_file():
            failures.append(f"missing phone picture: {relative}")
            continue
        if relative not in references:
            failures.append(f"phone picture not used in README.md: {relative}")
        chunks = png_chunks(path.read_bytes())
        if chunks is None:
            failures.append(f"{relative}: not a PNG file")
            continue
        if (
            len(chunks) < 3
            or chunks[0] != "IHDR"
            or chunks[-1] != "IEND"
            or any(chunk != "IDAT" for chunk in chunks[1:-1])
        ):
            failures.append(
                f"{relative}: PNG chunks must be IHDR, IDAT and IEND only: {', '.join(chunks)}"
            )
        with Image.open(path) as image:
            if image.size != PHONE_PICTURE_SIZE:
                failures.append(
                    f"{relative}: size is {image.width}x{image.height}, expected "
                    f"{PHONE_PICTURE_SIZE[0]}x{PHONE_PICTURE_SIZE[1]}"
                )
            if image.mode != "RGB":
                failures.append(f"{relative}: mode is {image.mode}, expected RGB")
    return failures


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
        generated_failures = []
        for name, image in images.items():
            path = OUT_DIR / name
            if not path.is_file():
                generated_failures.append(f"missing: {path.relative_to(ROOT)}")
                continue
            with Image.open(path) as existing:
                existing_rgba = existing.convert("RGBA")
            generated_rgba = image.convert("RGBA")
            if existing_rgba.size != generated_rgba.size or existing_rgba.tobytes() != generated_rgba.tobytes():
                generated_failures.append(f"out of date: {path.relative_to(ROOT)}")
        phone_failures = check_phone_pictures()
        if generated_failures or phone_failures:
            for failure in generated_failures + phone_failures:
                print(failure)
            if generated_failures:
                print("README pictures are out of date. Run python3 scripts/build_readme_images.py.")
            if phone_failures:
                print("Phone pictures in docs/images/ are cropped from real screenshots and are not rebuilt by this script.")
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
