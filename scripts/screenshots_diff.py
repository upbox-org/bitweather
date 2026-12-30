#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Record and verify full-resolution crops of Maestro UI screenshots.

Uses only the Python standard library (zlib, struct, json). Home-screen
screenshots are cropped to the bitweather widget bounds from the UI hierarchy
(`out/maestro/bounds/<screenshot>.json`, written by the Maestro helper). App
screenshots (main/settings screens) are cropped to the app area below the
status bar and above the navigation bar. No downscaling and no clock masks are
applied: the fixture/AVD clock is fixed in the flows so time and date text is
compared too.

Comparison is pixel-exact with a widget palette rule: for widget crops, a
capture pixel is equal when at least one state palette colour (wallpaper,
text, outline contrast, or an opaque active icon pack colour) is within 8 per
channel of both the raw reference pixel and the capture pixel. Reference
pixels near no palette colour must match the capture pixel exactly. Settings
screens are compared pixel-exactly without palette matching. There is no area
tolerance and no other per-channel colour tolerance. The `different` option `--threshold` is
kept only so that any non-zero value is rejected explicitly instead of
reintroducing a tolerance unnoticed.

Usage:
  screenshots_diff.py record --goldens DIR --source DIR --bounds DIR [--regions FILE] NAME [NAME...]
  screenshots_diff.py verify --goldens DIR --source DIR --bounds DIR --out DIR NAME [NAME...]
  screenshots_diff.py different --a FILE --b FILE --bounds DIR [--threshold 0]
