#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check local Markdown links, images and heading anchors in the repository.

Only local targets are checked (no network access). External http(s), mailto
and other URI schemes are reported but skipped. Fenced code blocks and inline
code are ignored so examples are not taken for links.

Usage:
    python3 scripts/check_links.py
    python3 scripts/check_links.py --self-test
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
import tempfile
import unicodedata
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parent.parent
SKIP_DIRS = {".git", ".gradle", ".idea", ".serena", "build", "out", "node_modules"}
LINK_RE = re.compile(r"!?\[[^\]]*\]\(([^)]+)\)")
REF_RE = re.compile(r"^\s{0,3}\[[^\]]+\]:\s*(\S+)", re.MULTILINE)
HTML_RE = re.compile(r"""(?:href|src)\s*=\s*["']([^"']+)["']""")
FENCE_RE = re.compile(r"```.*?```", re.DOTALL)
INLINE_CODE_RE = re.compile(r"`[^`\n]*`")
INLINE_CODE_SPAN_RE = re.compile(r"`([^`\n]+)`")
CODE_PATH_SUFFIXES = (".md", ".kt", ".py", ".sh")
# Source files of the upstream Breezy Weather repositories cited in docs.
UPSTREAM_SOURCE_PREFIXES = (
    "app/src/main/kotlin/org/breezyweather/",
    "app/src/main/java/org/breezyweather/",
    "domain/src/main/kotlin/breezyweather/",
    "lib/src/main/java/org/breezyweather/",
)
HEADING_RE = re.compile(r"^\s{0,3}(#{1,6})\s+(.*?)\s*#*\s*$", re.MULTILINE)
EXPLICIT_ANCHOR_RE = re.compile(r"""(?:\bid=["']([^"']+)["']|<a\s+[^>]*\bname=["']([^"']+)["'])""")


@dataclass(frozen=True)
class LinkProblem:
    source: Path
    line: int
    target: str
    reason: str


def strip_code(text: str) -> str:
    """Keep line count stable while hiding code blocks and inline code."""
    def blank(match: re.Match[str]) -> str:
        return "\n" * match.group(0).count("\n")

    text = FENCE_RE.sub(blank, text)
    return INLINE_CODE_RE.sub("", text)


def backtick_paths(text: str):
    """Yield offsets and tokens of repository-looking paths in inline code."""
    without_fences = FENCE_RE.sub(
        lambda match: "\n" * match.group(0).count("\n"),
        text,
    )
    for match in INLINE_CODE_SPAN_RE.finditer(without_fences):
        token = match.group(1).strip()
        if not token.endswith(CODE_PATH_SUFFIXES) or "/" not in token:
            continue
        if any(char.isspace() for char in token):
            continue
        if token.startswith(("http://", "https://", "/", "~", "#")):
            continue
        if any(char in token for char in "<>*?{}"):
            continue
        if token.startswith(UPSTREAM_SOURCE_PREFIXES):
            continue
        yield match.start(1), token


def code_path_exists(token: str, source: Path, base: Path) -> bool:
    return (source.parent / token).exists() or (base / token).exists()


def github_slug(text: str) -> str:
    # Remove markdown emphasis and code markers, keep letters/digits/spaces/-/_.
    plain = re.sub(r"[`*_~]", "", text).strip().lower()
    chars = []
    for char in plain:
        category = unicodedata.category(char)
        if char in (" ", "-", "_") or category[0] in ("L", "N"):
            chars.append(char)
    return "".join(chars).replace(" ", "-")


def anchors_for(path: Path) -> set[str]:
    text = path.read_text(encoding="utf-8")
    anchors: set[str] = set()
    counts: dict[str, int] = {}
    for _, heading in HEADING_RE.findall(text):
        slug = github_slug(heading)
        if slug in counts:
            counts[slug] += 1
            slug = f"{slug}-{counts[slug]}"
        else:
            counts[slug] = 0
        anchors.add(slug)
    for match in EXPLICIT_ANCHOR_RE.finditer(text):
        anchors.add(match.group(1) or match.group(2))
    return anchors


def markdown_files(base: Path, tracked_only: bool = True) -> list[Path]:
    if tracked_only:
        try:
            proc = subprocess.run(
                ["git", "-C", str(base), "ls-files", "-z"],
                capture_output=True,
                check=False,
            )
        except OSError:
            proc = None
        if proc is not None and proc.returncode == 0:
            files = []
            for name in proc.stdout.decode("utf-8", errors="surrogateescape").split("\0"):
                if not name or not name.endswith(".md"):
                    continue
                path = base / name
                if any(part in SKIP_DIRS for part in path.relative_to(base).parts):
                    continue
                if path.is_file():
                    files.append(path)
            return sorted(files)
    files = []
    for path in sorted(base.rglob("*.md")):
        if any(part in SKIP_DIRS for part in path.relative_to(base).parts):
            continue
        files.append(path)
    return files


