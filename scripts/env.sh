#!/usr/bin/env bash
# shellcheck shell=bash
# shellcheck disable=SC2317  # the exit fallbacks are only reached when executed, not sourced
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Source this file before running Gradle or Android SDK tools:
#   source scripts/env.sh
#
# It locates a JDK 17 or 21 and an Android SDK (cmdline-tools, platforms,
# build-tools). Everything is user-local; no sudo is required.

_bitweather_prepend_path() {
    case ":${PATH}:" in
        *":$1:"*) ;;
        *) PATH="$1:${PATH}" ;;
    esac
}

# --- JDK 17 or 21 -----------------------------------------------------------
_bitweather_find_java() {
    local candidate major
    for candidate in \
        "${JAVA_HOME:-}" \
        "$HOME"/tools/jdk-21* \
        "$HOME"/tools/jdk-17* \
        /usr/lib/jvm/java-21-openjdk-amd64 \
        /usr/lib/jvm/java-17-openjdk-amd64; do
        [ -n "$candidate" ] || continue
        [ -x "$candidate/bin/java" ] || continue
        major="$("$candidate/bin/java" -version 2>&1 \
            | sed -n 's/.*version "\([0-9][0-9]*\).*/\1/p' \
            | head -n 1)"
        case "$major" in
            17|21)
                printf '%s\n' "$candidate"
                return 0
                ;;
        esac
    done
    return 1
}

_bitweather_java_home="$(_bitweather_find_java || true)"
if [ -z "$_bitweather_java_home" ]; then
    echo "scripts/env.sh: no JDK 17 or 21 found (looked in ~/tools and /usr/lib/jvm)." >&2
    echo "Install a Temurin 17/21 tarball under ~/tools, e.g. ~/tools/jdk-21." >&2
    return 1 2>/dev/null || exit 1
fi
JAVA_HOME="$_bitweather_java_home"

# --- Android SDK ------------------------------------------------------------
_bitweather_android_home=""
for _bitweather_candidate in \
    "${ANDROID_HOME:-}" \
    "${ANDROID_SDK_ROOT:-}" \
    "$HOME/opt/android-sdk" \
    "$HOME/tools/android-sdk" \
    "$HOME/Android/Sdk"; do
    [ -n "$_bitweather_candidate" ] || continue
    if [ -x "$_bitweather_candidate/cmdline-tools/latest/bin/sdkmanager" ] \
        && [ -d "$_bitweather_candidate/platforms" ] \
        && [ -d "$_bitweather_candidate/build-tools" ]; then
        _bitweather_android_home="$_bitweather_candidate"
        break
    fi
done
if [ -z "$_bitweather_android_home" ]; then
    echo "scripts/env.sh: no usable Android SDK found." >&2
    echo "Expected cmdline-tools/latest, platforms/ and build-tools/ under" >&2
    echo "\$HOME/tools/android-sdk (or \$HOME/opt/android-sdk, \$HOME/Android/Sdk)." >&2
    return 1 2>/dev/null || exit 1
fi
ANDROID_HOME="$_bitweather_android_home"
ANDROID_SDK_ROOT="$_bitweather_android_home"

export JAVA_HOME ANDROID_HOME ANDROID_SDK_ROOT

_bitweather_prepend_path "$ANDROID_HOME/platform-tools"
_bitweather_prepend_path "$ANDROID_HOME/cmdline-tools/latest/bin"
_bitweather_prepend_path "$JAVA_HOME/bin"
if [ -d "$HOME/tools/gradle-9.9.4/bin" ]; then
    _bitweather_prepend_path "$HOME/tools/gradle-9.9.4/bin"
fi
if [ -d "$HOME/.local/bin" ]; then
    _bitweather_prepend_path "$HOME/.local/bin"
fi
export PATH

unset _bitweather_java_home _bitweather_android_home _bitweather_candidate
unset -f _bitweather_find_java _bitweather_prepend_path
