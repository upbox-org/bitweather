#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Validate a bitweather icon pack folder (format v1).

Usage:
    python scripts/validate_iconpack.py <folder>

An icon pack is pure data: PNG images and JSON only, never code.
Prints PASS or FAIL for every rule and file, and exits 0 only when every
check passes. Requires Python 3 and Pillow.
"""

from __future__ import annotations

import json
import os
import re
import struct
import sys
import unicodedata
import zlib
from pathlib import Path
from typing import Dict, Iterable, List, Tuple

try:
    from PIL import Image, UnidentifiedImageError
except ImportError as exc:  # pragma: no cover - help text for humans
    raise SystemExit(
        "Pillow is required to validate icon packs. Install it user-local "
        "(for example in ~/tools/bitweather-icons-venv with "
        "`pip install --no-input pillow`) and run this script with that "
        "Python interpreter."
    ) from exc


PACK_FORMAT = "bitweather-iconpack"
PACK_VERSION = 1
PACK_VERSION_LARGE = 2
PACK_JSON = "pack.json"
LARGE_WEATHER_DIR = "weather-large"

CONDITIONS = (
    "CLEAR",
    "PARTLY_CLOUDY",
    "CLOUDY",
    "FOG",
    "DRIZZLE",
    "RAIN",
    "HEAVY_RAIN",
    "SNOW",
    "SLEET",
    "HAIL",
    "THUNDER",
    "WIND",
    "UNKNOWN",
)

METRIC_NAMES = (
    "feels",
    "humidity",
    "precip",
    "pressure",
    "uv",
    "wind_n",
    "wind_ne",
    "wind_e",
    "wind_se",
    "wind_s",
    "wind_sw",
    "wind_w",
    "wind_nw",
)

WEATHER_SIZE = 16
METRIC_SIZE = 8
LARGE_WEATHER_MIN_SIZE = 20
LARGE_WEATHER_MAX_SIZE = 32
MAX_COLOURS = 32
MAX_FILE_BYTES = 4096  # "under 4 KB" means strictly less than 4096 bytes
MAX_TEXT_BYTES = 65536  # inclusive
MAX_JSON_DEPTH = 16
MAX_TEXT_CHARS = 60
MAX_FILES = 1000
MAX_FOLDER_DEPTH = 8
MAX_MESSAGE_CHARS = 80
UTF8_BOM = b"\xef\xbb\xbf"
OPTIONAL_ROOT_FILE_RE = re.compile(
    r"^(readme|licen[cs]e)(\.(md|txt))?$", re.IGNORECASE
)
SPDX_ID_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9.+-]*$")
STRICT_INTEGER_RE = re.compile(r"-?(?:0|[1-9][0-9]*)")
JSON_NUMBER_RE = re.compile(
    r"[-+]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][-+]?[0-9]+)?"
)
JSON_VALID_NUMBER_RE = re.compile(
    r"-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][-+]?[0-9]+)?"
)
IGNORED_NAMES = frozenset({"thumbs.db", "desktop.ini", "__macosx"})
INT_MIN = -2147483648
INT_MAX = 2147483647


class RawJsonInteger:
    """An unquoted JSON integer kept as its exact source text."""

    def __init__(self, raw: str) -> None:
        self.raw = raw

    def __str__(self) -> str:
        return self.raw


def _normalize_json_numbers(text: str) -> str:
    """Replace number tokens outside strings that the app's JSON parser rejects.

    Kotlin's JSON parser accepts spellings such as 01 and +1 and then rejects
    them with the same integer message as a quoted number. Standard Python
    json.loads refuses them as syntax errors before validation, so replace
    those tokens with null to reach the same message. Valid integer tokens
    stay text and are checked by strict_int_field.
    """
    out: List[str] = []
    index = 0
    in_string = False
    escaped = False
    while index < len(text):
        char = text[index]
        if in_string:
            out.append(char)
            if escaped:
                escaped = False
            elif char == "\\":
                escaped = True
            elif char == '"':
                in_string = False
            index += 1
            continue
        if char == '"':
            in_string = True
            out.append(char)
            index += 1
            continue
        if char.isdigit() or char in "+-.":
            match = JSON_NUMBER_RE.match(text, index)
            if match:
                token = match.group(0)
                if JSON_VALID_NUMBER_RE.fullmatch(token):
                    out.append(token)
                else:
                    out.append("null")
                index = match.end()
                continue
        out.append(char)
        index += 1
    return "".join(out)


def parse_pack_json_text(text: str) -> object:
    return json.loads(_normalize_json_numbers(text), parse_int=RawJsonInteger)


def strict_int_field(value: object) -> int | None:
    if not isinstance(value, RawJsonInteger):
        return None
    raw = value.raw
    if len(raw) > 10 or STRICT_INTEGER_RE.fullmatch(raw) is None:
        return None
    try:
        number = int(raw)
    except ValueError:
        return None
    if number < INT_MIN or number > INT_MAX:
        return None
    return number


def shorten_for_message(value: str) -> str:
    if len(value) <= MAX_MESSAGE_CHARS:
        return value
    return value[:MAX_MESSAGE_CHARS] + "…"


def is_ignored_name(name: str) -> bool:
    if not name or name in (".", ".."):
        return False
    if name.startswith("."):
        return True
    return name.lower() in IGNORED_NAMES


def is_ignored_path(path: str) -> bool:
    return bool(path) and any(is_ignored_name(part) for part in path.split("/"))


def is_optional_root_file(path: str) -> bool:
    return "/" not in path and OPTIONAL_ROOT_FILE_RE.fullmatch(path) is not None
FORBIDDEN_TEXT_CATEGORIES = frozenset({"Cc", "Zl", "Zp", "Cs"})


def contains_forbidden_text_character(value: str) -> bool:
    return any(unicodedata.category(ch) in FORBIDDEN_TEXT_CATEGORIES for ch in value)


def json_exceeds_max_depth(text: str) -> bool:
    depth = 0
    in_string = False
    escaped = False
    for ch in text:
        if in_string:
            if escaped:
                escaped = False
            elif ch == "\\":
                escaped = True
            elif ch == '"':
                in_string = False
            continue
        if ch == '"':
            in_string = True
        elif ch in "[{":
            depth += 1
            if depth > MAX_JSON_DEPTH:
                return True
        elif ch in "]}":
            if depth > 0:
                depth -= 1
    return False


def check_text_field(
    reporter: Reporter,
    key: str,
    value: object,
    *,
    missing_message: str | None = None,
) -> str | None:
    path = PACK_JSON
    if not isinstance(value, str):
        reporter.check(
            False,
            "pack.json",
            path,
            missing_message or f"{key} is missing or empty.",
            f'add a non-empty string "{key}" to pack.json.',
        )
        return None
    cleaned = value.strip()
    if cleaned == "":
        reporter.check(
            False,
            "pack.json",
            path,
            missing_message or f"{key} is missing or empty.",
            f'add a non-empty string "{key}" to pack.json.',
        )
        return None
    text_ok = True
    if contains_forbidden_text_character(value):
        reporter.check(
            False,
            "pack.json",
            path,
            f"{key} contains a line break or control character.",
            f'write "{key}" on one line without tabs or other control characters.',
        )
        text_ok = False
    if len(cleaned) > MAX_TEXT_CHARS:
        reporter.check(
            False,
            "pack.json",
            path,
            f"{key} has {len(cleaned)} characters; the maximum is {MAX_TEXT_CHARS}.",
            f'shorten "{key}" to at most {MAX_TEXT_CHARS} characters.',
        )
        text_ok = False
    if not text_ok:
        return None
    reporter.check(True, "pack.json", path, f"{key} is {cleaned!r}.")
    return cleaned


def large_weather_paths() -> List[str]:
    return [
        f"{LARGE_WEATHER_DIR}/{condition}_{variant}.png"
        for condition in CONDITIONS
        for variant in ("day", "night")
    ]


def required_files(
    version: int = PACK_VERSION,
    large_weather_size: int | None = None,
) -> Dict[str, int]:
    """Relative path -> expected edge length in pixels."""
    files: Dict[str, int] = {PACK_JSON: 0}
    for condition in CONDITIONS:
        files[f"weather/{condition}_day.png"] = WEATHER_SIZE
        files[f"weather/{condition}_night.png"] = WEATHER_SIZE
    for name in METRIC_NAMES:
        files[f"metric/{name}.png"] = METRIC_SIZE
    if (
        version == PACK_VERSION_LARGE
        and large_weather_size is not None
        and LARGE_WEATHER_MIN_SIZE <= large_weather_size <= LARGE_WEATHER_MAX_SIZE
    ):
        for path in large_weather_paths():
            files[path] = large_weather_size
    return files


def is_allowed_path(
    path: str,
    version: int,
    large_weather_size: int | None,
    version_readable: bool = True,
) -> bool:
    if path == PACK_JSON or is_optional_root_file(path):
        return True
    if path in required_files(version, large_weather_size):
        return True
    if version == PACK_VERSION_LARGE and path in large_weather_paths():
        return True
    if not version_readable and path.startswith(LARGE_WEATHER_DIR + "/"):
        return True
    return False


def detect_pack_shape(folder: Path) -> Tuple[int, int | None, bool]:
    """Read version, largeWeatherSize and readability from pack.json silently."""
    try:
        path = folder / PACK_JSON
        if path.stat().st_size > MAX_TEXT_BYTES:
            return PACK_VERSION, None, False
        data = path.read_bytes()
        raw = data[len(UTF8_BOM):] if data.startswith(UTF8_BOM) else data
        text = raw.decode("utf-8")
        if json_exceeds_max_depth(text):
            return PACK_VERSION, None, False
        parsed = parse_pack_json_text(text)
    except Exception:
        return PACK_VERSION, None, False
    if not isinstance(parsed, dict):
        return PACK_VERSION, None, False
    version = strict_int_field(parsed.get("version"))
    if version not in (PACK_VERSION, PACK_VERSION_LARGE):
        return PACK_VERSION, None, False
    if version != PACK_VERSION_LARGE:
        return PACK_VERSION, None, True
    size = strict_int_field(parsed.get("largeWeatherSize"))
    if size is not None and LARGE_WEATHER_MIN_SIZE <= size <= LARGE_WEATHER_MAX_SIZE:
        return PACK_VERSION_LARGE, size, True
    return PACK_VERSION_LARGE, None, True


class Reporter:
    def __init__(self) -> None:
        self.failures = 0
        self.checks = 0

    def check(
        self,
        ok: bool,
        rule: str,
        path: str,
        message: str,
        fix: str | None = None,
    ) -> None:
        self.checks += 1
        if ok:
            print(f"PASS [{rule}] {shorten_for_message(path)}: {message}")
            return
        self.failures += 1
        suffix = f" Fix: {fix}" if fix else ""
        print(f"FAIL [{rule}] {shorten_for_message(path)}: {message}{suffix}")


def rel(path: Path, root: Path) -> str:
    return path.relative_to(root).as_posix()


def list_files(root: Path) -> List[str]:
    files: List[str] = []
    for current, dirs, names in os.walk(root):
        dirs[:] = sorted(d for d in dirs if not is_ignored_name(d))
        for name in sorted(names):
            if is_ignored_name(name):
                continue
            files.append((Path(current) / name).relative_to(root).as_posix())
    return sorted(files)


def png_chunk_problem(data: bytes) -> str | None:
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    pos = 8
    saw_ihdr = False
    saw_iend = False
    idat_bytes = 0
    while pos + 12 <= len(data):
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        if pos + 12 + length > len(data):
            return "PNG chunk data is truncated."
        chunk_type = data[pos + 4:pos + 8]
        if chunk_type == b"IHDR":
            saw_ihdr = True
        elif chunk_type == b"IDAT":
            idat_bytes += length
        elif chunk_type == b"IEND":
            saw_iend = True
            break
        pos += 12 + length
    if not saw_ihdr or not saw_iend or idat_bytes == 0:
        return "PNG is missing IHDR, IDAT or IEND chunks."
    return None


def folder_depth_exceeded(root: Path) -> bool:
    for current, dirs, _ in os.walk(root):
        dirs[:] = sorted(d for d in dirs if not is_ignored_name(d))
        depth = len(Path(current).relative_to(root).parts)
        if depth > MAX_FOLDER_DEPTH:
            return True
    return False


def damaged_png_chunk(data: bytes) -> str | None:
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    pos = 8
    while pos + 12 <= len(data):
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        if pos + 12 + length > len(data):
            return None
        chunk_type = data[pos + 4:pos + 8]
        stored = struct.unpack(">I", data[pos + 8 + length:pos + 12 + length])[0]
        actual = zlib.crc32(data[pos + 4:pos + 8 + length]) & 0xFFFFFFFF
        if actual != stored:
            return chunk_type.decode("ascii", errors="replace")
        pos += 12 + length
        if chunk_type == b"IEND":
            break
    return None


def read_ihdr(data: bytes) -> Tuple[int, int, int, int, int] | None:
    """Returns (width, height, bit_depth, colour_type, interlace) or None."""
    if len(data) < 33:
        return None
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        return None
    length, chunk = struct.unpack(">I4s", data[8:16])
    if chunk != b"IHDR" or length != 13:
        return None
    width, height, bit_depth, colour_type, compression, filter_method, interlace = (
        struct.unpack(">IIBBBBB", data[16:29])
    )
    if compression != 0 or filter_method != 0:
        return None
    return width, height, bit_depth, colour_type, interlace


def validate_pack_json(reporter: Reporter, data: bytes | None) -> None:
    path = PACK_JSON
    if data is None:
        return
    if len(data) > MAX_TEXT_BYTES:
        reporter.check(
            False,
            "pack.json",
            path,
            "pack.json is larger than the limit of 65536 bytes (64 KB).",
            "shorten pack.json to a small JSON object with the keys format, "
            "version, name, author and license, plus largeWeatherSize for version 2.",
        )
        return
    raw_bytes = data[len(UTF8_BOM):] if data.startswith(UTF8_BOM) else data
    try:
        text = raw_bytes.decode("utf-8")
    except UnicodeDecodeError:
        reporter.check(
            False,
            "pack.json",
            path,
            "pack.json is not valid UTF-8 JSON.",
            "write pack.json as a UTF-8 JSON object with the keys format, "
            "version, name, author and license, plus largeWeatherSize for version 2.",
        )
        return
    if json_exceeds_max_depth(text):
        reporter.check(
            False,
            "pack.json",
            path,
            f"pack.json is nested too deeply (more than {MAX_JSON_DEPTH} levels).",
            "keep pack.json flat with only the keys format, version, name, author and license, "
            "plus largeWeatherSize for version 2.",
        )
        return
    try:
        parsed = parse_pack_json_text(text)
    except json.JSONDecodeError as error:
        reporter.check(
            False,
            "pack.json",
            path,
            f"pack.json is not valid JSON (line {error.lineno}, column {error.colno}).",
            "check the usual causes: a comma after the last entry, a missing "
            "quotation mark, or a comment. A valid pack.json needs its keys in "
            "double quotes.",
        )
        return
    except ValueError:
        reporter.check(
            False,
            "pack.json",
            path,
            "pack.json is not valid JSON.",
            "check the usual causes: a comma after the last entry, a missing "
            "quotation mark, or a comment, and keep numbers in the usual range.",
        )
        return
    except RecursionError:
        reporter.check(
            False,
            "pack.json",
            path,
            f"pack.json is nested too deeply (more than {MAX_JSON_DEPTH} levels).",
            "keep pack.json flat with only the keys format, version, name, author and license, "
            "plus largeWeatherSize for version 2.",
        )
        return
    if not isinstance(parsed, dict):
        reporter.check(
            False,
            "pack.json",
            path,
            "pack.json must contain a JSON object at the top level.",
            "use { \"format\": \"bitweather-iconpack\", \"version\": 1, "
            "\"name\": \"...\", \"author\": \"...\", \"license\": \"MIT\" }.",
        )
        return

    format_value = parsed.get("format")
    reporter.check(
        format_value == PACK_FORMAT,
        "pack.json",
        path,
        "format is " + repr(shorten_for_message(str(format_value))) +
        f" (expected {PACK_FORMAT!r})."
        if format_value != PACK_FORMAT
        else f"format is {PACK_FORMAT!r}.",
        'set "format" to "bitweather-iconpack".',
    )

    version = strict_int_field(parsed.get("version"))
    version_ok = version in (PACK_VERSION, PACK_VERSION_LARGE)
    if version_ok:
        version_message = f"version is {version}."
    elif version is None:
        version_message = "version is missing or not an integer."
    else:
        version_message = (
            f"version is {shorten_for_message(str(version))} "
            "(expected integer 1 or 2)."
        )
    reporter.check(
        version_ok,
        "pack.json",
        path,
        version_message,
        'set "version" to the integer 1 (not a string), or 2 for a pack '
        "with larger weather icons.",
    )

    if version_ok and version == PACK_VERSION_LARGE:
        large = strict_int_field(parsed.get("largeWeatherSize"))
        if large is None:
            reporter.check(
                False,
                "pack.json",
                path,
                "largeWeatherSize is missing or not an integer.",
                'for version 2 add "largeWeatherSize" as an integer from 20 to 32, '
                "for example 23; a pack without larger weather icons uses version 1.",
            )
        elif not (LARGE_WEATHER_MIN_SIZE <= large <= LARGE_WEATHER_MAX_SIZE):
            reporter.check(
                False,
                "pack.json",
                path,
                f"largeWeatherSize is {large} (expected an integer from 20 to 32).",
                'set "largeWeatherSize" to the edge length of the square PNGs in '
                "weather-large/, from 20 to 32.",
            )
        else:
            reporter.check(
                True,
                "pack.json",
                path,
                f"largeWeatherSize is {large}.",
            )

    for key in ("name", "author"):
        check_text_field(reporter, key, parsed.get(key))

    license_missing = "license is missing or empty; every icon pack must declare an SPDX licence id."
    license_clean = check_text_field(
        reporter,
        "license",
        parsed.get("license"),
        missing_message=license_missing,
    )
    if license_clean is not None:
        license_ok = SPDX_ID_RE.match(license_clean) is not None
        if license_ok:
            reporter.check(
                True,
                "pack.json",
                path,
                f"license is {repr(shorten_for_message(license_clean))}.",
            )
        else:
            reporter.check(
                False,
                "pack.json",
                path,
                "license " + repr(shorten_for_message(license_clean)) +
                " is not a single SPDX identifier.",
                'use one SPDX id without spaces, for example "GPL-3.0-or-later", '
                '"MIT" or "CC-BY-4.0".',
            )


def validate_png_file(
    reporter: Reporter,
    relative_path: str,
    data: bytes,
    expected_size: int,
) -> None:
    if not validate_file_size(reporter, relative_path, data):
        return

    ihdr = read_ihdr(data)
    if ihdr is None:
        reporter.check(
            False,
            "format",
            relative_path,
            "file is not a valid PNG with a readable IHDR header.",
            "export it as an 8-bit RGBA, non-interlaced PNG.",
        )
        return

    width, height, bit_depth, colour_type, interlace = ihdr
    format_ok = bit_depth == 8 and colour_type == 6 and interlace == 0
    if format_ok:
        format_message = "8-bit RGBA PNG, non-interlaced."
    else:
        format_message = (
            f"PNG header has bit depth {bit_depth}, colour type {colour_type} "
            f"and interlace {interlace}; an icon pack requires 8-bit RGBA "
            "(colour type 6) and non-interlaced."
        )
    reporter.check(
        format_ok,
        "format",
        relative_path,
        format_message,
        "export as an 8-bit RGBA PNG with transparency and disable "
        "interlacing.",
    )

    size_ok = width == expected_size and height == expected_size
    reporter.check(
        size_ok,
        "dimensions",
        relative_path,
        f"image is {width}x{height}, expected exactly {expected_size}x{expected_size}."
        if not size_ok
        else f"image is exactly {expected_size}x{expected_size}.",
        f"resize/export the image at exactly {expected_size}x{expected_size} pixels.",
    )

    damaged_chunk = damaged_png_chunk(data)
    if damaged_chunk is not None:
        reporter.check(
            False,
            "crc",
            relative_path,
            f"PNG chunk {damaged_chunk} has a damaged CRC checksum.",
            "re-export the PNG from your editor; the file is damaged.",
        )
        return

    chunk_problem = png_chunk_problem(data)
    if chunk_problem is not None:
        reporter.check(
            False,
            "format",
            relative_path,
            chunk_problem,
            "save the picture again in the drawing program and export it as PNG.",
        )
        return

    from io import BytesIO

    try:
        with Image.open(BytesIO(data)) as image:
            image.load()
            if image.format != "PNG":
                reporter.check(
                    False,
                    "format",
                    relative_path,
                    f"image data is {image.format}, not PNG.",
                    "export the icon as PNG.",
                )
                return
            if image.mode != "RGBA":
                reporter.check(
                    False,
                    "format",
                    relative_path,
                    f"decoded mode is {image.mode}, not RGBA.",
                    "export as RGBA (red, green, blue, alpha) rather than "
                    "palette, RGB or greyscale.",
                )
                # Without RGBA there is no usable alpha channel to check.
                rgba_bytes = b""
                image_width = width
            else:
                rgba_bytes = image.tobytes()
                image_width = image.width
    except (UnidentifiedImageError, OSError, ValueError) as error:
        reporter.check(
            False,
            "format",
            relative_path,
            f"Pillow cannot decode this PNG ({error}).",
            "re-export the icon as a standard 8-bit RGBA PNG.",
        )
        return

    if not rgba_bytes:
        return

    semi_transparent_count = 0
    opaque_pixel_count = 0
    first_bad_alpha: Tuple[int, int, int] | None = None
    opaque_colours = set()
    for index in range(0, len(rgba_bytes), 4):
        r, g, b, a = rgba_bytes[index:index + 4]
        if a not in (0, 255):
            if first_bad_alpha is None:
                pixel_index = index // 4
                first_bad_alpha = (pixel_index % image_width, pixel_index // image_width, a)
            semi_transparent_count += 1
        elif a == 255:
            opaque_pixel_count += 1
            opaque_colours.add((r, g, b))

    if first_bad_alpha is not None:
        x, y, alpha = first_bad_alpha
        reporter.check(
            False,
            "alpha",
            relative_path,
            f"has {semi_transparent_count} semi-transparent pixel(s), first at "
            f"({x}, {y}) with alpha {alpha}; alpha must be only 0 or 255 "
            "(no anti-aliasing).",
            "disable anti-aliasing in the editor, remove soft shadows/glow, "
            "and re-export with hard 0/255 alpha edges.",
        )
    else:
        reporter.check(
            True,
            "alpha",
            relative_path,
            "alpha is hard 0 or 255 everywhere (no anti-aliasing).",
        )

    if semi_transparent_count == 0 and opaque_pixel_count == 0:
        reporter.check(
            False,
            "visible",
            relative_path,
            "image is completely transparent; it has no visible pixels.",
            "draw the icon with at least one opaque pixel (alpha 255).",
        )
    else:
        reporter.check(True, "visible", relative_path, "has visible pixels.")

    colour_count = len(opaque_colours)
    colours_ok = colour_count <= MAX_COLOURS
    reporter.check(
        colours_ok,
        "colours",
        relative_path,
        f"uses {colour_count} distinct opaque colour(s) (maximum {MAX_COLOURS})."
        if colours_ok
        else f"uses {colour_count} distinct opaque colours, more than the "
        f"maximum of {MAX_COLOURS}.",
        f"reduce the palette to at most {MAX_COLOURS} colours (for example by "
        "quantising manually or recolouring) and re-export.",
    )


def validate_file_size(reporter: Reporter, path: str, data: bytes) -> bool:
    if len(data) >= MAX_FILE_BYTES:
        reporter.check(
            False,
            "file-size",
            path,
            f"file is {len(data)} bytes, which is not under 4 KB (4096 bytes).",
            "reduce the palette/details or re-export the PNG without extra "
            "metadata so the file is at most 4095 bytes.",
        )
        return False
    reporter.check(
        True,
        "file-size",
        path,
        f"{len(data)} bytes (under 4096).",
    )
    return True


def validate_folder(folder: Path) -> int:
    reporter = Reporter()

    if not folder.exists():
        reporter.check(
            False,
            "folder",
            str(folder),
            "folder does not exist.",
            "pass the path to an icon pack folder, for example "
            "app/src/main/assets/iconpack.",
        )
        print("FAIL")
        return 1
    if not folder.is_dir():
        reporter.check(
            False,
            "folder",
            str(folder),
            "path is a file, not a folder.",
            "pass the path to an icon pack folder, not an individual file.",
        )
        print("FAIL")
        return 1

    reporter.check(
        True,
        "folder",
        ".",
        "folder exists and is readable as a directory.",
    )

    if not (folder / PACK_JSON).is_file():
        reporter.check(
            False,
            "folder",
            ".",
            "This folder has no pack.json. Choose the folder that contains "
            "pack.json directly.",
        )
        print("FAIL")
        return 1

    if folder_depth_exceeded(folder):
        reporter.check(
            False,
            "folder",
            ".",
            f"folder nesting is too deep (limit {MAX_FOLDER_DEPTH} levels).",
            "keep files in the pack root or at most 8 folders deep; normally "
            "pack.json, weather/ and metric/ are at the top.",
        )
        print("FAIL")
        return 1

    try:
        actual_files = list_files(folder)
    except OSError as error:
        reporter.check(
            False,
            "folder",
            ".",
            f"cannot list folder contents ({error}).",
            "check the folder permissions and run the validator again.",
        )
        print("FAIL")
        return 1

    if len(actual_files) > MAX_FILES:
        reporter.check(
            False,
            "files",
            ".",
            f"folder contains {len(actual_files)} files; an icon pack may have "
            f"at most {MAX_FILES} files.",
            "remove extra files; an icon pack needs pack.json and 39 PNGs, or 65 "
            "with weather-large/ in version 2, plus optional readme and licence files.",
        )
        print("FAIL")
        return 1

    version, large_weather_size, version_readable = detect_pack_shape(folder)
    required = required_files(version, large_weather_size)

    # pack.json content first, so its problem is not hidden behind file issues
    pack_data = None
    if PACK_JSON in actual_files:
        try:
            size = (folder / PACK_JSON).stat().st_size
            if size > MAX_TEXT_BYTES:
                reporter.check(
                    False,
                    "pack.json",
                    PACK_JSON,
                    "pack.json is larger than the limit of 65536 bytes (64 KB).",
                    "shorten pack.json to a small JSON object with the keys format, "
                    "version, name, author and license, plus largeWeatherSize for version 2.",
                )
            else:
                with (folder / PACK_JSON).open("rb") as handle:
                    pack_data = handle.read(MAX_TEXT_BYTES + 1)
        except OSError as error:
            reporter.check(
                False,
                "pack.json",
                PACK_JSON,
                f"cannot read pack.json ({error}).",
                "make sure the file is readable and try again.",
            )
        else:
            if pack_data is not None:
                validate_pack_json(reporter, pack_data)

    extra = [
        path for path in actual_files
        if not is_allowed_path(path, version, large_weather_size, version_readable)
    ]
    for path in extra:
        reporter.check(
            False,
            "files",
            path,
            "unexpected file in icon pack.",
            "remove it; an icon pack may contain only pack.json, the required "
            "weather/ and metric/ PNGs, optional weather-large/ PNGs in version 2, "
            "and optional README/LICENSE files (pure data, no code or extra assets).",
        )
    if not extra:
        reporter.check(
            True,
            "files",
            ".",
            "no unexpected files (only pack.json, required PNGs and optional README/LICENSE).",
        )

    missing = [path for path in required if path not in actual_files]
    for path in missing:
        reporter.check(
            False,
            "files",
            path,
            "required file is missing.",
            f"add {path} in the required format."
            + (
                ""
                if required[path] == 0
                else f" It must be {required[path]}x{required[path]} RGBA PNG with hard alpha."
            ),
        )
    if not missing:
        reporter.check(
            True,
            "files",
            ".",
            "all required files are present.",
        )

    for path in actual_files:
        if not is_optional_root_file(path):
            continue
        try:
            size = (folder / path).stat().st_size
        except OSError as error:
            reporter.check(
                False,
                "file-size",
                path,
                f"cannot read file ({error}).",
                "make sure the file is readable and try again.",
            )
            continue
        if size > MAX_TEXT_BYTES:
            reporter.check(
                False,
                "file-size",
                path,
                "file is larger than the limit of 65536 bytes (64 KB).",
                "shorten it or remove it; a readme or licence file only needs "
                "the short text.",
            )
        else:
            reporter.check(True, "file-size", path, f"{size} bytes (at most 65536).")

    # Every present required PNG is checked even if other files are missing.
    for path, size in sorted(required.items()):
        if path == PACK_JSON or path not in actual_files:
            continue
        try:
            file_path = folder / path
            file_size = file_path.stat().st_size
            if file_size >= MAX_FILE_BYTES:
                reporter.check(
                    False,
                    "file-size",
                    path,
                    f"file is {file_size} bytes, which is not under 4 KB (4096 bytes).",
                    "reduce the palette/details or re-export the PNG without extra "
                    "metadata so the file is at most 4095 bytes.",
                )
                continue
            with file_path.open("rb") as handle:
                data = handle.read(MAX_FILE_BYTES)
        except OSError as error:
            reporter.check(
                False,
                "file-size",
                path,
                f"cannot read file ({error}).",
                "make sure the file is readable and try again.",
            )
            continue
        validate_png_file(reporter, path, data, size)

    if reporter.failures == 0:
        print("PASS")
        return 0
    print(f"FAIL ({reporter.failures} rule check(s) failed)")
    return 1


def main(argv: Iterable[str]) -> int:
    args = list(argv)
    if len(args) != 2:
        print("FAIL [usage] arguments: expected exactly one folder path.")
        print("Fix: run `python scripts/validate_iconpack.py <folder>`.")
        print("FAIL")
        return 2
    return validate_folder(Path(args[1]))


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
