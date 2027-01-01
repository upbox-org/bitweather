#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline tests for the Maestro helper: home-widget preparation and settle loop."""
from __future__ import annotations

import subprocess
import sys
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

import maestro_helper as helper  # noqa: E402

FIXED_EPOCH = 1797883320.0  # 2026-12-21 21:02:00 Europe/Berlin

# Real Android 16 output excerpts from the emulator recording evidence
# (block9/f6749a6297f3-ohne-statusleiste/record/evidence/
# widget_taps-20261229-124642/dumpsys_window.txt, cut to the lines used). The
# lead's real-dumpsys-window-displays.txt was captured during boot and has no
# status bar line, so it is not used as positive test data.
REAL_DISPLAYS_STATUS_BARS = """\
  WindowInsetsStateController
    InsetsState
      mDisplayFrame=Rect(0, 0 - 1080, 2400)
        InsetsSource id=a5910000 type=statusBars frame=[0,0][1080,136] visible=true flags= sideHint=TOP boundingRects=null
        InsetsSource id=3 type=ime frame=[0,0][0,0] visible=false flags= sideHint=NONE boundingRects=null
"""

REAL_DISPLAYS_EARLY_BOOT = """\
WINDOW MANAGER DISPLAY CONTENTS (dumpsys window displays)
  WindowInsetsStateController
    InsetsState
      mDisplayFrame=Rect(0, 0 - 1080, 2400)
        InsetsSource id=3 type=ime frame=[0,0][0,0] visible=false flags= sideHint=NONE boundingRects=null
"""

REAL_WINDOWS_STATUS_BAR = """\
  Window #4 Window{26e5bef u0 StatusBar}:
    mDisplayId=0 mSession=Session{e20b642 901:u0a10124} mClient=android.os.BinderProxy@413a1c9
    mOwnerUid=10124 showForAllUsers=true package=com.android.systemui appop=NONE
    mAttrs={(0,0)(fillx136) gr=TOP CENTER_VERTICAL sim={adjust=pan} layoutInDisplayCutoutMode=always ty=STATUS_BAR fmt=TRANSLUCENT
      providedInsets:
        InsetsFrameProvider: {id=#a5910000, index=0, type=statusBars, source=FRAME, flags=[], insetsSize=Insets{left=0, top=136, right=0, bottom=0}}
        InsetsFrameProvider: {id=#a5910006, index=0, type=tappableElement, source=FRAME, flags=[], insetsSize=Insets{left=0, top=136, right=0, bottom=0}}
    Requested w=1080 h=136 mLayoutSeq=238
  Window #5 Window{190a048 u0 ShellDropTarget}:
    Requested w=1080 h=2400 mLayoutSeq=6
"""

REAL_EXIT_INFO_APP_CRASH = """\
ACTIVITY MANAGER PROCESS EXIT INFO (dumpsys activity exit-info)
Last Timestamp of Persistence Into Persistent Storage: 2026-12-21 21:02:45.442
  package: org.upbox.weatherwidget
    Historical Process Exit for uid=10167
        ApplicationExitInfo #0:
          timestamp=2026-12-21 21:02:39.803 pid=5135 realUid=10167 packageUid=10167 definingUid=10167 user=0
          process=org.upbox.weatherwidget reason=4 (CRASH) subreason=0 (UNKNOWN) status=0
          importance=400 pss=0,00 rss=0,00 description=null state=empty trace=null
"""

REAL_EXIT_INFO_OLD_ANR = """\
ACTIVITY MANAGER PROCESS EXIT INFO (dumpsys activity exit-info)
Last Timestamp of Persistence Into Persistent Storage: 2026-12-21 21:02:45.442
  package: app.lawnchair.upbox.debug
    Historical Process Exit for uid=10155
        ApplicationExitInfo #3:
          timestamp=2026-12-21 20:50:59.099 pid=3247 realUid=10155 packageUid=10155 definingUid=10155 user=0
          process=app.lawnchair.upbox.debug reason=6 (ANR) subreason=0 (UNKNOWN) status=0
          importance=100 pss=0,00 rss=0,00 description=bg anr: Process ProcessRecord{cf1cab0 3247:app.lawnchair.upbox.debug/u0a155} failed to complete startup state=empty trace=/data/system/procexitstore/anr_2026-12-21-20-50-56-442.gz
"""


def _completed(stdout: bytes = b"", stderr: bytes = b"", rc: int = 0) -> subprocess.CompletedProcess:
    return subprocess.CompletedProcess([], rc, stdout, stderr)


