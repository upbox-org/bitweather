#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Checks that an app update cannot make widget commands hit the wrong view.

A launcher can apply the RemoteViews of a new version to the views it built from
the old one. Both only know each other by resource numbers, so the numbers of
everything in the widget layouts are fixed in app/widget-ids/stable-ids.txt.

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
VERSIONS = "app/widget-ids/layout-versions.txt"
MAIN = "app/src/main"


def read_stable(root):
    """{"id/widget_root": number} from the file that aapt2 reads."""
    numbers = {}
    for line in (root / STABLE).read_text().splitlines():
        if line.strip():
            name, number = line.split("=")
            numbers[name.strip().split(":")[1]] = int(number, 16)
    return numbers


def read_versions(root):
    """[(number, layout, checksum)], oldest first."""
    lines = (root / VERSIONS).read_text().splitlines()
    rows = [line.split() for line in lines if line.strip() and not line.startswith("#")]
    return [(int(number, 16), layout, checksum) for number, layout, checksum in rows]


def layout_files(root, name):
    return sorted((root / MAIN / "res").glob(f"layout*/{name}.xml"))


def widget_layouts(root):
    """Layouts a launcher builds: from RemoteViews, the provider's first layout and their includes."""
    found = set()
    for source in (root / MAIN / "java").rglob("*.kt"):
        found.update(re.findall(r"RemoteViews\([^()]*R\.layout\.(\w+)", source.read_text()))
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


def check_sources(root):
    stable, versions, problems = read_stable(root), read_versions(root), []
    layouts = widget_layouts(root)
    if not layouts:
        return ["No widget layout found in the sources, so nothing was checked: adapt widget_layouts()."]
    needed = {f"layout/{name}" for name in layouts}
    for name in layouts:
        for path in layout_files(root, name):
            needed.update(f"id/{i}" for i in re.findall(r'"@\+?id/(\w+)"', path.read_text()))
    for name in sorted(needed - stable.keys()):
        problems.append(f"{name} is used by the widget but missing in {STABLE}: add it with an unused number.")
    for name in sorted(stable.keys() - needed):
        problems.append(f"{name} is in {STABLE} but no widget layout uses it: remove the line.")
    for number in sorted({n for n in stable.values() if list(stable.values()).count(n) > 1}):
        problems.append(f"0x{number:08x} is used twice in {STABLE}: give each name its own number.")
    numbers = [row[0] for row in versions]
    if numbers != sorted(set(numbers)):
        problems.append(f"The numbers in {VERSIONS} must rise from line to line: never use one again.")
    for name in layouts:
        rows, now = [row for row in versions if row[1] == name], checksum(root, name)
        if not rows or rows[-1][2] != now:
            following = max(numbers, default=0x7F080100) + 1
            problems.append(
                f"The widget layout {name} changed but its number did not: set layout/{name} to "
                f'0x{following:08x} in {STABLE} and add the line "0x{following:08x} {name} {now}" to {VERSIONS}.'
            )
        elif stable.get(f"layout/{name}") != rows[-1][0]:
            problems.append(f"layout/{name} must have the number 0x{rows[-1][0]:08x} of its last line in {VERSIONS}.")
    return problems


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
    problems = check_sources(root)
    stable = read_stable(root)
    for apk in arguments:
        dump = subprocess.run(
            [find_aapt2(root), "dump", "resources", apk], capture_output=True, text=True, check=True
        )
        problems += check_numbers(stable, parse_dump(dump.stdout), Path(apk).name)
    for problem in problems:
        print(f"FAIL: {problem}")
    if not problems:
        print(f"PASS: {len(stable)} widget resource numbers are fixed" + (f", also in {len(arguments)} APK(s)" if arguments else ""))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
