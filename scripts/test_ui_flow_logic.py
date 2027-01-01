#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Fake-adb tests for boot launcher fix and failure repeat logic in ui-test.sh."""
from __future__ import annotations

import json
import os
import subprocess
import tempfile
import textwrap
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


class UiFlowLogicTests(unittest.TestCase):
    def _setup_env(self, tmp: Path, logcat_lines: str) -> dict[str, str]:
        sdk = tmp / "sdk"
        for directory in (
            sdk / "cmdline-tools/latest/bin",
            sdk / "platform-tools",
            sdk / "emulator",
            sdk / "platforms",
            sdk / "build-tools",
        ):
            directory.mkdir(parents=True, exist_ok=True)
        (sdk / "cmdline-tools/latest/bin/sdkmanager").write_text("#!/bin/sh\n")
        (sdk / "cmdline-tools/latest/bin/sdkmanager").chmod(0o755)
        (sdk / "emulator/emulator").write_text("#!/bin/sh\n")
        (sdk / "emulator/emulator").chmod(0o755)
        state = tmp / "state"
        state.write_text("android\n")
        prefs = tmp / "weather_settings.xml"
        prefs.write_text(
            '<map><string name="mode">OPEN_METEO_ONLY</string></map>\n',
            encoding="utf-8",
        )
        jdk = tmp / "jdk"
        (jdk / "bin").mkdir(parents=True, exist_ok=True)
        (jdk / "bin/java").write_text(
            '#!/bin/sh\nif [ "$1" = -version ]; then echo \'openjdk version "21.0.1" 2024-10-15\' >&2; exit 0; fi\nexit 0\n',
            encoding="utf-8",
        )
        (jdk / "bin/java").chmod(0o755)
        fake_adb = sdk / "platform-tools/adb"
        fake_adb.write_text(textwrap.dedent(f"""\
            #!/usr/bin/env bash
            if [ "$1" = -s ]; then shift 2; fi
            echo "$*" >> "{tmp}/adb-calls.log"
            case "$*" in
              *"logcat -d -s LoaderTask"*)
                echo "12-21 21:01:50.000  1575  1580 I LoaderTask: loading workspace complete" ;;
              "shell log --help")
                if [ "${{FAKE_LOG_NO_B:-0}}" = 1 ]; then
                  echo "usage: log [-p PRI] [-t TAG] [MESSAGE...]"
                else
                  echo "usage: log [-b BUFFER] [-p PRI] [-t TAG] [MESSAGE...]"
                fi ;;
              *"shell log -b main -t BitweatherFlowStart "*)
                if [ "${{FAKE_LOG_NO_B:-0}}" = 1 ]; then
                  echo "log: unknown option -b" >&2; exit 1
                fi
                if [ "${{FAKE_DROP_MARKER:-}}" != main ]; then
                  printf '1797883320.500000 100 200 I BitweatherFlowStart: %s\\n' "$*" >> "{tmp}/log-main"
                fi ;;
              *"shell log -b system -t BitweatherFlowStart "*)
                if [ "${{FAKE_LOG_NO_B:-0}}" = 1 ]; then
                  echo "log: unknown option -b" >&2; exit 1
                fi
                if [ "${{FAKE_DROP_MARKER:-}}" != system ]; then
                  printf '1797883320.500000 100 200 I BitweatherFlowStart: %s\\n' "$*" >> "{tmp}/log-system"
                fi ;;
              "shell logcat -d -b main -v time")
                if [ "${{FAKE_LOG_NO_B:-0}}" = 1 ]; then
                  echo "--------- beginning of main"
                  if [ "${{FAKE_FALLBACK_DROP:-}}" != main ]; then
                    echo "12-21 21:02:01.000 100 200 I ActivityManager: main line after clear"
                  fi
                else
                  cat "{tmp}/log-main" 2>/dev/null || true
                fi ;;
              "shell logcat -d -b system -v time")
                if [ "${{FAKE_LOG_NO_B:-0}}" = 1 ]; then
                  echo "--------- beginning of system"
                  if [ "${{FAKE_FALLBACK_DROP:-}}" != system ]; then
                    echo "12-21 21:02:01.000 100 200 I ActivityManager: system line after clear"
                  fi
                else
                  cat "{tmp}/log-system" 2>/dev/null || true
                fi ;;
              "logcat -c")
                rm -f "{tmp}/log-main" "{tmp}/log-system"; : ;;
              "shell logcat -b all -d -v threadtime")
                printf %s {logcat_lines!r} ;;
              *"getprop sys.boot_completed"*) echo 1 ;;
              *"shell pm path org.upbox.weatherwidget"*)
                if [ -f "{tmp}/installed" ]; then
                  echo "package:/data/app/fake/base.apk"
                fi ;;
              "uninstall org.upbox.weatherwidget")
                rm -f "{tmp}/installed"; echo Success ;;
              "install "*)
                touch "{tmp}/installed"; echo Success ;;
              *"shell am wait-for-broadcast-idle"*)
                echo "All broadcast queues are idle!" ;;
              *"resolve-activity --brief"*)
                if [ "$(cat "{state}")" = launcher ]; then
                  echo "app.lawnchair.upbox.debug/.LawnchairLauncher"
                else
                  echo "com.android.settings/.FallbackHome"
                fi ;;
              *"shell am start -n org.breezyweather/.ui.main.MainActivity"*)
                echo breezy > "{tmp}/breezy-state"
                echo "Starting: Intent {{ cmp=org.breezyweather/.ui.main.MainActivity }}" ;;
              *"shell input keyevent KEYCODE_HOME"*)
                echo launcher > "{tmp}/breezy-state"
                echo ok ;;
              *"dumpsys activity activities"*)
                if [ "$(cat "{tmp}/breezy-state" 2>/dev/null)" = breezy ]; then
                  echo "      topResumedActivity=ActivityRecord{{a1 u0 org.breezyweather/.ui.main.MainActivity t1}}"
                else
                  echo "      topResumedActivity=ActivityRecord{{a1 u0 app.lawnchair.upbox.debug/.LawnchairLauncher t1}}"
                fi ;;
              *"dumpsys window"*)
                polls=0
                [ -f "{tmp}/breezy-window-polls" ] && polls=$(cat "{tmp}/breezy-window-polls")
                polls=$((polls + 1))
                echo "$polls" > "{tmp}/breezy-window-polls"
                if [ "$(cat "{tmp}/breezy-state" 2>/dev/null)" = breezy ]; then
                  focus="org.breezyweather/org.breezyweather.ui.main.MainActivity"
                  if [ -n "${{FAKE_BREEZY_FOCUS_AFTER:-}}" ] && [ "$polls" -le "$FAKE_BREEZY_FOCUS_AFTER" ]; then
                    focus="app.lawnchair.upbox.debug/app.lawnchair.LawnchairLauncher"
                  fi
                  echo "  mCurrentFocus=Window{{f279abb u0 $focus}}"
                  printf '%s\\n' "  Window #1 Window{{f279abb u0 org.breezyweather/org.breezyweather.ui.main.MainActivity}}:" "    mHasSurface=true isReadyForDisplay()=true mWindowRemovalAllowed=false" "      Surface: shown=true      mDrawState=HAS_DRAWN       mLastHidden=false"
                elif [ "$(cat "{tmp}/breezy-state" 2>/dev/null)" = launcher ] || [ "$(cat "{state}")" = launcher ]; then
                  echo "  mCurrentFocus=Window{{7ce5a77 u0 app.lawnchair.upbox.debug/app.lawnchair.LawnchairLauncher}}"
                else
                  echo "  mCurrentFocus=Window{{39de3ee u0 com.android.settings/com.android.settings.FallbackHome}}"
                fi ;;
              *"cmd role add-role-holder --user 0 android.app.role.HOME app.lawnchair.upbox.debug"*)
                if [ "${{ALLOW_ROLE_FIX:-1}}" = 1 ]; then
                  echo ok; echo launcher > "{state}"
                else
                  echo "ignored"; fi ;;
              *"getprop persist.sys.timezone"*) echo Europe/Berlin ;;
              *"shell date +%s.%N"*) echo "1797883320.500000" ;;
              *"shell date "*) echo "Mon Dec 21 21:02:00 CET 2026" ;;
              *"shell am broadcast "*) echo "Broadcast completed: result=0" ;;
              *"shell cmd connectivity airplane-mode enable"*) echo "Airplane mode enabled" ;;
              *"shell cmd connectivity airplane-mode disable"*) echo "Airplane mode disabled" ;;
              *"shell settings put global airplane_mode_on "*) echo ok ;;
              *"shell run-as org.upbox.weatherwidget cat shared_prefs/weather_settings.xml"*)
                cat "{prefs}" ;;
              *"exec-out screencap -p"*) printf '\\211PNG\\r\\n\\032\\nFAKE' ;;
              *"cat /proc/meminfo"*) echo "MemTotal: 1 kB" ;;
              *"dumpsys"*|*"root"*|*"wait-for-device"*) echo "ok" ;;
              *"get-state"*) echo device ;;
              *"role get-role-holders"*) echo app.lawnchair.upbox.debug ;;
              *) echo "fake adb: $*" ;;
            esac
        """), encoding="utf-8")
        fake_adb.chmod(0o755)
        fake_maestro = tmp / "maestro"
        calls = tmp / "maestro-calls"
        junit_dir_script = f'''#!/usr/bin/env bash
if [ "$1" = --version ]; then echo 2.14.0; exit 0; fi
echo x >> "{calls}"
out=
while [ $# -gt 0 ]; do
  if [ "$1" = --output ]; then out="$2"; shift 2; continue; fi
  shift
done
if [ -n "$out" ]; then
  printf '<testsuites><testsuite><testcase><failure>%s</failure></testcase></testsuite></testsuites>' "${{FAKE_MAESTRO_FAILURE:-fake flow failure on purpose}}" > "$out"
fi
if [ -n "${{FAKE_HELPER_LOG:-}}" ] && [ -n "${{FAKE_HELPER_FAIL:-}}" ]; then
  printf '%s\\n' "$FAKE_HELPER_FAIL" >> "$FAKE_HELPER_LOG"
fi
exit "${{FAKE_MAESTRO_EXIT:-1}}"
'''
        fake_maestro.write_text(junit_dir_script, encoding="utf-8")
        fake_maestro.chmod(0o755)
        fake_ps = tmp / "ps"
        fake_ps.write_text(
            "#!/usr/bin/env bash\n"
            "if [[ \"$*\" == *'-eo pid=,comm='* ]]; then exit 0; fi\n"
            "/bin/ps \"$@\"\n",
            encoding="utf-8",
        )
        fake_ps.chmod(0o755)
        env = dict(os.environ)
        env.update(
            JAVA_HOME=str(jdk),
            ANDROID_HOME=str(sdk), ANDROID_SDK_ROOT=str(sdk),
            MAESTRO_BIN=str(fake_maestro), BITWEATHER_OUT_DIR=str(tmp / "out"),
            BITWEATHER_UI_LIB_ONLY="1", BITWEATHER_UI_SKIP_BUILD="1",
            PATH=f"{tmp}:{os.environ['PATH']}",
        )
        return env

    def _run_bash(self, env: dict[str, str], script: str) -> subprocess.CompletedProcess:
        full = "set -u\n" + script
        return subprocess.run(
            ["bash", "-c", full], cwd=ROOT, env=env, capture_output=True,
            text=True, timeout=60, check=False,
        )

    def test_boot_repairs_missing_home_role_and_waits_for_loader(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "")
            env["ALLOW_ROLE_FIX"] = "1"
            script = """
source scripts/ui-test.sh
trap - EXIT
sleep() { :; }
refuse_foreign_emulator() { :; }
emu_pids() { echo 123; }
stop_emulator() { return 0; }
boot_emulator
"""
            proc = self._run_bash(env, script)
            self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
            self.assertIn("cmd role add-role-holder: ok", proc.stdout)
            self.assertIn("launcher home screen loaded (LoaderTask)", proc.stdout)
            self.assertIn("app.lawnchair.upbox.debug", proc.stdout)

    def test_boot_failure_has_clear_sentence_and_evidence(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "")
            env["ALLOW_ROLE_FIX"] = "0"
            script = """
source scripts/ui-test.sh
trap - EXIT
sleep() { :; }
refuse_foreign_emulator() { :; }
emu_pids() { echo 123; }
stop_emulator() { return 0; }
boot_emulator
"""
            proc = self._run_bash(env, script)
            self.assertNotEqual(proc.returncode, 0)
            self.assertIn("HOME launcher is not app.lawnchair.upbox.debug", proc.stdout + proc.stderr)
            evidence = list((tmp / "out" / "evidence").glob("boot-*"))
            self.assertTrue(evidence, "boot failure evidence folder missing")
            self.assertTrue((evidence[0] / "logcat.txt").is_file())

    def test_launcher_workspace_missing_only_warns(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "")
            script = """
source scripts/ui-test.sh
trap - EXIT
wait_for_launcher_workspace 0
"""
            proc = self._run_bash(env, script)
            self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
            self.assertIn("no 'loading workspace complete'", proc.stderr)

    def test_deleted_widget_repeats_once_then_fails_with_messages(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            logcat = "I LoaderTask: loading workspace complete\\nDeleting widget not found in db: appWidgetId=4\\nRemoving invalid widget: id=4\\n"
            env = self._setup_env(tmp, logcat)
            script = """
source scripts/ui-test.sh
trap - EXIT
is_booted() { return 0; }
prepare_flow() { return 0; }
post_check() { return 0; }
stop_emulator() { return 0; }
emu_pids() { echo 123; }
mkdir -p "$MAESTRO_OUT/logs" "$MAESTRO_OUT/screens" "$MAESTRO_OUT/artifacts" "$OUT_DIR/screenshots"
: > "$MAESTRO_OUT/flow-results.txt"
FAILURES=()
run_flow widget_pin
echo "CALLS=$(wc -l < "__TMP__/maestro-calls")"
cat "$MAESTRO_OUT/flow-results.txt"
printf 'FAILURES=%s\\n' "${FAILURES[*]:-}"
""".replace("__TMP__", str(tmp))
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertIn("CALLS=2", out)
            self.assertIn("REPEAT widget_pin repeated because the launcher deleted the widget", out)
            self.assertIn("widget deleted by launcher", out)
            self.assertIn("second widget deletion after repeat", out)
            self.assertIn("FAILURES=widget_pin:", out)
            self.assertTrue(list((tmp / "out" / "evidence").glob("widget_pin-*")))

    def test_failed_flow_without_deletion_collects_evidence_once(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "I LoaderTask: loading workspace complete\\n")
            script = """
source scripts/ui-test.sh
trap - EXIT
is_booted() { return 0; }
prepare_flow() { return 0; }
post_check() { return 0; }
stop_emulator() { return 0; }
emu_pids() { echo 123; }
mkdir -p "$MAESTRO_OUT/logs" "$MAESTRO_OUT/screens" "$MAESTRO_OUT/artifacts" "$OUT_DIR/screenshots"
: > "$MAESTRO_OUT/flow-results.txt"
FAILURES=()
run_flow widget_pin
echo "CALLS=$(wc -l < "__TMP__/maestro-calls")"
cat "$MAESTRO_OUT/flow-results.txt"
""".replace("__TMP__", str(tmp))
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertIn("CALLS=1", out)
            self.assertNotIn("REPEAT", out)
            self.assertIn("FAIL widget_pin", out)
            self.assertTrue(list((tmp / "out" / "evidence").glob("widget_pin-*")))
            calls = (tmp / "adb-calls.log").read_text()
            self.assertIn("shell cmd connectivity airplane-mode disable", calls)
            self.assertIn("shell settings put global airplane_mode_on 0", calls)

    def test_prepare_flow_sets_airplane_and_fixture_mode(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "")
            script = """
source scripts/ui-test.sh
trap - EXIT
prepare_flow widget_pin
echo "RC=$?"
"""
            proc = self._run_bash(env, script)
            self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
            self.assertIn("RC=0", proc.stdout)
            calls = (tmp / "adb-calls.log").read_text()
            enable = calls.index("shell cmd connectivity airplane-mode enable")
            broadcast = calls.index("shell am broadcast ")
            self.assertLess(enable, broadcast)
            self.assertIn("settings put global airplane_mode_on 1", calls)
            broadcast_line = next(
                line for line in calls.splitlines() if line.startswith("shell am broadcast ")
            )
            self.assertNotIn("--ez breezy true", broadcast_line)
            self.assertNotIn("shell am start -n org.breezyweather", calls)

            (tmp / "adb-calls.log").write_text("")
            script = """
source scripts/ui-test.sh
trap - EXIT
prepare_flow widget_taps
echo "RC=$?"
"""
            proc = self._run_bash(env, script)
            self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
            self.assertIn("RC=0", proc.stdout)
            calls = (tmp / "adb-calls.log").read_text()
            enable = calls.rindex("shell cmd connectivity airplane-mode enable")
            broadcast = calls.index("shell am broadcast ")
            self.assertLess(enable, broadcast)
            self.assertIn("settings put global airplane_mode_on 1", calls)
            broadcast_line = next(
                line for line in calls.splitlines() if line.startswith("shell am broadcast ")
            )
            self.assertIn("--ez breezy true", broadcast_line)
            warm = calls.index("shell am start -n org.breezyweather/.ui.main.MainActivity")
            broadcast_all = calls.index("shell am broadcast ")
            logcat_clear = calls.index("logcat -c")
            self.assertLess(broadcast_all, warm)
            self.assertLess(warm, logcat_clear)
            self.assertIn("shell input keyevent KEYCODE_HOME", calls[warm:logcat_clear])
            marker_main = calls.index(
                "shell log -b main -t BitweatherFlowStart flow=widget_taps start-marker"
            )
            marker_system = calls.index(
                "shell log -b system -t BitweatherFlowStart flow=widget_taps start-marker"
            )
            flow_start = calls.index("shell date +%s.%N", marker_system)
            self.assertLess(logcat_clear, marker_main)
            self.assertLess(marker_main, marker_system)
            self.assertLess(marker_system, flow_start)
            idle = calls.index("shell am wait-for-broadcast-idle")
            uninstall = calls.index("uninstall org.upbox.weatherwidget")
            self.assertLess(idle, uninstall)

            (tmp / "adb-calls.log").write_text("")
            script = """
source scripts/ui-test.sh
trap - EXIT
prepare_flow widget_tap_cold
echo "RC=$?"
"""
            proc = self._run_bash(env, script)
            self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
            calls = (tmp / "adb-calls.log").read_text()
            self.assertNotIn("shell am start -n org.breezyweather", calls)

    def test_prepare_flow_fails_when_a_start_marker_is_missing(self) -> None:
        for missing in ("main", "system"):
            with self.subTest(missing=missing), tempfile.TemporaryDirectory() as td:
                tmp = Path(td)
                env = self._setup_env(tmp, "")
                env["FAKE_DROP_MARKER"] = missing
                script = """
source scripts/ui-test.sh
trap - EXIT
prepare_flow widget_pin
echo "RC=$?"
"""
                proc = self._run_bash(env, script)
                out = proc.stdout + proc.stderr
                self.assertNotEqual(proc.returncode, 0, out)
                self.assertNotIn("RC=0", out)
                self.assertIn("BitweatherFlowStart marker missing in", out)
                self.assertIn(missing, out)
                self.assertFalse((tmp / "out" / "maestro" / "logs" / "flow-start-time.txt").exists())

    def test_prepare_flow_without_log_b_waits_for_both_buffers(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "")
            env["FAKE_LOG_NO_B"] = "1"
            script = """
source scripts/ui-test.sh
trap - EXIT
prepare_flow widget_pin
echo "RC=$?"
"""
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertEqual(proc.returncode, 0, out)
            self.assertIn("RC=0", out)
            calls = (tmp / "adb-calls.log").read_text()
            self.assertNotIn("shell log -b main -t BitweatherFlowStart", calls)
            self.assertNotIn("shell log -b system -t BitweatherFlowStart", calls)
            logs = tmp / "out" / "maestro" / "logs"
            self.assertIn(
                "main line after clear",
                (logs / "flow-start-first-main.log").read_text(),
            )
            self.assertIn(
                "system line after clear",
                (logs / "flow-start-first-system.log").read_text(),
            )
            self.assertTrue((logs / "flow-start-time.txt").is_file())

    def test_prepare_flow_without_log_b_times_out_when_a_buffer_stays_empty(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "")
            env["FAKE_LOG_NO_B"] = "1"
            env["FAKE_FALLBACK_DROP"] = "system"
            script = """
source scripts/ui-test.sh
trap - EXIT
sleep() { SECONDS=$((SECONDS + 25)); }
prepare_flow widget_pin
echo "RC=$?"
"""
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertNotEqual(proc.returncode, 0, out)
            self.assertNotIn("RC=0", out)
            self.assertIn("no line after clear in main (yes) and system (no)", out)
            self.assertFalse(
                (tmp / "out" / "maestro" / "logs" / "flow-start-time.txt").exists()
            )

    def test_warm_breezy_waits_for_focus_and_home_before_returning(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "")
            env["FAKE_BREEZY_FOCUS_AFTER"] = "1"
            script = """
source scripts/ui-test.sh
trap - EXIT
warm_breezy
echo "RC=$?"
"""
            proc = self._run_bash(env, script)
            self.assertEqual(proc.returncode, 0, proc.stdout + proc.stderr)
            self.assertIn("RC=0", proc.stdout)
            calls = (tmp / "adb-calls.log").read_text().splitlines()
            start = next(
                i for i, line in enumerate(calls)
                if line == "shell am start -n org.breezyweather/.ui.main.MainActivity"
            )
            home = next(
                i for i, line in enumerate(calls)
                if line == "shell input keyevent KEYCODE_HOME"
            )
            self.assertGreater(home, start)
            polls = sum(
                1 for line in calls[start:home]
                if line in ("shell dumpsys window", "shell dumpsys window windows")
            )
            self.assertGreaterEqual(polls, 2)

    def test_planted_last_error_fails_prepare_and_flow_check(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "")
            (tmp / "weather_settings.xml").write_text(
                '<map><string name="last_error">planted BREEZY failure</string></map>\n',
                encoding="utf-8",
            )
            script = """
source scripts/ui-test.sh
trap - EXIT
prepare_flow widget_pin
echo "PREPARE_RC=$?"
"""
            proc = self._run_bash(env, script)
            self.assertNotEqual(proc.returncode, 0)
            out = proc.stdout + proc.stderr
            self.assertIn("stored last_error is not empty after preparing widget_pin", out)
            self.assertIn("planted BREEZY failure", out)

            script = """
source scripts/ui-test.sh
trap - EXIT
if check_stored_last_error widget_pin "after widget_pin"; then
  echo "CHECK=pass"
else
  echo "CHECK=fail: $LAST_ERROR_DETAIL"
fi
if check_stored_last_error offline "after offline"; then
  echo "OFFLINE=pass"
else
  echo "OFFLINE=fail"
fi
"""
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertIn("CHECK=fail: stored last_error is not empty after widget_pin", out)
            self.assertIn("planted BREEZY failure", out)
            self.assertIn("OFFLINE=pass", out)

    def test_last_error_after_flow_fails_and_clean_flow_passes(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "I LoaderTask: loading workspace complete\\n")
            env["FAKE_MAESTRO_EXIT"] = "0"
            (tmp / "weather_settings.xml").write_text(
                '<map><string name="last_error">planted OPEN_METEO error</string></map>\n',
                encoding="utf-8",
            )
            script = """
source scripts/ui-test.sh
trap - EXIT
python3() {
  if [[ $1 == *scripts/extract_maestro_bounds.py ]]; then return 0; fi
  /usr/bin/python3 "$@"
}
is_booted() { return 0; }
prepare_flow() { return 0; }
post_check() { return 0; }
stop_emulator() { return 0; }
emu_pids() { echo 123; }
mkdir -p "$MAESTRO_OUT/logs" "$MAESTRO_OUT/screens" "$MAESTRO_OUT/artifacts" "$OUT_DIR/screenshots"
: > "$MAESTRO_OUT/flow-results.txt"
FAILURES=()
run_flow widget_pin
cat "$MAESTRO_OUT/flow-results.txt"
printf 'FAILURES=%s\\n' "${FAILURES[*]:-}"
"""
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertIn("FAIL widget_pin stored last_error is not empty after widget_pin", out)
            self.assertIn("planted OPEN_METEO error", out)
            self.assertIn("FAILURES=widget_pin:", out)

            (tmp / "weather_settings.xml").write_text(
                '<map><string name="mode">OPEN_METEO_ONLY</string></map>\n',
                encoding="utf-8",
            )
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertIn("PASS widget_pin", out)
            self.assertIn("FAILURES=\n", out + "\n")

    def test_helper_fail_line_is_added_to_flow_results(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "I LoaderTask: loading workspace complete\\n")
            env["FAKE_MAESTRO_FAILURE"] = "Unknown error"
            helper_log = tmp / "out/maestro/logs/helper.log"
            helper_log.parent.mkdir(parents=True, exist_ok=True)
            helper_log.write_text(
                "screen_settle.log: FAIL: stale previous flow failure\n",
                encoding="utf-8",
            )
            env["FAKE_HELPER_LOG"] = str(helper_log)
            env["FAKE_HELPER_FAIL"] = (
                "2026-12-29T14:00:00 screen_settle.log: FAIL: screen did not settle after 45.0s"
            )
            script = """
source scripts/ui-test.sh
trap - EXIT
is_booted() { return 0; }
prepare_flow() { return 0; }
post_check() { return 0; }
stop_emulator() { return 0; }
emu_pids() { echo 123; }
mkdir -p "$MAESTRO_OUT/logs" "$MAESTRO_OUT/screens" "$MAESTRO_OUT/artifacts" "$OUT_DIR/screenshots"
: > "$MAESTRO_OUT/flow-results.txt"
FAILURES=()
run_flow widget_pin
cat "$MAESTRO_OUT/flow-results.txt"
"""
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertIn(
                "Unknown error; FAIL: screen did not settle after 45.0s",
                out,
            )
            self.assertNotIn("stale previous flow failure", out)

    def test_fixtures_keep_files_writable_and_use_open_meteo_mode(self) -> None:
        debug_sources = [
            path for path in (ROOT / "app/src/debug").rglob("*")
            if path.suffix in (".kt", ".java")
        ]
        self.assertTrue(debug_sources)
        for path in debug_sources:
            text = path.read_text(encoding="utf-8")
            self.assertNotIn(".setWritable(", text, path)
            self.assertNotIn(".setReadOnly(", text, path)
        fixture = (
            ROOT / "app/src/debug/java/org/upbox/weatherwidget/debug/FixtureReceiver.kt"
        ).read_text(encoding="utf-8")
        self.assertIn("settings.mode = SourceMode.OPEN_METEO_ONLY", fixture)
        self.assertNotIn("SourceMode.BREEZY_ONLY", fixture)
        self.assertIn(
            "source = if (breezy) WeatherSource.BREEZY else WeatherSource.OPEN_METEO",
            fixture,
        )

    @staticmethod
    def _flow_commands(path: Path) -> list[list[str]]:
        commands: list[list[str]] = []
        current: list[str] | None = None
        for line in path.read_text(encoding="utf-8").splitlines():
            if line.startswith("- "):
                if current is not None:
                    commands.append(current)
                current = [line]
            elif current is not None:
                current.append(line)
        if current is not None:
            commands.append(current)
        return commands

    @staticmethod
    def _flow_command_target(block: list[str]) -> tuple[str, str | None]:
        head = block[0].strip()[2:]
        name, _, rest = head.partition(":")
        rest = rest.strip()
        if rest:
            return name, rest.strip('"')
        for line in block[1:]:
            stripped = line.strip()
            if stripped.startswith("id:") or stripped.startswith("text:"):
                value = stripped.split(":", 1)[1].strip()
                if value.startswith('"') and value.endswith('"'):
                    value = value[1:-1]
                return name, value
        return name, None

    @staticmethod
    def _scroll_to_target(block: list[str]) -> str | None:
        for line in block[1:]:
            stripped = line.strip()
            if stripped.startswith("TARGET:"):
                value = stripped.split(":", 1)[1].strip()
                return value.strip('"').strip("'")
        return None

    def test_diagnostics_asserts_follow_scroll_to(self) -> None:
        diagnostic_ids = {
            "diagnostics_privacy_note",
            "diagnostics_panel",
            "diagnostics_copy_button",
            "active_source",
            "updated_at",
            "current_details",
            "last_error",
            "raw_values",
        }

        def short_name(target: str) -> str:
            return target.split(":id/", 1)[-1] if ":id/" in target else target

        for name in ("diagnostics.yaml", "offline.yaml"):
            last_scroll: str | None = None
            for block in self._flow_commands(ROOT / "maestro" / name):
                command, target = self._flow_command_target(block)
                if self._is_run_flow_file(block, "_scroll_to.yaml"):
                    last_scroll = self._scroll_to_target(block)
                    self.assertIsNotNone(
                        last_scroll, f"{name}: _scroll_to.yaml without TARGET",
                    )
                elif command == "assertVisible":
                    self.assertIsNotNone(target, f"{name}: assertVisible without target")
                    assert target is not None
                    short = short_name(target)
                    if name == "diagnostics.yaml" or short in diagnostic_ids:
                        self.assertIsNotNone(
                            last_scroll,
                            f"{name}: assertVisible {short!r} has no _scroll_to before it",
                        )

    @staticmethod
    def _is_run_flow_file(block: list[str], filename: str) -> bool:
        head = block[0].strip()
        if head == f"- runFlow: {filename}":
            return True
        return head == "- runFlow:" and any(
            line.strip() == f"file: {filename}" for line in block[1:]
        )

    @staticmethod
    def _run_flow_align(block: list[str]) -> str | None:
        for line in block[1:]:
            stripped = line.strip()
            if stripped.startswith("ALIGN:"):
                value = stripped.split(":", 1)[1].strip()
                return value.strip('"').strip("'")
        return None

    def test_every_settings_screenshot_is_preceded_by_app_page_redraw(self) -> None:
        regions = json.loads(
            (ROOT / "screenshots/maestro/regions.json").read_text(encoding="utf-8")
        )
        settings = {
            path for path, data in regions.items() if data.get("kind") == "settings"
        }
        settings.update({
            "widget_pin/widget_pin_main.png",
            "diagnostics/diagnostics_closed.png",
            "diagnostics/diagnostics_open.png",
        })
        checked: set[str] = set()
        for flow_file in sorted((ROOT / "maestro").glob("*.yaml")):
            commands = self._flow_commands(flow_file)
            scrolled_in_settings = False
            for index, block in enumerate(commands):
                command, target = self._flow_command_target(block)
                if self._is_run_flow_file(block, "_open_settings.yaml"):
                    scrolled_in_settings = False
                    continue
                if self._is_run_flow_file(block, "_scroll_to.yaml"):
                    scrolled_in_settings = True
                    continue
                if command == "runScript" and "scroll_config.js" in "\n".join(block):
                    scrolled_in_settings = True
                    continue
                head = block[0].strip()
                if not head.startswith("- takeScreenshot: "):
                    continue
                shot = head.split(":", 1)[1].strip()
                name = f"{flow_file.stem}/{shot}.png"
                if name not in settings:
                    continue
                checked.add(name)
                self.assertGreaterEqual(index, 2, f"line: {block[0]}")
                self.assertEqual(
                    commands[index - 1][0].strip(),
                    "- runScript: settle_screen.js",
                    f"line: {block[0]}",
                )
                app_page = commands[index - 2]
                self.assertTrue(
                    self._is_run_flow_file(app_page, "_app_page.yaml"),
                    f"missing _app_page.yaml before {name}",
                )
                if scrolled_in_settings:
                    self.assertTrue(
                        self._run_flow_align(app_page),
                        f"{name}: settings picture after a scroll needs ALIGN in _app_page.yaml",
                    )
        self.assertEqual(checked, settings)

    def test_no_flow_presses_home_before_home_widget(self) -> None:
        for flow_file in sorted((ROOT / "maestro").glob("*.yaml")):
            commands = self._flow_commands(flow_file)
            for index in range(len(commands) - 1):
                if (
                    commands[index][0].strip() == "- pressKey: HOME"
                    and commands[index + 1][0].strip() == "- runFlow: _home_widget.yaml"
                ):
                    self.fail(
                        f"{flow_file.name}: pressKey HOME directly before "
                        "runFlow _home_widget.yaml (the helper already presses HOME)"
                    )

    def test_no_flow_uses_scroll_until_visible_or_center_element(self) -> None:
        for flow_file in sorted((ROOT / "maestro").glob("*.yaml")):
            text = flow_file.read_text(encoding="utf-8")
            self.assertNotIn(
                "scrollUntilVisible", text,
                f"{flow_file.name}: use _scroll_to.yaml instead of scrollUntilVisible",
            )
            self.assertNotIn(
                "centerElement", text,
                f"{flow_file.name}: centerElement is not allowed without scrollUntilVisible",
            )

    def test_scroll_to_subflow_uses_target(self) -> None:
        subflow = (ROOT / "maestro/_scroll_to.yaml").read_text(encoding="utf-8")
        self.assertIn("runScript: scroll_to.js", subflow)
        self.assertIn("org.upbox.weatherwidget:id/${TARGET}", subflow)
        for flow_file in sorted((ROOT / "maestro").glob("*.yaml")):
            for block in self._flow_commands(flow_file):
                if not self._is_run_flow_file(block, "_scroll_to.yaml"):
                    continue
                target = self._scroll_to_target(block)
                self.assertTrue(
                    target,
                    f"{flow_file.name}: _scroll_to.yaml needs TARGET",
                )

    def test_failed_flow_makes_finish_flows_exit_nonzero(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            env = self._setup_env(tmp, "I LoaderTask: loading workspace complete\\n")
            script = """
source scripts/ui-test.sh
trap - EXIT
is_booted() { return 0; }
prepare_flow() { return 0; }
post_check() { return 0; }
stop_emulator() { return 0; }
emu_pids() { echo 123; }
mkdir -p "$MAESTRO_OUT/logs" "$MAESTRO_OUT/screens" "$MAESTRO_OUT/artifacts" "$OUT_DIR/screenshots"
: > "$MAESTRO_OUT/flow-results.txt"
FLOWS=(widget_pin)
FAILURES=()
run_flow widget_pin
finish_flows
"""
            proc = self._run_bash(env, script)
            out = proc.stdout + proc.stderr
            self.assertNotEqual(proc.returncode, 0, out)
            self.assertIn("FAIL: 1 of 1 flow(s) failed", out)
            self.assertIn("widget_pin:", out)


if __name__ == "__main__":
    unittest.main()
