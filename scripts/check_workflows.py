#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check that every workflow installs the Maven mirror before ./gradlew."""

from __future__ import annotations

import re
import sys
from pathlib import Path

DEFAULT_ROOT = Path(__file__).resolve().parent.parent
MIRROR_SCRIPT = "scripts/ci_maven_mirror.sh"
MIRROR_COMMAND = f"bash {MIRROR_SCRIPT}"
GRADLEW = re.compile(r"(?:^|[\s;&|()])\./gradlew(?:\s|$)")
MIRROR = re.compile(r"(?:^|[\s;&|()])" + re.escape(MIRROR_SCRIPT) + r"(?:\s|$)")
MIRROR_HOST = "maven-central.storage-download.googleapis.com"


def parse_jobs(path: Path) -> list[tuple[str, list[dict[str, str]]]]:
    lines = path.read_text(encoding="utf-8").splitlines()
    jobs: list[tuple[str, list[dict[str, str]]]] = []
    current_job: str | None = None
    current_steps: list[dict[str, str]] | None = None
    steps_key_indent: int | None = None
    steps_indent: int | None = None
    i = 0
    while i < len(lines):
        line = lines[i]
        job_match = re.match(r"^  ([A-Za-z0-9_-]+):\s*$", line)
        if job_match and i + 1 < len(lines) and re.match(r"^    ", lines[i + 1]):
            current_job = job_match.group(1)
            current_steps = []
            steps_key_indent = None
            steps_indent = None
            jobs.append((current_job, current_steps))
            i += 1
            continue
        steps_match = re.match(r"^(\s*)steps:\s*$", line)
        if steps_match and current_steps is not None:
            steps_key_indent = len(steps_match.group(1))
            steps_indent = None
            i += 1
            continue
        if current_steps is not None and steps_key_indent is not None:
            step_match = re.match(r"^(\s*)-\s+(.*)$", line)
            if step_match:
                if steps_indent is None:
                    if len(step_match.group(1)) > steps_key_indent:
                        steps_indent = len(step_match.group(1))
                    else:
                        i += 1
                        continue
                if len(step_match.group(1)) == steps_indent:
                    block = [line]
                    j = i + 1
                    while j < len(lines):
                        nxt = lines[j]
                        if not nxt.strip():
                            block.append(nxt)
                            j += 1
                            continue
                        indent = len(nxt) - len(nxt.lstrip(" "))
                        if indent <= steps_indent:
                            break
                        block.append(nxt)
                        j += 1
                    current_steps.append(parse_step(block))
                    i = j
                    continue
        i += 1
    return jobs


def parse_step(block: list[str]) -> dict[str, str]:
    run_lines: list[str] = []
    run_indent: int | None = None
    in_block = False
    for raw in block:
        match = re.match(r"^(\s*)(?:-\s+)?run:\s*(.*)$", raw)
        if match:
            value = match.group(2).strip()
            if value in {"|", "|-", "|+", ">", ">-", ">+"}:
                in_block = True
                run_indent = len(match.group(1))
            else:
                run_lines.append(value)
            continue
        if in_block:
            if not raw.strip():
                continue
            indent = len(raw) - len(raw.lstrip(" "))
            if indent <= (run_indent if run_indent is not None else 0):
                in_block = False
                continue
            run_lines.append(raw.strip())
    return {"run": "\n".join(run_lines)}


def command_lines(run: str) -> list[str]:
    return [
        line.strip()
        for line in run.splitlines()
        if line.strip() and not line.strip().startswith("#")
    ]


def check_workflow(path: Path, root: Path) -> list[str]:
    errors: list[str] = []
    rel = path.relative_to(root)
    for lineno, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        match = re.match(r"^\s*runs-on:\s*(.*)$", line)
        if match and "-latest" in match.group(1):
            errors.append(
                f"{rel}:{lineno}: runs-on {match.group(1).strip()} uses a moving -latest image; pin it"
            )
    for job, steps in parse_jobs(path):
        first_gradlew: int | None = None
        mirror_index: int | None = None
        mirror_own_step = False
        for index, step in enumerate(steps):
            run = step["run"]
            lines = command_lines(run)
            if any(GRADLEW.search(line) for line in lines) and first_gradlew is None:
                first_gradlew = index
            if any(MIRROR.search(line) for line in lines):
                if mirror_index is None:
                    mirror_index = index
                if lines == [MIRROR_COMMAND]:
                    mirror_own_step = True
        if first_gradlew is not None:
            if mirror_index is None:
                errors.append(f"{rel}: job {job} calls ./gradlew without {MIRROR_SCRIPT}")
            elif mirror_index > first_gradlew:
                errors.append(f"{rel}: job {job} calls ./gradlew before the {MIRROR_SCRIPT} step")
            elif not mirror_own_step:
                errors.append(f"{rel}: job {job} must run {MIRROR_SCRIPT} in a step of its own")
    return errors


def check_no_mirror_in_gradle_files(root: Path) -> list[str]:
    errors = []
    for path in sorted(root.rglob("*")):
        if not path.is_file():
            continue
        if path.suffix not in {".gradle", ".kts"}:
            continue
        if any(part in {".git", "build", ".gradle", "out", "node_modules"} for part in path.parts):
            continue
        try:
            text = path.read_text(encoding="utf-8")
        except UnicodeDecodeError:
            continue
        if MIRROR_HOST in text:
            errors.append(
                f"{path.relative_to(root)}: mirror address must not be in repository Gradle files"
            )
    return errors


def main(argv: list[str] | None = None) -> int:
    args = sys.argv[1:] if argv is None else argv
    root = Path(args[0]).resolve() if args else DEFAULT_ROOT
    workflows = root / ".github" / "workflows"
    paths = sorted(workflows.glob("*.yml")) + sorted(workflows.glob("*.yaml"))
    errors: list[str] = []
    for path in paths:
        errors.extend(check_workflow(path, root))
    errors.extend(check_no_mirror_in_gradle_files(root))
    if errors:
        for error in errors:
            print(f"FAIL: {error}", file=sys.stderr)
        return 1
    print(f"PASS: {len(paths)} workflow(s) run {MIRROR_COMMAND} before ./gradlew")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
