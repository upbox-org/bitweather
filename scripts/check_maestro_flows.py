#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Checks Maestro flows against layouts, ids, strings and the golden list without a device."""
from __future__ import annotations

import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAESTRO = ROOT / "maestro"
PACKAGE_ID = "org.upbox.weatherwidget:id/"
ALLOWED_SYSTEM_TEXTS = {
    "System",
    "Sprache.*Region|Language.*region|Languages.*input",
    "App-Sprachen|App languages",
    "Deutsch.*Deutschland.*",
    "English.*United States.*",
    "ADD TO HOME SCREEN|ZUM STARTBILDSCHIRM HINZUFÜGEN",
    "CREATE|ERSTELLEN|ALLOW",
    "Widget settings",
    "Widgets",
    "Search",
    "Add",
    "$MAESTRO_SYSTEM",
}


def resource_ids() -> set[str]:
    ids: set[str] = set()
    res = ROOT / "app/src/main/res"
    for path in list(res.glob("layout/*.xml")) + list(res.glob("values/*.xml")):
        text = path.read_text(encoding="utf-8")
        ids.update(re.findall(r'@\+id/([A-Za-z0-9_]+)', text))
        if path.name == "ids.xml":
            ids.update(re.findall(r'<item name="([^"]+)" type="id"', text))
    return ids


def string_values() -> set[str]:
    values: set[str] = set()
    for path in (ROOT / "app/src/main/res").glob("values*/strings.xml"):
        text = path.read_text(encoding="utf-8")
        for value in re.findall(r'<string name="[^"]+">(.*?)</string>', text, re.S):
            values.add(value.replace("\\'", "'").replace("&amp;", "&"))
    return values


def font_names() -> set[str]:
    data = json.loads((ROOT / "app/src/main/assets/fonts.json").read_text(encoding="utf-8"))
    return {
        entry["name"]
        for entry in data.get("fonts", [])
        if isinstance(entry, dict) and isinstance(entry.get("name"), str)
    }


def run_script_targets(raw: str) -> list[tuple[int, str]]:
    lines = raw.splitlines()
    targets: list[tuple[int, str]] = []
    for index, line in enumerate(lines):
        match = re.match(r"^(\s*)-\s+runScript:\s*(.*)$", line)
        if not match:
            continue
        indent = len(match.group(1))
        value = match.group(2).strip()
        if value:
            target = value.strip("\"'")
            if target.startswith("file:"):
                target = target[5:].strip().strip("\"'")
            targets.append((index + 1, target))
            continue
        for follow_index in range(index + 1, len(lines)):
            follow = lines[follow_index]
            if not follow.strip():
                continue
            follow_indent = len(follow) - len(follow.lstrip(" "))
            if follow_indent <= indent:
                break
            file_match = re.match(r"^\s*file:\s*(.+?)\s*$", follow)
            if file_match:
                target = file_match.group(1).split("#", 1)[0].strip().strip("\"'")
                targets.append((follow_index + 1, target))
                break
    return targets


def ui_test_flows() -> set[str]:
    text = (ROOT / "scripts/ui-test.sh").read_text(encoding="utf-8")
    match = re.search(r"^FLOWS=\((.*?)^\)", text, re.MULTILINE | re.DOTALL)
    if not match:
        return set()
    body = "\n".join(line.split("#", 1)[0] for line in match.group(1).splitlines())
    return set(re.findall(r"[A-Za-z0-9_]+", body))


def yaml_syntax_errors() -> list[str]:
    try:
        ruby = subprocess.run(
            [
                "ruby",
                "-ryaml",
                "-e",
                "Dir[ARGV[0]].sort.each { |f| YAML.load_file(f) }",
                str(MAESTRO / "*.yaml"),
            ],
            capture_output=True,
            text=True,
            check=False,
        )
    except FileNotFoundError:
        return []
    if ruby.returncode != 0:
        return [f"YAML parse error: {ruby.stderr.strip()}"]
    return []


def clean_literal(value: str) -> str:
    value = value.replace("\\\\", "\\")
    value = re.sub(r"\\(.)", r"\1", value)
    value = value.replace(".*", "")
    return value.strip()


