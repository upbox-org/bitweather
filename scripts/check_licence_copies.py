#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check that shipped licence assets are byte-identical to their repository copies."""

from __future__ import annotations

import json
import sys
from pathlib import Path, PurePosixPath

ROOT = Path(__file__).resolve().parent.parent
ASSET_ROOT = ROOT / "app" / "src" / "main" / "assets"
SHIPPED_LICENSES = ASSET_ROOT / "licenses"
SHIPPED_FONTS = ASSET_ROOT / "fonts"
REPO_LICENSES = ROOT / "licenses"


def main() -> int:
    pairs: list[tuple[Path, Path]] = [
        (ROOT / "LICENSE", SHIPPED_LICENSES / "GPL-3.0-or-later.txt"),
        (REPO_LICENSES / "Apache-2.0.txt", SHIPPED_LICENSES / "Apache-2.0.txt"),
        (
            REPO_LICENSES / "THIRD-PARTY-NOTICES.txt",
            SHIPPED_LICENSES / "THIRD-PARTY-NOTICES.txt",
        ),
    ]
    catalog = json.loads((ASSET_ROOT / "fonts.json").read_text(encoding="utf-8"))
    for font in catalog.get("fonts", []):
        license_file = font.get("licenseFile") if isinstance(font, dict) else None
        if not isinstance(license_file, str) or not license_file.strip():
            continue
        name = PurePosixPath(license_file).name
        pairs.append((REPO_LICENSES / name, ASSET_ROOT / license_file))

    failures: list[str] = []
    for source, shipped in pairs:
        source_rel = source.relative_to(ROOT)
        shipped_rel = shipped.relative_to(ROOT)
        if not source.is_file():
            failures.append(f"{source_rel} is missing")
        elif not shipped.is_file():
            failures.append(f"{shipped_rel} is missing")
        elif source.read_bytes() != shipped.read_bytes():
            failures.append(f"{shipped_rel} differs from {source_rel}")

    expected_license_files = {
        shipped for _source, shipped in pairs if shipped.parent == SHIPPED_LICENSES
    }
    for path in sorted(SHIPPED_LICENSES.glob("*")):
        if path.is_file() and path not in expected_license_files:
            failures.append(
                f"{path.relative_to(ROOT)} is shipped without a repository copy in licenses/"
            )

    expected_font_licenses = {
        shipped for _source, shipped in pairs if shipped.parent == SHIPPED_FONTS
    }
    for path in sorted(SHIPPED_FONTS.glob("*.txt")):
        if path.is_file() and path not in expected_font_licenses:
            failures.append(
                f"{path.relative_to(ROOT)} is shipped without an entry in fonts.json"
            )

    if failures:
        for failure in failures:
            print(f"FAIL: {failure}")
        return 1
    print(f"PASS: {len(pairs)} shipped licence files match their repository copies")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
