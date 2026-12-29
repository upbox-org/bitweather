#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-tests for check_private_data.py with planted leaks and harmless neighbours."""

from __future__ import annotations

import shutil
import struct
import subprocess
import sys
import tempfile
import zlib
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "check_private_data.py"
LAT = "48" + "." + "98765"
LON = "9" + "." + "12345"
PUBLIC_LAT = "52.52437"
PUBLIC_LON = "13.41053"
WIN_HOME = "C:" + "\\" + "Users" + "\\" + "Name"
WIN_HARMLESS = "C:" + "\\" + "Program Files" + "\\" + "App"


def png_chunk(kind: bytes, payload: bytes) -> bytes:
    crc = zlib.crc32(kind + payload) & 0xFFFFFFFF
    return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", crc)


def png_with_chunk(kind: bytes, payload: bytes) -> bytes:
    return (
        b"\x89PNG\r\n\x1a\n"
        + png_chunk(kind, payload)
        + png_chunk(b"IEND", b"")
    )


def ztxt_png(text: str) -> bytes:
    payload = b"Comment\0\0" + zlib.compress(text.encode("utf-8"))
    return png_with_chunk(b"zTXt", payload)


def itxt_png(text: str) -> bytes:
    payload = b"Comment\0" + bytes((1, 0)) + b"en\0\0" + zlib.compress(text.encode("utf-8"))
    return png_with_chunk(b"iTXt", payload)


def run_repo(files: dict[str, bytes]) -> tuple[int, str]:
    with tempfile.TemporaryDirectory(prefix="bitweather-private-test-") as tmp:
        repo = Path(tmp)
        (repo / "scripts").mkdir()
        shutil.copy2(SCRIPT, repo / "scripts" / "check_private_data.py")
        tracked = []
        for relative, data in files.items():
            path = repo / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            tracked.append(relative)
        subprocess.run(["git", "-C", str(repo), "init", "-q"], check=True)
        subprocess.run(["git", "-C", str(repo), "add", "--", *tracked], check=True)
        proc = subprocess.run(
            [sys.executable, str(repo / "scripts" / "check_private_data.py")],
            capture_output=True,
            text=True,
            check=False,
        )
        return proc.returncode, proc.stdout + proc.stderr


def main() -> int:
    secret_name = "KEY" + "STORE_" + "PASSWORD"
    secret_line = secret_name + "=" + "s3cretValue123"
    suffix_line = "BITWEATHER_" + "KEY" + "STORE_" + "PASSWORD" + ": ${{ secrets.TOKEN }}"
    cases: list[tuple[str, dict[str, bytes], int, str | None]] = [
        ("quoted JSON coordinate", {"data.json": f'{{"lat": "{LAT}", "lon": "{LON}"}}'.encode()}, 1, LAT),
        ("XML tag coordinate", {"data.xml": f"<location><latitude>{LAT}</latitude></location>".encode()}, 1, LAT),
        ("GPX attributes", {"track.gpx": f'<trkpt lat="{LAT}" lon="{LON}"></trkpt>'.encode()}, 1, LAT),
        ("direction suffix", {"place.txt": f"point {LAT} N, {LON} E".encode()}, 1, LAT),
        ("space separated pair", {"pair.txt": f"coordinates {LAT} {LON}".encode()}, 1, LAT),
        ("Windows home path", {"path.txt": f"save to {WIN_HOME}\\data".encode()}, 1, "Windows home path"),
        ("UTF-16 text", {"wide.txt": f"latitude: {LAT}".encode("utf-16")}, 1, LAT),
        ("PNG zTXt coordinate", {"meta.png": ztxt_png(f"lat: {LAT}")}, 1, LAT),
        ("PNG iTXt coordinate", {"meta2.png": itxt_png(f"lon: {LON}")}, 1, LON),
        ("secret assignment", {"config.txt": secret_line.encode()}, 1, f"secret assignment: {secret_name}"),
        (
            "secret assignment with dot in password",
            {"config.txt": ("KEY" + "_PASSWORD=" + "Ab.cd1234\n").encode()},
            1,
            "secret assignment: KEY_PASSWORD",
        ),
        (
            "secret assignment with dotted quoted token",
            {"config.txt": ("GH" + "_TOKEN: " + '"abc.def.ghi1234"\n').encode()},
            1,
            "secret assignment: GH_TOKEN",
        ),
        (
            "secret assignment with trailing dot",
            {"config.txt": ("KEY" + "_PASSWORD=" + "abcdef.\n").encode()},
            1,
            "secret assignment: KEY_PASSWORD",
        ),
        ("p12 keystore file", {"release.p12": b"not a real keystore"}, 1, "signing keystore material file"),
        ("pfx keystore file", {"release.pfx": b"not a real keystore"}, 1, "signing keystore material file"),
        ("keystore file", {"release.keystore": b"not a real keystore"}, 1, "signing keystore material file"),
        ("jks base64 file", {"release.jks.b64": b"bm90IGEga2V5"}, 1, "signing keystore material file"),
        (
            "harmless public coordinates in all forms",
            {
                "public.txt": (
                    f'{{"lat": "{PUBLIC_LAT}", "lon": "{PUBLIC_LON}"}}\n'
                    f"<latitude>{PUBLIC_LAT}</latitude>\n"
                    f'<trkpt lat="{PUBLIC_LAT}" lon="{PUBLIC_LON}">\n'
                    f"{PUBLIC_LAT} N, {PUBLIC_LON} E\n"
                    f"{PUBLIC_LAT} {PUBLIC_LON}\n"
                ).encode()
            },
            0,
            None,
        ),
        (
            "harmless versions sizes paths and placeholders",
            {
                "plain.txt": (
                    f'versionName = "0.9.0"\nversionCode = 12\nsize = 48.0 dp x 24.0 dp\n'
                    f"save to {WIN_HARMLESS}\\data\n{suffix_line}\n"
                    'WEATHER_TOKEN = re.compile("[A-Z]+_TOKEN")\n'
                    'GH_TOKEN = re.compile(r"abc.def")\n'
                ).encode()
            },
            0,
            None,
        ),
        (
            "harmless compressed PNG text",
            {
                "ok.png": png_with_chunk(b"tEXt", b"Comment\0made with app 0.9.0"),
                "ok-z.png": ztxt_png("version 0.9.0 size 48.0"),
                "ok-i.png": itxt_png(f"lat: {PUBLIC_LAT}"),
            },
            0,
            None,
        ),
    ]
    failed = 0
    for name, files, expected_rc, expected_text in cases:
        try:
            rc, output = run_repo(files)
            ok = rc == expected_rc and (expected_text is None or expected_text in output)
        except Exception as exc:
            rc, output, ok = -1, f"{type(exc).__name__}: {exc}", False
        if ok:
            print(f"PASS: {name}")
        else:
            failed += 1
            print(
                f"FAIL: {name}: expected rc {expected_rc} and {expected_text!r}, "
                f"got rc {rc}:\n{output}",
                file=sys.stderr,
            )
    if failed:
        print(f"FAIL: {failed} of {len(cases)} private-data self-tests failed", file=sys.stderr)
        return 1
    print(f"PASS: all {len(cases)} private-data self-tests passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
