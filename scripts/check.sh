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
