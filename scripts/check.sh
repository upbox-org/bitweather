#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Runs the full local quality gate: static checks, lint, unit tests and debug
# APK assembly. Prints PASS on success or FAIL on failure, and exits with
# Gradle's status. On PASS in a clean Git worktree whose HEAD did not change
# during the run it records the checked commit in build/check-gate-commit.txt.

set -euo pipefail

# Like the release workflow on GitHub; a test that needs another zone sets it itself.
export TZ=UTC

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

if ! source "$ROOT_DIR/scripts/env.sh"; then
    echo "FAIL"
    exit 1
fi

cd "$ROOT_DIR"
rm -f "$ROOT_DIR/build/check-gate-commit.txt"

START_COMMIT=$(git rev-parse --verify --quiet HEAD 2>/dev/null || true)
START_CLEAN=0
if START_STATUS=$(git status --porcelain 2>/dev/null) && [ -z "$START_STATUS" ]; then
    START_CLEAN=1
fi

# Python-only checks shared with the release workflow.
if ! bash "$ROOT_DIR/scripts/check_static.sh"; then
    echo "FAIL"
    exit 1
fi

# Icon packs are pure data; validate the built-in default pack and the
# committed example pack with the same rules the app uses.
PYTHON_BIN="${BITWEATHER_PYTHON:-}"
if [ -z "$PYTHON_BIN" ]; then
    if [ -x "$HOME/tools/bitweather-icons-venv/bin/python" ]; then
        PYTHON_BIN="$HOME/tools/bitweather-icons-venv/bin/python"
    else
        PYTHON_BIN="python3"
    fi
fi

if ! "$PYTHON_BIN" -c "import PIL" >/dev/null 2>&1; then
    echo "FAIL"
    echo "Icon pack validation needs Pillow. Install it in a user-local venv" >&2
    echo "(see docs/ICONS.md) or set BITWEATHER_PYTHON to a Python with Pillow." >&2
    exit 1
fi

for pack in app/src/main/assets/iconpack app/src/main/assets/iconpack-mono app/src/main/assets/iconpack-dark app/src/main/assets/iconpack-syed docs/examples/iconpack-example; do
    if ! "$PYTHON_BIN" scripts/validate_iconpack.py "$pack"; then
        echo "FAIL"
        exit 1
    fi
done

if ! "$PYTHON_BIN" "$ROOT_DIR/scripts/test_validate_iconpack.py"; then
    echo "FAIL"
    exit 1
fi

# The committed pixel icon pack equals its generator output.
if ! "$PYTHON_BIN" "$ROOT_DIR/scripts/gen_symbols23.py" --check; then
    echo "FAIL"
    exit 1
fi

# The committed built-in and example packs equal the icon pack generator output.
if ! "$PYTHON_BIN" "$ROOT_DIR/scripts/test_icon_packs.py"; then
    echo "FAIL"
    exit 1
fi

# The committed README pictures match the committed generator output.
if ! "$PYTHON_BIN" "$ROOT_DIR/scripts/build_readme_images.py" --check; then
    echo "FAIL"
    exit 1
fi

# The fixed font list must match the bundled TTFs and the font grid checker.
FONT_PYTHON="${BITWEATHER_FONT_PYTHON:-}"
if [ -z "$FONT_PYTHON" ]; then
    if [ -x "$HOME/tools/fonttools-venv/bin/python" ]; then
        FONT_PYTHON="$HOME/tools/fonttools-venv/bin/python"
    else
        FONT_PYTHON="python3"
    fi
fi
if ! "$FONT_PYTHON" scripts/check_fonts.py; then
    echo "FAIL"
    exit 1
fi
if ! "$FONT_PYTHON" scripts/check_font_render.py; then
    echo "FAIL"
    exit 1
fi

# Robot-generated screenshot goldens (widget bitmaps and settings screens).
if ! "$ROOT_DIR/scripts/screenshots.sh" verify; then
    echo "FAIL"
    exit 1
fi

# The committed launcher widget previews match the renderer references
# (verified by ExampleWeatherImagesTest) and stay below the size budget.
if ! "$PYTHON_BIN" "$ROOT_DIR/scripts/build_widget_previews.py" --check; then
    echo "FAIL"
    exit 1
fi

# Permanent negative gate tests: Shadow on white, and Outline with the main
# icon or one single forecast icon left undecorated on white must all FAIL.
if ! "$PYTHON_BIN" scripts/readability_negative_test.py; then
    echo "FAIL"
    exit 1
fi

set +e
./gradlew --no-daemon lint testDebugUnitTest assembleDebug
status=$?
if [ "$status" -eq 0 ]; then
    # The numbers of the widget resources in the finished APK.
    "$PYTHON_BIN" "$ROOT_DIR/scripts/check_widget_ids.py" app/build/outputs/apk/debug/app-debug.apk
    status=$?
fi
set -e

if [ "$status" -eq 0 ]; then
    stamp_skip=""
    END_COMMIT=$(git rev-parse --verify --quiet HEAD 2>/dev/null || true)
    END_STATUS=$(git status --porcelain 2>/dev/null || printf '__git_status_failed__')
    if [ -z "$START_COMMIT" ] || [ -z "$END_COMMIT" ]; then
        stamp_skip="the Git commit could not be read"
    elif [ "$START_CLEAN" -ne 1 ]; then
        stamp_skip="the working tree has uncommitted changes"
    elif [ "$END_COMMIT" != "$START_COMMIT" ]; then
        stamp_skip="HEAD changed during the run"
    elif [ "$END_STATUS" = "__git_status_failed__" ]; then
        stamp_skip="the Git state could not be checked"
    elif [ -n "$END_STATUS" ]; then
        stamp_skip="the working tree has uncommitted changes"
    fi
    if [ -n "$stamp_skip" ]; then
        echo "NOTE: no release stamp written because $stamp_skip."
    else
        mkdir -p "$ROOT_DIR/build"
        printf '%s\n' "$START_COMMIT" >"$ROOT_DIR/build/check-gate-commit.txt"
    fi
    echo "PASS"
else
    echo "FAIL"
fi
exit "$status"