def _raw(width: int, height: int, rows: list[tuple[int, int, int, int]]) -> bytes:
    """Raw `adb exec-out screencap` bytes: 16-byte header + RGBA rows."""
    header = (
        width.to_bytes(4, "little")
        + height.to_bytes(4, "little")
        + (1).to_bytes(4, "little")
        + (0).to_bytes(4, "little")
    )
    body = b"".join(bytes(row) * width for row in rows)
    return header + body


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
                "_status_bar_height", "_log_event", "wait_until_still",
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

    def test_fresh_launcher_stops_home_and_finds_widget(self) -> None:
        calls: list[list[str]] = []
        loader_replies = iter([
            b"old D LoaderTask: step 1 loading workspace complete\n",
            b"old D LoaderTask: step 1 loading workspace complete\n"
            b"new D LoaderTask: step 1 loading workspace complete\n",
        ])

        def fake_shell(*args, timeout=30):
            words = [str(a) for a in args]
            calls.append(words)
            if words[:2] == ["am", "force-stop"]:
                return _completed(b"")
            if words[:4] == ["logcat", "-d", "-s", "LoaderTask"]:
                return _completed(next(loader_replies, b"new D LoaderTask: step 1 loading workspace complete\n"))
            if words[:2] == ["input", "keyevent"]:
                return _completed(b"")
            if words[:2] == ["dumpsys", "activity"] and words[2:] == ["activities"]:
                return _completed(
                    b"  topResumedActivity=ActivityRecord{a1 u0 "
                    b"app.lawnchair.upbox.debug/app.lawnchair.LawnchairLauncher t1}\n"
                )
            if words[:2] == ["dumpsys", "activity"]:
                return _completed(
                    b"android.widget.FrameLayout{a1 u0 200,300-880,792 app:id/widget_root}\n"
                )
            return _completed(b"")

        helper._shell = fake_shell  # type: ignore[assignment]
        result = helper.fresh_launcher(timeout=2)
        self.assertIn("fresh launcher layout", result)
        self.assertEqual(calls[0], ["am", "force-stop", "app.lawnchair.upbox.debug"])
        self.assertEqual(calls[1], ["logcat", "-d", "-s", "LoaderTask"])
        self.assertEqual(calls[2], ["input", "keyevent", "KEYCODE_HOME"])
        saved = (self.logs / "fresh_launcher.log").read_text(encoding="utf-8")
        self.assertIn("widget found at 540,546", saved)

    def test_fresh_launcher_fails_when_widget_missing(self) -> None:
        calls: list[list[str]] = []

        def fake_shell(*args, timeout=30):
            words = [str(a) for a in args]
            calls.append(words)
            if words[:4] == ["logcat", "-d", "-s", "LoaderTask"]:
                return _completed(b"old D LoaderTask: step 1 loading workspace complete\n")
            if words[:2] == ["dumpsys", "activity"]:
                return _completed(b"no activity\n")
            return _completed(b"")

        helper._shell = fake_shell  # type: ignore[assignment]
        with self.assertRaises(RuntimeError) as ctx:
            helper.fresh_launcher(timeout=0)
        self.assertIn("fresh launcher did not load widget", str(ctx.exception))
        self.assertEqual(calls[0], ["am", "force-stop", "app.lawnchair.upbox.debug"])
        self.assertEqual(calls[2], ["input", "keyevent", "KEYCODE_HOME"])

    def test_app_page_redraws_without_home(self) -> None:
        calls: list[tuple[str, ...]] = []
        helper.fix_clock = lambda: calls.append(("fix_clock",))  # type: ignore[assignment]
        helper._shell = lambda *args, timeout=30: (  # type: ignore[assignment]
            calls.append(tuple(str(a) for a in args)) or _completed(b"Broadcast completed: result=0\n")
        )
        helper.redraw_widgets()
        self.assertEqual(calls[0], ("fix_clock",))
        self.assertEqual(calls[1][:2], ("am", "broadcast"))
        self.assertIn("redraw", calls[1])
        self.assertIn("true", calls[1])
        self.assertEqual(len(calls), 2)
        self.assertNotIn("KEYCODE_HOME", repr(calls))

    def test_app_page_align_asks_twice_and_uses_answer(self) -> None:
        calls: list[tuple[str, ...]] = []
        replies = iter([
            b'Broadcast completed: result=0, data="before=0 scrollY=420"\n',
            b'Broadcast completed: result=0, data="before=420 scrollY=420"\n',
        ])
        helper.fix_clock = lambda: None  # type: ignore[assignment]
        helper._shell = lambda *args, timeout=30: (  # type: ignore[assignment]
            calls.append(tuple(str(a) for a in args))
            or _completed(next(replies))
        )
        helper.wait_until_still = lambda timeout=45.0: calls.append(("settled",)) or 2  # type: ignore[assignment]
        helper.app_page("font_press_start_2p")
        broadcasts = [call for call in calls if call and call[0] == "am"]
        self.assertEqual(len(broadcasts), 2)
        self.assertEqual(calls[1], ("settled",))
        for call in broadcasts:
            self.assertIn("align", call)
            self.assertIn("font_press_start_2p", call)

    def test_app_page_align_moved_or_jumped_back_fails_with_numbers(self) -> None:
        helper.fix_clock = lambda: None  # type: ignore[assignment]
        helper.wait_until_still = lambda timeout=45.0: 2  # type: ignore[assignment]
        for second_answer, numbers in (
            ("before=420 scrollY=421", ("420", "421")),
            ("before=200 scrollY=420", ("420", "200")),
        ):
            replies = iter([
                b'Broadcast completed: result=0, data="before=0 scrollY=420"\n',
                f'Broadcast completed: result=0, data="{second_answer}"\n'.encode(),
            ])
            helper._shell = lambda *args, timeout=30: (  # type: ignore[assignment]
                _completed(next(replies))
            )
            with self.assertRaises(RuntimeError) as ctx:
                helper.app_page("font_press_start_2p")
            message = str(ctx.exception)
            self.assertIn("scroll position moved after settle", message)
            for number in numbers:
                self.assertIn(number, message)

    def test_scroll_to_aligns_twice_without_clock_or_redraw(self) -> None:
        calls: list[tuple[str, ...]] = []
        replies = iter([
            b'Broadcast completed: result=0, data="before=100 scrollY=420"\n',
            b'Broadcast completed: result=0, data="before=420 scrollY=420"\n',
        ])
        helper.fix_clock = lambda: calls.append(("fix_clock",))  # type: ignore[assignment]
        helper._shell = lambda *args, timeout=30: (  # type: ignore[assignment]
            calls.append(tuple(str(a) for a in args))
            or _completed(next(replies))
        )
        helper.wait_until_still = lambda timeout=45.0: calls.append(("settled",)) or 2  # type: ignore[assignment]
        helper.scroll_to("config_font_label")
        self.assertNotIn(("fix_clock",), calls)
        broadcasts = [call for call in calls if call and call[0] == "am"]
        self.assertEqual(len(broadcasts), 2)
        self.assertEqual(calls[1], ("settled",))
        for call in broadcasts:
            self.assertIn("align", call)
            self.assertIn("config_font_label", call)
            self.assertNotIn("redraw", call)
            self.assertNotIn("true", call)

    def test_scroll_to_error_and_jump_back_fail(self) -> None:
        helper.fix_clock = lambda: self.fail("scroll_to must not change the clock")  # type: ignore[assignment]
        helper.wait_until_still = lambda timeout=45.0: 2  # type: ignore[assignment]
        helper._shell = lambda *args, timeout=30: _completed(  # type: ignore[assignment]
            b'Broadcast completed: result=1, data="unknown view: nope"\n'
        )
        with self.assertRaises(RuntimeError) as ctx:
            helper.scroll_to("nope")
        self.assertIn("unknown view: nope", str(ctx.exception))
        replies = iter([
            b'Broadcast completed: result=0, data="before=0 scrollY=420"\n',
            b'Broadcast completed: result=0, data="before=200 scrollY=420"\n',
        ])
        helper._shell = lambda *args, timeout=30: _completed(next(replies))  # type: ignore[assignment]
        with self.assertRaises(RuntimeError) as ctx:
            helper.scroll_to("config_font_label")
        message = str(ctx.exception)
        self.assertIn("420", message)
        self.assertIn("200", message)

    def test_app_page_align_error_answer_fails_endpoint(self) -> None:
        helper.fix_clock = lambda: None  # type: ignore[assignment]
        helper._shell = lambda *args, timeout=30: _completed(  # type: ignore[assignment]
            b'Broadcast completed: result=1, data="no settings screen in front"\n'
        )
        server = helper.ThreadingHTTPServer(("127.0.0.1", 0), helper.Handler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            with self.assertRaises(urllib.error.HTTPError) as ctx:
                urllib.request.urlopen(
                    f"http://127.0.0.1:{server.server_port}/app-page?align=font_press_start_2p",
                    timeout=5,
                )
            self.assertEqual(ctx.exception.code, 500)
            body = ctx.exception.read().decode("utf-8", "replace")
            self.assertIn("no settings screen in front", body)
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=2)

    def test_fix_clock_uses_one_shell_and_checks_exit_code(self) -> None:
        calls: list[tuple[str, ...]] = []

        def fake_shell(*args, timeout=30):
            calls.append(tuple(str(a) for a in args))
            return _completed(b"Mon Dec 21 21:02:00 CET 2026\n")

        helper._shell = fake_shell  # type: ignore[assignment]
        helper.fix_clock()
        self.assertEqual(len(calls), 1)
        script = calls[0][0]
        self.assertIn("Europe/Berlin", script)
        self.assertIn("auto_time 0", script)
        self.assertIn("date 122121022026.00", script)
        helper._shell = lambda *args, timeout=30: _completed(b"date: bad", rc=1)  # type: ignore[assignment]
        with self.assertRaises(RuntimeError):
            helper.fix_clock()

    def test_status_bar_height_parses_real_displays_dump(self) -> None:
        calls: list[tuple[str, ...]] = []

        def fake_shell(*args, timeout=30):
            calls.append(tuple(str(a) for a in args))
            return _completed(REAL_DISPLAYS_STATUS_BARS.encode())

        helper._shell = fake_shell  # type: ignore[assignment]
        self.assertEqual(helper._status_bar_height(), 136)
        self.assertEqual(calls[0], ("dumpsys", "window", "displays"))

    def test_status_bar_height_falls_back_to_real_windows_dump(self) -> None:
        calls: list[tuple[str, ...]] = []

        def fake_shell(*args, timeout=30):
            calls.append(tuple(str(a) for a in args))
            if tuple(str(a) for a in args) == ("dumpsys", "window", "displays"):
                return _completed(REAL_DISPLAYS_EARLY_BOOT.encode())
            return _completed(REAL_WINDOWS_STATUS_BAR.encode())

        helper._shell = fake_shell  # type: ignore[assignment]
        self.assertEqual(helper._status_bar_height(), 136)
        self.assertEqual(calls, [("dumpsys", "window", "displays"), ("dumpsys", "window", "windows")])

    def test_status_bar_height_raises_real_error(self) -> None:
        helper._shell = lambda *args, timeout=30: _completed(  # type: ignore[assignment]
            REAL_DISPLAYS_EARLY_BOOT.encode()
        )
        with self.assertRaises(RuntimeError) as ctx:
            helper._status_bar_height()
        self.assertIn("could not determine status bar height", str(ctx.exception))

    def _fake_raw(self, frames: list[bytes]):
        def fake_run(args: list[str], timeout: int = 30):
            return subprocess.CompletedProcess(args, 0, next(iterator), b"")

        iterator = iter(frames)
        helper._run = fake_run  # type: ignore[assignment]

    def test_uiautomator_dump_writes_frame_and_pencil_bounds(self) -> None:
        helper.CONFIG["log_dir"] = str(self.logs / "maestro" / "logs")
        hierarchy_dir = (
            self.logs / "maestro" / "artifacts" / "widget_settings" / "run"
            / "widget_settings" / "screen-hierarchy"
        )
        hierarchy_dir.mkdir(parents=True)
        hierarchy = {
            "children": [
                {
                    "attributes": {
                        "class": "android.widget.LinearLayout",
                        "accessibilityText": "Frame Widget size",
                        "bounds": "[0,117][898,735]",
                    },
                    "children": [
                        {
                            "attributes": {
                                "class": "android.widget.ImageButton",
                                "resource-id": "app.lawnchair.upbox.debug:id/widget_reconfigure_button",
                                "bounds": "[687,524][814,651]",
                            }
                        }
                    ],
                }
            ]
        }
        (hierarchy_dir / "step-070-optional.json").write_text(
            __import__("json").dumps(hierarchy), encoding="utf-8"
        )
        result = helper.uiautomator_dump("widget_settings_reinstall_hold")
        self.assertIn("widget_settings_reinstall_hold.xml", result)
        saved = (
            self.logs / "maestro" / "logs" / "widget_settings_reinstall_hold.xml"
        ).read_text(encoding="utf-8")
        self.assertIn("<hierarchy rotation=\"0\">", saved)
        self.assertIn("Frame Widget size", saved)
        self.assertIn("widget_reconfigure_button", saved)
        self.assertIn("bounds=\"[687,524][814,651]\"", saved)

    def test_settle_ignores_status_bar_changes(self) -> None:
        top_a, top_b = (10, 20, 30, 255), (200, 100, 50, 255)
        body = (11, 21, 31, 255)
        self._fake_raw([
            _raw(8, 6, [top_a, top_a, body, body, body, body]),
            _raw(8, 6, [top_b, top_b, body, body, body, body]),
        ])
        helper._status_bar_height = lambda: 2  # type: ignore[assignment]
        self.assertEqual(helper.wait_until_still(timeout=2.0), 2)

    def test_settle_waits_for_changing_body_then_equal(self) -> None:
        frame_a = _raw(8, 6, [(11, 21, 31, 255)] * 6)
        frame_b = _raw(8, 6, [(12, 22, 32, 255)] * 6)
        self._fake_raw([frame_a, frame_b, frame_b])
        helper._status_bar_height = lambda: 0  # type: ignore[assignment]
        self.assertEqual(helper.wait_until_still(timeout=2.0), 3)

    def test_settle_timeout_reports_screen_did_not_settle(self) -> None:
        frames = [
            _raw(8, 6, [(10, 20, 30, 255)] * 6),
            _raw(8, 6, [(40, 50, 60, 255)] * 6),
        ]

        def endless(args: list[str], timeout: int = 30):
            frames.append(frames.pop(0))
            return subprocess.CompletedProcess(args, 0, frames[-1], b"")

        helper._run = endless  # type: ignore[assignment]
        helper._status_bar_height = lambda: 0  # type: ignore[assignment]
        old_interval = helper.SETTLE_INTERVAL
        helper.SETTLE_INTERVAL = 0.05
        try:
            with self.assertRaises(RuntimeError) as ctx:
                helper.wait_until_still(timeout=0.2)
        finally:
            helper.SETTLE_INTERVAL = old_interval
        self.assertIn("screen did not settle", str(ctx.exception))


class CrashCheckTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.logs = Path(self.tmp.name)
        self.old_config = dict(helper.CONFIG)
        self.old_run = helper._run
        helper.CONFIG.clear()
        helper.CONFIG.update(serial="emulator-5556", adb="/fake/adb", log_dir=str(self.logs))
        (self.logs / "flow-start-time.txt").write_text(f"{FIXED_EPOCH}\n", encoding="utf-8")
        self.start = FIXED_EPOCH

    def tearDown(self) -> None:
        helper.CONFIG.clear()
        helper.CONFIG.update(self.old_config)
        helper._run = self.old_run
        self.tmp.cleanup()

    def _completed(self, rc: int, text: str | bytes) -> subprocess.CompletedProcess:
        data = text.encode() if isinstance(text, str) else text
        return subprocess.CompletedProcess([], rc, data, b"")

    def _clean_logcat(self, start: float = FIXED_EPOCH) -> str:
        return (
            f"{start + 0.1:.3f}  100  200 I ActivityTaskManager: hello\n"
            f"{start + 1.1:.3f}  100  200 I ActivityTaskManager: bye\n"
        )

    def _clean_exit_info(self, package: str) -> str:
        return (
            "ACTIVITY MANAGER PROCESS EXIT INFO (dumpsys activity exit-info)\n"
            "Last Timestamp of Persistence Into Persistent Storage: 2026-12-21 21:02:45.442\n"
            f"  package: {package}\n"
            "    Historical Process Exit for uid=10167\n"
        )

    def _oldest_logcat(self, buffer: str, timestamp: float | None = None) -> str:
        ts = self.start - 0.2 if timestamp is None else timestamp
        return f"{ts:.3f}  100  200 I Tag: {buffer} oldest\n"

    def _install_fake(
        self,
        logcat_result,
        exit_info: dict[str, str] | None = None,
        calls: list | None = None,
        oldest: dict[str, object] | None = None,
    ):
        exit_info = exit_info or {}
        oldest = oldest or {}

        def fake_run(args: list[str], timeout: int = 30):
            if calls is not None:
                calls.append(args)
            if "logcat" in args:
                if "-T" in args:
                    if isinstance(logcat_result, Exception):
                        raise logcat_result
                    return logcat_result
                buffer = args[args.index("-b") + 1] if "-b" in args else "main"
                result = oldest.get(buffer)
                if result is None:
                    return self._completed(0, self._oldest_logcat(buffer))
                if isinstance(result, Exception):
                    raise result
                return result
            package = args[-1] if "exit-info" in args else ""
            return self._completed(0, exit_info.get(package, self._clean_exit_info(package)))

        helper._run = fake_run  # type: ignore[assignment]

    def test_dead_adb_fails_never_passes(self) -> None:
        for result in (
            self._completed(1, "error: device offline\n"),
            subprocess.TimeoutExpired(["adb"], 30),
        ):
            with self.subTest(result=result):
                self._install_fake(result)
                with self.assertRaises(RuntimeError):
                    helper.no_crash()

    def test_empty_logcat_answer_fails(self) -> None:
        self._install_fake(self._completed(0, b""))
        with self.assertRaises(RuntimeError) as ctx:
            helper.no_crash()
        self.assertIn("no lines", str(ctx.exception))

    def test_failed_or_empty_exit_info_fails_never_passes(self) -> None:
        for result in (self._completed(1, "error: device offline\n"), self._completed(0, b"")):
            with self.subTest(result=result):
                def fake_run(args: list[str], timeout: int = 30):
                    if "logcat" in args:
                        if "-T" in args:
                            return self._completed(0, self._clean_logcat())
                        buffer = args[args.index("-b") + 1] if "-b" in args else "main"
                        return self._completed(0, self._oldest_logcat(buffer))
                    if "exit-info" in args and args[-1] == "org.upbox.weatherwidget":
                        return result
                    package = args[-1] if "exit-info" in args else ""
                    return self._completed(0, self._clean_exit_info(package))

                helper._run = fake_run  # type: ignore[assignment]
                with self.assertRaises(RuntimeError):
                    helper.no_crash()

    def test_crash_followed_by_5000_lines_is_found(self) -> None:
        lines = [
            f"{self.start + 0.05:.3f}  100  200 I ActivityTaskManager: start",
            f"{self.start + 0.1:.3f}  101  202 E AndroidRuntime: FATAL EXCEPTION: main org.upbox.weatherwidget",
        ]
        lines += [
            f"{self.start + 1.0 + i * 0.001:.3f}  100  200 I Tag: harmless {i}"
            for i in range(5000)
        ]
        calls: list = []
        self._install_fake(self._completed(0, "\n".join(lines) + "\n"), calls=calls)
        result = helper.no_crash()
        self.assertFalse(result["ok"])
        logcat_call = next(call for call in calls if "logcat" in call and "-T" in call)
        self.assertIn("-b", logcat_call)
        self.assertIn("main,system,crash", logcat_call)
        self.assertIn("-T", logcat_call)
        self.assertIn("-v", logcat_call)
        self.assertIn("epoch", logcat_call)
        self.assertNotIn("-t", logcat_call)

    def test_crash_only_in_exit_info_is_found(self) -> None:
        exit_info = {"org.upbox.weatherwidget": REAL_EXIT_INFO_APP_CRASH}
        self._install_fake(self._completed(0, self._clean_logcat()), exit_info=exit_info)
        result = helper.no_crash()
        self.assertFalse(result["ok"])
        self.assertTrue(any("reason=4 (CRASH)" in hit for hit in result["hits"]))

    def test_old_exit_info_failure_before_flow_start_is_ignored(self) -> None:
        exit_info = {"app.lawnchair.upbox.debug": REAL_EXIT_INFO_OLD_ANR}
        self._install_fake(self._completed(0, self._clean_logcat()), exit_info=exit_info)
        result = helper.no_crash()
        self.assertTrue(result["ok"])

    def test_buffer_not_reaching_start_fails(self) -> None:
        text = (
            f"{self.start + 10.0:.3f}  100  200 I Tag: too young\n"
            f"{self.start + 11.0:.3f}  100  200 I Tag: too young 2\n"
        )
        self._install_fake(
            self._completed(0, self._clean_logcat()),
            oldest={
                "main": self._completed(0, text),
                "system": self._completed(0, text),
            },
        )
        with self.assertRaises(RuntimeError) as ctx:
            helper.no_crash()
        self.assertIn("does not reach back", str(ctx.exception))

    def test_silence_after_flow_start_passes(self) -> None:
        silence = (
            f"{self.start + 1.150:.3f}  100  200 I ActivityTaskManager: silent\n"
            f"{self.start + 2.150:.3f}  100  200 I ActivityTaskManager: still silent\n"
        )
        calls: list = []
        self._install_fake(self._completed(0, silence), calls=calls)
        result = helper.no_crash()
        self.assertTrue(result["ok"])
        oldest_calls = [
            call for call in calls
            if "logcat" in call and "-T" not in call
        ]
        self.assertEqual(2, len(oldest_calls))
        buffers = [call[call.index("-b") + 1] for call in oldest_calls]
        self.assertEqual(["main", "system"], buffers)

    def test_main_buffer_overwritten_fails(self) -> None:
        self._install_fake(
            self._completed(0, self._clean_logcat()),
            oldest={
                "main": self._completed(
                    0,
                    f"{self.start + 0.5:.3f}  100  200 I Tag: main too young\n",
                ),
            },
        )
        with self.assertRaises(RuntimeError) as ctx:
            helper.no_crash()
        message = str(ctx.exception)
        self.assertIn("main", message)
        self.assertIn("does not reach back", message)

    def test_system_buffer_overwritten_fails(self) -> None:
        self._install_fake(
            self._completed(0, self._clean_logcat()),
            oldest={
                "system": self._completed(
                    0,
                    f"{self.start + 0.5:.3f}  100  200 I Tag: system too young\n",
                ),
            },
        )
        with self.assertRaises(RuntimeError) as ctx:
            helper.no_crash()
        message = str(ctx.exception)
        self.assertIn("system", message)
        self.assertIn("does not reach back", message)

    def test_old_crash_buffer_cannot_prove_reach(self) -> None:
        old_crash = (
            f"{self.start - 0.1:.3f}  101  202 E AndroidRuntime: FATAL EXCEPTION: main "
            "org.upbox.weatherwidget\n"
        )
        self._install_fake(
            self._completed(0, old_crash),
            oldest={
                "main": self._completed(
                    0,
                    f"{self.start + 0.5:.3f}  100  200 I Tag: main too young\n",
                ),
                "system": self._completed(
                    0,
                    f"{self.start + 0.5:.3f}  100  200 I Tag: system too young\n",
                ),
            },
        )
        with self.assertRaises(RuntimeError) as ctx:
            helper.no_crash()
        self.assertIn("main", str(ctx.exception))

    def test_real_crash_after_silence_is_still_found(self) -> None:
        crash = (
            f"{self.start + 1.150:.3f}  101  202 E AndroidRuntime: FATAL EXCEPTION: main "
            "org.upbox.weatherwidget\n"
        )
        self._install_fake(self._completed(0, crash))
        result = helper.no_crash()
        self.assertFalse(result["ok"])
        self.assertTrue(any("FATAL EXCEPTION" in hit for hit in result["hits"]))

    def test_clean_case_passes_with_lines_span_and_packages(self) -> None:
        self._install_fake(self._completed(0, self._clean_logcat()))
        result = helper.no_crash()
        self.assertTrue(result["ok"])
        log = (self.logs / "widget_taps_nocrash.log").read_text()
        self.assertIn("PASS: no fatal crash or ANR", log)
        self.assertIn("in 2 logcat lines", log)
        self.assertIn(f"span {self.start + 0.100:.3f}..{self.start + 1.100:.3f}", log)
        for package in (
            "org.upbox.weatherwidget",
            "org.breezyweather",
            "org.breezyweather.debug",
        ):
            self.assertIn(package, log)


class IntentAndLauncherCheckTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.logs = Path(self.tmp.name)
        self.old_config = dict(helper.CONFIG)
        self.old_shell = helper._shell
        helper.CONFIG.clear()
        helper.CONFIG.update(
            serial="emulator-5556",
            adb="/fake/adb",
            log_dir=str(self.logs),
            drag_front_timeout="0.05",
        )
        (self.logs / "flow-start-time.txt").write_text(f"{FIXED_EPOCH}\n", encoding="utf-8")

    def tearDown(self) -> None:
        helper.CONFIG.clear()
        helper.CONFIG.update(self.old_config)
        helper._shell = self.old_shell
        self.tmp.cleanup()

    def _fake(self, logcat: str = "", dumpsys: str = "", browser: bool = True,
              widgets: int = 1) -> None:
        def fake_shell(*args, timeout=30):
            words = [str(a) for a in args]
            if words[0] == "cmd":
                body = "com.example.browser/.Browser\n" if browser else "No activity found\n"
                return _completed(body.encode(), rc=0 if browser else 1)
            if words[0] == "dumpsys" and words[1] == "activity":
                return _completed(dumpsys.encode())
            if words[0] == "dumpsys" and words[1] == "appwidget":
                rows = "".join(
                    f"  [{i}] id={i}\n    provider=ProviderId{{user:0, app:1, "
                    "cmp=ComponentInfo{org.upbox.weatherwidget/org.upbox.weatherwidget.BitweatherWidgetProvider}}\n"
                    for i in range(1, widgets + 1)
                )
                return _completed(f"Widgets:\n{rows}Hosts:\n".encode())
            if words[0] == "logcat":
                return _completed(logcat.encode())
            if words[0] == "date":
                return _completed(f"{FIXED_EPOCH}\n".encode())
            return _completed(b"")

        helper._shell = fake_shell  # type: ignore[assignment]

    def test_intent_check_uses_full_link_in_dumpsys(self) -> None:
        link = "https://maps.open-meteo.com/?time=2026-12-22T2200#8/52.52/13.41"
        self._fake(dumpsys=f"Intent {{ act=android.intent.action.VIEW dat={link} }}\n")
        self.assertIn("PASS", helper.intent_check("t", link, 0))
        self.assertIn(link, (self.logs / "t.log").read_text())

    def test_intent_check_falls_back_to_map_line_and_short_start(self) -> None:
        link = "https://maps.open-meteo.com/#8/52.52/13.41"
        logcat = (
            f"{FIXED_EPOCH:.3f} 1 2 D bitweather: map tap: place\n"
            f"{FIXED_EPOCH + 0.1:.3f} 1 2 I ActivityTaskManager: START u0 "
            "{act=android.intent.action.VIEW dat=https://maps.open-meteo.com/... }}\n"
        )
        self._fake(logcat=logcat)
        self.assertIn("map tap and shortened START", helper.intent_check("t", link, 0))

    def test_intent_check_fails_for_wrong_day_or_variable(self) -> None:
        actual = "https://maps.open-meteo.com/?time=2026-12-22T2200#8/52.52/13.41"
        logcat = (
            f"{FIXED_EPOCH:.3f} 1 2 D bitweather: map tap: time=2026-12-22T2200\n"
            f"{FIXED_EPOCH + 0.1:.3f} 1 2 I ActivityTaskManager: START u0 "
            "{act=android.intent.action.VIEW dat=https://maps.open-meteo.com/... }}\n"
        )
        self._fake(logcat=logcat, dumpsys=f"Intent {{ dat={actual} }}\n")
        for wrong in (
            "https://maps.open-meteo.com/?time=2026-12-23T1200#8/52.52/13.41",
            "https://maps.open-meteo.com/?variable=precipitation#8/52.52/13.41",
        ):
            with self.assertRaises(RuntimeError):
                helper.intent_check("t", wrong, 0)
            self.assertIn("FAIL", (self.logs / "t.log").read_text())

    def test_intent_check_without_browser_expects_toast_path(self) -> None:
        link = "https://maps.open-meteo.com/#8/52.52/13.41"
        logcat = f"{FIXED_EPOCH:.3f} 1 2 D bitweather: map tap: place\n"
        self._fake(logcat=logcat, browser=False)
        self.assertIn("toast path", helper.intent_check("t", link, 0))
        log = (self.logs / "t.log").read_text()
        self.assertIn("no browser", log)
        self.assertIn("toast path", log)

    def _breezy_fake(self, installed: dict[str, str], state_override: set[str] | None = None):
        disabled: set[str] = set()
        calls: list[list[str]] = []

        def fake_shell(*args, timeout=30):
            words = [str(a) for a in args]
            calls.append(words)
            if words[:2] == ["pm", "path"]:
                return _completed(installed.get(words[2], "").encode())
            if words[:2] == ["pm", "disable-user"]:
                package = words[-1]
                disabled.add(package)
                return _completed(f"Package {package} new state: disabled-user\n".encode())
            if words[:2] == ["pm", "enable"]:
                package = words[-1]
                disabled.discard(package)
                return _completed(f"Package {package} new state: enabled\n".encode())
            if words[:3] == ["pm", "list", "packages"]:
                shown = state_override if state_override is not None else disabled
                body = "".join(f"package:{p}\n" for p in sorted(shown))
                return _completed(body.encode())
            return _completed(b"", rc=1)

        helper._shell = fake_shell  # type: ignore[assignment]
        return calls, disabled

    def test_breezy_enabled_uses_real_pm_path_and_reads_state_back(self) -> None:
        calls, disabled = self._breezy_fake({
            "org.breezyweather": "package:/data/app/~~abc==/org.breezyweather-xyz/base.apk\n",
        })
        self.assertIn("org.breezyweather", helper.breezy_enabled(False))
        self.assertIn("org.breezyweather", disabled)
        self.assertTrue(any(c[:3] == ["pm", "list", "packages"] for c in calls))
        self.assertIn("org.breezyweather", helper.breezy_enabled(True))
        self.assertNotIn("org.breezyweather", disabled)

    def test_breezy_enabled_fails_when_no_breezy_package_found(self) -> None:
        self._breezy_fake({})
        with self.assertRaises(RuntimeError) as ctx:
            helper.breezy_enabled(False)
        self.assertIn("no Breezy package", str(ctx.exception))

    def test_breezy_enabled_fails_when_read_back_state_is_wrong(self) -> None:
        self._breezy_fake({
            "org.breezyweather": "package:/data/app/org.breezyweather/base.apk\n",
        }, state_override=set())
        with self.assertRaises(RuntimeError) as ctx:
            helper.breezy_enabled(False)
        self.assertIn("disabled", str(ctx.exception).lower())
        self._breezy_fake({
            "org.breezyweather": "package:/data/app/org.breezyweather/base.apk\n",
        }, state_override={"org.breezyweather"})
        with self.assertRaises(RuntimeError) as ctx:
            helper.breezy_enabled(True)
        self.assertIn("enabled", str(ctx.exception).lower())

    def test_drag_widget_settings_sends_moves_screenshot_and_up(self) -> None:
        calls: list[list[str]] = []
        scales = {key: "0" for key in helper.ANIMATION_SCALE_KEYS}
        counts = iter(["  [1] id=21\n    provider=ProviderId{user:0, app:1, cmp=ComponentInfo{org.upbox.weatherwidget/org.upbox.weatherwidget.BitweatherWidgetProvider}}\n"] * 2)

        def fake_shell(*args, timeout=30):
            words = [str(a) for a in args]
            calls.append(words)
            if words[:2] == ["settings", "get"]:
                return _completed((scales.get(words[3], "0") + "\n").encode())
            if words[:2] == ["settings", "put"]:
                scales[words[3]] = words[4]
                return _completed(b"")
            if words[:2] == ["wm", "size"]:
                return _completed(b"Physical size: 1080x2400\n")
            if words[:2] == ["dumpsys", "activity"] and words[2:] == ["activities"]:
                return _completed(
                    b"topResumedActivity=ActivityRecord{a1 u0 "
                    b"org.upbox.weatherwidget/.ConfigActivity t1}\n"
                )
            if words[:2] == ["dumpsys", "activity"]:
                return _completed(
                    b"android.widget.FrameLayout{a1 u0 200,300-880,792 #7f0600a3 app:id/widget_root}\n"
                )
            if words[:2] == ["dumpsys", "appwidget"]:
                return _completed(b"Widgets:\n" + next(counts).encode() + b"Hosts:\n")
            if words[:3] == ["input", "motionevent", "DOWN"]:
                return _completed(b"")
            if words[:3] == ["input", "motionevent", "MOVE"]:
                return _completed(b"")
            if words[:3] == ["input", "motionevent", "UP"]:
                return _completed(b"")
            return _completed(b"")

        helper._shell = fake_shell  # type: ignore[assignment]
        screenshot_path = self.logs.parent / "screens" / "widget_settings" / "widget_settings_drag.png"
        screenshot_path.unlink(missing_ok=True)
        old_screencap = helper._screencap_png
        helper._screencap_png = lambda: b"PNG-DRAG"  # type: ignore[assignment]
        try:
            result = helper.drag_widget_settings("drag")
        finally:
            helper._screencap_png = old_screencap  # type: ignore[assignment]
        self.assertIn("PASS", result)
        self.assertEqual(screenshot_path.read_bytes(), b"PNG-DRAG")
        down = next(c for c in calls if c[:3] == ["input", "motionevent", "DOWN"])
        up = next(c for c in calls if c[:3] == ["input", "motionevent", "UP"])
        self.assertEqual(down[3:], ["540", "546"])
        self.assertEqual(up[3:], ["734", "281"])
        moves = [c for c in calls if c[:3] == ["input", "motionevent", "MOVE"]]
        self.assertEqual(len(moves), 12)

    def test_drag_widget_settings_turns_animations_on_and_restores_after_config(self) -> None:
        scales = {
            "window_animation_scale": "0",
            "transition_animation_scale": "0",
            "animator_duration_scale": "0",
        }
        calls: list[list[str]] = []
        state = {"front": False, "during": None, "restored_after_front": None}

        def fake_shell(*args, timeout=30):
            words = [str(a) for a in args]
            calls.append(words)
            if words[:2] == ["settings", "get"]:
                return _completed((scales.get(words[3], "0") + "\n").encode())
            if words[:2] == ["settings", "put"]:
                scales[words[3]] = words[4]
                return _completed(b"")
            if words[:2] == ["settings", "delete"]:
                scales[words[3]] = "null"
                return _completed(b"")
            if words[:2] == ["wm", "size"]:
                return _completed(b"Physical size: 1080x2400\n")
            if words[:2] == ["dumpsys", "activity"] and words[2:] == ["activities"]:
                if state["front"]:
                    return _completed(
                        b"topResumedActivity=ActivityRecord{a1 u0 "
                        b"org.upbox.weatherwidget/.ConfigActivity t1}\n"
                    )
                return _completed(
                    b"topResumedActivity=ActivityRecord{a1 u0 app.lawnchair.upbox.debug/.Launcher t1}\n"
                )
            if words[:2] == ["dumpsys", "activity"]:
                return _completed(
                    b"android.widget.FrameLayout{a1 u0 200,300-880,792 #7f0600a3 app:id/widget_root}\n"
                )
            if words[:2] == ["dumpsys", "appwidget"]:
                return _completed(
                    b"Widgets:\n  [1] id=21\n    provider=ProviderId{user:0, app:1, "
                    b"cmp=ComponentInfo{org.upbox.weatherwidget/org.upbox.weatherwidget.BitweatherWidgetProvider}}\nHosts:\n"
                )
            if words[:3] == ["input", "motionevent", "UP"]:
                state["front"] = True
                return _completed(b"")
            return _completed(b"")

        helper._shell = fake_shell  # type: ignore[assignment]
        old_screencap = helper._screencap_png
        screenshot_path = self.logs.parent / "screens" / "widget_settings" / "widget_settings_drag.png"
        screenshot_path.unlink(missing_ok=True)

        def screencap():
            state["during"] = dict(scales)
            return b"PNG"

        helper._screencap_png = screencap  # type: ignore[assignment]
        try:
            helper.drag_widget_settings("drag-scale")
        finally:
            helper._screencap_png = old_screencap  # type: ignore[assignment]
        self.assertEqual(state["during"], {k: "1" for k in scales})
        downs = [i for i, c in enumerate(calls) if c[:3] == ["input", "motionevent", "DOWN"]]
        sets_on = [
            i for i, c in enumerate(calls)
            if len(c) >= 5 and c[:3] == ["settings", "put", "global"]
            and c[3] in scales and c[-1] == "1"
        ]
        sets_off = [
            i for i, c in enumerate(calls)
            if len(c) >= 5 and c[:3] == ["settings", "put", "global"]
            and c[3] in scales and c[-1] == "0"
        ]
        self.assertTrue(downs, calls)
        self.assertTrue(sets_on, calls)
        self.assertTrue(sets_off, calls)
        self.assertLess(max(sets_on), downs[0])
        self.assertGreater(min(sets_off), downs[0])
        self.assertEqual(scales, {k: "0" for k in scales})

    def test_drag_widget_settings_sends_up_after_error(self) -> None:
        calls: list[list[str]] = []
        scales = {key: "0" for key in helper.ANIMATION_SCALE_KEYS}

        def fake_shell(*args, timeout=30):
            words = [str(a) for a in args]
            calls.append(words)
            if words[:2] == ["settings", "get"]:
                return _completed((scales.get(words[3], "0") + "\n").encode())
            if words[:2] == ["settings", "put"]:
                scales[words[3]] = words[4]
                return _completed(b"")
            if words[:2] == ["wm", "size"]:
                return _completed(b"Physical size: 1080x2400\n")
            if words[:2] == ["dumpsys", "activity"] and words[2:] == ["activities"]:
                return _completed(
                    b"topResumedActivity=ActivityRecord{a1 u0 "
                    b"app.lawnchair.upbox.debug/app.lawnchair.LawnchairLauncher t1}\n"
                )
            if words[:2] == ["dumpsys", "activity"]:
                return _completed(b"android.widget.FrameLayout{a1 u0 200,300-880,792 app:id/widget_root}\n")
            if words[:2] == ["dumpsys", "appwidget"]:
                return _completed(
                    b"Widgets:\n  [1] id=21\n    provider=ProviderId{user:0, app:1, "
                    b"cmp=ComponentInfo{org.upbox.weatherwidget/org.upbox.weatherwidget.BitweatherWidgetProvider}}\nHosts:\n"
                )
            return _completed(b"")

        helper._shell = fake_shell  # type: ignore[assignment]
        old_screencap = helper._screencap_png
        helper._screencap_png = lambda: (_ for _ in ()).throw(RuntimeError("screencap failed"))  # type: ignore[assignment]
        try:
            with self.assertRaises(RuntimeError):
                helper.drag_widget_settings("drag-error")
        finally:
            helper._screencap_png = old_screencap  # type: ignore[assignment]
        motion = [c[2] for c in calls if c[:2] == ["input", "motionevent"]]
        self.assertIn("DOWN", motion)
        self.assertEqual(motion[-1], "UP")

    def test_launcher_add_check_requires_widget_config_event_and_count(self) -> None:
        events = (
            f"{FIXED_EPOCH + 0.1:.3f} 1 2 I wm_create_activity: "
            "[0,1,9,org.upbox.weatherwidget/.WidgetConfigActivity,NULL,NULL,NULL,268435456]\n"
        )
        self._fake(logcat=events, widgets=2)
        helper.launcher_add_mark("step")
        # The mark and the fake event timestamp are close enough; make the
        # stored mark older than the event.
        helper.CONFIG["launcher_add"]["step"]["mark"] = FIXED_EPOCH
        helper.CONFIG["launcher_add"]["step"]["count"] = 1
        self._fake(logcat=events, widgets=2)
        self.assertIn("WidgetConfigActivity", helper.launcher_add_check("step", 0))
        log = (self.logs / "step.log").read_text()
        self.assertIn("PASS", log)
        self.assertIn("WidgetConfigActivity", log)

        late_events = events + (
            f"{FIXED_EPOCH + 0.2:.3f} 1 2 I wm_on_stop_called: "
            "[0,org.upbox.weatherwidget/.ConfigActivity,STOP_ACTIVITY,3]\n"
            f"{FIXED_EPOCH + 0.3:.3f} 1 2 I wm_destroy_activity: "
            "[0,1,9,org.upbox.weatherwidget/.ConfigActivity,NULL,NULL,NULL,0]\n"
        )
        helper.CONFIG["launcher_add"]["step"] = {"mark": FIXED_EPOCH, "count": 1}
        self._fake(logcat=late_events, widgets=2)
        self.assertIn("WidgetConfigActivity", helper.launcher_add_check("step", 0))

        bad_events = (
            f"{FIXED_EPOCH + 0.1:.3f} 1 2 I wm_on_resume_called: "
            "[0,org.upbox.weatherwidget/.ConfigActivity,RESUME_ACTIVITY,3]\n"
        )
        helper.CONFIG["launcher_add"]["step"] = {"mark": FIXED_EPOCH, "count": 1}
        self._fake(logcat=bad_events, widgets=2)
        with self.assertRaises(RuntimeError):
            helper.launcher_add_check("step", 0)
        self.assertIn("ConfigActivity appeared", (self.logs / "step.log").read_text())

    def test_first_settings_call_must_be_within_the_silent_window(self) -> None:
        def run(call: float | None, now: float, starts: int = 1) -> str:
            def event(seconds: float, activity: str) -> str:
                return (
                    f"{FIXED_EPOCH + seconds:.3f} 1 2 I wm_create_activity: "
                    f"[0,1,9,org.upbox.weatherwidget/.{activity},NULL,NULL,NULL,0]\n"
                )

            # An earlier run of the same flow is still in the buffer.
            events = event(-30.0, "MainActivity") + event(25.0, "WidgetConfigActivity")
            events += event(-20.0, "MainActivity")
            events += "" if call is None else event(call, "WidgetConfigActivity") * starts

            def fake_shell(*args, timeout=30):
                words = [str(a) for a in args]
                if words[0] == "cat":
                    seen = int(FIXED_EPOCH * 1000)
                    return _completed(
                        f'<map><long name="first_seen_21" value="{seen}" /></map>'.encode()
                    )
                if words[0] == "date":
                    return _completed(f"{FIXED_EPOCH + now:.3f}\n".encode())
                return _completed(events.encode())

            helper._shell = fake_shell  # type: ignore[assignment]
            return helper.first_settings_call("call", 0)

        self.assertIn("PASS: first settings call 20.0 s", run(call=20.0, now=22.0))
        for message, arguments in (
            # The old flow: added at 21:02:44, clock set back, called at 21:02:13.
            ("clock was set back", {"call": -31.0, "now": 5.0}),
            ("too late", {"call": 59.0, "now": 60.0}),
            ("found 0", {"call": None, "now": 20.0}),
            ("found 2", {"call": 20.0, "now": 22.0, "starts": 2}),
        ):
            with self.assertRaisesRegex(RuntimeError, message):
                run(**arguments)
            self.assertIn("FAIL", (self.logs / "call.log").read_text())


if __name__ == "__main__":
    unittest.main()
