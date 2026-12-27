import copy
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import explore_videos

ROOT = Path(__file__).resolve().parents[2]
KOTLIN = ROOT / "app/src/github/java/com/kienhoang/dualsubreplay/data/ExploreVideos.kt"

VIDEO = {
    "id": "abcdefghijk",
    "language": "ja",
    "level": "N5-N4",
    "level_from": "maker",
    "pace": "slow",
    "seconds": 372,
    "published": "2026-11",
    "topic": "life",
    "title": "Morning at home",
    "channel": "Example Channel",
}


def list_problems(data: dict) -> list[str]:
    return explore_videos.list_problems(json.dumps(data).encode())


def problems(**changes) -> list[str]:
    video = {**copy.deepcopy(VIDEO), **changes}
    return list_problems({"schema": 1, "videos": [video]})


class ExploreVideoListTests(unittest.TestCase):
    def test_the_list_we_ship_keeps_every_rule(self):
        raw = explore_videos.LIST.read_bytes()
        self.assertEqual([], explore_videos.list_problems(raw))
        self.assertGreater(len(json.loads(raw)["videos"]), 100)

    def test_a_good_video_passes(self):
        self.assertEqual([], problems())

    def test_broken_videos_are_named(self):
        broken = {
            "id": "https://x.y",
            "language": "xx",
            "level": "HSK3",
            "level_from": "measured",
            "pace": "quick",
            "seconds": 5,
            "published": "2026-13",
            "topic": "cats",
            "title": "Two\nlines",
            "channel": " ",
        }
        for field, value in broken.items():
            with self.subTest(field=field):
                self.assertTrue(problems(**{field: value}), field)
        self.assertTrue(problems(title="See https://example.org"))
        self.assertTrue(problems(note="not a field"))
        self.assertTrue(problems(published=2024))
        self.assertTrue(problems(published="20２４"), "the app reads plain digits only")
        self.assertEqual([], problems(published="2024"))
        twice = {"schema": 1, "videos": [VIDEO, VIDEO]}
        self.assertTrue(any("twice" in problem for problem in list_problems(twice)))

    def test_the_app_knows_every_level_word_the_list_may_use(self):
        kotlin = KOTLIN.read_text(encoding="utf-8")
        words = explore_videos.BANDS + explore_videos.PACES + explore_videos.TOPICS
        words += tuple(step for scale in explore_videos.SCALES for step in scale)
        for word in words:
            with self.subTest(word=word):
                self.assertIn(f'"{word}"', kotlin)
        self.assertIn(f"MAX_VIDEOS = {explore_videos.MAX_VIDEOS}", kotlin)
        self.assertIn(f"MAX_TITLE = {explore_videos.MAX_TITLE}", kotlin)
        self.assertIn(f"MAX_CHANNEL = {explore_videos.MAX_CHANNEL}", kotlin)


class MeasureTests(unittest.TestCase):
    """Made-up transcripts, one clearly easy and one clearly hard."""

    def transcript(self, line: str, every_seconds: int, times: int = 40) -> str:
        return "\n".join(f"{at * every_seconds // 60}:{at * every_seconds % 60:02d}\n{line}" for at in range(times))

    def pace(self, text: str) -> str:
        lines = explore_videos.transcript_lines(text)
        return explore_videos.pace("en", explore_videos.units_per_minute("en", lines))

    def test_slow_and_fast_speech_are_told_apart(self):
        line = "this is my small house and my family lives here"
        self.assertEqual("slow", self.pace(self.transcript(line, 8)))
        self.assertEqual("fast", self.pace(self.transcript(line, 3)))

    def test_a_measured_english_level_is_never_a_beginner_one(self):
        easy = self.transcript("this is my small house and my family lives here", 5)
        text = " ".join(words for _, words in explore_videos.transcript_lines(easy))
        level = explore_videos.english_level(text, "slow")
        self.assertIsNotNone(level)
        self.assertEqual("B1", level[0])


if __name__ == "__main__":
    unittest.main()
