#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline tests for the Maestro helper: home-widget retries and settle loop
with a fake adb/screenshot layer."""
from __future__ import annotations

import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import maestro_helper as helper  # noqa: E402
import screenshots_diff as diff  # noqa: E402


def _completed(stdout: bytes = b"", stderr: bytes = b"", rc: int = 0) -> subprocess.CompletedProcess:
    return subprocess.CompletedProcess([], rc, stdout, stderr)


def _png(width: int, height: int, rows: list[tuple[int, int, int]]) -> bytes:
    rgb = b"".join(bytes(rows[y]) * width for y in range(height))
    path = Path(tempfile.mkdtemp()) / "frame.png"
    diff.write_png(path, width, height, rgb)
    return path.read_bytes()


class HelperTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.logs = Path(self.tmp.name)
        self.old = dict(helper.CONFIG)
        helper.CONFIG.clear()
        helper.CONFIG.update(
            serial="emulator-5556",
            adb="/fake/adb",
            log_dir=str(self.logs),
        )
        self.old_shell = helper._shell
        self.old_run = helper._run
        self.old_fix_clock = helper.fix_clock
        self.old_wait = helper._wait_for_widget
        self.old_visible = helper.widget_root_visible
        self.old_screencap = helper._screencap_png
        self.old_status = helper._status_bar_height
        self.old_screen_size = helper._screen_size

    def tearDown(self) -> None:
        helper.CONFIG.clear()
        helper.CONFIG.update(self.old)
        helper._shell = self.old_shell
        helper._run = self.old_run
        helper.fix_clock = self.old_fix_clock
        helper._wait_for_widget = self.old_wait
        helper.widget_root_visible = self.old_visible
        helper._screencap_png = self.old_screencap
        helper._status_bar_height = self.old_status
        helper._screen_size = self.old_screen_size
        self.tmp.cleanup()

    def _setup_home_widget_fake(self, successful_attempt: int | None) -> tuple[list[tuple], dict]:
        state = {"attempt": 0, "visible": False, "inputs": []}

        def fake_shell(*args: object, timeout: int = 30) -> subprocess.CompletedProcess:
            args = tuple(str(a) for a in args)
            if args[:2] == ("am", "broadcast"):
                return _completed(b"Broadcast completed: result=0\n")
            if args[:2] == ("input", "keyevent") and args[2] == "KEYCODE_HOME":
                state["attempt"] += 1
                state["visible"] = False
                state["inputs"].append(("HOME", state["attempt"]))
                return _completed(b"")
            if args[:2] == ("input", "swipe"):
                state["inputs"].append(("SWIPE", state["attempt"]))
                if successful_attempt is not None and state["attempt"] >= successful_attempt:
                    state["visible"] = True
                return _completed(b"")
            if args[:2] == ("uiautomator", "dump"):
                return _completed(b"dumped")
            return _completed(b"")

        def fake_run(args: list[str], timeout: int = 30) -> subprocess.CompletedProcess:
            return _completed(b"")

        def fake_wait(timeout: float = 2.0) -> bool:
            return bool(state["visible"])

        helper.fix_clock = lambda: None
        helper._shell = fake_shell
        helper._run = fake_run
        helper._wait_for_widget = fake_wait
        helper.widget_root_visible = lambda xml_text=None: bool(state["visible"])
        return state["inputs"], state

    def test_home_widget_retries_and_starts_each_attempt_with_home(self) -> None:
        inputs, _state = self._setup_home_widget_fake(successful_attempt=2)
        attempts = helper.home_widget()
        self.assertEqual(attempts, 2)
        self.assertEqual(
            inputs,
            [("HOME", 1), ("SWIPE", 1), ("HOME", 2), ("SWIPE", 2)],
        )
        log = (self.logs / "home_widget_attempts.log").read_text()
        self.assertIn("retry attempt 2/4", log)
        self.assertIn("widget_root visible on attempt 2 after swipe", log)

    def test_home_widget_missing_after_four_attempts(self) -> None:
        inputs, _state = self._setup_home_widget_fake(successful_attempt=None)
        with self.assertRaises(RuntimeError) as ctx:
            helper.home_widget()
        self.assertIn("4 attempts", str(ctx.exception))
        self.assertIn("widget_root", str(ctx.exception))
        self.assertEqual(
            [item for item in inputs if item[0] == "HOME"],
            [("HOME", 1), ("HOME", 2), ("HOME", 3), ("HOME", 4)],
        )
        self.assertEqual(
            [item for item in inputs if item[0] == "SWIPE"],
            [("SWIPE", 1), ("SWIPE", 2), ("SWIPE", 3), ("SWIPE", 4)],
        )
        log = (self.logs / "home_widget_attempts.log").read_text()
        for attempt in (2, 3, 4):
            self.assertIn(f"retry attempt {attempt}/4", log)
        self.assertIn("FAIL: widget_root missing after 4 attempts", log)

    def test_widget_root_hierarchy_parsing(self) -> None:
        helper._screen_size = lambda: (1080, 2400)  # type: ignore[assignment]
        xml = (
            '<hierarchy><node resource-id="org.upbox.weatherwidget:id/widget_root" '
            'visible-to-user="true" bounds="[39,180][835,672]" /></hierarchy>'
        )
        self.assertTrue(helper.widget_root_visible(xml))
        hidden = xml.replace('visible-to-user="true"', 'visible-to-user="false"')
        self.assertFalse(helper.widget_root_visible(hidden))
        offscreen = xml.replace("[39,180][835,672]", "[1200,180][1900,672]")
        self.assertFalse(helper.widget_root_visible(offscreen))

    def test_settle_ignores_status_bar_changes(self) -> None:
        top_a = (10, 20, 30)
        top_b = (200, 100, 50)
        body = (11, 21, 31)
        frame_a = _png(8, 6, [top_a, top_a, body, body, body, body])
        frame_b = _png(8, 6, [top_b, top_b, body, body, body, body])
        frames = iter([frame_a, frame_b])
        helper._screencap_png = lambda: next(frames)  # type: ignore[assignment]
        helper._status_bar_height = lambda: 2  # type: ignore[assignment]
        self.assertEqual(helper.wait_until_still(timeout=2.0), 2)

    def test_settle_waits_for_changing_body_then_equal(self) -> None:
        body_a = (11, 21, 31)
        body_b = (12, 22, 32)
        frame_a = _png(8, 6, [body_a] * 6)
        frame_b = _png(8, 6, [body_b] * 6)
        frames = iter([frame_a, frame_b, frame_b])
        helper._screencap_png = lambda: next(frames)  # type: ignore[assignment]
        helper._status_bar_height = lambda: 0  # type: ignore[assignment]
        self.assertEqual(helper.wait_until_still(timeout=2.0), 3)

    def test_settle_timeout_reports_screen_did_not_settle(self) -> None:
        frame_a = _png(8, 6, [(10, 20, 30)] * 6)
        frame_b = _png(8, 6, [(40, 50, 60)] * 6)
        frames = [frame_a, frame_b]

        # Push the consumed frame back so the loop can alternate forever.
        def endless() -> bytes:
            frames.append(frames.pop(0))
            return frames[-1]

        helper._screencap_png = endless  # type: ignore[assignment]
        helper._status_bar_height = lambda: 0  # type: ignore[assignment]
        old_interval = helper.SETTLE_INTERVAL
        helper.SETTLE_INTERVAL = 0.05
        try:
            with self.assertRaises(RuntimeError) as ctx:
                helper.wait_until_still(timeout=0.2)
        finally:
            helper.SETTLE_INTERVAL = old_interval
        self.assertIn("screen did not settle", str(ctx.exception))
        self.assertIn(
            "FAIL: screen did not settle",
            (self.logs / "screen_settle.log").read_text(),
        )


if __name__ == "__main__":
    unittest.main()
