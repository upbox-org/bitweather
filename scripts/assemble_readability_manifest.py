#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Assemble per-image readability metadata JSON files into one manifest.

The screenshot tests write one small JSON file per widget golden into the
metadata directory. This script combines them deterministically into
`readability_manifest.json` for the edge-based readability gate.

Usage:
  python3 scripts/assemble_readability_manifest.py METADATA_DIR OUTPUT_JSON
"""
from __future__ import annotations

import json
import sys
from pathlib import Path


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        raise SystemExit(f"usage: {argv[0]} <metadata-dir> <output-json>")
    src = Path(argv[1])
    out = Path(argv[2])
    images: dict[str, object] = {}
    if src.is_dir():
        for path in sorted(src.glob("*.json")):
            images[f"{path.stem}.png"] = json.loads(path.read_text(encoding="utf-8"))
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(
        json.dumps({"version": 1, "images": images}, separators=(",", ":"), sort_keys=True),
        encoding="utf-8",
    )
    print(f"wrote readability manifest: {len(images)} images -> {out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
