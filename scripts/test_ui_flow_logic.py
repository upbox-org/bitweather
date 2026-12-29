#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Fake-adb tests for boot launcher fix and failure repeat logic in ui-test.sh."""
from __future__ import annotations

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
        fake_adb = sdk / "platform-tools/adb"
        fake_adb.write_text(textwrap.dedent(f"""\
            #!/usr/bin/env bash
            if [ "$1" = -s ]; then shift 2; fi
            echo "$*" >> "{tmp}/adb-calls.log"
            case "$*" in
              *"logcat -d -s LoaderTask"*)
                echo "I LoaderTask: loading workspace complete" ;;
              "shell logcat -b all -d -v threadtime")
                printf %s {logcat_lines!r} ;;
              *"getprop sys.boot_completed"*) echo 1 ;;
              *"resolve-activity --brief"*)
                if [ "$(cat "{state}")" = launcher ]; then
                  echo "app.lawnchair.upbox.debug/.Launcher"
                else
                  echo "android/com.android.internal.app.ResolverActivity"
                fi ;;
              *"dumpsys window"*)
                if [ "$(cat "{state}")" = launcher ]; then
                  echo "  mCurrentFocus=Window{{1 u0 app.lawnchair.upbox.debug/.Launcher}}"
                else
                  echo "  mCurrentFocus=Window{{1 u0 android/com.android.internal.app.ResolverActivity}}"
                fi ;;
              *"cmd role add-role-holder --user 0 android.app.role.HOME app.lawnchair.upbox.debug"*)
                if [ "${{ALLOW_ROLE_FIX:-1}}" = 1 ]; then
                  echo ok; echo launcher > "{state}"
                else
                  echo "ignored"; fi ;;
              *"getprop persist.sys.timezone"*) echo Europe/Berlin ;;
              *"shell date "*) echo "Mon Dec 21 21:02:00 CET 2026" ;;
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
  printf '<testsuites><testsuite><testcase><failure>fake flow failure on purpose</failure></testcase></testsuite></testsuites>' > "$out"
fi
exit 1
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


if __name__ == "__main__":
    unittest.main()
