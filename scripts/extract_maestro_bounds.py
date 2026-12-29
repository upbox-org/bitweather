#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Extract screenshot crop bounds from Maestro's saved screen hierarchies.

Each golden screenshot in the Maestro flows is preceded by an optional failing
assertion whose impossible text is `BOUNDS_<screenshot>_NOT_PRESENT`. Maestro
saves that failure's screen hierarchy JSON in
`<test-output-dir>/.../screen-hierarchy/step-NNN-*.json` without failing the
flow. This script maps the marker from commands.json to the saved hierarchy and
writes `out/maestro/bounds/<screenshot>.json`:
  * widget screenshots: the absolute bounds of the `widget_root` node from the
    UI hierarchy (plus the tap-zone rects used by test_visual_checks.py);
  * app screenshots: the app area excluding the status bar and navigation bar,
    derived from the system hierarchy nodes (not fixed coordinates).

Usage:
  extract_maestro_bounds.py --artifact-dir DIR --out-dir DIR
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

PACKAGE = "org.upbox.weatherwidget"
PREFIX = "BOUNDS_"
SUFFIX = "_NOT_PRESENT"
BREEZY_PREFIX = "BREEZY_"
BREEZY_DAY_SEP = "_DAY_"
ELEMENT_KEYS = ["tap_weather_top_d"] + [f"tap_forecast_d{i}" for i in range(5)]
RECT_RE = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def stable_name(name: str) -> str:
    stem = name[:-4] if name.endswith(".png") else name
    return "".join(ch if ch.isalnum() or ch in "._-" else "_" for ch in stem)


def parse_rect(value: str | None) -> list[int] | None:
    if not value:
        return None
    match = RECT_RE.match(value)
    return [int(v) for v in match.groups()] if match else None


def iter_nodes(node: dict):
    yield node
    for child in node.get("children", []) or []:
        yield from iter_nodes(child)


def hierarchy_bounds(hierarchy: dict) -> tuple[str, list[int], dict[str, list[int]]]:
    nodes = list(iter_nodes(hierarchy))
    rects = [
        rect
        for node in nodes
        if (rect := parse_rect(node.get("attributes", {}).get("bounds"))) is not None
    ]
    if not rects:
        raise ValueError("hierarchy has no bounds")
    screen_w = max(rect[2] for rect in rects)
    screen_h = max(rect[3] for rect in rects)

    widget = None
    for node in nodes:
        attrs = node.get("attributes", {})
        rid = attrs.get("resource-id", "")
        if rid == f"{PACKAGE}:id/widget_root" or rid.endswith(":id/widget_root"):
            rect = parse_rect(attrs.get("bounds"))
            if rect and rect[2] > rect[0] and rect[3] > rect[1]:
                widget = (node, rect)
                break
    if widget is not None:
        widget_node, rect = widget
        elements: dict[str, list[int]] = {}
        for node in iter_nodes(widget_node):
            attrs = node.get("attributes", {})
            rid = attrs.get("resource-id", "")
            for key in ELEMENT_KEYS:
                if key in elements:
                    continue
                if rid == f"{PACKAGE}:id/{key}" or rid.endswith(f":id/{key}"):
                    node_rect = parse_rect(attrs.get("bounds"))
                    if node_rect and node_rect[2] > node_rect[0] and node_rect[3] > node_rect[1]:
                        elements[key] = node_rect
        return "widget", rect, elements

    status_bottom = 0
    for node in nodes:
        attrs = node.get("attributes", {})
        rid = attrs.get("resource-id", "")
        if rid in (
            "com.android.systemui:id/status_bar",
            "com.android.systemui:id/status_bar_container",
        ):
            rect = parse_rect(attrs.get("bounds"))
            if rect and rect[1] == 0 and rect[3] < screen_h // 3:
                status_bottom = max(status_bottom, rect[3])
    nav_top = screen_h
    nav_background = None
    for node in nodes:
        attrs = node.get("attributes", {})
        rid = attrs.get("resource-id", "")
        if rid == "android:id/navigationBarBackground":
            rect = parse_rect(attrs.get("bounds"))
            if rect and rect[3] >= screen_h and rect[1] > 0:
                nav_background = rect
                break
    if nav_background is not None:
        nav_top = nav_background[1]
    else:
        candidates = []
        for node in nodes:
            rect = parse_rect(node.get("attributes", {}).get("bounds"))
            if rect is None:
                continue
            top, bottom = rect[1], rect[3]
            if (
                rect[0] == 0
                and rect[2] == screen_w
                and bottom == screen_h
                and top >= int(screen_h * 0.7)
                and (bottom - top) <= int(screen_h * 0.2)
            ):
                candidates.append(top)
        if candidates:
            nav_top = min(candidates)
    if not (0 <= status_bottom < nav_top <= screen_h):
        raise ValueError(
            f"invalid app area status_bottom={status_bottom} nav_top={nav_top} screen={screen_w}x{screen_h}"
        )
    return "settings", [0, status_bottom, screen_w, nav_top], {}


def hierarchy_artifact(entry: dict, commands_path: Path) -> Path | None:
    metadata = entry.get("metadata", {})
    for artifact in metadata.get("artifacts", []) or []:
        if artifact.get("type") == "SCREEN_HIERARCHY" and artifact.get("path"):
            candidate = commands_path.parent / artifact["path"]
            if candidate.is_file():
                return candidate
    seq = metadata.get("sequenceNumber")
    hierarchy_dir = commands_path.parent / "screen-hierarchy"
    if isinstance(seq, int):
        for number in (seq + 1, seq):
            candidates = sorted(hierarchy_dir.glob(f"step-{number:03d}-*.json"))
            if not candidates:
                pattern = re.compile(rf"^step-0*{number}-")
                candidates = sorted(
                    path
                    for path in hierarchy_dir.glob("step-*.json")
                    if pattern.match(path.name)
                )
            if candidates:
                return candidates[0]
    return None