def check_file(path: Path, base: Path, anchor_cache: dict[Path, set[str]]) -> tuple[int, int, list[LinkProblem]]:
    raw = path.read_text(encoding="utf-8")
    text = strip_code(raw)
    problems: list[LinkProblem] = []
    local_count = 0
    external_count = 0

    def line_of(offset: int) -> int:
        return raw.count("\n", 0, offset) + 1

    targets: list[tuple[int, str]] = []
    for regex in (LINK_RE, REF_RE, HTML_RE):
        for match in regex.finditer(text):
            target = match.group(1).strip()
            if target.startswith("<") and target.endswith(">"):
                target = target[1:-1]
            if " " in target and not target.startswith(("http://", "https://")):
                # Drop an optional Markdown link title.
                target = target.split(" ", 1)[0]
            targets.append((match.start(1), target))

    for offset, target in targets:
        line = line_of(offset)
        if not target or target.startswith("//"):
            continue
        scheme_match = re.match(r"^[a-zA-Z][a-zA-Z0-9+.-]*:", target)
        if scheme_match:
            scheme = scheme_match.group(0).lower()
            if scheme in ("http:", "https:", "mailto:", "tel:"):
                external_count += 1
                continue
            problems.append(LinkProblem(path, line, target, f"unsupported link scheme {scheme}"))
            continue

        local_count += 1
        raw_path, _, fragment = target.partition("#")
        raw_path = unquote(raw_path)
        fragment = unquote(fragment)
        if raw_path:
            if raw_path.startswith("/"):
                resolved = base / raw_path.lstrip("/")
            else:
                resolved = path.parent / raw_path
            try:
                resolved = resolved.resolve()
            except OSError:
                pass
            if not resolved.exists():
                problems.append(LinkProblem(path, line, target, "target file or folder does not exist"))
                continue
        else:
            resolved = path.resolve()

        if fragment:
            if resolved.is_file() and resolved.suffix.lower() == ".md":
                if resolved not in anchor_cache:
                    anchor_cache[resolved] = anchors_for(resolved)
                if fragment not in anchor_cache[resolved]:
                    problems.append(LinkProblem(path, line, target, f"anchor #{fragment} not found"))
            else:
                problems.append(LinkProblem(path, line, target, "anchor on a non-Markdown target"))

    for offset, token in backtick_paths(raw):
        line = line_of(offset)
        if not code_path_exists(token, path, base):
            problems.append(LinkProblem(path, line, token, "backticked path does not exist"))

    return local_count, external_count, problems


def run(base: Path, quiet: bool = False) -> int:
    files = markdown_files(base)
    anchor_cache: dict[Path, set[str]] = {}
    local_total = 0
    external_total = 0
    problems: list[LinkProblem] = []
    for path in files:
        local, external, found = check_file(path, base, anchor_cache)
        local_total += local
        external_total += external
        problems.extend(found)
    if problems:
        for problem in problems:
            try:
                relative = problem.source.relative_to(base)
            except ValueError:
                relative = problem.source
            print(f"{relative}:{problem.line}: {problem.target}: {problem.reason}")
        print(
            f"FAIL: {len(problems)} broken local link(s) or backticked path(s) "
            f"in {len(files)} Markdown file(s)"
        )
        return 1
    if not quiet:
        print(
            f"PASS: {local_total} local links in {len(files)} Markdown file(s), "
            f"{external_total} external links skipped"
        )
    return 0


def self_test() -> int:
    with tempfile.TemporaryDirectory(prefix="bitweather-links-") as tmp:
        base = Path(tmp)
        (base / "docs").mkdir()
        (base / "docs" / "pic.png").write_bytes(b"not really a png")
        (base / "docs" / "other.md").write_text(
            "# Other page\n\n## Part two\n\nText.\n",
            encoding="utf-8",
        )
        (base / "README.md").write_text(
            "# Title\n\n"
            "## Second heading\n\n"
            "[ok](docs/other.md#part-two)\n"
            "[anchor](#second-heading)\n"
            "![image](docs/pic.png)\n"
            "`docs/other.md` is a backticked path.\n"
            "`[code](missing.md)`\n"
            "https://example.invalid is not a link target.\n",
            encoding="utf-8",
        )
        if run(base, quiet=True) != 0:
            print("SELF-TEST FAIL: valid fixture was rejected")
            return 1

        (base / "README.md").write_text(
            "# Title\n\n"
            "See `docs/missing.md`.\n",
            encoding="utf-8",
        )
        if run(base, quiet=True) == 0:
            print("SELF-TEST FAIL: dead backticked path was accepted")
            return 1

        (base / "README.md").write_text(
            "# Title\n\n"
            "[missing file](docs/missing.md)\n"
            "[missing anchor](docs/other.md#absent)\n"
            "[same file anchor](#absent)\n"
            "![missing image](docs/nope.png)\n",
            encoding="utf-8",
        )
        if run(base, quiet=True) == 0:
            print("SELF-TEST FAIL: broken fixture was accepted")
            return 1

        # Only tracked Markdown files are read when the folder is a Git repo.
        (base / "README.md").write_text(
            "# Title\n\n[ok](docs/other.md#part-two)\n",
            encoding="utf-8",
        )
        subprocess.run(["git", "-C", str(base), "init", "-q"], check=True)
        subprocess.run(["git", "-C", str(base), "add", "README.md", "docs"], check=True)
        (base / "untracked_broken.md").write_text(
            "See `docs/missing.md`.\n", encoding="utf-8"
        )
        if run(base, quiet=True) != 0:
            print("SELF-TEST FAIL: untracked Markdown file was read")
            return 1
        subprocess.run(["git", "-C", str(base), "add", "untracked_broken.md"], check=True)
        if run(base, quiet=True) == 0:
            print("SELF-TEST FAIL: tracked broken Markdown file was accepted")
            return 1
        print(
            "SELF-TEST PASS: valid links and backticked paths pass; "
            "missing files, images, anchors and backticked paths fail; "
            "untracked Markdown is ignored and tracked Markdown is checked"
        )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true", help="run built-in positive and negative fixtures")
    args = parser.parse_args()
    if args.self_test:
        return self_test()
    return run(ROOT)


if __name__ == "__main__":
    raise SystemExit(main())
