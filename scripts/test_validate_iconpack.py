#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline tests for scripts/validate_iconpack.py using the example pack."""

from __future__ import annotations

import json
import os
import shutil
import struct
import subprocess
import sys
import tempfile
import zlib
from pathlib import Path
from typing import Callable

ROOT = Path(__file__).resolve().parent.parent
VALIDATOR = ROOT / "scripts" / "validate_iconpack.py"
EXAMPLE = ROOT / "docs" / "examples" / "iconpack-example"
SELECTED: set[str] = set()


def python_with_pillow() -> str | None:
    candidates = [
        os.environ.get("BITWEATHER_PYTHON"),
        sys.executable,
        str(Path.home() / "tools" / "bitweather-icons-venv" / "bin" / "python"),
    ]
    for candidate in candidates:
        if not candidate or not Path(candidate).is_file():
            continue
        probe = subprocess.run(
            [candidate, "-c", "import PIL"],
            capture_output=True,
            check=False,
        )
        if probe.returncode == 0:
            return candidate
    return None


PYTHON = python_with_pillow()


def set_pack_json(folder: Path, **overrides: object) -> None:
    path = folder / "pack.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    data.update(overrides)
    path.write_text(json.dumps(data), encoding="utf-8")


def run_validator(
    name: str,
    folder: Path,
    expected_rc: int,
    expected_text: str,
    forbidden_text: str | None = None,
    expected_fail_lines: int | None = None,
    expected_first_fail: str | None = None,
) -> None:
    proc = subprocess.run(
        [PYTHON or sys.executable, str(VALIDATOR), str(folder)],
        capture_output=True,
        text=True,
        check=False,
    )
    output = proc.stdout + proc.stderr
    fail_lines = [line for line in output.splitlines() if line.startswith("FAIL [")]
    ok = (
        proc.returncode == expected_rc
        and expected_text in output
        and (forbidden_text is None or forbidden_text not in output)
        and (expected_fail_lines is None or len(fail_lines) == expected_fail_lines)
        and (expected_first_fail is None or
             (bool(fail_lines) and fail_lines[0].startswith(expected_first_fail)))
    )
    if not ok:
        print(f"FAIL {name}: rc={proc.returncode} (expected {expected_rc})")
        print(output)
        raise SystemExit(1)
    print(f"PASS {name}")


def run_case(
    name: str,
    expected_rc: int,
    expected_text: str,
    mutate: Callable[[Path], None] | None = None,
    forbidden_text: str | None = None,
    expected_fail_lines: int | None = None,
    expected_first_fail: str | None = None,
) -> None:
    if SELECTED and name not in SELECTED:
        return
    with tempfile.TemporaryDirectory(prefix="bitweather-pack-test-") as tmp:
        folder = Path(tmp) / "pack"
        shutil.copytree(EXAMPLE, folder)
        if mutate is not None:
            mutate(folder)
        run_validator(
            name,
            folder,
            expected_rc,
            expected_text,
            forbidden_text,
            expected_fail_lines,
            expected_first_fail,
        )


def run_custom_folder(
    name: str,
    expected_rc: int,
    expected_text: str,
    build: Callable[[Path], None],
    forbidden_text: str | None = None,
    expected_fail_lines: int | None = None,
    expected_first_fail: str | None = None,
) -> None:
    if SELECTED and name not in SELECTED:
        return
    with tempfile.TemporaryDirectory(prefix="bitweather-pack-test-") as tmp:
        folder = Path(tmp) / "pack"
        folder.mkdir()
        build(folder)
        run_validator(
            name,
            folder,
            expected_rc,
            expected_text,
            forbidden_text,
            expected_fail_lines,
            expected_first_fail,
        )


