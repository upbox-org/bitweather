#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline test: a deliberately failing fake flow still saves all evidence."""
from __future__ import annotations

import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import ui_evidence  # noqa: E402


class EvidenceTests(unittest.TestCase):
    def test_failure_evidence_with_one_failing_fake_adb_command(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            fake_adb = tmp_path / "adb"
            fake_adb.write_text(
                "#!/usr/bin/env bash\n"
                "if [ \"$1\" = -s ]; then shift 2; fi\n"
                "case \"$*\" in\n"
                "  'shell cmd role get-role-holders android.app.role.HOME') echo app.lawnchair.upbox.debug ;;\n"
                "  'shell logcat -b all -d -v threadtime') printf '%s\\n' "
                "'12-30 09:00:00.000  1000  1000 E Test: fake failure logcat' "
                "'12-21 21:02:06.477  2648  2648 D DatabaseHelper: Deleting widget not found in db: appWidgetId=4' "
                "'12-21 21:02:15.988  2648  2648 E Launcher: Removing invalid widget: id=4' ;;\n"
                "  'shell dumpsys window') echo '  mCurrentFocus=Window{89131aa u0 com.android.deskclock/com.android.deskclock.DeskClock}' ;;\n"
                "  'shell dumpsys activity activities') echo '    topResumedActivity=ActivityRecord{97890849 u0 org.upbox.weatherwidget/.MainActivity t1085}' ;;\n"
                "  'shell dumpsys activity exit-info app.lawnchair.upbox.debug') printf '%s\\n' "
                "'ACTIVITY MANAGER PROCESS EXIT INFO (dumpsys activity exit-info)' "
                "'Last Timestamp of Persistence Into Persistent Storage: 2026-12-21 21:02:45.442' "
                "'  package: app.lawnchair.upbox.debug' "
                "'    Historical Process Exit for uid=10155' ;;\n"
                "  'shell dumpsys activity exit-info org.upbox.weatherwidget') printf '%s\\n' "
                "'ACTIVITY MANAGER PROCESS EXIT INFO (dumpsys activity exit-info)' "
                "'  package: org.upbox.weatherwidget' "
                "'    Historical Process Exit for uid=10167' "
                "'        ApplicationExitInfo #0:' "
                "'          timestamp=2026-12-21 21:02:39.803 pid=5135 realUid=10167 packageUid=10167 definingUid=10167 user=0' "
                "'          process=org.upbox.weatherwidget reason=4 (CRASH) subreason=0 (UNKNOWN) status=0' ;;\n"
                "  'shell dumpsys activity exit-info org.breezyweather') echo '  package: org.breezyweather' ;;\n"
                "  'shell dumpsys activity exit-info org.breezyweather.debug') echo '  package: org.breezyweather.debug' ;;\n"
                "  'shell dumpsys activity oom') echo '  OOM levels:' ;;\n"
                "  'shell dumpsys appwidget') echo 'appwidget command failed' >&2; exit 1 ;;\n"
                "  'shell cat /proc/meminfo') echo 'MemTotal:        3048404 kB' ;;\n"
                "  'shell dumpsys meminfo -s') echo 'Applications Memory Usage (in Kilobytes):' ;;\n"
                "  'shell cmd role get-role-holders android.app.role.HOME; dumpsys role') printf '%s\\n' "
                "'app.lawnchair.upbox.debug' 'ROLE STATE (dumpsys role):' ;;\n"
                "  'exec-out screencap -p') printf '\\211PNG\\r\\n\\032\\nFAKEPNG' ;;\n"
                "  *) echo \"unexpected args: $*\" >&2; exit 2 ;;\n"
                "esac\n",
                encoding="utf-8",
            )
            fake_adb.chmod(0o755)
            out = tmp_path / "run"
            evidence = ui_evidence.collect(
                str(fake_adb), "emulator-5556", out, "widget_pin",
                "FAIL: fake flow failure on purpose", "",
            )
            self.assertTrue((evidence / "meta.txt").is_file())
            self.assertIn("fake flow failure on purpose", (evidence / "meta.txt").read_text())
            self.assertIn("fake failure logcat", (evidence / "logcat.txt").read_text())
            self.assertIn("mCurrentFocus", (evidence / "dumpsys_window.txt").read_text())
            self.assertIn("topResumedActivity", (evidence / "dumpsys_activity_activities.txt").read_text())
            self.assertIn("OOM levels", (evidence / "dumpsys_activity_oom.txt").read_text())
            self.assertIn("ROLE STATE", (evidence / "dumpsys_role.txt").read_text())
            deletions = (evidence / "widget_deletions.txt").read_text()
            self.assertIn("Deleting widget not found in db: appWidgetId=4", deletions)
            self.assertIn("Removing invalid widget: id=4", deletions)
            exit_text = (evidence / "dumpsys_activity_exit_info.txt").read_text()
            self.assertIn("package: app.lawnchair.upbox.debug", exit_text)
            self.assertIn("package: org.upbox.weatherwidget", exit_text)
            self.assertIn("package: org.breezyweather", exit_text)
            self.assertIn("package: org.breezyweather.debug", exit_text)
            crashes = (evidence / "exit_info_crashes.txt").read_text()
            self.assertIn("reason=4 (CRASH)", crashes)
            self.assertNotIn("app.lawnchair.upbox.debug:", crashes)
            appwidget = (evidence / "dumpsys_appwidget.txt").read_text()
            self.assertIn("appwidget command failed", appwidget)
            self.assertIn("rc=1", appwidget)
            self.assertIn("MemTotal", (evidence / "proc_meminfo.txt").read_text())
            self.assertIn(
                "Applications Memory Usage",
                (evidence / "dumpsys_meminfo.txt").read_text(),
            )
            self.assertTrue((evidence / "screenshot.png").read_bytes().startswith(b"\x89PNG"))
            self.assertTrue(str(evidence).startswith(str(out / "evidence")))


if __name__ == "__main__":
    unittest.main()
