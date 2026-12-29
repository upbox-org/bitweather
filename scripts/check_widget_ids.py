#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Checks that the widget survives an app update in a launcher that keeps the old views.

Such a launcher applies the RemoteViews of the new version to the views it built
from the old one. Both only know each other by resource numbers, so the widget
keeps its one layout and its views keep their numbers for ever: see "Widget
resource numbers" in docs/DEVELOPMENT.md. The names that Android and launchers
remember stay too.

usage: check_widget_ids.py [APK ...]   without an APK only the sources are checked
"""
import hashlib
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

STABLE = "app/widget-ids/stable-ids.txt"
VIEWS = "app/widget-ids/views.txt"
MAIN = "app/src/main"
ANDROID = "{http://schemas.android.com/apk/res/android}"
GUIDE = '"Widget resource numbers" in docs/DEVELOPMENT.md'

# Released with 0.8.2. A launcher that gets another number can show an empty widget.
LAYOUT_NUMBERS = {"layout/widget_bitweather": 0x7F08000B}

# Launchers, home screens and the taps of an old version know these by name.
FIXED_CLASSES = {
    "org.upbox.weatherwidget.BitweatherWidgetProvider": "receiver",
    "org.upbox.weatherwidget.WidgetActionReceiver": "receiver",
    "org.upbox.weatherwidget.BreezyForecastTapActivity": "activity",
    "org.upbox.weatherwidget.ConfigActivity": "activity",
    "org.upbox.weatherwidget.MainActivity": "activity",
    "org.upbox.weatherwidget.data.WeatherDataProvider": "provider",
}


def read_stable(root):
    """{"id/widget_root": number} from the file that aapt2 reads."""
    numbers = {}
    for line in (root / STABLE).read_text().splitlines():
        if line.strip():
            name, number = line.split("=")
            numbers[name.strip().split(":")[1]] = int(number, 16)
    return numbers


def read_views(root):
    """{"id/tap_clock_d": (number, "TextView"), "layout/widget_bitweather": (number, checksum)}"""
    lines = (root / VIEWS).read_text().splitlines()
    rows = [line.split() for line in lines if line.strip() and not line.startswith("#")]
    return {name: (int(number, 16), kind) for number, name, kind in rows}


def layout_files(root, name):
    return sorted((root / MAIN / "res").glob(f"layout*/{name}.xml"))


def widget_layouts(root):
    """Layouts a launcher can build: all in files with RemoteViews, the provider's first one and their includes."""
    found = set()
    for source in (root / MAIN / "java").rglob("*.kt"):
        text = source.read_text()
        if "RemoteViews" in text:
            found.update(re.findall(r"\bR\.layout\.(\w+)", text))
    for info in (root / MAIN / "res").glob("xml*/*.xml"):
        found.update(re.findall(r'android:initial(?:Keyguard)?Layout="@layout/(\w+)"', info.read_text()))
    queue = list(found)
    while queue:
        for path in layout_files(root, queue.pop()):
            for name in re.findall(r'layout="@layout/(\w+)"', path.read_text()):
                if name not in found:
                    found.add(name)
                    queue.append(name)
    return sorted(found)


def checksum(root, name):
    """Of all variants of a layout, without comments and spacing."""
    content = [
        f"{path.parent.name} {ElementTree.canonicalize(path.read_text(), strip_text=True)}"
        for path in layout_files(root, name)
    ]
    return hashlib.sha256("\n".join(content).encode()).hexdigest()


def view_types(root, name):
    """{"id/tap_clock_d": {"TextView"}} of all variants of a layout."""
    types = {}
    for path in layout_files(root, name):
        for element in ElementTree.parse(path).iter():
            view = re.fullmatch(r"@\+?id/(\w+)", element.get(f"{ANDROID}id", ""))
            if view:
                types.setdefault(f"id/{view[1]}", set()).add(element.tag)
    return types


