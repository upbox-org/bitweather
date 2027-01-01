#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Hard edge-based readability gate for committed widget screenshot goldens.

For every text run and every icon separately (foreground ink masks and bounds
from the widget layout plan, written beside the goldens by the screenshot
tests), every side of an ink pixel that borders non-ink is measured in the
final composed PNG. The WCAG contrast between the ink pixel and that neighbour
must be >= 3.0. The element score is the share of those sides that pass; every
element needs >= 95 percent.

For icons the foreground mask is the union of all opaque icon pixels, so only
the silhouette against non-icon pixels (background or its own outline/shadow)
is measured; colour changes inside the icon are not edges.

Usage:
  python3 scripts/readability_report.py [--goldens DIR] [--manifest FILE]
"""
from __future__ import annotations

import argparse
import base64
import json
import struct
import sys
import zlib
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_GOLDENS = ROOT / "screenshots" / "roborazzi"
MIN_CONTRAST = 3.0
MIN_SCORE_PERCENT = 95.0

MATRIX_FONTS = (
    "press-start-2p",
    "micro5",
    "jersey15",
    "pixeloid-sans",
    "proggyclean",
    "monocraft",
    "scientifica",
    "tiny5",
    "ark-pixel-10",
)
MATRIX_SIZES = ("4x2", "5x3")
MATRIX_BACKGROUNDS = ("black", "white", "mid-grey")


def _paeth(a: int, b: int, c: int) -> int:
    p = a + b - c
    pa = abs(p - a)
    pb = abs(p - b)
    pc = abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    if pb <= pc:
        return b
    return c


def read_png(path: Path) -> tuple[int, int, bytes]:
    """Decode an 8-bit non-interlaced PNG into packed RGB bytes."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"{path}: not a PNG")
    pos = 8
    width = height = bit_depth = color_type = interlace = 0
    palette = b""
    idat = bytearray()
    while pos + 8 <= len(data):
        length, chunk_type = struct.unpack(">I4s", data[pos:pos + 8])
        pos += 8
        chunk = data[pos:pos + length]
        pos += length + 4
        if chunk_type == b"IHDR":
            width, height, bit_depth, color_type, _, _, interlace = struct.unpack(
                ">IIBBBBB", chunk
            )
        elif chunk_type == b"PLTE":
            palette = chunk
        elif chunk_type == b"IDAT":
            idat += chunk
        elif chunk_type == b"IEND":
            break
    if bit_depth != 8 or interlace != 0:
        raise ValueError(
            f"{path}: unsupported PNG (bit depth {bit_depth}, interlace {interlace})"
        )
    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}.get(color_type)
    if channels is None:
        raise ValueError(f"{path}: unsupported PNG color type {color_type}")
    raw = zlib.decompress(bytes(idat))
    stride = width * channels
    rows = bytearray(height * stride)
    previous = bytearray(stride)
    offset = 0
    for y in range(height):
        filter_type = raw[offset]
        offset += 1
        line = bytearray(raw[offset:offset + stride])
        offset += stride
        if filter_type == 1:
            for i in range(channels, stride):
                line[i] = (line[i] + line[i - channels]) & 0xFF
        elif filter_type == 2:
            for i in range(stride):
                line[i] = (line[i] + previous[i]) & 0xFF
        elif filter_type == 3:
            for i in range(stride):
                left = line[i - channels] if i >= channels else 0
                line[i] = (line[i] + ((left + previous[i]) >> 1)) & 0xFF
        elif filter_type == 4:
            for i in range(stride):
                left = line[i - channels] if i >= channels else 0
                up = previous[i]
                up_left = previous[i - channels] if i >= channels else 0
                line[i] = (line[i] + _paeth(left, up, up_left)) & 0xFF
        elif filter_type != 0:
            raise ValueError(f"{path}: unsupported PNG filter {filter_type}")
        rows[y * stride:(y + 1) * stride] = line
        previous = line

    rgb = bytearray(width * height * 3)
    if color_type == 6:
        for i in range(width * height):
            rgb[i * 3:i * 3 + 3] = rows[i * 4:i * 4 + 3]
    elif color_type == 2:
        rgb[:] = rows
    elif color_type == 0:
        for i in range(width * height):
            v = rows[i]
            rgb[i * 3:i * 3 + 3] = bytes((v, v, v))
    elif color_type == 4:
        for i in range(width * height):
            v = rows[i * 2]
            rgb[i * 3:i * 3 + 3] = bytes((v, v, v))
    elif color_type == 3:
        for i in range(width * height):
            index = rows[i] * 3
            rgb[i * 3:i * 3 + 3] = palette[index:index + 3]
    return width, height, bytes(rgb)