def breezy_selected_evidence(
    hierarchy: dict, name: str, day: int, log_dir: Path
) -> tuple[bool, list[str], list[str]]:
    selected_texts: list[str] = []
    matched: list[str] = []

    def walk(node: dict) -> None:
        attrs = node.get("attributes", {})
        if attrs.get("selected") == "true":
            texts: list[str] = []
            stack = [node]
            while stack:
                current = stack.pop(0)
                current_attrs = current.get("attributes", {})
                for key in ("text", "accessibilityText", "content-desc", "hintText"):
                    value = (current_attrs.get(key) or "").strip()
                    if value:
                        texts.append(value)
                stack.extend(current.get("children", []) or [])
            joined = " | ".join(texts) if texts else "(no text)"
            selected_texts.append(joined)
            if re.search(rf"(?<!\d){day}(?!\d)", joined):
                matched.append(joined)
        for child in node.get("children", []) or []:
            walk(child)

    walk(hierarchy)
    log_dir.mkdir(parents=True, exist_ok=True)
    lines = [
        "# Breezy selected day assertion (Maestro screen hierarchy)",
        f"name: {name}",
        f"expected day number: {day}",
        f"selected items: {selected_texts}",
        f"matched: {matched}",
        (
            "PASS: selected date in Breezy contains expected day number"
            if matched
            else "FAIL: selected date in Breezy did not match expected day number"
        ),
    ]
    (log_dir / f"widget_taps_breezy_{stable_name(name)}.txt").write_text(
        "\n".join(lines) + "\n", encoding="utf-8"
    )
    return bool(matched), selected_texts, matched


def extract(artifact_dir: Path, out_dir: Path, log_dir: Path) -> int:
    command_files = sorted(
        artifact_dir.rglob("commands.json"), key=lambda path: path.stat().st_mtime
    )
    if not command_files:
        print(f"FAIL: no commands.json under {artifact_dir}")
        return 1
    commands_path = command_files[-1]
    commands = json.loads(commands_path.read_text(encoding="utf-8"))
    found = 0
    breezy_found = 0
    failures = 0
    for entry in commands:
        command = entry.get("command", {})
        assert_command = command.get("assertConditionCommand")
        if not assert_command:
            continue
        visible = assert_command.get("condition", {}).get("visible") or {}
        text = visible.get("textRegex") or ""
        is_bounds = text.startswith(PREFIX) and text.endswith(SUFFIX)
        is_breezy = (
            text.startswith(BREEZY_PREFIX)
            and text.endswith(SUFFIX)
            and BREEZY_DAY_SEP in text
        )
        if not is_bounds and not is_breezy:
            continue
        candidate = hierarchy_artifact(entry, commands_path)
        if candidate is None:
            print(
                f"FAIL: missing hierarchy artifact for marker {text} "
                f"(sequence {entry.get('metadata', {}).get('sequenceNumber')})"
            )
            failures += 1
            continue
        try:
            hierarchy = json.loads(candidate.read_text(encoding="utf-8"))
            if is_bounds:
                screenshot = text[len(PREFIX):-len(SUFFIX)]
                kind, rect, elements = hierarchy_bounds(hierarchy)
                data = {
                    "kind": kind,
                    "rect": rect,
                    "elements": elements,
                    "hierarchy": str(candidate.relative_to(artifact_dir)),
                }
                out_dir.mkdir(parents=True, exist_ok=True)
                path = out_dir / f"{stable_name(screenshot)}.json"
                path.write_text(
                    json.dumps(data, indent=2, sort_keys=True) + "\n",
                    encoding="utf-8",
                )
                print(
                    f"EXTRACT: {screenshot} ({kind} rect {rect}) from {candidate.name}"
                )
                found += 1
            else:
                body = text[len(BREEZY_PREFIX):-len(SUFFIX)]
                name, day_text = body.rsplit(BREEZY_DAY_SEP, 1)
                day = int(day_text)
                ok, selected, matched = breezy_selected_evidence(
                    hierarchy, name, day, log_dir
                )
                (log_dir / f"widget_taps_breezy_{stable_name(name)}.json").write_text(
                    candidate.read_text(encoding="utf-8"), encoding="utf-8"
                )
                print(
                    f"BREEZY: {name} expected day {day} selected={selected} "
                    f"{'PASS' if ok else 'FAIL'}"
                )
                if not ok:
                    failures += 1
                else:
                    breezy_found += 1
        except Exception as exc:  # noqa: BLE001
            print(f"FAIL: could not parse hierarchy for marker {text}: {exc}")
            failures += 1
    if failures:
        print(f"FAIL: {failures} extraction failure(s)")
        return 1
    if found == 0 and breezy_found == 0:
        print(f"FAIL: no {PREFIX}...{SUFFIX} markers found in {commands_path}")
        return 1
    print(
        f"PASS: extracted bounds for {found} screenshot(s) and "
        f"checked {breezy_found} Breezy selected-day hierarchy(ies)"
    )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--artifact-dir", required=True)
    parser.add_argument("--out-dir", required=True)
    parser.add_argument("--log-dir", required=True)
    args = parser.parse_args()
    return extract(
        Path(args.artifact_dir), Path(args.out_dir), Path(args.log_dir)
    )


if __name__ == "__main__":
    sys.exit(main())