def check_sources(root):
    stable, views, problems = read_stable(root), read_views(root), []
    layouts = widget_layouts(root)
    if not layouts:
        return ["No widget layout found in the sources, so nothing was checked: adapt widget_layouts()."]
    if layouts != ["widget_bitweather"]:
        extra = ", ".join(f"layout/{name}" for name in layouts if name != "widget_bitweather")
        extra = extra or "no layout/widget_bitweather"
        return [
            f"The widget has one layout for good, layout/widget_bitweather with its number in {STABLE}; "
            f"{extra} is refused as a second widget layout because a launcher that keeps the old views "
            f"can leave the widget invisible after a layout switch; see {GUIDE}."
        ]
    types = {}
    for name in layouts:
        for view, tags in view_types(root, name).items():
            types.setdefault(view, set()).update(tags)
    needed = types.keys() | {f"layout/{name}" for name in layouts}
    for name in sorted(needed - views.keys()):
        problems.append(f"{name} is new in the widget: add it to {VIEWS} and {STABLE} with a number that is in neither.")
    for name in sorted(views.keys() - needed):
        problems.append(
            f"{name} is gone from the widget: put it back and hide it with setViewVisibility(GONE). "
            f"Old views would keep showing it with its last tap: {GUIDE}."
        )
    for name, (number, kind) in sorted(views.items()):
        if stable.get(name) != number:
            got = f"0x{stable[name]:08x}" if name in stable else "no number"
            problems.append(f"{name} has {got} in {STABLE} but 0x{number:08x} in {VIEWS}: a number never changes.")
        if name in types and types[name] != {kind}:
            problems.append(f"{name} was of type {kind} and is now {', '.join(sorted(types[name]))}: use a new view with a new number.")
    for name in sorted(stable.keys() - views.keys() - needed):
        problems.append(f"{name} is in {STABLE} but not in {VIEWS}: remove the line.")
    numbers = [number for number, _ in views.values()]
    for number in sorted({n for n in numbers if numbers.count(n) > 1}):
        problems.append(f"0x{number:08x} is used twice in {VIEWS}: give the newer name an unused number.")
    for name, number in LAYOUT_NUMBERS.items():
        if name in views and views[name][0] != number:
            problems.append(f"{name} must keep 0x{number:08x} for ever: with a new number some launchers show an empty widget.")
    for name in layouts:
        now = checksum(root, name)
        if f"layout/{name}" in views and views[f"layout/{name}"][1] != now:
            problems.append(
                f"The widget layout {name} changed. After an update some launchers keep the OLD views until they restart, "
                "and only commands (RemoteViews) reach those, never this XML. Before you go on: Does the new drawing still "
                "fit the old tap areas? Is every old view still there, with its type and meaning? Is the widget usable "
                f"without the new views? Rules: {GUIDE}. Keep the number of the layout. "
                f"Then set its checksum in {VIEWS} to {now}"
            )
    return problems


def check_classes(root):
    """The classes that Android, launchers and old taps know by name."""
    namespace = re.search(r'namespace = "([^"]+)"', (root / "app/build.gradle.kts").read_text())[1]
    application = ElementTree.parse(root / MAIN / "AndroidManifest.xml").getroot().find("application")
    found = {}
    for element in application:
        name = element.get(f"{ANDROID}name", "")
        found[namespace + name if name.startswith(".") else name] = element.tag
    return [
        f"The {kind} {name} is missing in the manifest: placed widgets, home screens or old taps know this name, never rename it."
        for name, kind in FIXED_CLASSES.items()
        if found.get(name) != kind
    ]


def parse_dump(text):
    """{"id/widget_root": number} from "aapt2 dump resources"."""
    found = re.findall(r"^\s*resource (0x[0-9a-f]{8}) (?:[\w.]+:)?(\S+)", text, re.MULTILINE)
    return {name: int(number, 16) for number, name in found}


def check_numbers(stable, built, apk):
    problems = []
    for name, number in stable.items():
        if built.get(name) != number:
            got = f"0x{built[name]:08x}" if name in built else "no number"
            problems.append(
                f"{name} has {got} in {apk} instead of 0x{number:08x}: "
                f"the build must pass {STABLE} to aapt2 (--stable-ids in app/build.gradle.kts)."
            )
    return problems


def find_aapt2(root):
    version = re.search(r'buildToolsVersion = "([^"]+)"', (root / "app/build.gradle.kts").read_text())[1]
    for variable in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        path = Path(os.environ.get(variable) or "/nonexistent") / "build-tools" / version / "aapt2"
        if path.is_file():
            return path
    sys.exit(f"FAIL: aapt2 {version} not found: run 'source scripts/env.sh' first.")


def main(arguments):
    root = Path(__file__).resolve().parent.parent
    problems = check_sources(root) + check_classes(root)
    stable = read_stable(root)
    for apk in arguments:
        dump = subprocess.run(
            [find_aapt2(root), "dump", "resources", apk], capture_output=True, text=True, check=True
        )
        problems += check_numbers(stable, parse_dump(dump.stdout), Path(apk).name)
    for problem in problems:
        print(f"FAIL: {problem}")
    if not problems:
        print(f"PASS: {len(stable)} widget resource numbers and {len(FIXED_CLASSES)} class names are fixed" + (f", also in {len(arguments)} APK(s)" if arguments else ""))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