_LINEAR = [
    (value / 255.0) / 12.92
    if (value / 255.0) <= 0.04045
    else ((value / 255.0 + 0.055) / 1.055) ** 2.4
    for value in range(256)
]
_LUMINANCE_CACHE: dict[int, float] = {}


def relative_luminance(rgb: int) -> float:
    cached = _LUMINANCE_CACHE.get(rgb)
    if cached is not None:
        return cached
    r = (rgb >> 16) & 0xFF
    g = (rgb >> 8) & 0xFF
    b = rgb & 0xFF
    value = 0.2126 * _LINEAR[r] + 0.7152 * _LINEAR[g] + 0.0722 * _LINEAR[b]
    _LUMINANCE_CACHE[rgb] = value
    return value


_CONTRAST_CACHE: dict[tuple[int, int], float] = {}


def contrast_ratio(first: int, second: int) -> float:
    key = (first, second) if first <= second else (second, first)
    cached = _CONTRAST_CACHE.get(key)
    if cached is not None:
        return cached
    l1 = relative_luminance(key[0])
    l2 = relative_luminance(key[1])
    lighter, darker = (l1, l2) if l1 >= l2 else (l2, l1)
    value = (lighter + 0.05) / (darker + 0.05)
    _CONTRAST_CACHE[key] = value
    return value


def parse_hex_color(value: str) -> int:
    text = value.strip().lstrip("#")
    if len(text) == 8:
        text = text[2:]
    if len(text) != 6:
        raise ValueError(f"invalid colour {value!r}")
    return int(text, 16)


def pixel_at(rgb: bytes, width: int, height: int, x: int, y: int, fallback: int) -> int:
    if x < 0 or y < 0 or x >= width or y >= height:
        return fallback
    offset = (y * width + x) * 3
    return (rgb[offset] << 16) | (rgb[offset + 1] << 8) | rgb[offset + 2]


def decode_mask(bits_text: str) -> bytes:
    return zlib.decompress(base64.b64decode(bits_text))


def bit_is_set(bits: bytes, index: int) -> bool:
    byte_index = index >> 3
    if byte_index >= len(bits):
        return False
    return (bits[byte_index] & (1 << (index & 7))) != 0


@dataclass
class ElementResult:
    kind: str
    name: str
    score: float
    passed_sides: int
    total_sides: int
    worst_contrast: float

    @property
    def passed(self) -> bool:
        return self.total_sides > 0 and self.passed_sides * 100 >= MIN_SCORE_PERCENT * self.total_sides


def analyze_element(
    rgb: bytes,
    width: int,
    height: int,
    background: int,
    element: dict,
) -> ElementResult:
    kind = element["kind"]
    name = element["name"]
    left, top, right, bottom = (int(v) for v in element["bounds"])
    mask = element["mask"]
    mask_width = int(mask["width"])
    mask_height = int(mask["height"])
    if right - left != mask_width or bottom - top != mask_height:
        raise ValueError(
            f"{name}: mask {mask_width}x{mask_height} does not match bounds "
            f"{left},{top},{right},{bottom}"
        )
    bits = decode_mask(mask["bits"])
    needed = (mask_width * mask_height + 7) // 8
    if len(bits) < needed:
        raise ValueError(f"{name}: mask has {len(bits)} bytes, expected {needed}")

    passed = 0
    total = 0
    worst = float("inf")
    directions = ((-1, 0), (1, 0), (0, -1), (0, 1))
    for my in range(mask_height):
        row_base = my * mask_width
        y = top + my
        for mx in range(mask_width):
            idx = row_base + mx
            if not bit_is_set(bits, idx):
                continue
            x = left + mx
            ink = pixel_at(rgb, width, height, x, y, background)
            for dx, dy in directions:
                nmx = mx + dx
                nmy = my + dy
                if (
                    0 <= nmx < mask_width
                    and 0 <= nmy < mask_height
                    and bit_is_set(bits, nmy * mask_width + nmx)
                ):
                    continue
                neighbour = pixel_at(rgb, width, height, x + dx, y + dy, background)
                contrast = contrast_ratio(ink, neighbour)
                total += 1
                if contrast < worst:
                    worst = contrast
                if contrast >= MIN_CONTRAST:
                    passed += 1
    score = (100.0 * passed / total) if total else 0.0
    return ElementResult(
        kind=kind,
        name=name,
        score=score,
        passed_sides=passed,
        total_sides=total,
        worst_contrast=0.0 if total == 0 else worst,
    )


@dataclass
class ImageResult:
    name: str
    background: str
    elements: list[ElementResult]

    @property
    def passed(self) -> bool:
        return bool(self.elements) and all(e.passed for e in self.elements)

    def lowest(self, kind: str) -> ElementResult | None:
        candidates = [e for e in self.elements if e.kind == kind]
        if not candidates:
            return None
        return min(candidates, key=lambda e: (e.score, e.name))


