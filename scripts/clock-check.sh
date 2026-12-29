#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Measures on a running phone or emulator whether the bitweather widget clock
# changes together with the system clock, and prints PASS or FAIL.
#
# Needs only bash and adb. Copy this one file anywhere; the repository, root
# and a debug build are not needed. See --help.

set -uo pipefail

PACKAGE=org.upbox.weatherwidget
MINUTES=5
OFF_MINUTES=5
LIMIT_MS=2000
WAKE_LIMIT_MS=2000
PHASES=
ALL_PHASES="home app screen kill"
OPTIONAL_PHASES="late reboot timezone hour24 doze saver"
SERIAL=${ANDROID_SERIAL:-}
ADB=${ADB:-adb}
LOG=

usage() {
    cat <<EOF
usage: clock-check.sh [options] [phase ...]

Watches the placed bitweather widget with a running clock. Every update of the
widget is visible from outside (dumpsys appwidget), so the script measures how
long after each full minute the widget was redrawn.

Phases (default: $ALL_PHASES):
  home      home screen in front for --minutes
  app       another app (Android settings) in front for --minutes
  screen    screen off for --off-minutes, then on; no redraw may happen while
            the screen is off, and the time must be right after switching on
  kill      app process killed like the system does it, then two minutes
Only when named, because they change the device for a moment:
  late      redraw a few seconds before the full minute (briefly opens the app)
  timezone  switches the time zone to Asia/Tokyo and back
  hour24    switches the 12/24-hour setting and back
  doze      forces deep sleep mode while the screen is off, then switches on
  saver     switches battery saver on and back off (known limit, see docs)
  reboot    restarts the device; unlock it when asked

Options:
  -s SERIAL          device serial (needed when several devices are connected)
  --minutes N        length of the home and app phases (default $MINUTES)
  --off-minutes N    screen-off time (default $OFF_MINUTES)
  --limit-ms N       allowed delay after a full minute (default $LIMIT_MS)
  --wake-limit-ms N  allowed delay after switching the screen on
                     (default $WAKE_LIMIT_MS)
  --log FILE         also write all raw samples to FILE

Before the start: place the widget on the home screen page that opens with the
home button, connect USB debugging, unlock the phone and switch battery saver
off. Leave the phone alone while the script runs.

Exit status: 0 PASS, 1 FAIL, 2 could not measure.
EOF
}

die() {
    printf 'CANNOT MEASURE: %s\n' "$*" >&2
    exit 2
}

while (( $# > 0 )); do
    case $1 in
        -h | --help) usage; exit 0 ;;
        -s) SERIAL=${2:?-s needs a serial}; shift 2 ;;
        --minutes) MINUTES=${2:?}; shift 2 ;;
        --off-minutes) OFF_MINUTES=${2:?}; shift 2 ;;
        --limit-ms) LIMIT_MS=${2:?}; shift 2 ;;
        --wake-limit-ms) WAKE_LIMIT_MS=${2:?}; shift 2 ;;
        --log) LOG=${2:?}; shift 2 ;;
        -*) die "unknown option $1 (see --help)" ;;
        *)
            [[ " $ALL_PHASES $OPTIONAL_PHASES " == *" $1 "* ]] || die "unknown phase $1 (see --help)"
            PHASES+=" $1"
            shift
            ;;
    esac
done
PHASES=${PHASES:-$ALL_PHASES}
for number in "$MINUTES" "$OFF_MINUTES" "$LIMIT_MS" "$WAKE_LIMIT_MS"; do
    [[ $number =~ ^[1-9][0-9]*$ ]] || die "not a positive number: $number"
done

command -v "$ADB" >/dev/null 2>&1 || die "adb not found"
adb_() { if [[ -n $SERIAL ]]; then "$ADB" -s "$SERIAL" "$@"; else "$ADB" "$@"; fi; }
# </dev/null: adb shell would otherwise swallow the input of the caller.
sh_() { adb_ shell "$@" </dev/null 2>/dev/null | tr -d '\r'; }