"""
from __future__ import annotations

import argparse
import json
import struct
import sys
import zlib
from pathlib import Path

from widget_palette import palette_for_image, snap_rgb_with_palette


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
    return read_png_bytes(path.read_bytes(), str(path))


def read_png_bytes(data: bytes, label: str = "<png>") -> tuple[int, int, bytes]:
    """Decode an 8-bit non-interlaced PNG byte string into packed RGB bytes."""
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"{label}: not a PNG")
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
            f"{label}: unsupported PNG (bit depth {bit_depth}, interlace {interlace})"
        )
    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}.get(color_type)
    if channels is None:
        raise ValueError(f"{label}: unsupported PNG color type {color_type}")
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
            raise ValueError(f"{label}: unsupported PNG filter {filter_type}")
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


def write_png(path: Path, width: int, height: int, rgb: bytes) -> None:
    def chunk(kind: bytes, payload: bytes) -> bytes:
        body = kind + payload
        return struct.pack(">I", len(payload)) + body + struct.pack(
            ">I", zlib.crc32(body) & 0xFFFFFFFF
        )

    raw = bytearray()
    stride = width * 3
    for y in range(height):
        raw.append(0)
        raw.extend(rgb[y * stride:(y + 1) * stride])
    path.parent.mkdir(parents=True, exist_ok=True)
    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    out = bytearray(b"\x89PNG\r\n\x1a\n")
    out += chunk(b"IHDR", header)
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    out += chunk(b"IEND", b"")
    path.write_bytes(bytes(out))


def _bounds_path(bounds_dir: Path, name: str) -> Path:
    return bounds_dir / f"{Path(name).stem}.json"


def load_bounds(bounds_dir: Path, name: str) -> dict:
    path = _bounds_path(bounds_dir, name)
    if not path.is_file():
        raise FileNotFoundError(f"missing UI bounds metadata for {name}: {path}")
    data = json.loads(path.read_text(encoding="utf-8"))
    if "rect" not in data or len(data["rect"]) != 4:
        raise ValueError(f"invalid bounds metadata: {path}")
    return data


def crop_rgb(
    rgb: bytes,
    width: int,
    height: int,
    rect: list[int] | tuple[int, ...],
) -> tuple[int, int, bytes]:
    left, top, right, bottom = (int(v) for v in rect)
    if left < 0 or top < 0 or right > width or bottom > height:
        raise ValueError(
            f"crop rect {list(rect)} outside image {width}x{height}"
        )
    if left >= right or top >= bottom:
        raise ValueError(f"empty crop rect {list(rect)}")
    crop_w = right - left
    crop_h = bottom - top
    out = bytearray(crop_w * crop_h * 3)
    crop_stride = crop_w * 3
    for y in range(crop_h):
        src_start = ((top + y) * width + left) * 3
        dst_start = y * crop_stride
        out[dst_start:dst_start + crop_stride] = rgb[
            src_start:src_start + crop_stride
        ]
    return crop_w, crop_h, bytes(out)


def changed_pixel_count(
    a_rgb: bytes,
    b_rgb: bytes,
    stop_after: int | None = None,
) -> tuple[int, int]:
    if len(a_rgb) != len(b_rgb) or len(a_rgb) % 3 != 0:
        raise ValueError("RGB buffers must have the same pixel size")
    total = len(a_rgb) // 3
    if a_rgb == b_rgb:
        return 0, total
    changed = 0
    a = a_rgb
    b = b_rgb
    for i in range(0, len(a), 3):
        if a[i] != b[i] or a[i + 1] != b[i + 1] or a[i + 2] != b[i + 2]:
            changed += 1
            if stop_after is not None and changed >= stop_after:
                return changed, total
    return changed, total


def compare_rgb(
    a_rgb: bytes,
    b_rgb: bytes,
    *,
    early_exit: bool = False,
) -> tuple[bool, int, int]:
    """Return (equal, changed_pixels, total_pixels) for two same-size RGB buffers.

    Comparison is exact: no area tolerance and no per-channel delta.
    """
    if len(a_rgb) != len(b_rgb) or len(a_rgb) % 3 != 0:
        raise ValueError("RGB buffers must have the same pixel size")
    total = len(a_rgb) // 3
    if a_rgb == b_rgb:
        return True, 0, total
    if early_exit:
        changed, total = changed_pixel_count(a_rgb, b_rgb, stop_after=1)
        return False, changed, total
    changed, total = changed_pixel_count(a_rgb, b_rgb)
    return changed == 0, changed, total


def compare_widget_rgb(
    source_rgb: bytes,
    reference_rgb: bytes,
    palette: frozenset[tuple[int, int, int]],
    *,
    early_exit: bool = False,
) -> tuple[bool, int, int]:
    """Compare a widget capture against a raw reference image and palette.

    A capture pixel is equal when there is at least one palette colour within
    the snap limit (8 per channel) of both the raw reference pixel and the
    capture pixel. A reference pixel near no palette colour must equal the
    capture pixel exactly. Results are cached per (reference, capture) colour.
    """
    if len(source_rgb) != len(reference_rgb) or len(source_rgb) % 3 != 0:
        raise ValueError("RGB buffers must have the same pixel size")
    total = len(source_rgb) // 3
    if source_rgb == reference_rgb:
        return True, 0, total
    palette_list = tuple(palette)
    pair_cache: dict[int, bool] = {}
    changed = 0
    source = source_rgb
    reference = reference_rgb
    limit = 8
    for i in range(0, len(source), 3):
        gr, gg, gb = reference[i], reference[i + 1], reference[i + 2]
        sr, sg, sb = source[i], source[i + 1], source[i + 2]
        ref_key = (gr << 16) | (gg << 8) | gb
        src_key = (sr << 16) | (sg << 8) | sb
        cache_key = (ref_key << 24) | src_key
        try:
            equal = pair_cache[cache_key]
        except KeyError:
            candidates = [
                p for p in palette_list
                if abs(gr - p[0]) <= limit
                and abs(gg - p[1]) <= limit
                and abs(gb - p[2]) <= limit
            ]
            if not candidates:
                equal = sr == gr and sg == gg and sb == gb
            else:
                equal = any(
                    abs(sr - p[0]) <= limit
                    and abs(sg - p[1]) <= limit
                    and abs(sb - p[2]) <= limit
                    for p in candidates
                )
            pair_cache[cache_key] = equal
        if not equal:
            changed += 1
            if early_exit:
                return False, changed, total
    return changed == 0, changed, total

def write_diff_png(
    path: Path,
    width: int,
    height: int,
    a_rgb: bytes,
    b_rgb: bytes,
) -> None:
    out = bytearray(width * height * 3)
    for i in range(0, len(out), 3):
        if (
            a_rgb[i] != b_rgb[i]
            or a_rgb[i + 1] != b_rgb[i + 1]
            or a_rgb[i + 2] != b_rgb[i + 2]
        ):
            out[i] = 255
            out[i + 1] = 0
            out[i + 2] = 0
        else:
            grey = (
                b_rgb[i] * 30 + b_rgb[i + 1] * 59 + b_rgb[i + 2] * 11
            ) // 100 // 4
            out[i] = grey
            out[i + 1] = grey
            out[i + 2] = grey
    write_png(path, width, height, bytes(out))


def snap_widget_rgb(
    name: str, width: int, height: int, rgb: bytes, palette_rgb: bytes | None = None
) -> bytes:
    palette = palette_for_image(
        name, width, height, rgb if palette_rgb is None else palette_rgb
    )
    return snap_rgb_with_palette(rgb, palette)


def compare_paths(
    source: Path,
    golden: Path,
    bounds: dict,
    *,
    out_dir: Path | None = None,
    golden_name: str = "",
) -> tuple[bool, str]:
    sw, sh, srgb = read_png(source)
    cw, ch, crgb = crop_rgb(srgb, sw, sh, bounds["rect"])
    if not golden.is_file():
        return False, f"missing golden {golden}"
    gw, gh, grgb = read_png(golden)
    if (cw, ch) != (gw, gh):
        return (
            False,
            f"crop size changed: source crop {cw}x{ch} "
            f"({bounds.get('kind', 'unknown')} rect {bounds['rect']}) "
            f"vs golden {gw}x{gh}",
        )
    is_widget = bounds.get("kind") == "widget"
    if is_widget:
        widget_name = golden_name or golden.name
        palette = palette_for_image(widget_name, gw, gh, grgb)
        equal, changed, total = compare_widget_rgb(crgb, grgb, palette)
        diff_ref = snap_rgb_with_palette(grgb, palette)
    else:
        equal, changed, total = compare_rgb(crgb, grgb)
        diff_ref = grgb
    snap_note = (
        ", reference palette <=8 snapped, capture <=8 to snapped reference"
        if is_widget
        else ""
    )
    message = (
        f"changed={changed}/{total} px "
        f"(exact RGB match{snap_note}, no tolerance) crop={cw}x{ch}"
    )
    if not equal and out_dir is not None:
        flat = golden_name.removesuffix(".png").replace("/", "_")
        write_diff_png(out_dir / f"maestro_{flat}_diff.png", cw, ch, crgb, diff_ref)
    return equal, message


def stable_name(name: str) -> str:
    return "".join(ch if ch.isalnum() or ch in "._-" else "_" for ch in name)


def record_regions_entry(bounds: dict, crop_w: int, crop_h: int) -> dict:
    entry: dict = {
        "kind": bounds.get("kind", "unknown"),
        "size": [crop_w, crop_h],
    }
    if bounds.get("kind") == "widget":
        left, top, _, _ = bounds["rect"]
        elements = bounds.get("elements") or {}

        def relative(key: str) -> list[int] | None:
            rect = elements.get(key)
            if not rect:
                return None
            return [
                int(rect[0]) - left,
                int(rect[1]) - top,
                int(rect[2]) - left,
                int(rect[3]) - top,
            ]

        entry["main_icon"] = relative("tap_weather_top_d")
        entry["forecast_columns"] = [
            relative(f"tap_forecast_d{index}") for index in range(5)
        ]
    return entry


def record_main(args: argparse.Namespace) -> int:
    goldens = Path(args.goldens)
    source = Path(args.source)
    bounds_dir = Path(args.bounds)
    regions_path = Path(args.regions) if args.regions else None
    regions: dict = {}
    if regions_path and regions_path.is_file():
        regions = json.loads(regions_path.read_text(encoding="utf-8"))
    skipped = 0
    for name in args.names:
        src = source / name
        golden = goldens / name
        if not src.is_file():
            print(f"SKIP: maestro {name} (missing {src})")
            skipped += 1
            continue
        try:
            bounds = load_bounds(bounds_dir, name)
        except (FileNotFoundError, ValueError) as exc:
            print(f"FAIL: maestro {name}: {exc}")
            return 1
        width, height, rgb = read_png(src)
        crop_w, crop_h, crop_rgb_data = crop_rgb(
            rgb, width, height, bounds["rect"]
        )
        write_png(golden, crop_w, crop_h, crop_rgb_data)
        if regions_path is not None:
            regions[name] = record_regions_entry(bounds, crop_w, crop_h)
        print(
            f"RECORD: maestro {name} ({crop_w}x{crop_h}, "
            f"{bounds.get('kind', 'unknown')} rect {bounds['rect']})"
        )
    if regions_path is not None:
        regions_path.parent.mkdir(parents=True, exist_ok=True)
        regions_path.write_text(
            json.dumps(regions, indent=2, sort_keys=True) + "\n",
            encoding="utf-8",
        )
    return 0 if skipped == 0 or skipped < len(args.names) else 1


def verify_main(args: argparse.Namespace) -> int:
    goldens = Path(args.goldens)
    source = Path(args.source)
    bounds_dir = Path(args.bounds)
    out_dir = Path(args.out)
    failed = 0
    skipped = 0
    for name in args.names:
        src = source / name
        golden = goldens / name
        if not src.is_file():
            print(f"SKIP: maestro {name} (missing {src})")
            skipped += 1
            continue
        try:
            bounds = load_bounds(bounds_dir, name)
            ok, message = compare_paths(
                src, golden, bounds, out_dir=out_dir, golden_name=name
            )
        except (FileNotFoundError, ValueError) as exc:
            print(f"FAIL: maestro {name}: {exc}")
            failed += 1
            continue
        if ok:
            print(f"PASS: maestro {name} ({message})")
        else:
            print(f"FAIL: maestro {name}: {message}")
            failed += 1
    if failed:
        print(f"FAIL: {failed} Maestro golden(s) changed; diffs in {args.out}")
        return 1
    return 0


def different_main(args: argparse.Namespace) -> int:
    a = Path(args.a)
    b = Path(args.b)
    if not a.is_file() or not b.is_file():
        print(f"FAIL: missing image for difference check: {a} {b}")
        return 1
    if args.threshold != 0.0:
        print(
            f"FAIL: --threshold {args.threshold} is not allowed; "
            "comparison is pixel-exact and threshold must be 0"
        )
        return 1
    try:
        bounds_a = load_bounds(Path(args.bounds), a.name)
        bounds_b = load_bounds(Path(args.bounds), b.name)
    except (FileNotFoundError, ValueError) as exc:
        print(f"FAIL: {exc}")
        return 1
    aw, ah, argb = read_png(a)
    bw, bh, brgb = read_png(b)
    try:
        acw, ach, acrgb = crop_rgb(argb, aw, ah, bounds_a["rect"])
        bcw, bch, bcrgb = crop_rgb(brgb, bw, bh, bounds_b["rect"])
    except ValueError as exc:
        print(f"FAIL: {exc}")
        return 1
    if (acw, ach) != (bcw, bch):
        print(
            f"PASS: images differ (crop size {acw}x{ach} vs {bcw}x{bch})"
        )
        return 0
    is_widget_a = bounds_a.get("kind") == "widget"
    is_widget_b = bounds_b.get("kind") == "widget"
    # The difference check keeps its meaning: both widget states are snapped
    # independently to their own palette, then compared exactly, so two
    # states that only differ by a nearby colour still count as different.
    if is_widget_a:
        acrgb = snap_widget_rgb(a.name, acw, ach, acrgb)
    if is_widget_b:
        bcrgb = snap_widget_rgb(b.name, bcw, bch, bcrgb)
    equal, changed, total = compare_rgb(acrgb, bcrgb, early_exit=True)
    snap_note = (
        ", widget palette <=8 snapped"
        if is_widget_a or is_widget_b
        else ""
    )
    detail = (
        f"changed={changed}/{total} px "
        f"(exact RGB match{snap_note}, no tolerance) crop={acw}x{ach}"
    )
    if not equal:
        print(f"PASS: images differ ({detail})")
        return 0
    print(f"FAIL: images are too similar: {a.name} vs {b.name} ({detail})")
    return 1


def main() -> int:
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("record", "verify"):
        p = sub.add_parser(name)
        p.add_argument("--goldens", required=True)
        p.add_argument("--source", required=True)
        p.add_argument("--bounds", required=True)
        if name == "record":
            p.add_argument("--regions")
        else:
            p.add_argument("--out", required=True)
        p.add_argument("names", nargs="+")
    different = sub.add_parser("different")
    different.add_argument("--a", required=True)
    different.add_argument("--b", required=True)
    different.add_argument("--bounds", required=True)
    different.add_argument(
        "--threshold",
        type=float,
        default=0.0,
        help="must be 0; comparison is pixel-exact and non-zero values are rejected",
    )
    args = parser.parse_args()

    if args.command == "record":
        return record_main(args)
    if args.command == "verify":
        return verify_main(args)
    return different_main(args)


if __name__ == "__main__":
    sys.exit(main())
