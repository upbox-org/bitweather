#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline test: a deliberately failing fake flow still saves all evidence."""
from __future__ import annotations

import os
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
                "  'shell cmd role get-role-holders android.app.role.HOME') echo app.lawnchair.test ;;\n"
                "  'shell logcat -b all -d -v threadtime') printf 'E/Test: fake failure logcat\\nDeleting widget not found in db: appWidgetId=4\\nRemoving invalid widget: id=4\\n' ;;\n"
                "  'shell dumpsys window') echo '  mCurrentFocus=Window{1 u0 com.test/.Main}' ;;\n"
                "  'shell dumpsys activity activities') echo 'Activity activities' ;;\n"
                "  'shell dumpsys activity exit-info app.lawnchair.test') echo 'Exit info launcher' ;;\n"
                "  'shell dumpsys activity exit-info org.upbox.weatherwidget') echo 'Exit info app' ;;\n"
                "  'shell dumpsys activity oom') echo 'OOM info' ;;\n"
                "  'shell dumpsys appwidget') echo 'appwidget command failed' >&2; exit 1 ;;\n"
                "  'shell cat /proc/meminfo') echo 'MemTotal: 1024 kB' ;;\n"
                "  'shell dumpsys meminfo -s') echo 'Total RAM: 1024 kB' ;;\n"
                "  'shell cmd role get-role-holders android.app.role.HOME; dumpsys role') echo 'role holder app.lawnchair.test' ;;\n"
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
            self.assertIn("Activity activities", (evidence / "dumpsys_activity_activities.txt").read_text())
            self.assertIn("OOM info", (evidence / "dumpsys_activity_oom.txt").read_text())
            self.assertIn("role holder", (evidence / "dumpsys_role.txt").read_text())
            deletions = (evidence / "widget_deletions.txt").read_text()
            self.assertIn("appWidgetId=4", deletions)
            self.assertIn("Removing invalid widget: id=4", deletions)
            exit_text = (evidence / "dumpsys_activity_exit_info.txt").read_text()
            self.assertIn("Exit info launcher", exit_text)
            self.assertIn("Exit info app", exit_text)
            appwidget = (evidence / "dumpsys_appwidget.txt").read_text()
            self.assertIn("appwidget command failed", appwidget)
            self.assertIn("rc=1", appwidget)
            self.assertIn("MemTotal", (evidence / "proc_meminfo.txt").read_text())
            self.assertIn("Total RAM", (evidence / "dumpsys_meminfo.txt").read_text())
            self.assertTrue((evidence / "screenshot.png").read_bytes().startswith(b"\x89PNG"))
            self.assertTrue(str(evidence).startswith(str(out / "evidence")))


if __name__ == "__main__":
    unittest.main()