[[ $(adb_ get-state 2>/dev/null | tr -d '\r') == device ]] ||
    die "no single ready device (connect one, allow USB debugging, or use -s SERIAL)"

# Device-side sampler: one line per sample, "<epoch ms> <view ids of all
# bitweather widgets>". Samples densely around full minutes. $EPOCHREALTIME is
# a builtin of Android's shell, so no process is started for the time.
# shellcheck disable=SC2016
SAMPLER='
now() { t=$EPOCHREALTIME; s=${t%[.,]*}; f=${t#*[.,]}000; f=${f%"${f#???}"}; echo "$s$f"; }
end=$1; dense=$2
while :; do
    a=$(now)
    [ "$a" -ge "$end" ] && break
    v=$(dumpsys appwidget | awk -v p="$3/" "
        /^[A-Z][a-z].*:\$/ { w = (\$0 ~ /^Widgets:/) }
        w && /^ *\\[[0-9]+\\] id=/ { hit = 0 }
        w && /provider=/ { hit = (index(\$0, p) > 0) }
        w && hit && /views=/ { sub(/.*views=/, \"\"); printf \"%s,\", \$0 }")
    echo "$a ${v:-none}"
    r=$(( ${a%???} % 60 ))
    if [ "$dense" = 1 ] || [ $r -ge 57 ] || [ $r -le 8 ]; then sleep 0.2; else sleep 1; fi
done'

device_ms() {
    # shellcheck disable=SC2016
    sh_ 't=$EPOCHREALTIME; s=${t%[.,]*}; f=${t#*[.,]}000; echo "$s${f%"${f#???}"}"'
}

SAMPLES=$(mktemp) || exit 2
RESTORE=()
SAMPLER_PID=
cleanup() {
    local command
    [[ -n $SAMPLER_PID ]] && kill "$SAMPLER_PID" 2>/dev/null
    for command in "${RESTORE[@]:+${RESTORE[@]}}"; do sh_ "$command" >/dev/null; done
    rm -f "$SAMPLES"
}
trap cleanup EXIT
trap 'exit 2' INT TERM

# sample SECONDS [dense]: runs in the background; wait_sampler collects it.
sample() {
    local start
    start=$(device_ms)
    [[ $start =~ ^[0-9]{13}$ ]] || die "could not read the device clock"
    : >"$SAMPLES"
    adb_ shell "set -- $(( start + $1 * 1000 )) ${2:-0} $PACKAGE; $SAMPLER" \
        </dev/null 2>/dev/null | tr -d '\r' >"$SAMPLES" &
    SAMPLER_PID=$!
}
wait_sampler() {
    wait "$SAMPLER_PID" 2>/dev/null
    SAMPLER_PID=
    [[ -n $LOG ]] && { echo "# $1"; cat "$SAMPLES"; } >>"$LOG"
    [[ -s $SAMPLES ]] || die "the device returned no samples"
    grep -q RemoteViews "$SAMPLES" || die "no placed bitweather widget found"
}

# Prints "<ms of the change>" for every observed redraw.
changes() { awk 'NR > 1 && $2 != last { print $1 } { last = $2 }' "$SAMPLES"; }

FAILED=0
result() { # ok|bad, text
    if [[ $1 == ok ]]; then printf 'PASS  %s\n' "$2"; else
        printf 'FAIL  %s\n' "$2"
        FAILED=1
    fi
}

# A starved emulator or an overloaded phone is late for its own reasons.
load_note() {
    printf '      load of the device: %s with %s cores\n' \
        "$(sh_ 'cut -d" " -f1-3 /proc/loadavg')" "$(sh_ nproc)"
}

clock_text() { sh_ "date -d @$(( $1 / 1000 )) +%H:%M" | tail -n1; }

# Every full minute M inside the samples needs a redraw in M .. M + limit.
check_minutes() { # label
    local label=$1 first last minute change late worst=0 bad=0 count=0 list=
    first=$(head -n1 "$SAMPLES" | cut -d' ' -f1)
    last=$(tail -n1 "$SAMPLES" | cut -d' ' -f1)
    minute=$(( (first / 60000 + 1) * 60000 ))
    while (( minute + LIMIT_MS <= last )); do
        late=
        while read -r change; do
            if (( change >= minute && change < minute + 60000 )); then
                late=$(( change - minute ))
                break
            fi
        done < <(changes)
        count=$(( count + 1 ))
        if [[ -z $late ]]; then
            bad=$(( bad + 1 )); worst=60000; list+=" never"
        else
            (( late > worst )) && worst=$late
            (( late > LIMIT_MS )) && bad=$(( bad + 1 ))
            list+=" $(( late / 1000 )).$(printf '%03d' $(( late % 1000 )))"
        fi
        minute=$(( minute + 60000 ))
    done
    (( count > 0 )) || die "$label: no full minute was sampled"
    printf '      seconds after each full minute:%s\n' "$list"
    printf '      redraws in total: %s\n' "$(changes | wc -l)"
    load_note
    if (( bad == 0 )); then
        result ok "$label: $count of $count minutes on time, latest after $worst ms"
    else
        result bad "$label: $bad of $count minutes late (limit $LIMIT_MS ms, worst $worst ms)"
    fi
}

# On the home screen the spoken description contains the drawn time.
check_text() { # label
    local label=$1 dump now h24 h12 text attempt
    for attempt in 1 2 3; do
        dump=$(sh_ 'uiautomator dump /data/local/tmp/bitweather-clock.xml >/dev/null; cat /data/local/tmp/bitweather-clock.xml; rm -f /data/local/tmp/bitweather-clock.xml')
        now=$(device_ms)
        # A dump taken across a full minute proves nothing; take another one.
        (( attempt < 3 && now % 60000 < 6000 )) && { sleep 6; continue; }
        break
    done
    text=$(grep -o "content-desc=\"[^\"]*\"[^>]*" <<<"$dump" |
        grep -o 'content-desc="[^"]*[0-9]:[0-9][0-9][^"]*"' | head -n1)
    if [[ $dump != *"$PACKAGE:id/widget_root"* || -z $text ]]; then
        printf '      drawn time not compared (widget is not on the visible page)\n'
        return
    fi
    h24=$(clock_text "$now")
    h12=$(( 10#${h24%:*} % 12 )); (( h12 == 0 )) && h12=12
    if [[ $text =~ (^|[^0-9])0?($(( 10#${h24%:*} ))|$h12):${h24#*:}([^0-9]|$) ]]; then
        result ok "$label: widget shows $h24"
    else
        result bad "$label: system clock is $h24, widget says $(cut -c1-60 <<<"$text")"
    fi
}

events_mark() { EVENTS_FROM=$(sh_ "date '+%m-%d %H:%M:%S.000'"); }
frozen_note() {
    local count
    count=$(sh_ "logcat -b events -d -v brief -T '$EVENTS_FROM'" | grep -E 'am_freeze' | grep -c "$PACKAGE")
    if (( count > 0 )); then
        printf '      the system froze the app %s time(s) meanwhile\n' "$count"
    else
        printf '      note: the system never froze the app here, so this phase is the easy case\n'
    fi
}

screen_on() {
    sh_ 'input keyevent KEYCODE_WAKEUP' >/dev/null
    sh_ 'wm dismiss-keyguard' >/dev/null
}
go_home() { sh_ 'input keyevent KEYCODE_HOME' >/dev/null; sleep 2; }
# Sleeps until second $1 of the minute on the device.
until_second() {
    local now
    now=$(device_ms)
    sleep "$(( (60 + $1 - now / 1000 % 60) % 60 ))"
}

phase_home() {
    screen_on; go_home; events_mark
    sample $(( MINUTES * 60 + 5 )); wait_sampler home
    check_minutes "home screen in front"
    frozen_note
    check_text "home screen in front"
}

phase_app() {
    screen_on
    sh_ 'am start -a android.settings.SETTINGS' >/dev/null
    sleep 2; events_mark
    sample $(( MINUTES * 60 + 5 )); wait_sampler app
    check_minutes "another app in front"
    frozen_note
    go_home
    check_text "back on the home screen"
}

# Screen off for $1 seconds, then on. $2 label, $3 command to run while off.
off_and_on() {
    local off on first drawn redraws
    screen_on; go_home
    sample $(( $1 + 25 )) 1
    sleep 1
    sh_ 'input keyevent KEYCODE_SLEEP' >/dev/null
    off=$(device_ms)
    [[ -n ${3:-} ]] && sh_ "$3" >/dev/null
    sleep "$1"
    on=$(device_ms)
    sh_ 'input keyevent KEYCODE_WAKEUP' >/dev/null
    wait_sampler "$2"
    redraws=$(changes | awk -v a=$(( off + 1500 )) -v b="$on" '$1 > a && $1 < b' | wc -l)
    printf '      redraws while the screen was off: %s\n' "$redraws"
    load_note
    # One redraw per half hour is the weather refresh, not the clock.
    if (( redraws > 1 + $1 / 1800 )); then
        result bad "$2: $redraws redraws while the screen was off"
    fi
    first=$(changes | awk -v b="$on" '$1 >= b { print; exit }')
    drawn=$(changes | awk -v b="$on" '$1 < b { last = $1 } END { print last + 0 }')
    if (( drawn / 60000 == on / 60000 )); then
        printf '      the widget was already drawn in this minute\n'
        first=$on
    fi
    if [[ -z $first ]]; then
        result bad "$2: no redraw within 20 s after switching the screen on"
    elif (( first - on > WAKE_LIMIT_MS )); then
        result bad "$2: old time for $(( first - on )) ms after switching the screen on (limit $WAKE_LIMIT_MS ms)"
    else
        result ok "$2: right time $(( first - on )) ms after switching the screen on"
    fi
    screen_on
}

phase_screen() {
    events_mark
    off_and_on $(( OFF_MINUTES * 60 )) "screen off for $OFF_MINUTES min, then on"
    frozen_note
}

phase_doze() {
    sh_ 'dumpsys battery unplug' >/dev/null
    RESTORE+=('dumpsys deviceidle unforce; dumpsys battery reset')
    off_and_on $(( OFF_MINUTES * 60 )) "deep sleep for $OFF_MINUTES min, then on" \
        'dumpsys deviceidle force-idle deep'
    sh_ 'dumpsys deviceidle unforce; dumpsys battery reset' >/dev/null
}

phase_kill() {
    local before after
    screen_on; go_home
    until_second 15
    before=$(sh_ "pidof $PACKAGE")
    for _ in 1 2 3 4 5; do
        sh_ "am kill $PACKAGE" >/dev/null
        after=$(sh_ "pidof $PACKAGE")
        [[ -z $after || $after != "$before" ]] && break
        sleep 3
    done
    if [[ -n $before && $after == "$before" ]]; then
        printf '      the system refused to kill the app process; phase skipped\n'
        return
    fi
    sample 125; wait_sampler kill
    check_minutes "after the process was killed"
}

phase_late() {
    screen_on
    # Leaving and entering the app redraws nothing, but starting its process
    # does: so kill it and open the app at second 56.
    go_home
    until_second 45
    sh_ "am kill $PACKAGE" >/dev/null
    until_second 56
    sh_ "am start -n $PACKAGE/.MainActivity" >/dev/null
    sample 70 1
    go_home
    wait_sampler late
    check_minutes "redraw just before the full minute"
}

# $1 label, $2 change command, $3 restore command
setting_change() {
    local changed first
    screen_on; go_home
    until_second 20
    RESTORE+=("$3")
    sample 20 1
    sleep 2
    changed=$(device_ms)
    sh_ "$2" >/dev/null
    wait_sampler "$1"
    first=$(changes | awk -v b="$changed" '$1 >= b { print; exit }')
    if [[ -z $first ]]; then
        result bad "$1: the widget was not redrawn"
    elif (( first - changed > LIMIT_MS )); then
        result bad "$1: redrawn after $(( first - changed )) ms (limit $LIMIT_MS ms)"
    else
        result ok "$1: redrawn after $(( first - changed )) ms"
    fi
    check_text "$1"
    sh_ "$3" >/dev/null
    sleep 2
}

phase_timezone() {
    local zone
    zone=$(sh_ 'getprop persist.sys.timezone')
    [[ -n $zone ]] || die "could not read the time zone"
    setting_change "time zone changed" \
        'cmd alarm set-timezone Asia/Tokyo' "cmd alarm set-timezone $zone"
}

phase_hour24() {
    local old new restore
    old=$(sh_ 'settings get system time_12_24')
    new=12; [[ $old == 12 ]] && new=24
    restore="settings put system time_12_24 $old"
    [[ $old == null || -z $old ]] && restore='settings delete system time_12_24'
    # The settings app announces the change with TIME_SET; the shell may only
    # send that broadcast as root, so elsewhere the next minute must do it.
    if [[ $(sh_ 'id -u') == 0 ]]; then
        local announce='am broadcast -a android.intent.action.TIME_SET --ei android.intent.extra.TIME_PREF_24_HOUR_FORMAT 0'
        setting_change "12/24-hour setting changed" \
            "settings put system time_12_24 $new; $announce" "$restore; $announce"
    else
        printf '      hour24 needs root to announce the change; switch it by hand in the settings\n'
    fi
}

phase_saver() {
    sh_ 'dumpsys battery unplug; cmd power set-mode 1' >/dev/null
    RESTORE+=('cmd power set-mode 0; dumpsys battery reset')
    [[ $(sh_ 'settings get global low_power') == 1 ]] || die "battery saver did not switch on"
    screen_on; go_home
    sample $(( MINUTES * 60 + 5 )); wait_sampler saver
    check_minutes "battery saver on"
    off_and_on 150 "battery saver on, screen off, then on"
    sh_ 'cmd power set-mode 0; dumpsys battery reset' >/dev/null
}

phase_reboot() {
    local i
    adb_ reboot || die "reboot failed"
    printf '      restarting; unlock the phone when it is up\n'
    sleep 10
    for (( i = 0; i < 150; i++ )); do
        [[ $(sh_ 'getprop sys.boot_completed') == 1 ]] &&
            [[ $(sh_ 'getprop sys.user.0.ce_available') == true ]] && break
        sleep 2
    done
    (( i < 150 )) || die "the device did not come back unlocked within 5 minutes"
    sleep 30
    screen_on; go_home
    sample 185; wait_sampler reboot
    check_minutes "after a restart"
    check_text "after a restart"
}

printf 'device: %s, Android %s (API %s)\n' "$(sh_ 'getprop ro.product.model')" \
    "$(sh_ 'getprop ro.build.version.release')" "$(sh_ 'getprop ro.build.version.sdk')"
version=$(sh_ "dumpsys package $PACKAGE" | sed -n 's/^ *versionName=//p' | head -n1)
[[ -n $version ]] || die "bitweather is not installed"
printf 'bitweather: %s\n' "$version"
stay_on=$(sh_ 'settings get global stay_on_while_plugged_in')
[[ $stay_on =~ ^[0-9]+$ ]] || stay_on=0
RESTORE+=("settings put global stay_on_while_plugged_in $stay_on")
sh_ 'svc power stayon true' >/dev/null
if [[ $PHASES != *saver* && $(sh_ 'settings get global low_power') == 1 ]]; then
    die "battery saver is on; switch it off first (Android holds back widget clocks then)"
fi
sample 2 1; wait_sampler probe

for phase in $PHASES; do
    printf '\n[%s]\n' "$phase"
    "phase_$phase"
done

printf '\n'
if (( FAILED )); then echo "FAIL"; else echo "PASS"; fi
exit "$FAILED"
