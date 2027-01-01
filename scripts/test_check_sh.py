#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Self-test for scripts/check.sh with stub slow steps and throwaway Git repos."""

from __future__ import annotations

import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHECK_SH = ROOT / "scripts" / "check.sh"
CHECK_STATIC_SH = ROOT / "scripts" / "check_static.sh"
UNIT_TEST_DIR = ROOT / "app" / "src" / "test"
EXTERNAL_PROCESS = re.compile(
    r"\bProcessBuilder\b|"
    r"\bRuntime\s*\.\s*(?:getRuntime\s*\(\s*\)\s*\.\s*)?exec\b"
)


def git(repo: Path, *args: str) -> str:
    proc = subprocess.run(
        ["git", "-C", str(repo), *args],
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        raise RuntimeError(f"git {' '.join(args)} failed: {proc.stderr.strip()}")
    return proc.stdout.strip()


def make_repo(tmp: Path) -> tuple[Path, Path, Path]:
    repo = tmp / "repo"
    (repo / "scripts").mkdir(parents=True)
    (repo / "app.txt").write_text("app\n", encoding="utf-8")
    (repo / ".gitignore").write_text("build/\n", encoding="utf-8")
    shutil.copy2(CHECK_SH, repo / "scripts" / "check.sh")
    (repo / "scripts" / "env.sh").write_text(":\n", encoding="utf-8")
    (repo / "scripts" / "check_static.sh").write_text(
        "#!/usr/bin/env bash\n"
        "if [ \"${GATE_TEST_FAIL_CHECK_STATIC:-0}\" = 1 ]; then exit 1; fi\n"
        "exit 0\n",
        encoding="utf-8",
    )
    (repo / "scripts" / "screenshots.sh").write_text(
        "#!/usr/bin/env bash\n"
        "if [ \"${GATE_TEST_FAIL_SCREENSHOTS:-0}\" = 1 ]; then exit 1; fi\n"
        "exit 0\n",
        encoding="utf-8",
    )
    (repo / "scripts" / "screenshots.sh").chmod(0o755)
    python_log = tmp / "python-calls.log"
    python_log.write_text("", encoding="utf-8")
    fake_python = tmp / "fake-python"
    fake_python.write_text(
        """#!/usr/bin/env bash
printf '%s\\n' "$*" >> "${GATE_TEST_PYTHON_LOG:?}"
if [ -n "${GATE_TEST_FAIL_MATCH:-}" ] && [[ "$*" == *"$GATE_TEST_FAIL_MATCH"* ]]; then
    exit 1
fi
exit 0
""",
        encoding="utf-8",
    )
    fake_python.chmod(0o755)
    (repo / "gradlew").write_text(
        """#!/usr/bin/env bash
printf '%s\\n' "${TZ:-}" >> "${GATE_TEST_GRADLE_TZ_LOG:?}"
if [ "${GATE_TEST_FAIL_GRADLEW:-0}" = 1 ]; then exit 1; fi
if [ -n "${GATE_TEST_DIRTY_END:-}" ]; then
    printf 'dirty\\n' >"$GATE_TEST_DIRTY_END"
fi
if [ "${GATE_TEST_NEW_COMMIT:-0}" = 1 ]; then
    printf 'changed\\n' >> app.txt
    git add app.txt
    git commit -q -m "changed during gate"
fi
exit 0
""",
        encoding="utf-8",
    )
    (repo / "gradlew").chmod(0o755)
    git(repo, "init", "-q")
    git(repo, "config", "user.name", "Test")
    git(repo, "config", "user.email", "bitweather-test@localhost")
    git(repo, "add", ".")
    git(repo, "commit", "-qm", "initial")
    return repo, fake_python, python_log


def make_env(
    fake_python: Path,
    python_log: Path,
    extra_env: dict[str, str] | None,
) -> dict[str, str]:
    env = dict(os.environ)
    env.pop("GATE_TEST_FAIL_MATCH", None)
    env.update(
        BITWEATHER_PYTHON=str(fake_python),
        BITWEATHER_FONT_PYTHON=str(fake_python),
        GATE_TEST_PYTHON_LOG=str(python_log),
        GATE_TEST_GRADLE_TZ_LOG=str(fake_python.parent / "gradle-tz.log"),
    )
    if extra_env:
        env.update(extra_env)
    return env


def normalize_python_calls(repo: Path, python_log: Path) -> list[str]:
    calls = []
    root = str(repo.resolve())
    for line in python_log.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line:
            continue
        line = line.replace(root + "/", "")
        line = line.replace(str(repo) + "/", "")
        calls.append(line)
    return calls


EXPECTED_PYTHON_CALLS = [
    "scripts/validate_iconpack.py app/src/main/assets/iconpack",
    "scripts/validate_iconpack.py app/src/main/assets/iconpack-mono",
    "scripts/validate_iconpack.py app/src/main/assets/iconpack-dark",
    "scripts/validate_iconpack.py app/src/main/assets/iconpack-syed",
    "scripts/validate_iconpack.py docs/examples/iconpack-example",
    "scripts/test_validate_iconpack.py",
    "scripts/gen_symbols23.py --check",
    "scripts/test_icon_packs.py",
    "scripts/build_readme_images.py --check",
    "scripts/check_fonts.py",
    "scripts/check_font_render.py",
    "scripts/build_widget_previews.py --check",
    "scripts/readability_negative_test.py",
    "scripts/check_widget_ids.py app/build/outputs/apk/debug/app-debug.apk",
]


def assert_gradle_utc(name: str, fake_python: Path, *, require_recording: bool) -> None:
    log = fake_python.parent / "gradle-tz.log"
    zones = []
    if log.is_file():
        zones = [line for line in log.read_text(encoding="utf-8").splitlines()]
    if require_recording and not zones:
        raise AssertionError(f"{name}: stub Gradle did not record TZ")
    wrong = [zone for zone in zones if zone != "UTC"]
    if wrong:
        raise AssertionError(f"{name}: stub Gradle saw TZ {wrong}, expected UTC")


def run_case(name: str, *, dirty_start: bool, extra_env: dict[str, str] | None) -> None:
    with tempfile.TemporaryDirectory(prefix="bitweather-check-sh-test-") as td:
        tmp = Path(td)
        repo, fake_python, python_log = make_repo(tmp)
        if dirty_start:
            (repo / "app.txt").write_text("modified\n", encoding="utf-8")
        env = make_env(fake_python, python_log, extra_env)
        proc = subprocess.run(
            ["bash", "scripts/check.sh"],
            cwd=repo,
            env=env,
            capture_output=True,
            text=True,
            check=False,
        )
        output = proc.stdout + proc.stderr
        if proc.returncode != 0:
            raise AssertionError(f"{name}: expected exit 0, got {proc.returncode}:\n{output}")

        lines = output.strip().splitlines()
        if not lines or lines[-1] != "PASS":
            raise AssertionError(f"{name}: expected last line PASS, got:\n{output}")
        stamp = repo / "build" / "check-gate-commit.txt"
        want_stamp = name == "clean"
        if want_stamp:
            if not stamp.is_file():
                raise AssertionError(f"{name}: missing stamp\n{output}")
            actual = stamp.read_text(encoding="utf-8").strip()
            head = git(repo, "rev-parse", "HEAD")
            if actual != head:
                raise AssertionError(f"{name}: stamp {actual} != HEAD {head}")
            if "NOTE: no release stamp written" in output:
                raise AssertionError(f"{name}: unexpected note:\n{output}")
            calls = [c for c in normalize_python_calls(repo, python_log) if not c.startswith("-c ")]
            if calls != EXPECTED_PYTHON_CALLS:
                raise AssertionError(
                    f"{name}: Python checks differ from check.sh's complete list "
                    f"(missing {sorted(set(EXPECTED_PYTHON_CALLS) - set(calls))}, "
                    f"extra {sorted(set(calls) - set(EXPECTED_PYTHON_CALLS))}, "
                    f"order may differ):\nactual: {calls}"
                )
        else:
            if stamp.exists():
                raise AssertionError(f"{name}: stamp must not be written\n{output}")
            note = [line for line in lines if line.startswith("NOTE: no release stamp written")]
            if len(note) != 1:
                raise AssertionError(f"{name}: expected one no-stamp note:\n{output}")
            if name in ("dirty-start", "dirty-end") and "uncommitted changes" not in note[0]:
                raise AssertionError(f"{name}: wrong note: {note[0]}")
            if name == "other-head" and "HEAD changed during the run" not in note[0]:
                raise AssertionError(f"{name}: wrong note: {note[0]}")
        assert_gradle_utc(name, fake_python, require_recording=True)
        print(f"PASS: check.sh {name}")


def run_failure_case(label: str, extra_env: dict[str, str]) -> None:
    with tempfile.TemporaryDirectory(prefix="bitweather-check-sh-fail-") as td:
        tmp = Path(td)
        repo, fake_python, python_log = make_repo(tmp)
        env = make_env(fake_python, python_log, extra_env)
        proc = subprocess.run(
            ["bash", "scripts/check.sh"],
            cwd=repo,
            env=env,
            capture_output=True,
            text=True,
            check=False,
        )
        output = proc.stdout + proc.stderr
        lines = output.strip().splitlines()
        if proc.returncode == 0:
            raise AssertionError(f"{label}: expected non-zero exit, got 0:\n{output}")
        if "FAIL" not in lines:
            raise AssertionError(f"{label}: expected a FAIL line:\n{output}")
        if "PASS" in lines:
            raise AssertionError(f"{label}: must not print PASS:\n{output}")
        if (repo / "build" / "check-gate-commit.txt").exists():
            raise AssertionError(f"{label}: must not write a release stamp:\n{output}")
        assert_gradle_utc(label, fake_python, require_recording=False)
        print(f"PASS: check.sh fails without stamp when {label} fails")


def check_static_scripts_are_stdlib_only() -> None:
    text = CHECK_STATIC_SH.read_text(encoding="utf-8")
    scripts = sorted(set(
        token
        for line in text.splitlines()
        if "run_check" in line and "python3" in line
        for token in line.split()
        if token.startswith("scripts/") and token.endswith(".py")
    ))
    if not scripts:
        raise AssertionError("check_static.sh calls no Python scripts")
    for script in scripts:
        path = ROOT / script
        if not path.is_file():
            raise AssertionError(f"check_static.sh names missing script {script}")
        source = path.read_text(encoding="utf-8")
        for module in ("PI" + "L", "font" + "Tools"):
            if module in source:
                raise AssertionError(
                    f"check_static.sh calls {script}, which uses {module}; "
                    "check_static.sh must run without extra packages"
                )
    print(f"PASS: {len(scripts)} check_static.sh Python scripts use only the standard library")


def check_unit_tests_do_not_start_external_programs() -> None:
    offenders = []
    for path in sorted(UNIT_TEST_DIR.rglob("*.kt")):
        for line_no, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if EXTERNAL_PROCESS.search(line):
                offenders.append(f"{path.relative_to(ROOT)}:{line_no}")
    if offenders:
        raise AssertionError(
            "unit tests must not start external programs "
            f"({', '.join(offenders)}): the release workflow runs the unit tests "
            "on a runner without our tools"
        )
    print("PASS: no Kotlin test starts an external program")


def main() -> int:
    try:
        check_static_scripts_are_stdlib_only()
        check_unit_tests_do_not_start_external_programs()
        run_case("clean", dirty_start=False, extra_env=None)
        run_case("dirty-start", dirty_start=True, extra_env=None)
        run_case(
            "dirty-end",
            dirty_start=False,
            extra_env={"GATE_TEST_DIRTY_END": "dirty-end.txt"},
        )
        run_case(
            "other-head",
            dirty_start=False,
            extra_env={"GATE_TEST_NEW_COMMIT": "1"},
        )
        for script in (
            "scripts/validate_iconpack.py",
            "scripts/test_validate_iconpack.py",
            "scripts/gen_symbols23.py",
            "scripts/test_icon_packs.py",
            "scripts/build_readme_images.py",
            "scripts/check_fonts.py",
            "scripts/check_font_render.py",
            "scripts/build_widget_previews.py",
            "scripts/readability_negative_test.py",
            "scripts/check_widget_ids.py",
        ):
            run_failure_case(script, {"GATE_TEST_FAIL_MATCH": script})
        run_failure_case("check_static.sh", {"GATE_TEST_FAIL_CHECK_STATIC": "1"})
        run_failure_case("screenshots.sh", {"GATE_TEST_FAIL_SCREENSHOTS": "1"})
        run_failure_case("gradlew", {"GATE_TEST_FAIL_GRADLEW": "1"})
    except Exception as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1
    print("PASS: all check.sh self-tests passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