def main() -> int:
    if PYTHON is None:
        print(
            "Pillow is required to validate icon packs; install it for your Python with "
            "`pip install --no-input pillow` or set BITWEATHER_PYTHON.",
            file=sys.stderr,
        )
        return 1
    for field in ("name", "author", "license"):
        run_case(
            f"{field}_60_chars",
            0,
            "PASS",
            lambda folder, field=field: set_pack_json(folder, **{field: "A" * 60}),
        )
        run_case(
            f"{field}_61_chars",
            1,
            f"{field} has 61 characters; the maximum is 60.",
            lambda folder, field=field: set_pack_json(folder, **{field: "A" * 61}),
        )
        run_case(
            f"{field}_newline",
            1,
            f"{field} contains a line break or control character.",
            lambda folder, field=field: set_pack_json(folder, **{field: "A\nB"}),
        )
        run_case(
            f"{field}_tab",
            1,
            f"{field} contains a line break or control character.",
            lambda folder, field=field: set_pack_json(folder, **{field: "A\tB"}),
        )
    run_case(
        "name_60_emoji",
        0,
        "PASS",
        lambda folder: set_pack_json(folder, name="\U0001F600" * 60),
    )
    run_case(
        "name_61_emoji",
        1,
        "name has 61 characters; the maximum is 60.",
        lambda folder: set_pack_json(folder, name="\U0001F600" * 61),
    )

    def pad_png(folder: Path, path: str) -> None:
        target = folder / path
        data = target.read_bytes()
        target.write_bytes(data + b"\0" * (4096 - len(data)))

    run_case(
        "png_at_4096_bytes",
        1,
        "4096 bytes",
        lambda folder: pad_png(folder, "weather/CLEAR_day.png"),
    )

    def big_text(folder: Path, name: str, size: int) -> None:
        (folder / name).write_bytes(b"x" * size)

    run_case(
        "pack_json_over_65536",
        1,
        "pack.json is larger than the limit of 65536 bytes",
        lambda folder: (folder / "pack.json").write_bytes(b" " * 65537),
    )
    run_case(
        "readme_over_65536",
        1,
        "65536 bytes",
        lambda folder: big_text(folder, "README", 65537),
    )
    run_case(
        "readme_exact_65536",
        0,
        "PASS",
        lambda folder: big_text(folder, "README", 65536),
    )

    def nested_json(depth: int) -> bytes:
        nest = "[" * depth + "0" + "]" * depth
        payload = (
            '{"format":"bitweather-iconpack","version":1,"name":"N",'
            '"author":"A","license":"MIT","extra":' + nest + "}"
        )
        return payload.encode("utf-8")

    run_case(
        "json_depth_200000",
        1,
        "pack.json is larger than the limit of 65536 bytes (64 KB).",
        lambda folder: (folder / "pack.json").write_bytes(b"[" * 200000),
    )
    run_case(
        "json_depth_1000",
        1,
        "pack.json is nested too deeply (more than 16 levels).",
        lambda folder: (folder / "pack.json").write_bytes(b"[" * 1000),
    )
    run_case(
        "json_depth_16_levels",
        0,
        "PASS",
        lambda folder: (folder / "pack.json").write_bytes(nested_json(15)),
    )
    run_case(
        "json_depth_17_levels",
        1,
        "pack.json is nested too deeply (more than 16 levels).",
        lambda folder: (folder / "pack.json").write_bytes(nested_json(16)),
    )
    run_case(
        "json_bom",
        0,
        "PASS",
        lambda folder: (folder / "pack.json").write_bytes(
            b"\xef\xbb\xbf" + (folder / "pack.json").read_bytes()
        ),
    )

    def corrupt_crc(folder: Path, relative: str, chunk_type: str) -> None:
        path = folder / relative
        data = bytearray(path.read_bytes())
        pos = 8
        while pos + 12 <= len(data):
            length = struct.unpack(">I", data[pos:pos + 4])[0]
            kind = bytes(data[pos + 4:pos + 8])
            if kind == chunk_type.encode("ascii"):
                crc_pos = pos + 8 + length
                data[crc_pos:crc_pos + 4] = struct.pack(
                    ">I",
                    (struct.unpack(">I", data[crc_pos:crc_pos + 4])[0] ^ 0xFFFFFFFF) & 0xFFFFFFFF,
                )
                path.write_bytes(bytes(data))
                return
            pos += 12 + length
        raise AssertionError(f"chunk {chunk_type} not found in {relative}")

    for chunk in ("IHDR", "IDAT", "IEND"):
        run_case(
            f"bad_crc_{chunk}",
            1,
            f"PNG chunk {chunk} has a damaged CRC checksum.",
            lambda folder, chunk=chunk: corrupt_crc(folder, "weather/CLEAR_day.png", chunk),
        )

    def remove_tail(folder: Path, relative: str, count: int) -> None:
        path = folder / relative
        data = path.read_bytes()
        path.write_bytes(data[:-count])

    run_case(
        "png_no_iend",
        1,
        "IEND chunks. Fix: save the picture again in the drawing program",
        lambda folder: remove_tail(folder, "weather/CLEAR_day.png", 12),
    )
    run_case(
        "png_cut_in_iend",
        1,
        "IEND chunks. Fix: save the picture again in the drawing program",
        lambda folder: remove_tail(folder, "weather/CLEAR_day.png", 3),
    )

    def nested_dirs(folder: Path, depth: int) -> None:
        (folder / "/".join("abcdefghij"[:depth])).mkdir(parents=True)

    run_case(
        "folder_depth_8_allowed",
        0,
        "PASS",
        lambda folder: nested_dirs(folder, 8),
    )
    run_case(
        "folder_depth_9_refused",
        1,
        "folder nesting is too deep (limit 8 levels).",
        lambda folder: nested_dirs(folder, 9),
        expected_fail_lines=1,
    )

    def transparent_icon(folder: Path) -> None:
        raw = b"".join(b"\0" + b"\0\0\0\0" * 16 for _ in range(16))
        path = folder / "weather/CLEAR_day.png"
        chunks = []

        def chunk(kind: bytes, payload: bytes) -> bytes:
            return struct.pack(">I", len(payload)) + kind + payload + struct.pack(
                ">I", zlib.crc32(kind + payload) & 0xFFFFFFFF
            )

        chunks.append(chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 6, 0, 0, 0)))
        chunks.append(chunk(b"IDAT", zlib.compress(raw)))
        chunks.append(chunk(b"IEND", b""))
        path.write_bytes(b"\x89PNG\r\n\x1a\n" + b"".join(chunks))

    run_case(
        "transparent_icon",
        1,
        "image is completely transparent; it has no visible pixels.",
        transparent_icon,
    )

    for name in (
        "readme", "README.MD", "readme.txt", "license", "LICENSE.md",
        "licence", "Licence.TXT",
    ):
        run_case(
            f"optional_name_{name}",
            0,
            "PASS",
            lambda folder, name=name: (folder / name).write_text("x", encoding="utf-8"),
        )
    run_case(
        "optional_name_nested",
        1,
        "unexpected file in icon pack",
        lambda folder: (
            (folder / "docs").mkdir(),
            (folder / "docs/readme.md").write_text("x", encoding="utf-8"),
        ),
    )

    def ignored_files(folder: Path) -> None:
        (folder / ".DS_Store").write_text("x", encoding="utf-8")
        (folder / ".nomedia").write_text("x", encoding="utf-8")
        (folder / "weather/._CLEAR_day.png").write_text("x", encoding="utf-8")
        (folder / "Thumbs.db").write_text("x", encoding="utf-8")
        (folder / "desktop.ini").write_text("x", encoding="utf-8")
        (folder / "__MACOSX/x/y.png").parent.mkdir(parents=True, exist_ok=True)
        (folder / "__MACOSX/x/y.png").write_text("x", encoding="utf-8")

    run_case("ignored_computer_files", 0, "PASS", ignored_files)

    wrong_folder_text = (
        "This folder has no pack.json. Choose the folder that contains pack.json directly."
    )
    run_custom_folder(
        "wrong_folder_empty",
        1,
        wrong_folder_text,
        lambda folder: None,
        expected_fail_lines=1,
    )

    def parent_folder(folder: Path) -> None:
        shutil.copytree(EXAMPLE, folder / "My pack")

    run_custom_folder(
        "wrong_folder_parent",
        1,
        wrong_folder_text,
        parent_folder,
        expected_fail_lines=1,
    )

    def photo_folder(folder: Path) -> None:
        for index in range(900):
            (folder / f"IMG_{index:04}.jpg").write_bytes(b"x")

    run_custom_folder(
        "wrong_folder_photos",
        1,
        wrong_folder_text,
        photo_folder,
        expected_fail_lines=1,
    )

    def too_many_files(folder: Path) -> None:
        for item in EXAMPLE.iterdir():
            if item.is_dir():
                shutil.copytree(item, folder / item.name)
            else:
                shutil.copy2(item, folder / item.name)
        junk = folder / "junk"
        junk.mkdir()
        for index in range(959):
            (junk / f"{index}.txt").write_bytes(b"x")

    run_custom_folder(
        "too_many_files",
        1,
        "folder contains 1001 files; an icon pack may have at most 1000 files.",
        too_many_files,
        expected_fail_lines=1,
    )
    run_case(
        "json_trailing_comma_plain",
        1,
        "pack.json is not valid JSON (line 1, column",
        lambda folder: (folder / "pack.json").write_text(
            '{"format":"bitweather-iconpack","version":1,"name":"N",'
            '"author":"A","license":"MIT",}',
            encoding="utf-8",
        ),
        forbidden_text="allowTrailingComma",
    )
    run_case(
        "json_comment_plain",
        1,
        "pack.json is not valid JSON (line",
        lambda folder: (folder / "pack.json").write_text(
            '{// comment\n"format":"bitweather-iconpack","version":1,'
            '"name":"N","author":"A","license":"MIT"}',
            encoding="utf-8",
        ),
    )
    long_name = "x" * 120 + ".txt"
    run_case(
        "long_file_name_shortened",
        1,
        "x" * 80 + "…",
        lambda folder: (folder / long_name).write_text("x", encoding="utf-8"),
        forbidden_text="x" * 81,
    )
    run_case(
        "long_format_value_shortened",
        1,
        "A" * 80 + "…",
        lambda folder: set_pack_json(folder, format="A" * 200),
        forbidden_text="A" * 81,
    )

    from PIL import Image

    def make_v2(folder: Path, size: int = 23, pack_overrides: dict | None = None) -> None:
        shutil.copytree(EXAMPLE, folder, dirs_exist_ok=True)
        data = json.loads((folder / "pack.json").read_text(encoding="utf-8"))
        data["version"] = 2
        data["license"] = "CC-BY-4.0"
        data["largeWeatherSize"] = size
        if pack_overrides:
            data.update(pack_overrides)
        (folder / "pack.json").write_text(json.dumps(data), encoding="utf-8")
        large = folder / "weather-large"
        large.mkdir()
        for condition in (
            "CLEAR", "PARTLY_CLOUDY", "CLOUDY", "FOG", "DRIZZLE", "RAIN",
            "HEAVY_RAIN", "SNOW", "SLEET", "HAIL", "THUNDER", "WIND", "UNKNOWN",
        ):
            for variant in ("day", "night"):
                Image.new("RGBA", (size, size), (10, 20, 30, 255)).save(
                    large / f"{condition}_{variant}.png"
                )

    for size in (20, 23, 32):
        run_custom_folder(
            f"v2_valid_{size}",
            0,
            "PASS",
            lambda folder, size=size: make_v2(folder, size),
        )
    for size in (19, 33):
        run_custom_folder(
            f"v2_size_{size}_refused",
            1,
            f"largeWeatherSize is {size} (expected an integer from 20 to 32).",
            lambda folder, size=size: make_v2(folder, size),
        )
    def v2_size_missing(folder: Path) -> None:
        make_v2(folder, 23)
        (folder / "pack.json").write_text(
            json.dumps({
                "format": "bitweather-iconpack", "version": 2, "name": "Test",
                "author": "Author", "license": "CC-BY-4.0",
            }),
            encoding="utf-8",
        )

    run_custom_folder(
        "v2_size_missing_refused",
        1,
        "largeWeatherSize is missing or not an integer.",
        v2_size_missing,
    )
    run_custom_folder(
        "v2_size_string_refused",
        1,
        "largeWeatherSize is missing or not an integer.",
        lambda folder: make_v2(folder, pack_overrides={"largeWeatherSize": "23"}),
    )

    def v2_missing_large(folder: Path) -> None:
        make_v2(folder, 23)
        (folder / "weather-large/CLEAR_day.png").unlink()

    run_custom_folder(
        "v2_missing_large_file",
        1,
        "weather-large/CLEAR_day.png: required file is missing. Fix: add weather-large/CLEAR_day.png",
        v2_missing_large,
    )

    def v2_wrong_size_large(folder: Path) -> None:
        make_v2(folder, 23)
        Image.new("RGBA", (22, 22), (10, 20, 30, 255)).save(folder / "weather-large/RAIN_day.png")

    run_custom_folder(
        "v2_wrong_size_large_file",
        1,
        "weather-large/RAIN_day.png: image is 22x22, expected exactly 23x23.",
        v2_wrong_size_large,
    )

    def v2_soft_alpha_large(folder: Path) -> None:
        make_v2(folder, 23)
        image = Image.new("RGBA", (23, 23), (0, 0, 0, 0))
        image.putpixel((0, 0), (10, 20, 30, 128))
        image.save(folder / "weather-large/SNOW_day.png")

    run_custom_folder(
        "v2_soft_alpha_large_file",
        1,
        "weather-large/SNOW_day.png: has 1 semi-transparent pixel(s), first at (0, 0) "
        "with alpha 128; alpha must be only 0 or 255 (no anti-aliasing).",
        v2_soft_alpha_large,
    )

    def v2_damaged_crc(folder: Path) -> None:
        make_v2(folder, 23)
        corrupt_crc(folder, "weather-large/CLOUDY_day.png", "IHDR")

    run_custom_folder(
        "v2_damaged_large_file",
        1,
        "weather-large/CLOUDY_day.png: PNG chunk IHDR has a damaged CRC checksum.",
        v2_damaged_crc,
    )

    def v2_oversized_large(folder: Path) -> None:
        make_v2(folder, 23)
        png = folder / "weather-large/WIND_day.png"
        png.write_bytes(png.read_bytes() + b"\0" * (4096 - png.stat().st_size))

    run_custom_folder(
        "v2_oversized_large_file",
        1,
        "weather-large/WIND_day.png: file is 4096 bytes, which is not under 4 KB (4096 bytes).",
        v2_oversized_large,
    )

    def v1_with_large(folder: Path) -> None:
        shutil.copytree(EXAMPLE, folder, dirs_exist_ok=True)
        (folder / "weather-large").mkdir()
        Image.new("RGBA", (23, 23), (10, 20, 30, 255)).save(folder / "weather-large/CLEAR_day.png")

    run_custom_folder(
        "v1_with_weather_large",
        1,
        "weather-large/CLEAR_day.png: unexpected file in icon pack.",
        v1_with_large,
    )

    run_case(
        "version_3_refused",
        1,
        "version is 3 (expected integer 1 or 2).",
        lambda folder: set_pack_json(folder, version=3),
    )

    def v2_bad_pack_json(folder: Path, raw: bytes) -> None:
        make_v2(folder, 23)
        (folder / "pack.json").write_bytes(raw)

    malformed = b'{"format":"bitweather-iconpack","version":2,"name":"Test","author":"Author","license":"CC-BY-4.0","largeWeatherSize":23,}'
    run_custom_folder(
        "v2_malformed_pack_json_first",
        1,
        "pack.json is not valid JSON",
        lambda folder: v2_bad_pack_json(folder, malformed),
        forbidden_text="unexpected file in icon pack",
    )
    def malformed_with_many_problems(folder: Path) -> None:
        for relative in (
            "weather/CLEAR_day.png", "weather/CLEAR_night.png",
            "weather/PARTLY_CLOUDY_day.png", "weather/PARTLY_CLOUDY_night.png",
            "weather/CLOUDY_day.png", "weather/CLOUDY_night.png",
            "weather/RAIN_day.png", "weather/RAIN_night.png",
            "weather/SNOW_day.png", "weather/SNOW_night.png",
            "metric/humidity.png", "metric/pressure.png",
        ):
            (folder / relative).unlink()
        (folder / "pack.json").write_text(
            '{"format":"bitweather-iconpack","version":1,"name":"N",'
            '"author":"A","license":"MIT",}',
            encoding="utf-8",
        )
    malformed_first = "FAIL [pack.json] pack.json: pack.json is not valid JSON"
    run_case(
        "malformed_pack_json_first_with_many_following_problems",
        1,
        malformed_first,
        malformed_with_many_problems,
        expected_fail_lines=13,
        expected_first_fail=malformed_first,
    )
    for name, raw, expected in (
        ("v2_version_3_first", b'{"format":"bitweather-iconpack","version":3,"name":"Test","author":"Author","license":"MIT","largeWeatherSize":23}', "version is 3 (expected integer 1 or 2)."),
        ("v2_version_string_first", b'{"format":"bitweather-iconpack","version":"2","name":"Test","author":"Author","license":"MIT","largeWeatherSize":23}', "version is missing or not an integer."),
    ):
        run_custom_folder(
            name,
            1,
            expected,
            lambda folder, raw=raw: v2_bad_pack_json(folder, raw),
            forbidden_text="unexpected file in icon pack",
        )
    huge_digits = "9" * 5000
    for name, raw, message in (
        ("v2_version_01", b'{"format":"bitweather-iconpack","version":01,"name":"Test","author":"Author","license":"MIT"}', "version is missing or not an integer."),
        ("v2_version_plus1", b'{"format":"bitweather-iconpack","version":+1,"name":"Test","author":"Author","license":"MIT"}', "version is missing or not an integer."),
        ("v2_version_023", b'{"format":"bitweather-iconpack","version":023,"name":"Test","author":"Author","license":"MIT"}', "version is missing or not an integer."),
        ("v2_version_plus23", b'{"format":"bitweather-iconpack","version":+23,"name":"Test","author":"Author","license":"MIT"}', "version is missing or not an integer."),
        ("v2_version_02", b'{"format":"bitweather-iconpack","version":02,"name":"Test","author":"Author","license":"MIT"}', "version is missing or not an integer."),
        ("v2_version_huge", ('{"format":"bitweather-iconpack","version":' + huge_digits + ',"name":"Test","author":"Author","license":"MIT"}').encode(), "version is missing or not an integer."),
        ("v2_size_01", b'{"format":"bitweather-iconpack","version":2,"name":"Test","author":"Author","license":"MIT","largeWeatherSize":01}', "largeWeatherSize is missing or not an integer."),
        ("v2_size_plus1", b'{"format":"bitweather-iconpack","version":2,"name":"Test","author":"Author","license":"MIT","largeWeatherSize":+1}', "largeWeatherSize is missing or not an integer."),
        ("v2_size_023", b'{"format":"bitweather-iconpack","version":2,"name":"Test","author":"Author","license":"MIT","largeWeatherSize":023}', "largeWeatherSize is missing or not an integer."),
        ("v2_size_plus23", b'{"format":"bitweather-iconpack","version":2,"name":"Test","author":"Author","license":"MIT","largeWeatherSize":+23}', "largeWeatherSize is missing or not an integer."),
        ("v2_size_02", b'{"format":"bitweather-iconpack","version":2,"name":"Test","author":"Author","license":"MIT","largeWeatherSize":02}', "largeWeatherSize is missing or not an integer."),
        ("v2_size_huge", ('{"format":"bitweather-iconpack","version":2,"name":"Test","author":"Author","license":"MIT","largeWeatherSize":' + huge_digits + '}').encode(), "largeWeatherSize is missing or not an integer."),
    ):
        run_custom_folder(
            name,
            1,
            f"FAIL [pack.json] pack.json: {message}",
            lambda folder, raw=raw: v2_bad_pack_json(folder, raw),
            expected_first_fail="FAIL [pack.json] pack.json: " + message,
        )
    run_custom_folder(
        "v2_invalid_utf8_pack_json",
        1,
        "pack.json is not valid UTF-8 JSON.",
        lambda folder: v2_bad_pack_json(
            folder,
            b'{"format":"bitweather-iconpack","version":1,"name":"Old\xffPack","author":"A","license":"MIT"}',
        ),
    )
    huge = b'{"format":"bitweather-iconpack","version":' + b"9" * 5000 + b',"name":"Test","author":"Author","license":"MIT"}'
    run_custom_folder(
        "v2_5000_digits_no_crash",
        1,
        "version is missing or not an integer.",
        lambda folder: v2_bad_pack_json(folder, huge),
        expected_first_fail="FAIL [pack.json] pack.json: version is missing or not an integer.",
    )
    print("PASS all icon pack validator tests")
    return 0


if __name__ == "__main__":
    sys.argv = [sys.argv[0]]
    raise SystemExit(main())
