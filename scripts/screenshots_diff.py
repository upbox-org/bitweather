#!/usr/bin/env python3
"""Record and verify small perceptual goldens for Maestro home screenshots.

Uses only the Python standard library (zlib, struct). The real Maestro
screenshots are large 1080x2400 PNGs; goldens are downscaled to a small width
and verification compares both images on a fixed coarse RGB grid so status bar
changes or a few antialiasing pixels do not fail the check. Clock text regions
are masked out so the current minute cannot make a run flaky.

Usage:
  screenshots_diff.py record --goldens DIR --source DIR NAME [NAME...]
  screenshots_diff.py verify --goldens DIR --source DIR --out DIR NAME [NAME...]
  screenshots_diff.py different --a FILE --b FILE [--threshold 0.0001]
"""
from __future__ import annotations

import argparse
import struct
import sys
import zlib
from pathlib import Path

GOLDEN_MAX_WIDTH = 180
COMPARE_WIDTH = 64
COMPARE_HEIGHT = 142
MEAN_ABS_THRESHOLD = 0.025
CHANGED_FRACTION_THRESHOLD = 0.06
CHANGED_CELL_DELTA = 48

# Normalized x0, y0, x1, y1 rectangles masked out before comparing. They cover
# the status bar time, the launcher clock/date row on home page 0 and the
# bitweather widget clock text line (y 295..365 px on the 1080x2400 test AVD),
# leaving the weather icon, date/place/detail and forecast rows visible.
CLOCK_MASKS = (
    (0.0, 0.0, 0.30, 0.05),
    (0.0, 0.07, 0.60, 0.115),
    (0.0, 0.123, 0.55, 0.152),
)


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


def mask_clock_regions(rgb: bytes, width: int, height: int) -> bytes:
    """Black out the masked clock rectangles before resampling."""
    out = bytearray(rgb)
    for x0, y0, x1, y1 in CLOCK_MASKS:
        left = max(0, int(x0 * width))
        right = min(width, int(round(x1 * width)))
        top = max(0, int(y0 * height))
        bottom = min(height, int(round(y1 * height)))
        if left >= right or top >= bottom:
            continue
        for y in range(top, bottom):
            start = (y * width + left) * 3
            end = (y * width + right) * 3
            out[start:end] = b"\x00" * (end - start)
    return bytes(out)


