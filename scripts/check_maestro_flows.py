#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Checks Maestro flows against layouts, ids, strings and the golden list without a device."""
from __future__ import annotations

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


def string_values() -> list[str]:
    values: list[str] = []
    for path in (ROOT / "app/src/main/res").glob("values*/strings.xml"):
        text = path.read_text(encoding="utf-8")
        for value in re.findall(r'<string name="[^"]+">(.*?)</string>', text, re.S):
            values.append(value.replace("\\'", "'").replace("&amp;", "&"))
    return values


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
    strings = string_values()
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
            for target in re.findall(r"runScript:\s*([A-Za-z0-9_.]+)", line):
                if "/" not in target and not (MAESTRO / target).is_file():
                    errors.append(f"{path.name}:{line_no}: missing runScript {target}")
            stripped = line.strip()
            if stripped.startswith("- assertVisible:") or stripped.startswith("- assertNotVisible:"):
                m = re.search(r':\s*"(.*)"\s*$', stripped)
                if m:
                    check_text(flow, path, line_no, m.group(1), strings, errors)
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
            if stripped.startswith("- tapOn:"):
                pass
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

    for golden in sorted(goldens):
        if golden not in referenced_screens:
            errors.append(f"maestro-goldens.txt: {golden} is not taken by any flow")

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
    strings: list[str],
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
    if any(literal in string for string in strings):
        return
    for template in strings:
        if "%" in template:
            pattern = re.escape(template)
            pattern = pattern.replace(r"%1\$s", ".*").replace(r"%1\$d", ".*")
            if re.fullmatch(pattern, literal):
                return
    errors.append(f"{path.name}:{line_no}: text {value!r} does not occur in any string resource")


if __name__ == "__main__":
    sys.exit(main())
