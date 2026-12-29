#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline tests for the Maestro helper: home-widget preparation and settle loop."""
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
        helper.CONFIG.update(serial="emulator-5556", adb="/fake/adb", log_dir=str(self.logs))
        self.saved = {
            name: getattr(helper, name)
            for name in (
                "_shell", "_run", "fix_clock", "_screencap_png",
                "_status_bar_height", "_log_event",
            )
        }

    def tearDown(self) -> None:
        helper.CONFIG.clear()
        helper.CONFIG.update(self.old)
        for name, value in self.saved.items():
            setattr(helper, name, value)
        self.tmp.cleanup()

    def test_home_widget_only_clock_redraw_and_home(self) -> None:
        calls: list[tuple[str, ...]] = []
        helper.fix_clock = lambda: calls.append(("fix_clock",))  # type: ignore[assignment]
        helper._shell = lambda *args, timeout=30: (  # type: ignore[assignment]
            calls.append(tuple(str(a) for a in args)) or _completed(b"Broadcast completed: result=0\n")
        )
        helper.home_widget()
        self.assertEqual(calls[0], ("fix_clock",))
        self.assertEqual(calls[1][:2], ("am", "broadcast"))
        self.assertEqual(calls[2][:3], ("input", "keyevent", "KEYCODE_HOME"))
        self.assertEqual(len(calls), 3)
        self.assertNotIn("uiautomator", repr(calls))

    def test_status_bar_height_parses_dumpsys(self) -> None:
        helper._shell = lambda *args, timeout=30: _completed(  # type: ignore[assignment]
            b"Window #1 Window{abc u0 StatusBar}:\n  mFrame=[0,0][1080,136] last=[0,0][1080,136]\n"
        )
        self.assertEqual(helper._status_bar_height(), 136)

    def test_status_bar_height_raises_real_error(self) -> None:
        helper._shell = lambda *args, timeout=30: _completed(b"nothing useful\n")  # type: ignore[assignment]
        with self.assertRaises(RuntimeError) as ctx:
            helper._status_bar_height()
        self.assertIn("could not determine status bar height", str(ctx.exception))

    def test_settle_ignores_status_bar_changes(self) -> None:
        top_a, top_b = (10, 20, 30), (200, 100, 50)
        body = (11, 21, 31)
        frames = iter([
            _png(8, 6, [top_a, top_a, body, body, body, body]),
            _png(8, 6, [top_b, top_b, body, body, body, body]),
        ])
        helper._screencap_png = lambda: next(frames)  # type: ignore[assignment]
        helper._status_bar_height = lambda: 2  # type: ignore[assignment]
        self.assertEqual(helper.wait_until_still(timeout=2.0), 2)

    def test_settle_waits_for_changing_body_then_equal(self) -> None:
        frame_a = _png(8, 6, [(11, 21, 31)] * 6)
        frame_b = _png(8, 6, [(12, 22, 32)] * 6)
        frames = iter([frame_a, frame_b, frame_b])
        helper._screencap_png = lambda: next(frames)  # type: ignore[assignment]
        helper._status_bar_height = lambda: 0  # type: ignore[assignment]
        self.assertEqual(helper.wait_until_still(timeout=2.0), 3)

    def test_settle_timeout_reports_screen_did_not_settle(self) -> None:
        frames = [_png(8, 6, [(10, 20, 30)] * 6), _png(8, 6, [(40, 50, 60)] * 6)]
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


if __name__ == "__main__":
    unittest.main()
