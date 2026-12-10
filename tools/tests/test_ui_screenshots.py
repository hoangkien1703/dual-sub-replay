import json
import struct
import sys
import tempfile
import unittest
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))

import ui_screenshots  # noqa: E402


def png(width=2, height=2, color=(0, 0, 0, 255)):
    """A tiny valid RGBA PNG."""

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    raw = b"".join(b"\x00" + bytes(color) * width for _ in range(height))
    return (
        ui_screenshots.PNG_SIGNATURE
        + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw))
        + chunk(b"IEND", b"")
    )


class UiScreenshotsTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)

    def tearDown(self):
        self.temp.cleanup()

    def save(self, run, name, data, shard="device-test-shard-1"):
        folder = self.root / run / shard / "reports/androidTests/managedDevice/ui-evidence/debug/pixel2Api36"
        folder.mkdir(parents=True, exist_ok=True)
        (folder / f"{name}.png").write_bytes(data)

    def collect(self, run):
        return ui_screenshots.collect(self.root / run)[0]

    def test_png_size_reads_valid_png_and_rejects_others(self):
        self.assertEqual((3, 5), ui_screenshots.png_size(png(3, 5)))
        self.assertIsNone(ui_screenshots.png_size(b"GIF89a" + b"\x00" * 40))
        self.assertIsNone(ui_screenshots.png_size(png(5000, 2)))

    def test_collect_keeps_only_plain_pngs_under_ui_evidence(self):
        self.save("pr", "settings-peek", png())
        self.save("pr", "bad name", png())
        self.save("pr", "not-png", b"hello world, not a picture at all......")
        other = self.root / "pr/device-test-shard-1/reports/androidTests/managedDevice/css"
        other.mkdir(parents=True)
        (other / "logo.png").write_bytes(png())
        shots, notes = ui_screenshots.collect(self.root / "pr")
        self.assertEqual(["settings-peek"], list(shots))
        self.assertTrue(any("unusual name" in note for note in notes))
        self.assertTrue(any("not-png" in note for note in notes))

    def test_collect_keeps_the_first_of_two_pictures_with_one_name(self):
        self.save("pr", "drawer", png(color=(1, 1, 1, 255)), shard="device-test-shard-1")
        self.save("pr", "drawer", png(color=(2, 2, 2, 255)), shard="device-test-shard-2")
        shots, notes = ui_screenshots.collect(self.root / "pr")
        self.assertEqual(png(color=(1, 1, 1, 255)), shots["drawer"][0].read_bytes())
        self.assertTrue(any("saved twice" in note for note in notes))

    def test_collect_of_missing_folder_is_empty(self):
        self.assertEqual(({}, []), ui_screenshots.collect(self.root / "nothing"))
        self.assertEqual(({}, []), ui_screenshots.collect(None))

    def test_compare_sorts_changed_new_removed_unstable_and_unchanged(self):
        for run in ("main", "older"):
            self.save(run, "same", png())
            self.save(run, "gone", png())
        self.save("main", "edited", png(color=(9, 9, 9, 255)))
        self.save("older", "edited", png(color=(9, 9, 9, 255)))
        self.save("main", "blinking", png(color=(1, 0, 0, 255)))
        self.save("older", "blinking", png(color=(2, 0, 0, 255)))
        self.save("pr", "same", png())
        self.save("pr", "edited", png(4, 2, color=(8, 8, 8, 255)))
        self.save("pr", "blinking", png(color=(3, 0, 0, 255)))
        self.save("pr", "brand-new", png())
        result = ui_screenshots.compare(self.collect("main"), self.collect("pr"), self.collect("older"))
        self.assertEqual(
            [{"name": "edited", "before_size": [2, 2], "size": [4, 2]}], result["changed"]
        )
        self.assertEqual([{"name": "brand-new", "size": [2, 2]}], result["new"])
        self.assertEqual(["gone"], result["removed"])
        self.assertEqual(["blinking"], result["unstable"])
        self.assertEqual(1, result["unchanged"])

    def test_a_difference_is_a_change_without_an_older_main_run(self):
        self.save("main", "blinking", png(color=(1, 0, 0, 255)))
        self.save("pr", "blinking", png(color=(3, 0, 0, 255)))
        result = ui_screenshots.compare(self.collect("main"), self.collect("pr"), {})
        self.assertEqual(["blinking"], [entry["name"] for entry in result["changed"]])

    def test_compare_command_copies_at_most_max_pictures_and_writes_result(self):
        for index in range(3):
            self.save("main", f"screen-{index}", png(color=(index, 0, 0, 255)))
            self.save("pr", f"screen-{index}", png(color=(index, 1, 0, 255)))
        self.save("pr", "new-screen", png())
        out = self.root / "out"
        code = ui_screenshots.main(
            ["compare", "--before", str(self.root / "main"), "--after", str(self.root / "pr"),
             "--out", str(out), "--max-pictures", "2"]
        )
        self.assertEqual(0, code)
        result = json.loads((out / "result.json").read_text())
        self.assertTrue(result["compared"])
        self.assertEqual([True, True, False], [entry["pictured"] for entry in result["changed"]])
        self.assertFalse(result["new"][0]["pictured"])
        self.assertEqual(
            ["screen-0.png", "screen-1.png"], sorted(path.name for path in (out / "after").iterdir())
        )
        self.assertEqual(
            ["screen-0.png", "screen-1.png"], sorted(path.name for path in (out / "before").iterdir())
        )

    def test_compare_without_main_pictures_is_not_compared(self):
        self.save("pr", "screen", png())
        out = self.root / "out"
        ui_screenshots.main(["compare", "--before", str(self.root / "main"), "--after", str(self.root / "pr"), "--out", str(out)])
        self.assertFalse(json.loads((out / "result.json").read_text())["compared"])

    def result(self, **overrides):
        base = {"changed": [], "new": [], "removed": [], "unstable": [], "unchanged": 7}
        base.update(overrides)
        return base

    def test_comment_with_changes_shows_before_and_after_pictures(self):
        text = ui_screenshots.comment(
            self.result(
                changed=[
                    {"name": "drawer", "before_size": [2, 2], "size": [2, 2], "pictured": True},
                    {"name": "settings", "before_size": [2, 2], "size": [2, 2], "pictured": False},
                ],
                new=[{"name": "trash", "size": [2, 2], "pictured": True}],
                removed=["old-shot"],
                unstable=["blinking"],
            ),
            "https://raw.githubusercontent.com/o/r/ui-screenshots/pr-5/77/",
            "https://github.com/o/r/actions/runs/77",
            "0123456789abcdef",
        )
        self.assertTrue(text.startswith(ui_screenshots.MARKER))
        self.assertIn("2 changed and 1 new", text)
        self.assertIn("commit `0123456`", text)
        self.assertIn('src="https://raw.githubusercontent.com/o/r/ui-screenshots/pr-5/77/before/drawer.png"', text)
        self.assertIn('src="https://raw.githubusercontent.com/o/r/ui-screenshots/pr-5/77/after/drawer.png"', text)
        self.assertIn("/after/trash.png", text)
        self.assertNotIn("/after/settings.png", text)
        self.assertIn("without pictures here (see the run's artifact): `settings`", text)
        self.assertIn("No longer saved by this PR's tests: `old-shot`", text)
        self.assertIn("1 more differ, but they also differ between main's last two runs", text)

    def test_comment_without_changes_says_so(self):
        text = ui_screenshots.comment(self.result(), "https://x/y", "https://run", "abcdef1234")
        self.assertIn("No screen looks different from main", text)
        self.assertIn("7 screenshots compared", text)
        self.assertNotIn("<img", text)

    def test_comment_after_failed_tests_warns_and_hides_removed(self):
        text = ui_screenshots.comment(
            self.result(removed=["skipped-by-crash"]), "https://x", "https://run", "abc", tests_failed=True
        )
        self.assertIn("Some device tests failed", text)
        self.assertNotIn("skipped-by-crash", text)

    def test_comment_marks_size_changes_and_cuts_long_name_lists(self):
        names = [f"shot-{index:03d}" for index in range(ui_screenshots.MAX_LISTED_NAMES + 5)]
        text = ui_screenshots.comment(
            self.result(
                changed=[{"name": "dialog", "before_size": [2, 2], "size": [2, 3], "pictured": True}],
                unstable=names,
            ),
            "https://x", "https://run", "abc",
        )
        self.assertIn("`dialog`<br>size changed", text)
        self.assertIn("and 5 more", text)
        self.assertLess(len(text), 65536)


if __name__ == "__main__":
    unittest.main()
