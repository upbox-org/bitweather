#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Runs the full local quality gate: lint, unit tests and debug APK assembly.
# Prints PASS on success or FAIL on failure, and exits with Gradle's status.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

if ! source "$ROOT_DIR/scripts/env.sh"; then
    echo "FAIL"
    exit 1
fi

cd "$ROOT_DIR"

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

for pack in app/src/main/assets/iconpack app/src/main/assets/iconpack-mono app/src/main/assets/iconpack-dark docs/examples/iconpack-example; do
    if ! "$PYTHON_BIN" scripts/validate_iconpack.py "$pack"; then
        echo "FAIL"
        exit 1
    fi
done

# Every file named in the AI-facing format doc must exist in the example pack.
if ! "$PYTHON_BIN" scripts/check_iconpack_docs.py; then
    echo "FAIL"
    exit 1
fi

# The app icon matches its script and fits every launcher shape.
if ! python3 "$ROOT_DIR/scripts/check_app_icon.py"; then
    echo "FAIL"
    exit 1
fi

# Every local Markdown link, image and heading anchor in the repository resolves.
if ! python3 "$ROOT_DIR/scripts/check_links.py"; then
    echo "FAIL"
    exit 1
fi

# README First steps, ICONPACK_HOWTO app steps and issue-form source options use app names.
if ! python3 "$ROOT_DIR/scripts/check_app_names.py"; then
    echo "FAIL"
    exit 1
fi

# The project URL lives in one translatable=false string; README, issue link and app agree.
if ! python3 "$ROOT_DIR/scripts/check_project_url.py"; then
    echo "FAIL"
    exit 1
fi

# Maestro flow ids, texts and golden names match layouts, strings and goldens.
if ! python3 "$ROOT_DIR/scripts/check_maestro_flows.py"; then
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

# Release tag/versionCode gate self-test (throwaway git repos, stdlib only).
if ! python3 "$ROOT_DIR/scripts/test_check_release_tag.py"; then
    echo "FAIL"
    exit 1
fi

# Privacy guard for tracked text/binary files and the SQLite test database.
if ! python3 "$ROOT_DIR/scripts/check_private_data.py"; then
    echo "FAIL"
    exit 1
fi

# Widget references must contain only flat palette colours (no blended pixels
# from an animation or a scaled bitmap). Self-tests check a scaled capture too.
if ! python3 "$ROOT_DIR/scripts/check_widget_colors.py"; then
    echo "FAIL"
    exit 1
fi
if ! python3 "$ROOT_DIR/scripts/test_widget_colors.py"; then
    echo "FAIL"
    exit 1
fi

# Offline tests for the Maestro helper (home-widget retries and settle loop).
if ! python3 "$ROOT_DIR/scripts/test_maestro_helper.py"; then
    echo "FAIL"
    exit 1
fi
if ! python3 "$ROOT_DIR/scripts/test_ui_evidence.py"; then
    echo "FAIL"
    exit 1
fi
if ! python3 "$ROOT_DIR/scripts/test_ui_flow_logic.py"; then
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

# Self-tests for the full-resolution Maestro golden comparison (mutations and
# every pair of committed golden states), standard library only.
if ! python3 "$ROOT_DIR/scripts/test_visual_checks.py"; then
    echo "FAIL"
    exit 1
fi

# Hard edge readability gate: every text run and icon must reach WCAG
# contrast 3.0 on at least 95 percent of its ink border sides in every
# committed widget golden.
if ! "$PYTHON_BIN" scripts/readability_report.py; then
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
set -e

if [ "$status" -eq 0 ]; then
    echo "PASS"
else
    echo "FAIL"
fi
exit "$status"
