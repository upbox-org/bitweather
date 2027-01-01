#!/usr/bin/env bash
# Run bitweather Maestro UI flows on the bitweather-ui emulator.
set -euo pipefail

ROOT_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
OUT_DIR=${BITWEATHER_OUT_DIR:-"$ROOT_DIR/out"}
MAESTRO_OUT="$OUT_DIR/maestro"
MAESTRO_BIN=${MAESTRO_BIN:-"$HOME/.maestro/bin/maestro"}
AVD_NAME=${BITWEATHER_AVD:-bitweather-ui}
AVD_PORT=${BITWEATHER_AVD_PORT:-5556}
SERIAL="emulator-$AVD_PORT"
PACKAGE=org.upbox.weatherwidget
APK="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
GOLDENS=${BITWEATHER_UI_GOLDENS_DIR:-"$ROOT_DIR/screenshots/maestro"}
GOLDENS_LIST="$ROOT_DIR/scripts/maestro-goldens.txt"
HELPER_PORT=18765
FIXED_CLOCK_COMMAND=122121022026.00
LAUNCHER_PACKAGE=app.lawnchair.upbox.debug

FLOWS=(
    settings_en_de
    fonts_and_packs
    style_settings
    rows_and_formats
    widget_pin
    widget_taps
    widget_settings
    widget_tap_cold
    offline
    diagnostics
)

say() { printf '%s\n' "$*"; }
pass() { printf 'PASS: %s\n' "$*"; }
warn() { printf 'WARN: %s\n' "$*" >&2; }
fail() {
    printf 'FAIL: %s\n' "$*" >&2
    exit 1
}

usage() {
    cat <<'EOF'
usage: scripts/ui-test.sh [flow ...]

Runs the Maestro UI flows in maestro/ against the bitweather-ui emulator.
It boots the AVD once, installs a fresh debug APK per flow with a debug-only
deterministic weather fixture, runs the flows, writes JUnit XML and screenshots
to out/maestro/ and prints PASS or FAIL per flow. It keeps going after a flow
failure and stops the emulator on exit.

Flows: settings_en_de, fonts_and_packs, style_settings, rows_and_formats,
       widget_pin, widget_taps, widget_settings, widget_tap_cold, offline, diagnostics
       (any number of flow names may be passed, with or without .yaml;
       no argument runs all flows in the listed order)

Output:
  out/maestro/junit-<flow>.xml          Maestro JUnit XML per flow
  out/maestro/logs/<flow>.log           Maestro output per flow
  out/maestro/screens/<flow>/*.png      normalized screenshots per flow
  out/maestro/artifacts/<flow>/         raw Maestro artifacts
  out/maestro/logs/widget_taps_*.dumpsys.txt  adb dumpsys evidence
  out/screenshots/                      golden mismatch diff images

Environment:
  BITWEATHER_OUT_DIR       output directory (default: <repo>/out)
  BITWEATHER_AVD           AVD name (default: bitweather-ui)
  BITWEATHER_AVD_PORT      emulator port (default: 5556)
  BITWEATHER_UI_SKIP_BUILD set to 1 to use an existing debug APK
  MAESTRO_BIN              Maestro CLI binary (default: ~/.maestro/bin/maestro)

Maestro analytics is disabled with MAESTRO_CLI_NO_ANALYTICS=1. The script is
intentionally not part of scripts/check.sh because it takes several minutes.
EOF
}

FLOW_ARGS=()
while (( $# > 0 )); do
    case $1 in
        -h | --help)
            usage
            exit 0
            ;;
        -*)
            fail "unknown option: $1"
            ;;
        *)
            flow_arg=${1%.yaml}
            flow_arg=${flow_arg##*/}
            FLOW_ARGS+=("$flow_arg")
            shift
            ;;
    esac
done

