#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Static Python-only checks shared by scripts/check.sh and the release workflow.
# No Pillow, fontTools, Android SDK or Gradle is needed here.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$ROOT_DIR"

run_check() {
    if ! "$@"; then
        echo "FAIL: static check failed: $*"
        echo "FAIL"
        exit 1
    fi
}

run_check python3 scripts/check_app_icon.py
run_check python3 scripts/check_workflows.py
run_check python3 scripts/test_check_workflows.py
run_check python3 scripts/check_links.py
run_check python3 scripts/check_app_names.py
run_check python3 scripts/check_project_url.py
run_check python3 scripts/check_maestro_flows.py
run_check python3 scripts/check_iconpack_docs.py
run_check python3 scripts/check_wind_arrows.py
run_check python3 scripts/check_licence_copies.py
run_check python3 scripts/test_check_release_tag.py
run_check python3 scripts/test_check_sh.py
run_check python3 scripts/check_private_data.py
run_check python3 scripts/test_check_private_data.py
run_check python3 scripts/check_widget_ids.py
run_check python3 scripts/test_widget_ids.py
run_check python3 scripts/check_widget_colors.py
run_check python3 scripts/test_widget_colors.py
run_check python3 scripts/test_maestro_helper.py
run_check python3 scripts/test_ui_evidence.py
run_check python3 scripts/test_ui_flow_logic.py
run_check python3 scripts/test_visual_checks.py
run_check python3 scripts/readability_report.py

echo "PASS: static checks"