def analyze_image(path: Path, metadata: dict) -> ImageResult:
    width, height, rgb = read_png(path)
    if int(metadata.get("width", width)) != width or int(metadata.get("height", height)) != height:
        raise ValueError(
            f"{path.name}: image {width}x{height} does not match manifest "
            f"{metadata.get('width')}x{metadata.get('height')}"
        )
    background = parse_hex_color(metadata.get("background", "#000000"))
    elements = metadata.get("elements")
    if not isinstance(elements, list) or not elements:
        raise ValueError(f"{path.name}: manifest has no elements")
    results = [
        analyze_element(rgb, width, height, background, element)
        for element in elements
    ]
    return ImageResult(path.name, f"#{background:06X}", results)


def expected_matrix_names() -> list[str]:
    return [
        f"readability_{font}_{size}_{background}.png"
        for font in MATRIX_FONTS
        for size in MATRIX_SIZES
        for background in MATRIX_BACKGROUNDS
    ]


def format_score(result: ElementResult | None) -> str:
    if result is None:
        return "n/a"
    return f"{result.score:5.1f}%"


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--goldens", default=str(DEFAULT_GOLDENS))
    parser.add_argument("--manifest", default=None)
    parser.add_argument(
        "--allow-partial",
        action="store_true",
        help="skip the committed 18-image default matrix presence check (negative fixtures)",
    )
    args = parser.parse_args()
    goldens = Path(args.goldens)
    manifest_path = (
        Path(args.manifest)
        if args.manifest
        else goldens / "readability_manifest.json"
    )
    if not goldens.is_dir():
        print(f"FAIL: goldens directory not found: {goldens}")
        return 1
    if not manifest_path.is_file():
        print(f"FAIL: readability manifest not found: {manifest_path}")
        return 1
    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        images_meta = manifest["images"]
    except Exception as error:
        print(f"FAIL: cannot read manifest {manifest_path}: {error}")
        return 1

    pngs = sorted(goldens.glob("*.png"))
    if not pngs:
        print(f"FAIL: no golden PNGs found in {goldens}")
        return 1

    if not args.allow_partial:
        expected = expected_matrix_names()
        missing_matrix = [name for name in expected if not (goldens / name).is_file()]
        if missing_matrix:
            print("FAIL: readability matrix images missing:")
            for name in missing_matrix:
                print(f"  {name}")
            return 1

    print("Edge readability gate: WCAG contrast >= 3.0 on >= 95% of ink border sides")
    print("(every text run and every icon separately; icons measure outer silhouette)")
    print()
    header = (
        f"{'image':<62} {'bg':<8} {'min text':>16} {'min icon':>16} "
        f"{'texts':>5} {'icons':>5} {'result':>6}"
    )
    print(header)
    print("-" * len(header))

    analyzed: list[ImageResult] = []
    failures: list[str] = []
    skipped: list[str] = []
    missing_manifests: list[str] = []
    for path in pngs:
        if path.name.startswith("settings_"):
            skipped.append(path.name)
            continue
        meta = images_meta.get(path.name)
        if meta is None:
            missing_manifests.append(path.name)
            continue
        try:
            result = analyze_image(path, meta)
        except Exception as error:
            failures.append(f"{path.name}: {error}")
            print(f"{path.name:<62} ERROR: {error}")
            continue
        analyzed.append(result)
        lowest_text = result.lowest("text")
        lowest_icon = result.lowest("icon")
        text_count = sum(1 for e in result.elements if e.kind == "text")
        icon_count = sum(1 for e in result.elements if e.kind == "icon")
        status = "PASS" if result.passed else "FAIL"
        print(
            f"{path.name:<62} {result.background:<8} "
            f"{format_score(lowest_text):>16} {format_score(lowest_icon):>16} "
            f"{text_count:>5} {icon_count:>5} {status:>6}"
        )
        for element in result.elements:
            if not element.passed:
                failures.append(
                    f"{path.name}: {element.kind} {element.name} "
                    f"{element.score:.1f}% ({element.passed_sides}/{element.total_sides} sides, "
                    f"worst contrast {element.worst_contrast:.2f})"
                )

    if missing_manifests:
        print()
        print("FAIL: widget golden(s) missing readability manifest metadata:")
        for name in missing_manifests:
            print(f"  {name}")
        return 1

    print()
    if skipped:
        print(
            "Skipped settings UI screenshots (not widget layout-plan renders): "
            + ", ".join(skipped)
        )
    if failures:
        print("FAIL: elements below 95% edge contrast or image errors:")
        for failure in failures:
            print(f"  {failure}")
        print()
        print("FAIL")
        return 1
    print(
        f"PASS: every element of {len(analyzed)} widget goldens has >= 95% "
        f"of ink border sides at WCAG contrast >= {MIN_CONTRAST:.1f}."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