[[ -x $MAESTRO_BIN ]] || fail "Maestro CLI not found at $MAESTRO_BIN (install it into ~/.maestro)"
if (( ${#FLOW_ARGS[@]} > 0 )); then
    selected=()
    for flow_arg in "${FLOW_ARGS[@]}"; do
        found=0
        for candidate in "${FLOWS[@]}"; do
            [[ $candidate == "$flow_arg" ]] && found=1
        done
        (( found )) || fail "unknown flow '$flow_arg' (available: ${FLOWS[*]})"
        selected+=("$flow_arg")
    done
    FLOWS=("${selected[@]}")
fi
for flow in "${FLOWS[@]}"; do
    [[ -f "$ROOT_DIR/maestro/$flow.yaml" ]] || fail "missing flow file: maestro/$flow.yaml"
done
[[ -f $GOLDENS_LIST ]] || fail "missing golden list: scripts/maestro-goldens.txt"

if ! source "$ROOT_DIR/scripts/env.sh"; then
    fail "could not source scripts/env.sh"
fi
ADB="$ANDROID_HOME/platform-tools/adb"
EMU="$ANDROID_HOME/emulator/emulator"
[[ -x $ADB ]] || fail "adb missing: $ADB"
[[ -x $EMU ]] || fail "emulator missing: $EMU"
export ANDROID_HOME ANDROID_SDK_ROOT
export PATH="$HOME/.maestro/bin:$PATH"
export MAESTRO_CLI_NO_ANALYTICS=1
export MAESTRO_CLI_ANALYSIS_NOTIFICATION_DISABLED=true
MAESTRO_VERSION=$("$MAESTRO_BIN" --version 2>/dev/null | tail -n1 | tr -d '\r') || true

all_emulator_pids() {
    ps -eo pid=,comm= | awk '$2 ~ /^qemu-system/ {print $1}'
}

refuse_foreign_emulator() {
    local pids
    pids=$(all_emulator_pids)
    if [[ -n $pids ]]; then
        local listing
        listing=$(ps -o pid=,args= -p "$(paste -sd, - <<<"$pids")" 2>/dev/null || true)
        fail "another emulator process is already running that this script did not start (pids: ${pids//$'\n'/ }): ${listing:-unknown}; stop it first, scripts/ui-test.sh never shares or stops a foreign emulator"
    fi
}

if [[ ${BITWEATHER_UI_LIB_ONLY:-0} != 1 ]]; then
    refuse_foreign_emulator
fi

needs_build=0
if [[ ${BITWEATHER_UI_LIB_ONLY:-0} == 1 ]]; then
    :
elif [[ ${BITWEATHER_UI_SKIP_BUILD:-0} != 1 ]]; then
    if [[ ! -f $APK ]]; then
        needs_build=1
    elif [[ -n $(find \
        "$ROOT_DIR/app/src" \
        "$ROOT_DIR/app/build.gradle.kts" \
        "$ROOT_DIR/build.gradle.kts" \
        "$ROOT_DIR/settings.gradle.kts" \
        "$ROOT_DIR/gradle/libs.versions.toml" \
        -newer "$APK" -print -quit 2>/dev/null) ]]; then
        needs_build=1
    fi
fi
if (( needs_build )); then
    say "==> building debug APK"
    (cd "$ROOT_DIR" && ./gradlew --no-daemon --max-workers=2 --console=plain assembleDebug) ||
        fail "building the debug APK failed"
fi
if [[ ${BITWEATHER_UI_LIB_ONLY:-0} != 1 ]]; then
    [[ -f $APK ]] || fail "debug APK not found: $APK (run scripts/check.sh or omit BITWEATHER_UI_SKIP_BUILD)"
fi

emu_pids() {
    ps -eo pid=,comm=,args= | awk -v avd="$AVD_NAME" '
        $2 ~ /^qemu-system/ {
            for (i = 1; i <= NF; i++) {
                if ($i == "-avd" && $(i + 1) == avd) {
                    print $1
                    break
                }
            }
        }'
}

is_running() {
    [[ -n $(emu_pids) ]]
}

is_booted() {
    [[ $("$ADB" -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]]
}

stop_emulator() {
    local pids deadline
    if ! is_running; then
        return 0
    fi
    if "$ADB" -s "$SERIAL" get-state >/dev/null 2>&1; then
        "$ADB" -s "$SERIAL" emu kill >/dev/null 2>&1 || true
    fi
    deadline=$((SECONDS + 60))
    while (( SECONDS < deadline )) && is_running; do
        sleep 1
    done
    pids=$(emu_pids)
    if [[ -n $pids ]]; then
        warn "emulator did not exit, sending TERM: $pids"
        # shellcheck disable=SC2086
        kill -TERM $pids 2>/dev/null || true
        sleep 5
        pids=$(emu_pids)
        if [[ -n $pids ]]; then
            warn "emulator still running, sending KILL: $pids"
            # shellcheck disable=SC2086
            kill -KILL $pids 2>/dev/null || true
            sleep 2
        fi
    fi
    rm -f "$OUT_DIR/emulator-ui.pid"
    find "$HOME/.android/avd/$AVD_NAME.avd" -maxdepth 1 -name '*.lock' -type d -exec rm -rf {} + 2>/dev/null || true
    ! is_running
}

set_fixed_clock() {
    local tz out
    tz=$("$ADB" -s "$SERIAL" shell getprop persist.sys.timezone 2>/dev/null | tr -d '\r' || true)
    if [[ $tz != "Europe/Berlin" ]]; then
        "$ADB" -s "$SERIAL" shell cmd alarm set-timezone Europe/Berlin >/dev/null 2>&1 || true
    fi
    "$ADB" -s "$SERIAL" shell settings put global auto_time 0 >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell settings put global auto_time_zone 0 >/dev/null 2>&1 || true
    out=$("$ADB" -s "$SERIAL" shell date "$FIXED_CLOCK_COMMAND" 2>&1) || {
        printf 'could not set fixed AVD clock: %s\n' "$out" >&2
        return 1
    }
    return 0
}

airplane_mode_on() {
    "$ADB" -s "$SERIAL" shell cmd connectivity airplane-mode enable >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell settings put global airplane_mode_on 1 >/dev/null 2>&1 || true
}

airplane_mode_off() {
    "$ADB" -s "$SERIAL" shell cmd connectivity airplane-mode disable >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell settings put global airplane_mode_on 0 >/dev/null 2>&1 || true
}

LAST_ERROR_DETAIL=
check_stored_last_error() {
    local flow=$1 stage=$2 out parsed rc
    LAST_ERROR_DETAIL=
    [[ $flow == offline ]] && return 0
    if ! out=$("$ADB" -s "$SERIAL" shell run-as "$PACKAGE" \
        cat shared_prefs/weather_settings.xml 2>&1); then
        LAST_ERROR_DETAIL="could not read stored last_error $stage: $(printf '%s' "$out" | tail -n1)"
        printf 'FAIL: %s\n' "$LAST_ERROR_DETAIL" >&2
        return 1
    fi
    parsed=$(printf '%s' "$out" | python3 -c '
import sys
import xml.etree.ElementTree as ET
try:
    root = ET.fromstring(sys.stdin.read())
except Exception as exc:
    print(f"invalid prefs XML: {exc}", file=sys.stderr)
    sys.exit(2)
for node in root.findall("string"):
    if node.get("name") == "last_error":
        print((node.text or "").strip())
        break
' 2>&1)
    rc=$?
    if (( rc != 0 )); then
        LAST_ERROR_DETAIL="could not parse stored last_error $stage: $parsed"
        printf 'FAIL: %s\n' "$LAST_ERROR_DETAIL" >&2
        return 1
    fi
    if [[ -n ${parsed//[[:space:]]/} ]]; then
        LAST_ERROR_DETAIL="stored last_error is not empty $stage: ${parsed//$'\n'/ }"
        printf 'FAIL: %s\n' "$LAST_ERROR_DETAIL" >&2
        return 1
    fi
    return 0
}

collect_evidence() {
    local flow=$1 reason=$2
    LAST_EVIDENCE_DIR=
    LAST_WIDGET_DELETIONS=
    local ev_dir
    ev_dir=$(python3 "$ROOT_DIR/scripts/ui_evidence.py" \
        --adb "$ADB" --serial "$SERIAL" --out-dir "$OUT_DIR" \
        --flow "$flow" --reason "$reason" \
        --launcher-package "$LAUNCHER_PACKAGE" 2>/dev/null | tail -n1 || true)
    LAST_EVIDENCE_DIR=$ev_dir
    if [[ -n $ev_dir && -f "$ev_dir/widget_deletions.txt" ]]; then
        if ! grep -qx 'none' "$ev_dir/widget_deletions.txt"; then
            LAST_WIDGET_DELETIONS=$(paste -sd';' "$ev_dir/widget_deletions.txt")
            say "EVIDENCE: widget deleted by launcher: $LAST_WIDGET_DELETIONS"
        fi
    fi
    if [[ -n $ev_dir ]]; then
        say "EVIDENCE: saved $ev_dir"
    else
        warn "could not save failure evidence for $flow"
    fi
    return 0
}

wait_for_launcher_workspace() {
    local limit=${1:-60} deadline out
    deadline=$((SECONDS + limit))
    while (( SECONDS < deadline )); do
        out=$("$ADB" -s "$SERIAL" shell logcat -d -s LoaderTask 2>/dev/null | tr -d '\r' || true)
        if [[ $out == *"loading workspace complete"* ]]; then
            say "==> launcher home screen loaded (LoaderTask)"
            return 0
        fi
        sleep 2
    done
    warn "no 'loading workspace complete' from LoaderTask within ${limit}s; continuing"
    return 0
}

boot_emulator() {
    local i focus home_pkg
    mkdir -p "$OUT_DIR"
    refuse_foreign_emulator
    if ! is_running; then
        if "$ADB" devices | grep -q "^${SERIAL}[[:space:]]"; then
            fail "$SERIAL is occupied although no $AVD_NAME process is running (set BITWEATHER_AVD_PORT)"
        fi
        say "==> starting $AVD_NAME (port $AVD_PORT, headless)"
        setsid nohup "$EMU" \
            -avd "$AVD_NAME" \
            -port "$AVD_PORT" \
            -no-window -no-audio -no-boot-anim \
            -no-snapshot-save -no-metrics \
            -gpu swiftshader_indirect \
            >>"$OUT_DIR/emulator-ui.log" 2>&1 &
        printf '%s\n' "$!" >"$OUT_DIR/emulator-ui.pid"
    else
        say "==> using running $AVD_NAME (port $AVD_PORT)"
    fi
    AVD_PREPARED=1
    if ! "$ADB" -s "$SERIAL" wait-for-device >/dev/null 2>&1; then
        # wait-for-device can race with emulator startup; poll instead.
        :
    fi
    local deadline=$((SECONDS + 300))
    while (( SECONDS < deadline )); do
        if [[ $("$ADB" -s "$SERIAL" get-state 2>/dev/null || true) == device ]] && is_booted; then
            break
        fi
        sleep 2
    done
    if ! is_booted; then
        tail -n 30 "$OUT_DIR/emulator-ui.log" >&2 || true
        collect_evidence "boot" "$AVD_NAME did not boot within 300s"
        fail "$AVD_NAME did not boot within 300s"
    fi
    "$ADB" -s "$SERIAL" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell wm dismiss-keyguard >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell svc power stayon true >/dev/null 2>&1 || true
    # Hosted emulator runs can be CPU-starved; keep animations off and prevent
    # system ANR dialogs from covering the UI under test.
    "$ADB" -s "$SERIAL" shell settings put global window_animation_scale 0 >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell settings put global transition_animation_scale 0 >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell settings put global animator_duration_scale 0 >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell settings put global hide_error_dialogs 1 >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
    local role_fixed=0 role_out
    for ((i = 0; i < 30; i++)); do
        home_pkg=$("$ADB" -s "$SERIAL" shell cmd package resolve-activity --brief \
            -a android.intent.action.MAIN -c android.intent.category.HOME 2>/dev/null |
            tr -d '\r' | tail -n1 | cut -d/ -f1 || true)
        focus=$("$ADB" -s "$SERIAL" shell dumpsys window 2>/dev/null |
            tr -d '\r' | grep 'mCurrentFocus=' || true)
        if [[ $home_pkg == "$LAUNCHER_PACKAGE" && $focus == *"$LAUNCHER_PACKAGE/"* ]]; then
            break
        fi
        if (( i == 3 && role_fixed == 0 )); then
            role_fixed=1
            say "==> default HOME launcher missing or not in front (home=${home_pkg:-none}, focus=${focus:-none}); setting role to $LAUNCHER_PACKAGE"
            role_out=$("$ADB" -s "$SERIAL" shell cmd role add-role-holder --user 0 android.app.role.HOME "$LAUNCHER_PACKAGE" 2>&1 | tr -d '\r' || true)
            say "==> cmd role add-role-holder: ${role_out:-no output}"
            "$ADB" -s "$SERIAL" shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
        fi
        "$ADB" -s "$SERIAL" shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
        sleep 2
    done
    if [[ $home_pkg != "$LAUNCHER_PACKAGE" || $focus != *"$LAUNCHER_PACKAGE/"* ]]; then
        collect_evidence "boot" "HOME launcher is not $LAUNCHER_PACKAGE (home=${home_pkg:-none}, focus=${focus:-none})"
        fail "HOME launcher is not $LAUNCHER_PACKAGE (home=${home_pkg:-none}, focus=${focus:-none}); the widget pin would be lost"
    fi
    wait_for_launcher_workspace 60
    # The emulator image is userdebug: run adbd as root so the helper can set
    # the fixed AVD clock and read Breezy's database for the daily-list log.
    "$ADB" -s "$SERIAL" root >/dev/null 2>&1 || true
    sleep 2
    deadline=$((SECONDS + 120))
    while (( SECONDS < deadline )); do
        if [[ $("$ADB" -s "$SERIAL" get-state 2>/dev/null || true) == device ]] && is_booted; then
            break
        fi
        sleep 1
    done
    if ! set_fixed_clock; then
        collect_evidence "boot" "could not set fixed AVD clock"
        fail "could not set fixed AVD clock on $SERIAL"
    fi
    # One flow logs thousands of lines; 16 MB keeps the ring buffer reaching
    # back to the flow start so the crash check does not have to guess.
    "$ADB" -s "$SERIAL" shell logcat -G 16M >/dev/null 2>&1 || true
    pass "$AVD_NAME booted (${home_pkg:-unknown launcher})"
}

HELPER_PID=
AVD_PREPARED=0
cleanup() {
    local rc=$?
    trap - EXIT
    if [[ -n ${HELPER_PID:-} ]]; then
        kill "$HELPER_PID" >/dev/null 2>&1 || true
        wait "$HELPER_PID" >/dev/null 2>&1 || true
    fi
    if [[ -x ${ADB:-} && -d ${OUT_DIR:-} ]]; then
        if [[ -n ${SERIAL:-} && $("$ADB" -s "$SERIAL" get-state 2>/dev/null || true) == device ]]; then
            airplane_mode_off
        fi
    fi
    if (( AVD_PREPARED )); then
        stop_emulator >/dev/null 2>&1 || warn "could not stop $AVD_NAME"
    fi
    exit "$rc"
}
trap cleanup EXIT

start_helper() {
    mkdir -p "$MAESTRO_OUT/logs" "$MAESTRO_OUT/screens" "$MAESTRO_OUT/artifacts" "$OUT_DIR/screenshots"
    python3 "$ROOT_DIR/scripts/maestro_helper.py" \
        --port "$HELPER_PORT" \
        --serial "$SERIAL" \
        --adb "$ADB" \
        --log-dir "$MAESTRO_OUT/logs" \
        --apk "$APK" \
        >"$MAESTRO_OUT/logs/helper.log" 2>&1 &
    HELPER_PID=$!
    local i ready=0
    for ((i = 0; i < 50; i++)); do
        if python3 - "$HELPER_PORT" <<'PY' >/dev/null 2>&1
import sys, urllib.request
urllib.request.urlopen(f"http://127.0.0.1:{sys.argv[1]}/health", timeout=1).read()
PY
        then
            ready=1
            break
        fi
        kill -0 "$HELPER_PID" 2>/dev/null || break
        sleep 0.2
    done
    if (( ! ready )); then
        tail -n 20 "$MAESTRO_OUT/logs/helper.log" >&2 || true
        fail "Maestro helper server did not start on port $HELPER_PORT"
    fi
}

warm_breezy() {
    local deadline top windows focus ready=0
    "$ADB" -s "$SERIAL" shell am start -n \
        "org.breezyweather/.ui.main.MainActivity" >/dev/null 2>&1 || true
    deadline=$((SECONDS + 60))
    while (( SECONDS < deadline )); do
        top=$("$ADB" -s "$SERIAL" shell dumpsys activity activities 2>/dev/null |
            tr -d '\r' | grep -E 'topResumedActivity=|ResumedActivity:' | head -n1 || true)
        if [[ $top == *"org.breezyweather"*"ui.main.MainActivity"* ]]; then
            windows=$("$ADB" -s "$SERIAL" shell dumpsys window windows 2>/dev/null | tr -d '\r')
            focus=$("$ADB" -s "$SERIAL" shell dumpsys window 2>/dev/null |
                tr -d '\r' | grep 'mCurrentFocus=' | head -n1 || true)
            # An old window record may still say HAS_DRAWN. Require the new
            # Breezy MainActivity to be the current focus as well, or the flow
            # could start while Breezy is still coming to the front.
            if [[ $focus == *"org.breezyweather/org.breezyweather.ui.main.MainActivity"* ||
                $focus == *"org.breezyweather/.ui.main.MainActivity"* ]] &&
                awk '
                /Window #[0-9]+ Window\{/ {
                    if (block && ready && drawn) ok = 1
                    block = 0; ready = 0; drawn = 0
                }
                /Window\{.*org\.breezyweather\/org\.breezyweather\.ui\.main\.MainActivity\}/ { block = 1 }
                block && /isReadyForDisplay\(\)=true/ { ready = 1 }
                block && /mDrawState=HAS_DRAWN/ { drawn = 1 }
                END { exit !(ok || (block && ready && drawn)) }
            ' <<<"$windows"; then
                # Let the page settle before leaving it so the tap flow does
                # not meet a still-starting Breezy.
                sleep 1
                ready=1
                break
            fi
        fi
        sleep 1
    done
    "$ADB" -s "$SERIAL" shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
    if (( ! ready )); then
        printf 'Breezy main page did not draw and become focused within 60 s\n' >&2
        return 1
    fi
    deadline=$((SECONDS + 15))
    while (( SECONDS < deadline )); do
        top=$("$ADB" -s "$SERIAL" shell dumpsys activity activities 2>/dev/null |
            tr -d '\r' | grep -E 'topResumedActivity=|ResumedActivity:' | head -n1 || true)
        focus=$("$ADB" -s "$SERIAL" shell dumpsys window 2>/dev/null |
            tr -d '\r' | grep 'mCurrentFocus=' | head -n1 || true)
        if [[ $top == *"$LAUNCHER_PACKAGE/"* && $focus == *"$LAUNCHER_PACKAGE/"* ]]; then
            return 0
        fi
        sleep 1
    done
    printf 'HOME did not return to %s within 15 s after Breezy warm-up\n' \
        "$LAUNCHER_PACKAGE" >&2
    return 1
}

logcat_line_after() {
    local dump=$1 mark=$2
    printf '%s\n' "$dump" | awk -v mark="$mark" '
        /^[0-9]+(\.[0-9]+)?[[:space:]]/ && ($1 + 0) >= (mark + 0) { print; exit }
    '
}

prepare_flow_start_markers() {
    local flow=$1 clear_mark=$2
    local log_help="" marker_out="" main_dump="" system_dump="" main_line="" system_line=""
    local marker_supported=0
    if log_help=$("$ADB" -s "$SERIAL" shell log --help 2>&1); then
        :
    fi
    if [[ $log_help == *"-b"* ]]; then
        marker_supported=1
    fi
    if (( marker_supported == 0 )); then
        # The image's log command has no -b: wait until both buffers really
        # hold a line logged after the clear, then let the caller read the start.
        local limit=20
        local deadline=$((SECONDS + limit))
        while (( SECONDS < deadline )); do
            if ! main_dump=$("$ADB" -s "$SERIAL" shell logcat -d -b main -v epoch 2>&1); then
                printf 'could not read main logcat buffer after clear: %s\n' "$main_dump" >&2
                return 1
            fi
            if ! system_dump=$("$ADB" -s "$SERIAL" shell logcat -d -b system -v epoch 2>&1); then
                printf 'could not read system logcat buffer after clear: %s\n' "$system_dump" >&2
                return 1
            fi
            main_line=$(logcat_line_after "$main_dump" "$clear_mark")
            system_line=$(logcat_line_after "$system_dump" "$clear_mark")
            if [[ -n $main_line && -n $system_line ]]; then
                printf '%s\n' "$main_line" > "$MAESTRO_OUT/logs/flow-start-first-main.log"
                printf '%s\n' "$system_line" > "$MAESTRO_OUT/logs/flow-start-first-system.log"
                return 0
            fi
            sleep 0.5
        done
        printf 'no line after clear in main (%s) and system (%s) logcat buffers within %ss\n' \
            "$([[ -n $main_line ]] && echo yes || echo no)" \
            "$([[ -n $system_line ]] && echo yes || echo no)" \
            "$limit" >&2
        return 1
    fi
    if ! marker_out=$("$ADB" -s "$SERIAL" shell log -b main -t BitweatherFlowStart "flow=$flow start-marker" 2>&1); then
        printf 'could not write BitweatherFlowStart marker to main logcat buffer: %s\n' "$marker_out" >&2
        return 1
    fi
    if ! marker_out=$("$ADB" -s "$SERIAL" shell log -b system -t BitweatherFlowStart "flow=$flow start-marker" 2>&1); then
        printf 'could not write BitweatherFlowStart marker to system logcat buffer: %s\n' "$marker_out" >&2
        return 1
    fi
    if ! main_dump=$("$ADB" -s "$SERIAL" shell logcat -d -b main -v epoch 2>&1); then
        printf 'could not read main logcat buffer for start marker: %s\n' "$main_dump" >&2
        return 1
    fi
    if ! system_dump=$("$ADB" -s "$SERIAL" shell logcat -d -b system -v epoch 2>&1); then
        printf 'could not read system logcat buffer for start marker: %s\n' "$system_dump" >&2
        return 1
    fi
    if [[ $main_dump != *BitweatherFlowStart* ]]; then
        printf 'BitweatherFlowStart marker missing in main logcat buffer after writing\n' >&2
        return 1
    fi
    if [[ $system_dump != *BitweatherFlowStart* ]]; then
        printf 'BitweatherFlowStart marker missing in system logcat buffer after writing\n' >&2
        return 1
    fi
    printf '%s\n' "$main_dump" | grep 'BitweatherFlowStart' | tail -n1 > "$MAESTRO_OUT/logs/flow-start-marker-main.log"
    printf '%s\n' "$system_dump" | grep 'BitweatherFlowStart' | tail -n1 > "$MAESTRO_OUT/logs/flow-start-marker-system.log"
    return 0
}

prepare_flow() {
    local flow=$1 stale=false breezy_flow=false out
    mkdir -p "$MAESTRO_OUT/logs"
    [[ $flow == offline ]] && stale=true
    [[ $flow == widget_taps || $flow == widget_tap_cold ]] && breezy_flow=true
    "$ADB" -s "$SERIAL" shell input keyevent KEYCODE_HOME >/dev/null 2>&1 || true
    airplane_mode_off
    # Boot and clock changes send broadcasts to the installed old copy (for
    # example TIME_SET to BitweatherWidgetProvider). Drain them before
    # replacing the package; a delayed delivery after reinstall can start a
    # process with the old UID and crash inside the framework.
    if ! out=$(timeout 120 "$ADB" -s "$SERIAL" shell am wait-for-broadcast-idle 2>&1); then
        printf 'broadcast queue did not become idle: %s\n' "$out" >&2
        return 1
    fi
    if "$ADB" -s "$SERIAL" shell pm path "$PACKAGE" 2>/dev/null | grep -q '^package:'; then
        if ! out=$("$ADB" -s "$SERIAL" uninstall "$PACKAGE" 2>&1); then
            printf 'uninstall failed: %s\n' "$out" >&2
            return 1
        fi
    fi
    if "$ADB" -s "$SERIAL" shell pm path "$PACKAGE" 2>/dev/null | grep -q '^package:'; then
        printf 'package still installed after uninstall\n' >&2
        return 1
    fi
    if ! out=$("$ADB" -s "$SERIAL" install "$APK" 2>&1); then
        printf '%s\n' "$out" >&2
        return 1
    fi
    "$ADB" -s "$SERIAL" shell cmd locale set-app-locales "$PACKAGE" --locales en-US >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell pm enable org.breezyweather >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell pm enable org.breezyweather.debug >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell pm revoke "$PACKAGE" org.breezyweather.READ_PROVIDER >/dev/null 2>&1 || true
    "$ADB" -s "$SERIAL" shell pm revoke "$PACKAGE" org.breezyweather.debug.READ_PROVIDER >/dev/null 2>&1 || true
    if [[ $flow == settings_en_de ]]; then
        "$ADB" -s "$SERIAL" shell am force-stop com.android.settings >/dev/null 2>&1 || true
        "$ADB" -s "$SERIAL" shell am force-stop com.android.settings.intelligence >/dev/null 2>&1 || true
    fi
    if [[ $flow == widget_taps || $flow == widget_tap_cold ]]; then
        # Restore the recorded Breezy Weather 6.2.3 database whose raw daily
        # list starts with 2026-12-20 (yesterday under the fixed clock). Boot
        # may refresh Breezy from the live API with the host date otherwise.
        local breezy_fixture="$ROOT_DIR/maestro/fixtures/breezyweather.db"
        local breezy_db=/data/data/org.breezyweather/databases/breezyweather.db
        local uid gid
        [[ -f $breezy_fixture ]] || {
            printf 'missing Breezy fixture: %s\n' "$breezy_fixture" >&2
            return 1
        }
        "$ADB" -s "$SERIAL" shell am force-stop org.breezyweather >/dev/null 2>&1 || true
        if ! out=$("$ADB" -s "$SERIAL" push "$breezy_fixture" /data/local/tmp/breezyweather.db 2>&1); then
            printf '%s\n' "$out" >&2
            return 1
        fi
        uid=$("$ADB" -s "$SERIAL" shell stat -c '%u' "$breezy_db" 2>/dev/null | tr -d '\r' || true)
        gid=$("$ADB" -s "$SERIAL" shell stat -c '%g' "$breezy_db" 2>/dev/null | tr -d '\r' || true)
        [[ -n $uid && -n $gid ]] || {
            printf 'Breezy database not present on AVD: %s\n' "$breezy_db" >&2
            return 1
        }
        out=$("$ADB" -s "$SERIAL" shell \
            "chmod 644 /data/local/tmp/breezyweather.db && cp /data/local/tmp/breezyweather.db $breezy_db && rm -f ${breezy_db}-wal ${breezy_db}-shm && chown $uid $breezy_db && chgrp $gid $breezy_db && chmod 600 $breezy_db && restorecon $breezy_db" 2>&1) || {
            printf '%s\n' "$out" >&2
            return 1
        }
    fi
    if ! set_fixed_clock; then
        printf 'could not set fixed AVD clock\n' >&2
        return 1
    fi
    airplane_mode_on
    local fixture_args=(
        shell am broadcast
        -n "$PACKAGE/.debug.FixtureReceiver"
        -a org.upbox.weatherwidget.debug.FIXTURE
        --ez stale "$stale"
    )
    [[ $breezy_flow == true ]] && fixture_args+=(--ez breezy true)
    fixture_args+=(--include-stopped-packages)
    out=$("$ADB" -s "$SERIAL" "${fixture_args[@]}" 2>&1) || {
        printf '%s\n' "$out" >&2
        return 1
    }
    [[ $out == *"Broadcast completed"* ]] || {
        printf '%s\n' "$out" >&2
        return 1
    }
    if ! check_stored_last_error "$flow" "after preparing $flow"; then
        return 1
    fi
    if [[ $flow == widget_taps ]]; then
        # Warm Breezy once before the crash window; its first cold start on a
        # busy host can take longer than the 5 s input dispatching limit.
        if ! warm_breezy; then
            printf 'Breezy warm-up failed\n' >&2
            return 1
        fi
        if ! check_stored_last_error "$flow" "after Breezy warm-up"; then
            return 1
        fi
    fi
    # Keep enough history for the crash check and start its window at the
    # device's own clock (the emulator wall clock is fixed to 2026-12-21).
    # Clearing a buffer removes every line before the start; mark both buffers
    # and verify the markers are really there before taking the start time.
    "$ADB" -s "$SERIAL" shell logcat -G 16M >/dev/null 2>&1 || true
    local clear_mark
    clear_mark=$("$ADB" -s "$SERIAL" shell date +%s.%N 2>/dev/null | tr -d '\r' | tail -n1 || true)
    if [[ -z $clear_mark ]]; then
        printf 'could not read device time before logcat clear\n' >&2
        return 1
    fi
    "$ADB" -s "$SERIAL" logcat -c >/dev/null 2>&1 || true
    if ! prepare_flow_start_markers "$flow" "$clear_mark"; then
        return 1
    fi
    local flow_start
    flow_start=$("$ADB" -s "$SERIAL" shell date +%s.%N 2>/dev/null | tr -d '\r' | tail -n1 || true)
    if [[ -z $flow_start ]]; then
        printf 'could not read device flow start time\n' >&2
        return 1
    fi
    printf '%s\n' "$flow_start" > "$MAESTRO_OUT/logs/flow-start-time.txt"
    return 0
}

flow_goldens() {
    local flow=$1 line
    while IFS= read -r line; do
        line=${line%%#*}
        line=${line//[[:space:]]/}
        [[ -n $line && $line == "$flow/"* ]] && printf '%s\n' "$line"
    done <"$GOLDENS_LIST"
}

check_different() {
    local flow=$1 a=$2 b=$3
    local pa="$MAESTRO_OUT/screens/$flow/$a" pb="$MAESTRO_OUT/screens/$flow/$b"
    local out
    if ! out=$(python3 "$ROOT_DIR/scripts/screenshots_diff.py" different --a "$pa" --b "$pb" --bounds "$MAESTRO_OUT/bounds" 2>&1); then
        POST_DETAIL="$out"
        return 1
    fi
    return 0
}

post_check() {
    local flow=$1
    POST_DETAIL=
    local expected=() line log
    while IFS= read -r line; do
        expected+=("$line")
    done < <(flow_goldens "$flow")
    if (( ${#expected[@]} > 0 )); then
        for line in "${expected[@]}"; do
            if [[ ! -f "$MAESTRO_OUT/screens/$line" ]]; then
                POST_DETAIL="missing home screenshot $line"
                return 1
            fi
        done
        local color_detail= color_failed=0
        if ! python3 "$ROOT_DIR/scripts/check_widget_colors.py" \
            --source "$MAESTRO_OUT/screens" \
            --bounds "$MAESTRO_OUT/bounds" \
            "${expected[@]}" >"$MAESTRO_OUT/logs/${flow}_colors.log" 2>&1; then
            color_failed=1
            color_detail=$(grep -m1 '^FAIL' "$MAESTRO_OUT/logs/${flow}_colors.log" || true)
            [[ -n $color_detail ]] || color_detail="blended widget colours; see ${MAESTRO_OUT#"$ROOT_DIR"/}/logs/${flow}_colors.log"
        fi
        if [[ ${BITWEATHER_UI_GOLDEN_MODE:-verify} == record ]]; then
            mkdir -p "$GOLDENS"
            if ! python3 "$ROOT_DIR/scripts/screenshots_diff.py" record \
                --goldens "$GOLDENS" \
                --source "$MAESTRO_OUT/screens" \
                --bounds "$MAESTRO_OUT/bounds" \
                --regions "$GOLDENS/regions.json" \
                "${expected[@]}" >"$MAESTRO_OUT/logs/${flow}_record.log" 2>&1; then
                POST_DETAIL=$(grep -m1 '^FAIL' "$MAESTRO_OUT/logs/${flow}_record.log" || true)
                [[ -n $POST_DETAIL ]] || POST_DETAIL="Maestro golden record failed; see ${MAESTRO_OUT#"$ROOT_DIR"/}/logs/${flow}_record.log"
                return 1
            fi
        elif ! python3 "$ROOT_DIR/scripts/screenshots_diff.py" verify \
            --goldens "$GOLDENS" \
            --source "$MAESTRO_OUT/screens" \
            --bounds "$MAESTRO_OUT/bounds" \
            --out "$OUT_DIR/screenshots" \
            "${expected[@]}" >"$MAESTRO_OUT/logs/${flow}_goldens.log" 2>&1; then
            POST_DETAIL=$(grep -m1 '^FAIL' "$MAESTRO_OUT/logs/${flow}_goldens.log" || true)
            [[ -n $POST_DETAIL ]] || POST_DETAIL="Maestro golden mismatch; see ${MAESTRO_OUT#"$ROOT_DIR"/}/logs/${flow}_goldens.log"
            return 1
        fi
        if (( color_failed )); then
            POST_DETAIL=$color_detail
            return 1
        fi
    fi
    case $flow in
        settings_en_de)
            for line in settings_en_de_main_en settings_en_de_settings_en settings_en_de_main_de settings_en_de_settings_de settings_en_de_main_restored; do
                if [[ ! -f "$MAESTRO_OUT/screens/$flow/$line.png" ]]; then
                    POST_DETAIL="missing screenshot $line.png"
                    return 1
                fi
            done
            ;;
        fonts_and_packs)
            check_different "$flow" fonts_and_packs_font_press_start_2p.png fonts_and_packs_font_micro5.png || return 1
            check_different "$flow" fonts_and_packs_font_press_start_2p.png fonts_and_packs_font_jersey15.png || return 1
            check_different "$flow" fonts_and_packs_pack_default.png fonts_and_packs_pack_mono.png || return 1
            check_different "$flow" fonts_and_packs_pack_default.png fonts_and_packs_pack_dark.png || return 1
            ;;
        style_settings)
            check_different "$flow" style_settings_preset_amber.png style_settings_hex_123abc.png || return 1
            check_different "$flow" style_settings_outline.png style_settings_outline_off.png || return 1
            ;;
        rows_and_formats)
            check_different "$flow" rows_and_formats_rows_all_off.png rows_and_formats_rows_all_on.png || return 1
            check_different "$flow" rows_and_formats_forecast_3.png rows_and_formats_forecast_5.png || return 1
            check_different "$flow" rows_and_formats_date_numeric.png rows_and_formats_date_day_month.png || return 1
            check_different "$flow" rows_and_formats_time_12h.png rows_and_formats_time_24h.png || return 1
            check_different "$flow" rows_and_formats_pressure_inhg.png rows_and_formats_pressure_mmhg.png || return 1
            ;;
        widget_taps)
            local entry name expect
            for entry in \
                "clock:com.android.deskclock/.DeskClock" \
                "date:com.android.calendar/.AllInOneActivity" \
                "place:org.breezyweather/.ui.main.MainActivity" \
                "forecast:org.breezyweather/.ui.details.DetailsActivity" \
                "forecast_column2:org.breezyweather/.ui.details.DetailsActivity" \
                "forecast_revoked:org.breezyweather/.ui.details.DetailsActivity"; do
                name=${entry%%:*}
                expect=${entry#*:}
                log="$MAESTRO_OUT/logs/widget_taps_${name}.dumpsys.txt"
                if [[ ! -f $log ]]; then
                    POST_DETAIL="missing dumpsys evidence $log"
                    return 1
                fi
                if ! grep -Eq "(topResumedActivity=|ResumedActivity:).*${expect//./\\.}" "$log"; then
                    POST_DETAIL="dumpsys activity check for $name missing top resumed $expect"
                    return 1
                fi
            done
            log="$MAESTRO_OUT/logs/widget_taps_breezy_daily.log"
            if [[ ! -f $log ]]; then
                POST_DETAIL="missing Breezy daily-list log $log"
                return 1
            fi
            if ! grep -Fq "Breezy daily dates (first 5): 2026-12-20," "$log" ||
                ! grep -Fq "Breezy list starts with yesterday: YES" "$log"; then
                POST_DETAIL="Breezy daily list does not start with yesterday: case NOT proven here ($log)"
                return 1
            fi
            for name in widget_taps_forecast_today widget_taps_forecast_column2 widget_taps_forecast_revoked; do
                log="$MAESTRO_OUT/logs/widget_taps_breezy_${name}.txt"
                if [[ ! -f $log ]]; then
                    POST_DETAIL="missing Breezy selected-day evidence $log"
                    return 1
                fi
                if ! grep -Fq "PASS: selected date in Breezy contains expected day number" "$log"; then
                    POST_DETAIL="Breezy selected-day evidence failed $log"
                    return 1
                fi
            done
            log="$MAESTRO_OUT/logs/widget_taps_intent_widget_taps_place_open_meteo.log"
            if [[ ! -f $log ]] || ! grep -Fq "PASS: intent contains" "$log"; then
                POST_DETAIL="Open-Meteo place link intent evidence missing or failed: $log"
                return 1
            fi
            log="$MAESTRO_OUT/logs/widget_taps_nocrash.log"
            if [[ ! -f $log ]] || ! grep -Fq "PASS: no fatal crash or ANR" "$log"; then
                POST_DETAIL="crash check missing or failed: $log"
                return 1
            fi
            ;;
        widget_settings)
            for line in widget_settings_config widget_settings_home \
                widget_settings_launcher_home widget_settings_launcher_config \
                widget_settings_reinstall_hold widget_settings_reinstall_config; do
                if [[ ! -f "$MAESTRO_OUT/screens/$flow/$line.png" ]]; then
                    POST_DETAIL="missing screenshot $line.png"
                    return 1
                fi
            done
            for log in widget_settings_open widget_settings_back_home \
                widget_settings_drag_open widget_settings_drag_back \
                widget_settings_launcher_front widget_settings_launcher_open \
                widget_settings_launcher_back widget_settings_reinstall_open \
                widget_settings_reinstall_back; do
                if [[ ! -f "$MAESTRO_OUT/logs/${log}.dumpsys.txt" ]]; then
                    POST_DETAIL="missing activity evidence for $log"
                    return 1
                fi
            done
            if [[ ! -f "$MAESTRO_OUT/screens/$flow/widget_settings_drag.png" ]]; then
                POST_DETAIL="missing drag evidence widget_settings_drag.png"
                return 1
            fi
            log="$MAESTRO_OUT/logs/widget_settings_drag.log"
            if [[ ! -f $log ]] || ! grep -Fq "PASS:" "$log" ||
                ! grep -Fq "widgets unchanged" "$log"; then
                POST_DETAIL="drag proof missing or failed: $log"
                return 1
            fi
            log="$MAESTRO_OUT/logs/widget_settings_launcher_add.log"
            if [[ ! -f $log ]] || ! grep -Fq "PASS:" "$log" ||
                ! grep -Fq "WidgetConfigActivity" "$log"; then
                POST_DETAIL="launcher add silent proof missing or failed: $log"
                return 1
            fi
            if [[ ! -f "$MAESTRO_OUT/logs/widget_settings_reinstall_hold.xml" ]]; then
                POST_DETAIL="missing resize frame dump widget_settings_reinstall_hold.xml"
                return 1
            fi
            ;;
        widget_tap_cold)
            log="$MAESTRO_OUT/logs/widget_tap_cold_proof.log"
            if [[ $(grep -c "^PASS: the tap started Breezy" "$log" 2>/dev/null) != 2 ]]; then
                POST_DETAIL="no proof that both taps met a stopped, slowly starting Breezy: $log"
                return 1
            fi
            ;;
    esac
    return 0
}

FAILURES=()
run_flow() {
    local flow=$1
    local flow_file="$ROOT_DIR/maestro/$flow.yaml"
    local flow_art="$MAESTRO_OUT/artifacts/$flow"
    local junit="$MAESTRO_OUT/junit-$flow.xml"
    local log="$MAESTRO_OUT/logs/$flow.log"
    local screen_dir="$MAESTRO_OUT/screens/$flow"
    local rc=0 detail= flow_try helper_mark=0 maestro_ran=0
    for flow_try in 1 2; do
        detail=
        rc=0
        rm -rf -- "$flow_art" "$screen_dir" "$junit" "$log"
        if [[ $flow == widget_taps ]]; then
            rm -f -- "$MAESTRO_OUT/logs/widget_taps_"*.dumpsys.txt
        fi
        if [[ $flow == widget_tap_cold ]]; then
            rm -f -- "$MAESTRO_OUT/logs/widget_tap_cold_proof.log"
        fi
        mkdir -p "$flow_art" "$screen_dir"
        if ! is_booted; then
            warn "$SERIAL is disconnected or not booted; restarting $AVD_NAME"
            stop_emulator >/dev/null 2>&1 || true
            if ! boot_emulator; then
                collect_evidence "$flow" "$AVD_NAME could not be restarted"
                fail "$AVD_NAME could not be restarted"
            fi
        fi
        say "==> preparing $flow"
        if ! prepare_flow "$flow"; then
            rc=1
            detail="could not prepare debug APK/fixture"
        else
            say "==> running $flow"
            local attempt
            for attempt in $(seq 1 12); do
                rc=0
                helper_mark=0
                if [[ -f "$MAESTRO_OUT/logs/helper.log" ]]; then
                    helper_mark=$(wc -l < "$MAESTRO_OUT/logs/helper.log")
                fi
                maestro_ran=1
                "$MAESTRO_BIN" test --udid "$SERIAL" --format junit --output "$junit" \
                    --test-output-dir "$flow_art" "$flow_file" >"$log" 2>&1 || rc=$?
                if (( rc == 0 )) || [[ -f $junit ]]; then
                    break
                fi
                if [[ ! -f $junit ]] && grep -Fq "Device $SERIAL was requested, but it is not connected." "$log"; then
                    warn "Maestro could not connect to $SERIAL before $flow (attempt $attempt); waiting for device"
                    local i
                    for ((i = 0; i < 30; i++)); do
                        if [[ $("$ADB" -s "$SERIAL" get-state 2>/dev/null || true) == device ]] && is_booted; then
                            break
                        fi
                        sleep 2
                    done
                    if ! is_booted; then
                        warn "$SERIAL disconnected; restarting $AVD_NAME before retrying $flow"
                        stop_emulator >/dev/null 2>&1 || true
                        boot_emulator || break
                        if ! prepare_flow "$flow"; then
                            rc=1
                            break
                        fi
                    else
                        sleep 5
                    fi
                    continue
                fi
                break
            done
        fi
        find "$flow_art" -type f -name '*.png' -print0 2>/dev/null |
            while IFS= read -r -d '' shot; do
                cp -f "$shot" "$screen_dir/"
            done
        if (( rc != 0 )); then
            if [[ -z $detail ]]; then
                detail=$(python3 - "$junit" <<'PY'
import sys
import xml.etree.ElementTree as ET

try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
for node in root.iter("failure"):
    text = (node.text or "").strip()
    if text:
        print(text.splitlines()[0])
        sys.exit(0)
PY
)
                [[ -n $detail ]] || detail="Maestro exited with status $rc"
            fi
            if (( maestro_ran == 1 )) && [[ -f "$MAESTRO_OUT/logs/helper.log" ]]; then
                local helper_fail
                helper_fail=$(tail -n +$((helper_mark + 1)) "$MAESTRO_OUT/logs/helper.log" 2>/dev/null |
                    grep -F 'FAIL' | tail -n1 || true)
                if [[ -n $helper_fail ]]; then
                    helper_fail="FAIL${helper_fail#*FAIL}"
                    detail="${detail:+$detail; }$helper_fail"
                fi
            fi
        else
            if ! check_stored_last_error "$flow" "after $flow"; then
                rc=1
                detail=$LAST_ERROR_DETAIL
            elif ! python3 "$ROOT_DIR/scripts/extract_maestro_bounds.py" \
                --artifact-dir "$flow_art" \
                --out-dir "$MAESTRO_OUT/bounds" \
                --log-dir "$MAESTRO_OUT/logs" \
                >"$MAESTRO_OUT/logs/${flow}_bounds.log" 2>&1; then
                rc=1
                detail=$(grep -m1 '^FAIL' "$MAESTRO_OUT/logs/${flow}_bounds.log" || true)
                [[ -n $detail ]] || detail="could not extract screenshot bounds; see ${MAESTRO_OUT#"$ROOT_DIR"/}/logs/${flow}_bounds.log"
            elif ! post_check "$flow"; then
                rc=1
                detail=$POST_DETAIL
            fi
        fi
        if (( rc == 0 )); then
            break
        fi
        collect_evidence "$flow" "$detail"
        if [[ -n ${LAST_WIDGET_DELETIONS:-} ]]; then
            detail="$detail; widget deleted by launcher: $LAST_WIDGET_DELETIONS"
            if (( flow_try == 1 )); then
                local repeat_msg="repeated because the launcher deleted the widget: $LAST_WIDGET_DELETIONS"
                say "REPEAT: $flow $repeat_msg"
                printf '%s REPEAT %s %s\n' "$(date -Is)" "$flow" "$repeat_msg" >> "$MAESTRO_OUT/flow-results.txt"
                airplane_mode_off
                continue
            fi
            detail="$detail (second widget deletion after repeat)"
        fi
        break
    done
    airplane_mode_off
    if (( rc == 0 )); then
        pass "$flow"
        printf '%s PASS %s\n' "$(date -Is)" "$flow" >> "$MAESTRO_OUT/flow-results.txt"
    else
        printf 'FAIL: %s (%s)\n' "$flow" "$detail"
        printf '%s FAIL %s %s\n' "$(date -Is)" "$flow" "$detail" >> "$MAESTRO_OUT/flow-results.txt"
        FAILURES+=("$flow: $detail")
    fi
}

finish_flows() {
    say ""
    if (( ${#FAILURES[@]} == 0 )); then
        pass "all ${#FLOWS[@]} flow(s) passed"
        return 0
    fi
    printf 'FAIL: %d of %d flow(s) failed\n' "${#FAILURES[@]}" "${#FLOWS[@]}"
    for item in "${FAILURES[@]}"; do
        printf '  - %s\n' "$item"
    done
    return 1
}

if [[ ${BITWEATHER_UI_LIB_ONLY:-0} == 1 ]]; then
    return 0 2>/dev/null || exit 0
fi

boot_emulator
start_helper

mkdir -p "$MAESTRO_OUT/logs" "$MAESTRO_OUT/screens" "$MAESTRO_OUT/artifacts" "$OUT_DIR/screenshots"
: > "$MAESTRO_OUT/flow-results.txt"
say "==> Maestro: ${MAESTRO_VERSION:-unknown}"
say "==> APK: ${APK#"$ROOT_DIR"/}"
say "==> device: $AVD_NAME ($SERIAL)"
say "==> output: ${MAESTRO_OUT#"$ROOT_DIR"/}"

for flow in "${FLOWS[@]}"; do
    before_failures=${#FAILURES[@]}
    run_flow "$flow"
    if [[ ${BITWEATHER_UI_STOP_ON_FAIL_FLOW:-} == "$flow" && ${#FAILURES[@]} -gt before_failures ]]; then
        say "==> stopping after failed flow $flow"
        break
    fi
done

finish_flows
