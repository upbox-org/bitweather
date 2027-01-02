#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-tests for the exact screenshot comparisons.

Uses only the Python standard library and the committed goldens in
screenshots/maestro and screenshots/roborazzi. It proves that
screenshots_diff.py:
  * reports EQUAL for a golden compared with itself and an unchanged copy;
  * reports DIFFERENT for one changed pixel (settings and widget references)
    and for five text mutations on every committed widget reference: erase
    the last 20 px of a text line, erase one single character, change one
    pixel, shift a text line by one pixel, and change the text colour
    slightly;
  * rejects --threshold 0.001, exposes no tolerance constants and no caller
    passes --threshold;
  * reports DIFFERENT when the widget is erased, the main weather icon is
    erased, one forecast column is shifted by one font cell, or two committed
    states differ in 12h/24h clock, inHg/mmHg pressure, 3/5 forecast days,
    font, icon pack, or any other two committed states (except pairs with an
    explicit equality reason listed below).

Usage: python3 scripts/test_visual_checks.py
"""
from __future__ import annotations

import base64
import collections
import json
import subprocess
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import screenshots_diff as diff  # noqa: E402
import widget_palette as palette  # noqa: E402

GOLDENS = ROOT / "screenshots" / "maestro"
REGIONS = GOLDENS / "regions.json"
ROBORAZZI_GOLDENS = ROOT / "screenshots" / "roborazzi"
ROBORAZZI_MANIFEST = ROBORAZZI_GOLDENS / "readability_manifest.json"

GOLDEN_NAMES = [
    "settings_en_de/settings_en_de_main_en.png",
    "settings_en_de/settings_en_de_settings_en.png",
    "settings_en_de/settings_en_de_main_de.png",
    "settings_en_de/settings_en_de_settings_de.png",
    "settings_en_de/settings_en_de_main_restored.png",
    "widget_pin/widget_pin_home.png",
    "widget_pin/widget_pin_main.png",
    "fonts_and_packs/fonts_and_packs_font_press_start_2p.png",
    "fonts_and_packs/fonts_and_packs_font_micro5.png",
    "fonts_and_packs/fonts_and_packs_font_jersey15.png",
    "fonts_and_packs/fonts_and_packs_font_tiny5.png",
    "fonts_and_packs/fonts_and_packs_font_proggyclean.png",
    "fonts_and_packs/fonts_and_packs_pack_default.png",
    "fonts_and_packs/fonts_and_packs_pack_mono.png",
    "fonts_and_packs/fonts_and_packs_pack_dark.png",
    "fonts_and_packs/fonts_and_packs_pack_syed.png",
    "fonts_and_packs/fonts_and_packs_settings_font.png",
    "fonts_and_packs/fonts_and_packs_settings_packs.png",
    "style_settings/style_settings_preset_amber.png",
    "style_settings/style_settings_invalid_kept.png",
    "style_settings/style_settings_hex_123abc.png",
    "style_settings/style_settings_outline.png",
    "style_settings/style_settings_outline_off.png",
    "style_settings/style_settings_reset.png",
    "rows_and_formats/rows_and_formats_rows_forecast_off.png",
    "rows_and_formats/rows_and_formats_rows_all_off.png",
    "rows_and_formats/rows_and_formats_rows_all_on.png",
    "rows_and_formats/rows_and_formats_forecast_3.png",
    "rows_and_formats/rows_and_formats_forecast_4.png",
    "rows_and_formats/rows_and_formats_forecast_5.png",
    "rows_and_formats/rows_and_formats_date_numeric.png",
    "rows_and_formats/rows_and_formats_date_day_month.png",
    "rows_and_formats/rows_and_formats_time_12h.png",
    "rows_and_formats/rows_and_formats_time_24h.png",
    "rows_and_formats/rows_and_formats_pressure_inhg.png",
    "rows_and_formats/rows_and_formats_pressure_mmhg.png",
    "offline/offline_stale_home.png",
    "offline/offline_refresh_failed.png",
    "diagnostics/diagnostics_closed.png",
    "diagnostics/diagnostics_open.png",
]

# Pairs/groups whose images are intentionally equal even though they are
# different screenshots. Every other pair of committed goldens must compare
# DIFFERENT. Each group carries the reason.
EQUAL_GROUPS = {
    "default display state (default font, reset, all rows on, 5 forecast days, 12-hour system clock)": [
        "widget_pin/widget_pin_home.png",
        "fonts_and_packs/fonts_and_packs_font_press_start_2p.png",
        "style_settings/style_settings_reset.png",
        "rows_and_formats/rows_and_formats_rows_all_on.png",
        "rows_and_formats/rows_and_formats_forecast_5.png",
        "rows_and_formats/rows_and_formats_time_12h.png",
    ],
    "invalid hex keeps the previous amber colour": [
        "style_settings/style_settings_preset_amber.png",
        "style_settings/style_settings_invalid_kept.png",
    ],
    "English main screen in the default fixture with fixed 9:02 PM preview (restored language and pin page)": [
        "settings_en_de/settings_en_de_main_en.png",
        "settings_en_de/settings_en_de_main_restored.png",
        "widget_pin/widget_pin_main.png",
    ],
    "Jersey 15 font remains selected when the default icon pack is shown again": [
        "fonts_and_packs/fonts_and_packs_font_jersey15.png",
        "fonts_and_packs/fonts_and_packs_pack_default.png",
    ],
    "Outline is already selected when the custom #123ABC colour state is captured again": [
        "style_settings/style_settings_hex_123abc.png",
        "style_settings/style_settings_outline.png",
    ],
}

# The default widget is Press Start 2P in Standard size on the 4x2 home
# widget: nativePx 8 × forecast text multiple 3 = 24 px per font cell.
FORECAST_FONT_CELL_PX = 24

FAILURES: list[str] = []


def fail(message: str) -> None:
    print(f"FAIL: {message}")
    FAILURES.append(message)


def pass_msg(message: str) -> None:
    print(f"PASS: {message}")


def load_golden(name: str) -> tuple[int, int, bytes]:
    path = GOLDENS / name
    if not path.is_file():
        raise FileNotFoundError(f"missing committed golden {path}")
    return diff.read_png(path)


def check_equal(a: tuple[int, int, bytes], b: tuple[int, int, bytes], label: str) -> None:
    aw, ah, argb = a
    bw, bh, brgb = b
    if (aw, ah) != (bw, bh):
        fail(f"{label}: size mismatch {aw}x{ah} vs {bw}x{bh}")
        return
    equal, changed, total = diff.compare_rgb(argb, brgb)
    if equal:
        pass_msg(f"EQUAL {label} ({changed}/{total} px changed)")
    else:
        fail(
            f"{label}: expected EQUAL but DIFFERENT "
            f"({changed}/{total} px changed)"
        )


def check_different(
    a: tuple[int, int, bytes],
    b: tuple[int, int, bytes],
    label: str,
) -> None:
    aw, ah, argb = a
    bw, bh, brgb = b
    if (aw, ah) != (bw, bh):
        pass_msg(f"DIFFERENT {label} (size {aw}x{ah} vs {bw}x{bh})")
        return
    equal, changed, total = diff.compare_rgb(argb, brgb, early_exit=True)
    if not equal:
        pass_msg(f"DIFFERENT {label} ({changed}/{total} px changed)")
    else:
        fail(f"{label}: expected DIFFERENT but EQUAL ({changed}/{total} px changed)")


def fill_rect(
    width: int,
    rgb: bytes,
    rect: list[int],
    color: tuple[int, int, int],
) -> bytes:
    out = bytearray(rgb)
    left, top, right, bottom = (int(v) for v in rect)
    for y in range(max(0, top), min(len(out) // (width * 3), bottom)):
        start = (y * width + max(0, left)) * 3
        end = (y * width + min(width, right)) * 3
        out[start:end] = bytes(color) * ((end - start) // 3)
    return bytes(out)


def shift_rect(
    width: int,
    height: int,
    rgb: bytes,
    rect: list[int],
    dx: int,
    background: tuple[int, int, int],
) -> bytes:
    out = bytearray(rgb)
    left, top, right, bottom = (int(v) for v in rect)
    left = max(0, left)
    right = min(width, right)
    top = max(0, top)
    bottom = min(height, bottom)
    for y in range(top, bottom):
        row = y * width * 3
        for x in range(left, right):
            dst = row + x * 3
            src_x = x - dx
            if src_x < left:
                out[dst:dst + 3] = bytes(background)
            else:
                src = row + src_x * 3
                out[dst:dst + 3] = rgb[src:src + 3]
    return bytes(out)



def _dist2(a: tuple[int, int, int], b: tuple[int, int, int]) -> int:
    return (
        (a[0] - b[0]) * (a[0] - b[0])
        + (a[1] - b[1]) * (a[1] - b[1])
        + (a[2] - b[2]) * (a[2] - b[2])
    )


def _row_bands(width: int, height: int, rgb: bytes) -> list[tuple[int, int]]:
    bg_row = bytes(rgb[0:3]) * width
    row_bytes = width * 3
    bands: list[tuple[int, int]] = []
    start = None
    for y in range(height):
        non_bg = rgb[y * row_bytes:(y + 1) * row_bytes] != bg_row
        if non_bg and start is None:
            start = y
        elif not non_bg and start is not None:
            bands.append((start, y - 1))
            start = None
    if start is not None:
        bands.append((start, height - 1))
    return bands


def _find_fill_color(counts: collections.Counter) -> tuple[int, int, int]:
    """Find the text fill colour in a text-only row band.

    Coloured text (amber, custom blue) has a saturated dominant colour; for
    white text the brightest dominant colour is the fill and black is the
    outline. This works for Outline, Shadow and Off.
    """
    saturated = sorted(
        (
            (count, colour)
            for colour, count in counts.items()
            if max(colour) - min(colour) > 32 and max(colour) > 60
        ),
        reverse=True,
    )
    if saturated and saturated[0][0] >= 30:
        return saturated[0][1]
    whites = sorted(
        (
            (count, colour)
            for colour, count in counts.items()
            if min(colour) > 220
        ),
        reverse=True,
    )
    if whites:
        return whites[0][1]
    return max(counts, key=lambda colour: max(colour))


def maestro_widget_text_line(
    width: int, height: int, rgb: bytes
) -> dict:
    """Locate one text line, its glyph column runs and foreground pixels in a
    committed Maestro widget reference.

    The date/place row is the second non-background band in the normal widget;
    the rows-all-off golden has only one band. The reference images have a
    uniform widget background, so the first pixel is the background colour.
    """
    bg = (rgb[0], rgb[1], rgb[2])
    bands = _row_bands(width, height, rgb)
    if not bands:
        raise ValueError("widget golden has no non-background pixels")
    y0, y1 = bands[1] if len(bands) > 1 else bands[0]
    row_bytes = width * 3
    counts: collections.Counter = collections.Counter()
    for y in range(y0, y1 + 1):
        base = y * row_bytes
        for x in range(width):
            i = base + x * 3
            p = (rgb[i], rgb[i + 1], rgb[i + 2])
            if p != bg:
                counts[p] += 1
    if not counts:
        raise ValueError("text band has no pixels")
    fill = _find_fill_color(counts)
    anchors = (bg, fill, (0, 0, 0), (255, 255, 255))

    def is_fill(p: tuple[int, int, int]) -> bool:
        best = 0
        best_dist = _dist2(p, anchors[0])
        for idx in (1, 2, 3):
            dist = _dist2(p, anchors[idx])
            if dist < best_dist:
                best_dist = dist
                best = idx
        return best == 1

    col_has_fill = [False] * width
    fill_pixels: list[tuple[int, int]] = []
    x_min = width
    x_max = -1
    for y in range(y0, y1 + 1):
        base = y * row_bytes
        for x in range(width):
            i = base + x * 3
            p = (rgb[i], rgb[i + 1], rgb[i + 2])
            if p != bg:
                if x < x_min:
                    x_min = x
                if x > x_max:
                    x_max = x
            if is_fill(p):
                col_has_fill[x] = True
                fill_pixels.append((x, y))
    runs: list[tuple[int, int]] = []
    run_start = None
    for x, hit in enumerate(col_has_fill):
        if hit and run_start is None:
            run_start = x
        elif not hit and run_start is not None:
            runs.append((run_start, x - 1))
            run_start = None
    if run_start is not None:
        runs.append((run_start, width - 1))
    if x_max < 0 or len(runs) < 2 or not fill_pixels:
        raise ValueError(
            f"could not find a text line: bbox x={x_min}..{x_max}, "
            f"{len(runs)} glyph run(s), {len(fill_pixels)} fill pixels"
        )
    return {
        "band": (y0, y1),
        "bbox": (x_min, x_max),
        "runs": runs,
        "fill": fill,
        "fill_pixels": fill_pixels,
        "bg": rgb[0:3],
    }


def _erase_rect(
    width: int, rgb: bytes, left: int, top: int, right: int, bottom: int, bg: bytes
) -> bytes:
    out = bytearray(rgb)
    count = right - left + 1
    fill = bg * count
    for y in range(top, bottom + 1):
        start = (y * width + left) * 3
        out[start:start + count * 3] = fill
    return bytes(out)


def _shift_rect(
    width: int, rgb: bytes, left: int, top: int, right: int, bottom: int, bg: bytes
) -> bytes:
    out = bytearray(rgb)
    if right + 1 < width:
        for y in range(top, bottom + 1):
            start = (y * width + left) * 3
            end = (y * width + right + 1) * 3
            row = out[start:end]
            out[start + 3:end + 3] = row
            out[start:start + 3] = bg
    else:
        for y in range(top, bottom + 1):
            start = (y * width + left) * 3
            end = (y * width + right + 1) * 3
            row = out[start:end]
            out[start - 3:end - 3] = row
            out[end - 3:end] = bg
    return bytes(out)


def _bump(value: int) -> int:
    # Above the 8/255 GPU-rounding snap limit, so the mutation stays visible.
    return value - 10 if value > 250 else value + 10


def _mutate_colour(
    width: int, rgb: bytes, pixels: list[tuple[int, int]]
) -> bytes:
    out = bytearray(rgb)
    for x, y in pixels:
        i = (y * width + x) * 3
        out[i] = _bump(out[i])
    return bytes(out)


def _mutate_one_pixel(width: int, rgb: bytes, x: int, y: int) -> bytes:
    out = bytearray(rgb)
    i = (y * width + x) * 3
    out[i] = out[i] - 10 if out[i] > 250 else out[i] + 10
    return bytes(out)


def maestro_widget_mutations(
    width: int, height: int, rgb: bytes
) -> list[tuple[str, bytes]]:
    line = maestro_widget_text_line(width, height, rgb)
    y0, y1 = line["band"]
    x0, x1 = line["bbox"]
    bg = line["bg"]
    runs = line["runs"]

    erase_last = _erase_rect(
        width, rgb, max(0, x1 - 19), y0, x1, y1, bg
    )

    run_start, run_end = runs[0]
    if len(runs) > 1:
        gap = runs[1][0] - run_end - 1
    else:
        gap = 3
    gap = max(1, gap)
    erase_char = _erase_rect(
        width,
        rgb,
        max(0, run_start - gap),
        y0,
        min(width - 1, run_end + gap),
        y1,
        bg,
    )

    px, py = line["fill_pixels"][0]
    one_pixel = _mutate_one_pixel(width, rgb, px, py)
    shifted = _shift_rect(width, rgb, x0, y0, x1, y1, bg)
    recoloured = _mutate_colour(width, rgb, line["fill_pixels"])
    return [
        ("erase last 20 px of a text line", erase_last),
        ("erase one single character", erase_char),
        ("change one pixel", one_pixel),
        ("shift a text line by one pixel", shifted),
        ("change text colour slightly", recoloured),
    ]


def _decode_mask(element: dict) -> tuple[list[tuple[int, int]], list[tuple[int, int]]]:
    width = element["mask"]["width"]
    height = element["mask"]["height"]
    bits = zlib.decompress(base64.b64decode(element["mask"]["bits"]))
    pixels: list[tuple[int, int]] = []
    columns = [False] * width
    for y in range(height):
        for x in range(width):
            bit = y * width + x
            if (bits[bit // 8] >> (bit % 8)) & 1:
                pixels.append((x, y))
                columns[x] = True
    runs: list[tuple[int, int]] = []
    start = None
    for x, hit in enumerate(columns):
        if hit and start is None:
            start = x
        elif not hit and start is not None:
            runs.append((start, x - 1))
            start = None
    if start is not None:
        runs.append((start, width - 1))
    return pixels, runs


def roborazzi_widget_mutations(
    width: int, height: int, rgb: bytes, meta: dict
) -> list[tuple[str, bytes]]:
    bg = rgb[0:3]
    text_elements = [
        element for element in meta.get("elements", []) if element["kind"] == "text"
    ]
    if not text_elements:
        raise ValueError("readability manifest has no text element for widget")
    element = max(
        text_elements,
        key=lambda item: (
            item["bounds"][2] - item["bounds"][0],
            item["bounds"][3] - item["bounds"][1],
        ),
    )
    left, top, right, bottom = (int(v) for v in element["bounds"])
    ink_pixels, mask_runs = _decode_mask(element)
    if len(mask_runs) < 2 or not ink_pixels:
        raise ValueError(
            f"text element {element['name']} has no glyph runs"
        )

    x_min = width
    x_max = -1
    y_min = height
    y_max = -1
    for y in range(max(0, top), min(height, bottom)):
        for x in range(max(0, left), min(width, right)):
            i = (y * width + x) * 3
            if rgb[i:i + 3] != bg:
                if x < x_min:
                    x_min = x
                if x > x_max:
                    x_max = x
                if y < y_min:
                    y_min = y
                if y > y_max:
                    y_max = y
    if x_max < 0:
        raise ValueError(f"text element {element['name']} is not visible")

    erase_last = _erase_rect(
        width, rgb, max(x_min, x_max - 19), y_min, x_max, y_max, bg
    )

    run_start, run_end = mask_runs[0]
    if len(mask_runs) > 1:
        gap = mask_runs[1][0] - run_end - 1
    else:
        gap = 4
    gap = max(1, gap)
    erase_char = _erase_rect(
        width,
        rgb,
        max(0, left + run_start - gap),
        y_min,
        min(width - 1, left + run_end + gap),
        y_max,
        bg,
    )

    px, py = ink_pixels[0]
    one_pixel = _mutate_one_pixel(width, rgb, left + px, top + py)
    shifted = _shift_rect(width, rgb, x_min, y_min, x_max, y_max, bg)
    global_ink = [(left + x, top + y) for x, y in ink_pixels]
    recoloured = _mutate_colour(width, rgb, global_ink)
    return [
        ("erase last 20 px of a text line", erase_last),
        ("erase one single character", erase_char),
        ("change one pixel", one_pixel),
        ("shift a text line by one pixel", shifted),
        ("change text colour slightly", recoloured),
    ]


def main() -> int:
    goldens_on_disk = {
        path.relative_to(GOLDENS).as_posix()
        for path in GOLDENS.rglob("*.png")
    }
    expected = set(GOLDEN_NAMES)
    if goldens_on_disk != expected:
        missing = sorted(expected - goldens_on_disk)
        extra = sorted(goldens_on_disk - expected)
        fail(f"golden inventory mismatch: missing={missing} extra={extra}")
    regions = {}
    if REGIONS.is_file():
        regions = json.loads(REGIONS.read_text(encoding="utf-8"))
    else:
        fail(f"missing committed regions manifest {REGIONS}")

    images: dict[str, tuple[int, int, bytes]] = {}
    for name in GOLDEN_NAMES:
        if not (GOLDENS / name).is_file():
            fail(f"missing golden {name}")
            continue
        width, height, rgb = load_golden(name)
        if regions.get(name, {}).get("kind") == "widget":
            rgb = palette.snap_image(name, width, height, rgb)
        images[name] = (width, height, rgb)

    # 1. Every golden equals itself and an unchanged copy of itself.
    for name, image in images.items():
        check_equal(image, image, f"golden with itself: {name}")
        width, height, rgb = image
        check_equal(
            image,
            (width, height, bytes(rgb)),
            f"unchanged copy of golden: {name}",
        )

    # 1a. Exact one-pixel and colour-delta unit check: a single pixel whose
    #     channel differs by 1 must not compare equal.
    synthetic_a = bytes((10, 20, 30)) * 4
    synthetic_b = bytearray(synthetic_a)
    synthetic_b[4] += 1
    equal, changed, total = diff.compare_rgb(synthetic_a, bytes(synthetic_b))
    if equal or changed != 1 or total != 4:
        fail(
            "one channel difference of 1 on one pixel was not reported "
            f"DIFFERENT (equal={equal}, changed={changed}/{total})"
        )
    else:
        pass_msg("DIFFERENT one pixel with a channel delta of 1")

    # 1b. Every Maestro golden, widget and settings alike, must notice a single
    #     changed pixel in the corner background pixel too.
    for name, image in images.items():
        width, height, rgb = image
        one = _mutate_one_pixel(width, rgb, 0, 0)
        if one == rgb:
            fail(f"one-pixel mutation did not change {name}")
            continue
        check_different(
            image,
            (width, height, one),
            f"one pixel changed by 10 in background: {name}",
        )

    # 1c. Mutations for every committed Maestro widget reference.
    widget_names = sorted(
        name
        for name in GOLDEN_NAMES
        if regions.get(name, {}).get("kind") == "widget"
    )
    if len(widget_names) != 29:
        fail(
            f"expected 29 Maestro widget references, found {len(widget_names)}"
        )
    for name in widget_names:
        image = images.get(name)
        if image is None:
            fail(f"missing widget reference {name}")
            continue
        width, height, rgb = image
        try:
            mutations = maestro_widget_mutations(width, height, rgb)
        except (ValueError, IndexError) as exc:
            fail(f"{name}: could not build widget text mutations: {exc}")
            continue
        for label, mutant in mutations:
            if mutant == rgb:
                fail(f"{name}: mutation '{label}' changed no pixel")
                continue
            check_different(
                image,
                (width, height, mutant),
                f"{label}: {name}",
            )

    # 1d. Mutations for every committed Roborazzi widget reference, using its
    #     readability manifest text bounds and ink mask.
    if not ROBORAZZI_MANIFEST.is_file():
        fail(f"missing committed Roborazzi manifest {ROBORAZZI_MANIFEST}")
    else:
        manifest = json.loads(ROBORAZZI_MANIFEST.read_text(encoding="utf-8"))
        manifest_images = manifest.get("images", {})
        on_disk = {
            path.name
            for path in ROBORAZZI_GOLDENS.glob("*.png")
            if path.name not in ("settings_en.png", "settings_de.png")
        }
        if set(manifest_images) != on_disk:
            fail(
                "Roborazzi widget inventory mismatch: "
                f"missing={sorted(set(manifest_images) - on_disk)} "
                f"extra={sorted(on_disk - set(manifest_images))}"
            )
        for name in sorted(manifest_images):
            path = ROBORAZZI_GOLDENS / name
            if not path.is_file():
                continue
            meta = manifest_images[name]
            width, height, rgb = diff.read_png(path)
            if (width, height) != (meta.get("width"), meta.get("height")):
                fail(
                    f"{name}: image size {width}x{height} does not match "
                    f"manifest {meta.get('width')}x{meta.get('height')}"
                )
                continue
            image = (width, height, rgb)
            check_equal(
                image,
                (width, height, bytes(rgb)),
                f"unchanged copy of Roborazzi golden: {name}",
            )
            try:
                mutations = roborazzi_widget_mutations(width, height, rgb, meta)
            except (ValueError, IndexError, KeyError) as exc:
                fail(f"{name}: could not build Roborazzi text mutations: {exc}")
                continue
            for label, mutant in mutations:
                if mutant == rgb:
                    fail(f"{name}: mutation '{label}' changed no pixel")
                    continue
                check_different(
                    image,
                    (width, height, mutant),
                    f"{label}: Roborazzi {name}",
                )

    # 1e. Tolerance guards: --threshold may only be zero and no caller may
    #     pass a tolerance option, and screenshots_diff may not expose
    #     tolerance constants again.
    golden_a = GOLDENS / GOLDEN_NAMES[0]
    golden_b = GOLDENS / GOLDEN_NAMES[1]
    threshold_run = subprocess.run(
        [
            sys.executable,
            str(ROOT / "scripts" / "screenshots_diff.py"),
            "different",
            "--a",
            str(golden_a),
            "--b",
            str(golden_b),
            "--bounds",
            str(GOLDENS),
            "--threshold",
            "0.001",
        ],
        capture_output=True,
        text=True,
        check=False,
    )
    threshold_output = threshold_run.stdout + threshold_run.stderr
    if threshold_run.returncode == 0 or "--threshold" not in threshold_output:
        fail(
            "screenshots_diff.py different accepted --threshold 0.001 "
            f"(rc={threshold_run.returncode}, output={threshold_output.strip()!r})"
        )
    else:
        pass_msg("CLI rejects --threshold 0.001 with an error")
    guards_before = len(FAILURES)
    for constant in (
        "DEFAULT_CHANGED_LIMIT",
        "CHANGED_PIXEL_DELTA",
        "MAX_CHANGED_LIMIT",
    ):
        if hasattr(diff, constant):
            fail(f"screenshots_diff.py still exposes tolerance constant {constant}")
    for caller in ("ui-test.sh", "maestro_helper.py", "screenshots.sh", "check.sh"):
        text = (ROOT / "scripts" / caller).read_text(encoding="utf-8")
        if "--threshold" in text:
            fail(f"scripts/{caller} passes --threshold")
    if len(FAILURES) == guards_before:
        pass_msg("callers do not pass --threshold and tolerance constants are gone")

    # 2. Required mutations of the committed default widget golden.
    base_name = "widget_pin/widget_pin_home.png"
    if base_name in images:
        width, height, rgb = images[base_name]
        base = (width, height, rgb)
        corner = (rgb[0], rgb[1], rgb[2])

        erased = bytes(corner) * (width * height)
        check_different(
            base,
            (width, height, erased),
            "widget erased (widget_pin/widget_pin_home.png)",
        )

        entry = regions.get(base_name, {})
        main_icon = entry.get("main_icon")
        if not main_icon:
            fail(f"regions manifest has no main_icon for {base_name}")
        else:
            icon_erased = fill_rect(width, rgb, main_icon, corner)
            check_different(
                base,
                (width, height, icon_erased),
                "main weather icon erased (widget_pin/widget_pin_home.png)",
            )

        columns = entry.get("forecast_columns") or []
        column = columns[0] if columns else None
        if not column:
            fail(f"regions manifest has no forecast_columns[0] for {base_name}")
        else:
            shifted = shift_rect(
                width,
                height,
                rgb,
                column,
                FORECAST_FONT_CELL_PX,
                corner,
            )
            check_different(
                base,
                (width, height, shifted),
                "one forecast column shifted by one font cell "
                f"({FORECAST_FONT_CELL_PX}px)",
            )

    # 3. Required state pairs.
    named_pairs = [
        (
            "12 h vs 24 h clock",
            "rows_and_formats/rows_and_formats_time_12h.png",
            "rows_and_formats/rows_and_formats_time_24h.png",
        ),
        (
            "inHg vs mmHg pressure",
            "rows_and_formats/rows_and_formats_pressure_inhg.png",
            "rows_and_formats/rows_and_formats_pressure_mmhg.png",
        ),
        (
            "3 vs 5 forecast days",
            "rows_and_formats/rows_and_formats_forecast_3.png",
            "rows_and_formats/rows_and_formats_forecast_5.png",
        ),
    ]
    font_names = [
        "fonts_and_packs/fonts_and_packs_font_press_start_2p.png",
        "fonts_and_packs/fonts_and_packs_font_micro5.png",
        "fonts_and_packs/fonts_and_packs_font_jersey15.png",
        "fonts_and_packs/fonts_and_packs_font_tiny5.png",
        "fonts_and_packs/fonts_and_packs_font_proggyclean.png",
    ]
    for i in range(len(font_names)):
        for j in range(i + 1, len(font_names)):
            named_pairs.append(
                (f"font {font_names[i]} vs {font_names[j]}", font_names[i], font_names[j])
            )
    pack_names = [
        "fonts_and_packs/fonts_and_packs_pack_default.png",
        "fonts_and_packs/fonts_and_packs_pack_mono.png",
        "fonts_and_packs/fonts_and_packs_pack_dark.png",
        "fonts_and_packs/fonts_and_packs_pack_syed.png",
    ]
    for i in range(len(pack_names)):
        for j in range(i + 1, len(pack_names)):
            named_pairs.append(
                (f"pack {pack_names[i]} vs {pack_names[j]}", pack_names[i], pack_names[j])
            )
    for label, a_name, b_name in named_pairs:
        if a_name in images and b_name in images:
            check_different(images[a_name], images[b_name], label)
        else:
            fail(f"missing image for required pair {label}")

    # 4. Every pair of committed goldens: equal only inside an allowed group
    #    with a reason, otherwise must compare DIFFERENT.
    allowed_pairs: dict[frozenset[str], str] = {}
    for reason, names in EQUAL_GROUPS.items():
        for name in names:
            if name not in images:
                fail(f"allowed equal group references missing golden {name}")
        for i in range(len(names)):
            for j in range(i + 1, len(names)):
                allowed_pairs[frozenset((names[i], names[j]))] = reason
    for pair in allowed_pairs:
        a, b = sorted(pair)
        if a in images and b in images:
            check_equal(images[a], images[b], f"allowed equal pair {a} = {b}")
    names = sorted(images)
    checked_different = 0
    for i in range(len(names)):
        for j in range(i + 1, len(names)):
            pair = frozenset((names[i], names[j]))
            if pair in allowed_pairs:
                continue
            checked_different += 1
            check_different(
                images[names[i]],
                images[names[j]],
                f"different states {names[i]} vs {names[j]}",
            )

    if FAILURES:
        print(
            f"FAIL: {len(FAILURES)} visual check failure(s); "
            f"{len(images)} goldens, {checked_different} different-state pairs"
        )
        return 1
    print(
        f"PASS: visual checks passed ({len(images)} goldens self-equal, "
        f"{len(allowed_pairs)} allowed equal pair(s), "
        f"{checked_different} different-state pairs)"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
