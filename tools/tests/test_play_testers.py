"""Checks for tools/play_testers.py, the Play tester count in Discussion #259 and the README."""

import datetime
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import play_testers  # noqa: E402

DAY = datetime.date(2026, 12, 3)
BODY = "DualSub Replay is coming to Google Play!\r\n\r\n**How to join**\r\n1. Join the group."


class PlayTestersTest(unittest.TestCase):
    def test_first_update_adds_the_block_above_the_post(self):
        new = play_testers.replace_block(BODY, play_testers.render_block(3, DAY))
        self.assertTrue(new.startswith(play_testers.START))
        self.assertIn("**Testers so far: 3 of 12** 🟩🟩🟩⬜⬜⬜⬜⬜⬜⬜⬜⬜ (updated 3 Dec 2026)", new)
        self.assertTrue(new.endswith("**How to join**\n1. Join the group."))

    def test_later_updates_replace_only_the_block(self):
        once = play_testers.replace_block(BODY, play_testers.render_block(3, DAY))
        twice = play_testers.replace_block(once, play_testers.render_block(5, DAY))
        self.assertEqual(1, twice.count(play_testers.START))
        self.assertNotIn("3 of 12", twice)
        self.assertIn("5 of 12", twice)
        self.assertEqual(once.split(play_testers.END)[1], twice.split(play_testers.END)[1])

    def test_reaching_the_goal_thanks_and_asks_to_stay(self):
        block = play_testers.render_block(13, DAY)
        self.assertIn("13 testers: we reached Google's 12!", block)
        self.assertNotIn("⬜", block)

    def test_reaching_the_goal_starts_googles_14_days(self):
        body = play_testers.update(BODY, 12, DAY)
        self.assertEqual(DAY, play_testers.since_in(body))
        self.assertIn("runs until **17 Dec 2026**", body)
        self.assertIn(play_testers.BADGE_IMAGE, body)

    def test_the_goal_day_stays_while_the_count_changes(self):
        body = play_testers.update(BODY, 12, DAY)
        later = DAY + datetime.timedelta(days=5)
        body = play_testers.update(body, 14, later)
        self.assertEqual(DAY, play_testers.since_in(body))
        self.assertIn("14 testers", body)
        self.assertIn("(updated 8 Dec 2026)", body)

    def test_dropping_below_the_goal_restarts_the_clock(self):
        body = play_testers.update(BODY, 12, DAY)
        body = play_testers.update(body, 11, DAY + datetime.timedelta(days=2))
        self.assertIsNone(play_testers.since_in(body))
        again = DAY + datetime.timedelta(days=4)
        body = play_testers.update(body, 12, again)
        self.assertEqual(again, play_testers.since_in(body))

    def test_a_goal_block_from_before_the_countdown_keeps_its_day(self):
        old = (
            f"{play_testers.START}\n<!-- testers: 12 -->\n**12 testers: we reached Google's 12!** 🎉 Please keep "
            f"the test app installed for 14 days so Google lets it go public. (updated 9 Dec 2026)\n"
            f"{play_testers.END}\n\n{BODY}"
        )
        self.assertEqual(datetime.date(2026, 12, 9), play_testers.since_in(old))
        body = play_testers.update(old, 12, datetime.date(2026, 12, 10))
        self.assertIn("<!-- goal-since: 2026-12-09 -->", body)
        self.assertIn("runs until **23 Dec 2026**", body)

    def test_plays_days_done_moves_the_clock(self):
        # Owner ask 2026-12-13: Play said 3 days done on 13 Dec, the badge counted from 9 Dec (10 left).
        body = play_testers.update(BODY, 12, datetime.date(2026, 12, 9))
        today = datetime.date(2026, 12, 13)
        body = play_testers.update(body, 12, today, days_done=3)
        self.assertIn("<!-- goal-since: 2026-12-10 -->", body)
        self.assertIn("runs until **24 Dec 2026**", body)
        self.assertEqual(1, body.count(play_testers.START))
        since = play_testers.since_in(body)
        self.assertEqual("12 of 12 · 11 days left", play_testers.badge(12, since, today)["message"])
        # A later run without days done keeps the corrected day.
        later = play_testers.update(body, 13, datetime.date(2026, 12, 15))
        self.assertEqual(datetime.date(2026, 12, 10), play_testers.since_in(later))

    def test_days_done_is_ignored_below_the_goal_and_capped_at_14(self):
        today = datetime.date(2026, 12, 13)
        self.assertIsNone(play_testers.since_in(play_testers.update(BODY, 11, today, days_done=3)))
        body = play_testers.update(BODY, 12, today, days_done=40)
        self.assertEqual(today - datetime.timedelta(days=14), play_testers.since_in(body))

    def test_update_command_takes_an_optional_days_done(self):
        import subprocess

        script = str(Path(__file__).resolve().parents[1] / "play_testers.py")
        run = lambda *args: subprocess.run([sys.executable, script, "update", *args], input=BODY, capture_output=True, text=True)
        self.assertIn("<!-- testers: 12 -->", run("12", "").stdout)
        self.assertIn("<!-- goal-since:", run("12", "3").stdout)
        self.assertNotEqual(0, run("12", "three").returncode)

    def test_badge_counts_the_days_down(self):
        self.assertEqual("12 of 12 · 14 days left", play_testers.badge(12, DAY, DAY)["message"])
        day13 = DAY + datetime.timedelta(days=13)
        self.assertEqual("12 of 12 · 1 day left", play_testers.badge(12, DAY, day13)["message"])
        day14 = DAY + datetime.timedelta(days=14)
        self.assertEqual("13 of 12 · 14 days done", play_testers.badge(13, DAY, day14)["message"])
        self.assertEqual("12 of 12", play_testers.badge(12)["message"])

    def test_the_last_day_thanks_the_testers(self):
        body = play_testers.update(BODY, 12, DAY)
        body = play_testers.update(body, 12, DAY + datetime.timedelta(days=14))
        self.assertIn("12 testers stayed for Google's 14 days!", body)
        self.assertNotIn(play_testers.BADGE_IMAGE, body)

    def test_badge_reads_the_count_back_from_the_body(self):
        body = play_testers.replace_block(BODY, play_testers.render_block(4, DAY))
        self.assertEqual(4, play_testers.count_in(body))
        self.assertEqual("4 of 12", play_testers.badge(4)["message"])
        self.assertEqual("orange", play_testers.badge(4)["color"])
        self.assertEqual("brightgreen", play_testers.badge(12)["color"])

    def test_badge_before_the_first_update(self):
        self.assertIsNone(play_testers.count_in(BODY))
        self.assertIsNone(play_testers.count_in(None))
        self.assertEqual("wanted", play_testers.badge(None)["message"])

    def test_status_command_gives_the_count_and_goal_day(self):
        import subprocess

        body = play_testers.update("", 12, datetime.date(2026, 12, 9))
        script = str(Path(__file__).resolve().parents[1] / "play_testers.py")
        run = lambda text: subprocess.run([sys.executable, script, "status"], input=text, capture_output=True, text=True).stdout
        self.assertEqual("12 2026-12-09\n", run(json.dumps({"body": body})))
        self.assertEqual("- -\n", run("not json"))

    def test_badge_command_survives_a_bad_answer(self):
        import io
        from contextlib import redirect_stdout

        for text in ("not json", "[]", json.dumps({"message": "Not Found"})):
            out = io.StringIO()
            sys.stdin = io.StringIO(text)
            try:
                with redirect_stdout(out):
                    play_testers.main(["play_testers.py", "badge"])
            finally:
                sys.stdin = sys.__stdin__
            self.assertEqual("wanted", json.loads(out.getvalue())["message"])


if __name__ == "__main__":
    unittest.main()