def main() -> int:
    errors: list[str] = yaml_syntax_errors()
    ids = resource_ids()
    strings = string_values() | font_names()
    goldens = set()
    for line in (ROOT / "scripts/maestro-goldens.txt").read_text().splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            goldens.add(line)

    referenced_screens: set[str] = set()
    for path in sorted(MAESTRO.glob("*.yaml")):
        raw = path.read_text(encoding="utf-8")
        flow = path.stem
        if "uiautomator" in raw:
            errors.append(f"{path.name}: uses uiautomator")
        for line_no, line in enumerate(raw.splitlines(), 1):
            if "scrollUntilVisible" in line:
                errors.append(
                    f"{path.name}:{line_no}: scrollUntilVisible is not allowed; "
                    "use _scroll_to.yaml with TARGET instead"
                )
            for ref in re.findall(r"org\.upbox\.weatherwidget:id/([A-Za-z0-9_]+)", line):
                if ref not in ids:
                    errors.append(f"{path.name}:{line_no}: unknown id {ref}")
            for ref in re.findall(r"android:id/([A-Za-z0-9_]+)", line):
                if ref not in {"button1", "button2"}:
                    errors.append(f"{path.name}:{line_no}: unexpected system id {ref}")
            for target in re.findall(r"runFlow:\s*([A-Za-z0-9_.]+)", line):
                target = target if target.endswith(".yaml") else target + ".yaml"
                if not (MAESTRO / target).is_file():
                    errors.append(f"{path.name}:{line_no}: missing runFlow {target}")
            stripped = line.strip()
            if stripped.startswith(("- assertVisible:", "- assertNotVisible:", "- tapOn:")):
                rest = stripped.split(":", 1)[1].strip()
                if rest:
                    if len(rest) >= 2 and rest[0] == rest[-1] and rest[0] in "\"'":
                        value = rest[1:-1]
                    else:
                        value = rest
                    check_text(flow, path, line_no, value, strings, errors)
            if stripped.startswith("- takeScreenshot:"):
                name = stripped.split(":", 1)[1].strip()
                marker = f"BOUNDS_{name}_NOT_PRESENT"
                key = f"{flow}/{name}.png"
                referenced_screens.add(key)
                if marker in raw:
                    if key not in goldens:
                        errors.append(f"{path.name}: golden screenshot {key} missing from maestro-goldens.txt")
                elif key in goldens:
                    errors.append(f"{path.name}: golden screenshot {name} has no {marker} marker")
        for line_no, target in run_script_targets(raw):
            if not target or not (MAESTRO / target).is_file():
                errors.append(f"{path.name}:{line_no}: missing runScript {target}")
        for line_no, line in enumerate(raw.splitlines(), 1):
            match_target = re.search(r'^\s*TARGET:\s*"([A-Za-z0-9_]+)"\s*$', line)
            if match_target and match_target.group(1) not in ids:
                errors.append(
                    f"{path.name}:{line_no}: unknown _scroll_to TARGET {match_target.group(1)}"
                )
        # Multi-line text selectors (tapOn text etc.).
        for match in re.finditer(r'text:\s*"([^"]+)"', raw):
            value = match.group(1)
            if value not in ALLOWED_SYSTEM_TEXTS and not value.startswith(".*"):
                check_text(flow, path, raw[: match.start()].count("\n") + 1, value, strings, errors)
        for removed in (
            "Weather settings & debug",
            "Pin bitweather widget",
            "Source mode",
            "Current text colour",
            "Weekday and day-month",
            "Day-month only",
            "12-hour",
            "24-hour",
            "Numeric",
            "System default",
            "Active: ",
            "(built-in)",
            "Installed icon pack: none",
            "Place 1",
        ):
            if removed in raw:
                errors.append(f"{path.name}: still contains old UI text {removed!r}")

    required_scripts = {
        "widget_taps": ("check_intent.js", "breezy_enabled.js"),
        "widget_settings": (
            "_add_widget.yaml",
            "first_settings_call.js",
            "drag_widget_settings.js",
            "launcher_add_mark.js",
            "launcher_add_check.js",
            "reinstall_app.js",
            "redraw_widgets.js",
            "fresh_launcher.js",
            "frame_dump.js",
        ),
    }
    required_ids = {
        "widget_settings": (
            "widget_reconfigure_button",
            "widgets_search_bar_edit_text",
            "widgets_list_header",
            "widget_preview_container",
            "widget_add_button",
        ),
    }
    for flow_name, targets in required_scripts.items():
        path = MAESTRO / f"{flow_name}.yaml"
        if not path.is_file():
            continue
        raw = path.read_text(encoding="utf-8")
        for target in targets:
            if target not in raw:
                errors.append(f"{path.name}: missing required step {target}")
        for fragment in required_ids.get(flow_name, ()):
            if fragment not in raw:
                errors.append(f"{path.name}: missing required control {fragment}")

    for golden in sorted(goldens):
        if golden not in referenced_screens:
            errors.append(f"maestro-goldens.txt: {golden} is not taken by any flow")

    ui_flows = ui_test_flows()
    if not ui_flows:
        errors.append("scripts/ui-test.sh: FLOWS list not found")
    flow_names = {
        path.stem for path in MAESTRO.glob("*.yaml") if not path.name.startswith("_")
    }
    for flow_name in sorted(flow_names - ui_flows):
        errors.append(f"scripts/ui-test.sh: FLOWS is missing {flow_name}")
    for flow_name in sorted(ui_flows - flow_names):
        errors.append(f"scripts/ui-test.sh: FLOWS lists {flow_name} without maestro/{flow_name}.yaml")

    if errors:
        for error in errors:
            print(f"FAIL: {error}")
        return 1
    print(f"PASS: {len(list(MAESTRO.glob('*.yaml')))} flow files, {len(ids)} ids, {len(goldens)} goldens checked")
    return 0


def check_text(
    flow: str,
    path: Path,
    line_no: int,
    value: str,
    strings: set[str],
    errors: list[str],
) -> None:
    if value in ALLOWED_SYSTEM_TEXTS or value.startswith((".*", "BOUNDS_")) or ".*" in value:
        return
    literal = clean_literal(value)
    if not literal:
        return
    allowed_dynamic = {
        "Berlin",
        "Mon, Dec 21",
        "Dec 21",
        "12/21",
        "Mo., 21. Dez.",
        "21. Dez.",
        "21.12.",
        "medium",
    }
    if literal in allowed_dynamic:
        return
    if literal in strings:
        return
    for template in strings:
        if "%" in template:
            pattern = re.escape(template)
            pattern = pattern.replace(r"%1\$s", ".*").replace(r"%1\$d", ".*")
            pattern = pattern.replace(r"%s", ".*").replace(r"%d", ".*")
            if re.fullmatch(pattern, literal):
                return
    errors.append(f"{path.name}:{line_no}: text {value!r} does not occur in any string resource")


if __name__ == "__main__":
    sys.exit(main())