def resample_rgb(
    rgb: bytes, width: int, height: int, target_w: int, target_h: int
) -> bytes:
    """Box-filter downscale."""
    out = bytearray(target_w * target_h * 3)
    for ty in range(target_h):
        y0 = ty * height // target_h
        y1 = max(y0 + 1, (ty + 1) * height // target_h)
        for tx in range(target_w):
            x0 = tx * width // target_w
            x1 = max(x0 + 1, (tx + 1) * width // target_w)
            r = g = b = count = 0
            for y in range(y0, min(y1, height)):
                row = y * width * 3
                for x in range(x0, min(x1, width)):
                    i = row + x * 3
                    r += rgb[i]
                    g += rgb[i + 1]
                    b += rgb[i + 2]
                    count += 1
            i = (ty * target_w + tx) * 3
            if count:
                out[i] = r // count
                out[i + 1] = g // count
                out[i + 2] = b // count
    return bytes(out)


def masked_cell(tx: int, ty: int) -> bool:
    cx = (tx + 0.5) / COMPARE_WIDTH
    cy = (ty + 0.5) / COMPARE_HEIGHT
    for x0, y0, x1, y1 in CLOCK_MASKS:
        if x0 <= cx <= x1 and y0 <= cy <= y1:
            return True
    return False


def write_downscaled(source: Path, golden: Path) -> tuple[int, int]:
    width, height, rgb = read_png(source)
    masked = mask_clock_regions(rgb, width, height)
    target_w = min(width, GOLDEN_MAX_WIDTH)
    target_h = max(1, round(height * target_w / width))
    small = resample_rgb(masked, width, height, target_w, target_h)
    write_png(golden, target_w, target_h, small)
    return target_w, target_h


def compare(source: Path, golden: Path, out_dir: Path | None) -> tuple[bool, str]:
    if not golden.is_file():
        return False, f"missing golden {golden}"
    sw, sh, srgb = read_png(source)
    gw, gh, grgb = read_png(golden)
    if abs((sw / sh) - (gw / gh)) > 0.02:
        return False, f"aspect ratio changed: {sw}x{sh} vs golden {gw}x{gh}"
    srgb = mask_clock_regions(srgb, sw, sh)
    grgb = mask_clock_regions(grgb, gw, gh)
    a = resample_rgb(srgb, sw, sh, COMPARE_WIDTH, COMPARE_HEIGHT)
    b = resample_rgb(grgb, gw, gh, COMPARE_WIDTH, COMPARE_HEIGHT)
    total = 0
    changed = 0
    cells = 0
    diff_rgb = bytearray(COMPARE_WIDTH * COMPARE_HEIGHT * 3)
    for ty in range(COMPARE_HEIGHT):
        for tx in range(COMPARE_WIDTH):
            if masked_cell(tx, ty):
                continue
            i = ty * COMPARE_WIDTH + tx
            base = i * 3
            d0 = abs(a[base] - b[base])
            d1 = abs(a[base + 1] - b[base + 1])
            d2 = abs(a[base + 2] - b[base + 2])
            total += d0 + d1 + d2
            cells += 1
            peak = max(d0, d1, d2)
            if peak > CHANGED_CELL_DELTA:
                changed += 1
            diff_rgb[base] = min(255, d0 * 3)
            diff_rgb[base + 1] = min(255, d1 * 3)
            diff_rgb[base + 2] = min(255, d2 * 3)
    cells = max(cells, 1)
    mean_abs = total / (cells * 3 * 255)
    changed_fraction = changed / cells
    ok = (
        mean_abs <= MEAN_ABS_THRESHOLD
        and changed_fraction <= CHANGED_FRACTION_THRESHOLD
    )
    message = (
        f"mean_abs={mean_abs:.4f} changed={changed_fraction:.4f} "
        f"({sw}x{sh} vs {gw}x{gh})"
    )
    if not ok and out_dir is not None:
        flat = golden.with_suffix("").as_posix().replace("/", "_")
        write_png(
            out_dir / f"maestro_{flat}_diff.png",
            COMPARE_WIDTH,
            COMPARE_HEIGHT,
            bytes(diff_rgb),
        )
    return ok, message


def mean_abs_difference(a_path: Path, b_path: Path) -> float:
    """Mean absolute difference inside the widget region (home page 1)."""
    aw, ah, argb = read_png(a_path)
    bw, bh, brgb = read_png(b_path)
    argb = mask_clock_regions(argb, aw, ah)
    brgb = mask_clock_regions(brgb, bw, bh)
    a = resample_rgb(argb, aw, ah, COMPARE_WIDTH, COMPARE_HEIGHT)
    b = resample_rgb(brgb, bw, bh, COMPARE_WIDTH, COMPARE_HEIGHT)
    total = 0
    cells = 0
    for ty in range(COMPARE_HEIGHT):
        cy = (ty + 0.5) / COMPARE_HEIGHT
        if not (0.07 <= cy <= 0.29):
            continue
        for tx in range(COMPARE_WIDTH):
            cx = (tx + 0.5) / COMPARE_WIDTH
            if not (0.0 <= cx <= 0.80):
                continue
            if masked_cell(tx, ty):
                continue
            base = (ty * COMPARE_WIDTH + tx) * 3
            total += abs(a[base] - b[base])
            total += abs(a[base + 1] - b[base + 1])
            total += abs(a[base + 2] - b[base + 2])
            cells += 1
    return total / (max(cells, 1) * 3 * 255)


def main() -> int:
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("record", "verify"):
        p = sub.add_parser(name)
        p.add_argument("--goldens", required=True)
        p.add_argument("--source", required=True)
        if name == "verify":
            p.add_argument("--out", required=True)
        p.add_argument("names", nargs="+")
    different = sub.add_parser("different")
    different.add_argument("--a", required=True)
    different.add_argument("--b", required=True)
    different.add_argument("--threshold", type=float, default=0.0001)
    args = parser.parse_args()

    if args.command == "different":
        a = Path(args.a)
        b = Path(args.b)
        if not a.is_file() or not b.is_file():
            print(f"FAIL: missing image for difference check: {a} {b}")
            return 1
        mean_abs = mean_abs_difference(a, b)
        if mean_abs >= args.threshold:
            print(f"PASS: images differ (mean_abs={mean_abs:.4f})")
            return 0
        print(
            f"FAIL: images are too similar: {a.name} vs {b.name} "
            f"(mean_abs={mean_abs:.4f} < {args.threshold})"
        )
        return 1

    goldens = Path(args.goldens)
    source = Path(args.source)
    failed = 0
    skipped = 0
    for name in args.names:
        src = source / name
        golden = goldens / name
        if args.command == "record":
            if not src.is_file():
                print(f"SKIP: maestro {name} (missing {src})")
                skipped += 1
                continue
            w, h = write_downscaled(src, golden)
            print(f"RECORD: maestro {name} ({w}x{h})")
            continue
        if not src.is_file():
            print(f"SKIP: maestro {name} (missing {src})")
            skipped += 1
            continue
        ok, message = compare(src, golden, Path(args.out))
        if ok:
            print(f"PASS: maestro {name} ({message})")
        else:
            print(f"FAIL: maestro {name}: {message}")
            failed += 1
    if failed:
        print(f"FAIL: {failed} Maestro golden(s) changed; diffs in {args.out}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
