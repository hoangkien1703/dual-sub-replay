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


def screen_png(marked_rows=(), width=1080, height=1920):
    """A whole-screen RGB picture, black except for white rows in marked_rows (an icon, a changed line)."""

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    black, white = b"\x00" + b"\x00" * 3 * width, b"\x00" + b"\xff" * 3 * width
    raw = b"".join(white if row in marked_rows else black for row in range(height))
    return (
        ui_screenshots.PNG_SIGNATURE
        + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw))
        + chunk(b"IEND", b"")
    )


def filtered_png(rows, pixel=3, offset=0, only=None):
    """An 8-bit RGB (pixel=3) or RGBA (pixel=4) PNG of rows (lists of byte values), each row written with
    the PNG filters in turn (None, Sub, Up, Average, Paeth, starting at offset), or all with filter only."""

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    width = len(rows[0]) // pixel
    raw, previous = bytearray(), [0] * len(rows[0])
    for index, row in enumerate(rows):
        kind = only if only is not None else (index + offset) % 5
        out = []
        for i, value in enumerate(row):
            left = row[i - pixel] if i >= pixel else 0
            up = previous[i]
            corner = previous[i - pixel] if i >= pixel else 0
            if kind == 0:
                predictor = 0
            elif kind == 1:
                predictor = left
            elif kind == 2:
                predictor = up
            elif kind == 3:
                predictor = (left + up) >> 1
            else:
                estimate = left + up - corner
                pa, pb, pc = abs(estimate - left), abs(estimate - up), abs(estimate - corner)
                predictor = left if pa <= pb and pa <= pc else (up if pb <= pc else corner)
            out.append((value - predictor) & 255)
        raw += bytes([kind]) + bytes(out)
        previous = row
    color = 2 if pixel == 3 else 6
    return (
        ui_screenshots.PNG_SIGNATURE
        + chunk(b"IHDR", struct.pack(">IIBBBBB", width, len(rows), 8, color, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(bytes(raw)))
        + chunk(b"IEND", b"")
    )


def picture_rows(seed, width=6, height=11, pixel=3):
    """Deterministic, busy pixel rows, so every filter produces non-trivial bytes."""
    return [[(seed + x * 37 + y * 91 + (x * y) % 13) % 256 for x in range(width * pixel)] for y in range(height)]


class LooksSameTests(unittest.TestCase):
    def test_every_filter_decodes_to_the_same_pixels(self):
        for pixel in (3, 4):
            rows = picture_rows(7, pixel=pixel)
            unfiltered = filtered_png(rows, pixel, only=0)
            for offset in range(5):
                with self.subTest(pixel=pixel, offset=offset):
                    # Different bytes on every filtered row, same pixels: only a correct decoder agrees.
                    filtered = filtered_png(rows, pixel, offset)
                    self.assertTrue(ui_screenshots.looks_same(filtered, unfiltered, tolerance=0))

    def test_a_shade_within_the_tolerance_is_the_same_picture(self):
        rows = picture_rows(3)
        shaded = [list(row) for row in rows]
        shaded[2][4] = (shaded[2][4] + 2) % 256 if shaded[2][4] < 250 else shaded[2][4] - 2
        shaded[9][0] = shaded[9][0] - 1 if shaded[9][0] > 0 else 1
        self.assertTrue(ui_screenshots.looks_same(filtered_png(rows), filtered_png(shaded)))

    def test_a_real_change_is_not_the_same_picture(self):
        rows = picture_rows(3)
        for row, column in ((0, 0), (4, 7), (10, 17)):
            with self.subTest(row=row, column=column):
                changed = [list(line) for line in rows]
                changed[row][column] = (changed[row][column] + 40) % 256
                self.assertFalse(ui_screenshots.looks_same(filtered_png(rows), filtered_png(changed)))

    def test_different_sizes_or_unreadable_files_are_not_the_same(self):
        narrower = filtered_png(picture_rows(1, width=5))
        self.assertFalse(ui_screenshots.looks_same(filtered_png(picture_rows(1)), narrower))
        self.assertFalse(ui_screenshots.looks_same(filtered_png(picture_rows(1)), b"not a png at all" * 4))

    def test_a_change_under_differently_filtered_rows_is_still_found(self):
        rows = picture_rows(5)
        changed = [list(line) for line in rows]
        changed[6][3] = (changed[6][3] + 90) % 256
        self.assertFalse(ui_screenshots.looks_same(filtered_png(rows), filtered_png(changed, offset=2)))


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
        self.save("main", "blinking", png(color=(100, 0, 0, 255)))
        self.save("older", "blinking", png(color=(200, 0, 0, 255)))
        self.save("pr", "same", png())
        self.save("pr", "edited", png(4, 2, color=(8, 8, 8, 255)))
        self.save("pr", "blinking", png(color=(30, 0, 0, 255)))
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
        self.save("main", "blinking", png(color=(100, 0, 0, 255)))
        self.save("pr", "blinking", png(color=(30, 0, 0, 255)))
        result = ui_screenshots.compare(self.collect("main"), self.collect("pr"), {})
        self.assertEqual(["blinking"], [entry["name"] for entry in result["changed"]])

    def test_compare_command_copies_at_most_max_pictures_and_writes_result(self):
        for index in range(3):
            self.save("main", f"screen-{index}", png(color=(index, 0, 0, 255)))
            self.save("pr", f"screen-{index}", png(color=(index, 90, 0, 255)))
        self.save("pr", "new-screen", png())
        out = self.root / "out"
        code = ui_screenshots.main(
            ["compare", "--before", str(self.root / "main"), "--after", str(self.root / "pr"),
             "--out", str(out), "--max-pictures", "2"]
        )
        self.assertEqual(0, code)
        result = json.loads((out / "result.json").read_text())
        self.assertTrue(result["compared"])
        # New screens get the budget first: nobody has seen them yet.
        self.assertTrue(result["new"][0]["pictured"])
        self.assertEqual([True, False, False], [entry["pictured"] for entry in result["changed"]])
        self.assertEqual(
            ["new-screen.png", "screen-0.png"], sorted(path.name for path in (out / "after").iterdir())
        )
        self.assertEqual(["screen-0.png"], sorted(path.name for path in (out / "before").iterdir()))

    def test_a_difference_only_in_the_status_bar_is_listed_apart(self):
        self.save("main", "home", screen_png())
        self.save("pr", "home", screen_png(marked_rows=range(12, 50)))
        self.save("main", "settings", screen_png())
        self.save("pr", "settings", screen_png(marked_rows=(63,)))
        result = ui_screenshots.compare(self.collect("main"), self.collect("pr"), {})
        self.assertEqual(["home"], result["status_bar"])
        self.assertEqual(["settings"], [entry["name"] for entry in result["changed"]])

    def test_a_small_picture_is_compared_in_full(self):
        self.save("main", "card", screen_png(width=400, height=300))
        self.save("pr", "card", screen_png(marked_rows=(5,), width=400, height=300))
        result = ui_screenshots.compare(self.collect("main"), self.collect("pr"), {})
        self.assertEqual([], result["status_bar"])
        self.assertEqual(["card"], [entry["name"] for entry in result["changed"]])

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
        self.assertLess(text.index("| New screenshot |"), text.index("| Screenshot | Main |"))

    def test_comment_lists_status_bar_differences_without_pictures(self):
        text = ui_screenshots.comment(
            self.result(status_bar=["home", "drawer"]),
            "https://raw.githubusercontent.com/o/r/ui-screenshots/pr-5/77/",
            "https://github.com/o/r/actions/runs/77",
            "0123456789abcdef",
        )
        self.assertIn("No screen looks different from main", text)
        self.assertIn("2 more differ only in the status bar (the emulator's icons), not shown", text)
        self.assertIn("`home`, `drawer`", text)
        self.assertNotIn("/after/home.png", text)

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


def webp(payload=b"frame"):
    """A minimal RIFF WebP container (enough for is_webp; ffmpeg is not run in these tests)."""
    body = b"WEBP" + b"VP8 " + struct.pack("<I", len(payload)) + payload
    return b"RIFF" + struct.pack("<I", len(body)) + body


class UiClipsTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def save(self, run, filename, data):
        folder = self.root / run / "device-test-shard-2/reports/androidTests/managedDevice/ui-evidence/debug/pixel2Api36"
        folder.mkdir(parents=True, exist_ok=True)
        (folder / filename).write_bytes(data)

    def clip(self, run, name, payloads, rate=".40ms"):
        for index, payload in enumerate(payloads):
            self.save(run, f"frames-{name}{rate}-{index:03d}.webp", webp(payload))

    def collect(self, run):
        return ui_screenshots.collect_clips(self.root / run)

    def test_is_webp_checks_the_riff_header_and_length(self):
        self.assertTrue(ui_screenshots.is_webp(webp()))
        self.assertFalse(ui_screenshots.is_webp(webp() + b"x"))
        self.assertFalse(ui_screenshots.is_webp(b"RIFF\x04\x00\x00\x00WAVE"))
        self.assertFalse(ui_screenshots.is_webp(png()))

    def test_collect_reads_frame_rate_and_orders_frames(self):
        self.clip("pr", "menu-open", [b"a", b"b", b"c"])
        self.clip("pr", "holiday-christmas-big", [b"x", b"y"], rate="")
        clips, notes = self.collect("pr")
        self.assertEqual([], notes)
        self.assertEqual(40, clips["menu-open"]["frame_ms"])
        self.assertEqual(3, len(clips["menu-open"]["frames"]))
        self.assertEqual("frames-menu-open.40ms-002.webp", clips["menu-open"]["frames"][2][0].name)
        self.assertEqual(ui_screenshots.DEFAULT_FRAME_MS, clips["holiday-christmas-big"]["frame_ms"])

    def test_collect_skips_broken_clips_with_a_note(self):
        self.clip("pr", "gap", [b"a", b"b"])
        (next((self.root / "pr").rglob("frames-gap.40ms-000.webp"))).unlink()
        self.clip("pr", "not-webp", [b"a"])
        next((self.root / "pr").rglob("frames-not-webp.40ms-000.webp")).write_bytes(png())
        self.clip("pr", "two-rates", [b"a"])
        self.save("pr", "frames-two-rates.50ms-001.webp", webp())
        self.save("pr", "frames-bad name-000.webp", webp())
        self.clip("pr", "good", [b"a"])
        clips, notes = self.collect("pr")
        self.assertEqual(["good"], sorted(clips))
        self.assertIn("skipped clip gap: frames are missing", notes)
        self.assertIn("skipped clip not-webp: a frame is not a readable WebP", notes)
        self.assertIn("skipped clip two-rates: frames with two different frame rates", notes)
        self.assertTrue(any("unusual name" in note for note in notes))

    def test_collect_skips_clips_with_too_many_frames(self):
        self.clip("pr", "long", [bytes([i % 256]) for i in range(ui_screenshots.MAX_CLIP_FRAMES + 1)])
        clips, notes = self.collect("pr")
        self.assertEqual({}, clips)
        self.assertIn(f"skipped clip long: more than {ui_screenshots.MAX_CLIP_FRAMES} frames", notes)

    def test_compare_clips_sorts_changed_new_removed_unstable_and_unchanged(self):
        self.clip("main", "same", [b"a", b"b"])
        self.clip("pr", "same", [b"a", b"b"])
        self.clip("main", "slower", [b"a", b"b"])
        self.clip("pr", "slower", [b"a", b"b", b"c"])
        self.clip("main", "flicker", [b"a"])
        self.clip("older", "flicker", [b"z"])
        self.clip("pr", "flicker", [b"q"])
        self.clip("pr", "fresh", [b"a"])
        self.clip("main", "gone", [b"a"])
        result = ui_screenshots.compare_clips(self.collect("main")[0], self.collect("pr")[0], self.collect("older")[0])
        self.assertEqual(["slower"], [entry["name"] for entry in result["changed"]])
        self.assertEqual(3, result["changed"][0]["frames"])
        self.assertEqual(["fresh"], [entry["name"] for entry in result["new"]])
        self.assertEqual(["gone"], result["removed"])
        self.assertEqual(["flicker"], result["unstable"])
        self.assertEqual(1, result["unchanged"])

    def test_compare_command_copies_clip_frames_within_the_limit(self):
        for index in range(3):
            self.clip("main", f"clip-{index}", [b"a", b"b"])
            self.clip("pr", f"clip-{index}", [b"a", bytes([index])])
        self.clip("pr", "new-clip", [b"a"])
        out = self.root / "out"
        ui_screenshots.main(
            ["compare", "--before", str(self.root / "main"), "--after", str(self.root / "pr"),
             "--out", str(out), "--max-clips", "2"]
        )
        motion = json.loads((out / "result.json").read_text())["motion"]
        self.assertEqual([True, True, False], [entry["pictured"] for entry in motion["changed"]])
        self.assertFalse(motion["new"][0]["pictured"])
        self.assertEqual(["clip-0", "clip-1"], sorted(p.name for p in (out / "motion/after").iterdir()))
        self.assertEqual(["clip-0", "clip-1"], sorted(p.name for p in (out / "motion/before").iterdir()))
        self.assertEqual(
            ["frame-000.webp", "frame-001.webp"], sorted(p.name for p in (out / "motion/after/clip-0").iterdir())
        )

    def test_comment_shows_clips_as_gifs_beside_main(self):
        result = {
            "changed": [], "new": [], "removed": [], "unstable": [], "unchanged": 4,
            "motion": {
                "changed": [{"name": "menu-open", "frame_ms": 40, "frames": 17, "pictured": True}],
                "new": [{"name": "page-rise", "frame_ms": 40, "frames": 9, "pictured": True},
                        {"name": "extra", "frame_ms": 40, "frames": 9, "pictured": False}],
                "removed": [], "unstable": ["snow"], "unchanged": 1,
            },
        }
        text = ui_screenshots.comment(result, "https://raw.example/pr-5/77", "https://run", "abcdef1234")
        self.assertIn("No still screen looks different", text)
        self.assertIn("#### Animations", text)
        self.assertIn('src="https://raw.example/pr-5/77/motion/before/menu-open.gif"', text)
        self.assertIn('src="https://raw.example/pr-5/77/motion/after/menu-open.gif"', text)
        self.assertIn("17 frames, 40 ms each", text)
        self.assertIn("/motion/after/page-rise.gif", text)
        self.assertNotIn("extra.gif", text)
        self.assertIn("without clips here (see the run's artifact): `extra`", text)
        self.assertIn("differ between main's last two runs (not shown): `snow`", text)

    def test_comment_without_clips_has_no_animations_part(self):
        text = ui_screenshots.comment(
            {"changed": [], "new": [], "removed": [], "unstable": [], "unchanged": 2}, "https://x", "https://run", "abc"
        )
        self.assertNotIn("Animations", text)


if __name__ == "__main__":
    unittest.main()
