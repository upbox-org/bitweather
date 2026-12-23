#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-tests for the full-resolution Maestro golden comparison.

Uses only the Python standard library and the committed goldens in
screenshots/maestro. It proves that screenshots_diff.py:
  * reports EQUAL for a golden compared with itself;
  * reports DIFFERENT when the widget is erased, the main weather icon is
    erased, one forecast column is shifted by one font cell, or two committed
    states differ in 12h/24h clock, inHg/mmHg pressure, 3/5 forecast days,
    font, icon pack, or any other two committed states (except pairs with an
    explicit equality reason listed below).

Usage: python3 scripts/test_visual_checks.py
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import screenshots_diff as diff  # noqa: E402

GOLDENS = ROOT / "screenshots" / "maestro"
REGIONS = GOLDENS / "regions.json"
LIMIT = diff.DEFAULT_CHANGED_LIMIT

GOLDEN_NAMES = [
    "settings_en_de/settings_en_de_main_en.png",
    "settings_en_de/settings_en_de_settings_en.png",
    "settings_en_de/settings_en_de_main_de.png",
    "settings_en_de/settings_en_de_settings_de.png",
    "settings_en_de/settings_en_de_main_restored.png",
    "widget_pin/widget_pin_home.png",
    "fonts_and_packs/fonts_and_packs_font_press_start_2p.png",
    "fonts_and_packs/fonts_and_packs_font_micro5.png",
    "fonts_and_packs/fonts_and_packs_font_jersey15.png",
    "fonts_and_packs/fonts_and_packs_pack_default.png",
    "fonts_and_packs/fonts_and_packs_pack_mono.png",
    "fonts_and_packs/fonts_and_packs_pack_dark.png",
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
    "widget_taps/widget_taps_place.png",
    "offline/offline_stale_home.png",
    "offline/offline_refresh_failed.png",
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
    "Outline is already the default outline mode": [
        "style_settings/style_settings_hex_123abc.png",
        "style_settings/style_settings_outline.png",
    ],
    "app language restored to English": [
        "settings_en_de/settings_en_de_main_en.png",
        "settings_en_de/settings_en_de_main_restored.png",
    ],
    "icon pack default selected while Jersey 15 font remains active": [
        "fonts_and_packs/fonts_and_packs_font_jersey15.png",
        "fonts_and_packs/fonts_and_packs_pack_default.png",
    ],
    "ConfigActivity default screen opened from settings or widget place tap": [
        "settings_en_de/settings_en_de_settings_en.png",
        "widget_taps/widget_taps_place.png",
    ],
    "settings font and pack captures show the same Jersey 15 + default pack state in the deterministic 5-swipe viewport": [
        "fonts_and_packs/fonts_and_packs_settings_font.png",
        "fonts_and_packs/fonts_and_packs_settings_packs.png",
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
    equal, changed, total = diff.compare_rgb(argb, brgb, limit=LIMIT)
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
    equal, changed, total = diff.compare_rgb(
        argb, brgb, limit=LIMIT, early_exit=True
    )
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
        import json

        regions = json.loads(REGIONS.read_text(encoding="utf-8"))
    else:
        fail(f"missing committed regions manifest {REGIONS}")

    images: dict[str, tuple[int, int, bytes]] = {}
    for name in GOLDEN_NAMES:
        if not (GOLDENS / name).is_file():
            fail(f"missing golden {name}")
            continue
        images[name] = load_golden(name)

    # 1. Every golden equals itself.
    for name, image in images.items():
        check_equal(image, image, f"golden with itself: {name}")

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
