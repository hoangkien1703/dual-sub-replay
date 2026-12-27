"""Checks for tools/messages.py, which checks and signs the mailbox's messages."""

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import messages  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]


def message(**extra):
    base = {"id": "hello", "title": {"en": "Hello", "vi": "Xin chào"}, "body": {"en": "Body"}}
    base.update(extra)
    return base


class MessagesTest(unittest.TestCase):
    def test_the_repository_file_passes(self):
        source = json.loads((ROOT / "remote-config/messages.json").read_text(encoding="utf-8"))
        self.assertEqual([], messages.problems(source))

    def test_play_and_shared_messages_use_reviewed_destinations(self):
        for url in messages.PLAY_LINKS:
            self.assertTrue(messages.allowed_link(url), url)
        for url in ("https://github.com/hoangkien1703/dual-sub-replay/releases", "https://hoangkien1703.github.io/dual-sub-replay/"):
            links = [{"label": {"en": "Open"}, "url": url}]
            self.assertTrue(messages.message_problems(0, message(links=links)))
            self.assertTrue(messages.message_problems(0, message(links=links, build="play")))
            self.assertEqual([], messages.message_problems(0, message(links=links, build="github")))
        self.assertFalse(messages.allowed_link(messages.STORE + ".other"))

    def test_a_good_message_passes(self):
        links = [{"label": {"en": "Open"}, "url": messages.STORE}]
        good = message(links=links, **{"from": "2026-12-24", "until": "2026-12-26", "build": "play"})
        self.assertEqual([], messages.problems({"schema": 1, "messages": [good]}))

    def test_broken_messages_are_named(self):
        broken = [
            message(id="Bad Id"),
            message(id="no-en", title={"vi": "Chào"}),
            message(id="long", body={"en": "x" * 1501}),
            message(id="link", links=[{"label": {"en": "Go"}, "url": "https://example.com"}]),
            message(id="date", **{"from": "25 Dec"}),
            message(id="order", **{"from": "2026-12-26", "until": "2026-12-24"}),
            message(id="build", build="ios"),
            message(id="keep", **{"until": "2026-12-26", "keep_until": "2026-12-01"}),
            message(id="hello"),
            message(id="hello"),
        ]
        found = messages.problems({"schema": 1, "messages": broken})
        for text in ["messages[0].id", "(no-en).title", "(long).body.en", "(link).links[0].url", "(date).from", "(order): until", "(build).build", "(keep): keep_until", "\"hello\""]:
            self.assertTrue(any(text in line for line in found), f"{text} not in {found}")
        self.assertEqual(["the file needs \"schema\": 1"], messages.problems({"messages": []}))

    def test_withdrawn_ids_are_checked_and_signed(self):
        self.assertEqual([], messages.problems({"schema": 1, "messages": [message()], "withdrawn": ["old-one"]}))
        self.assertTrue(messages.problems({"schema": 1, "messages": [message()], "withdrawn": ["hello"]}))
        self.assertTrue(messages.problems({"schema": 1, "messages": [], "withdrawn": ["Bad Id"]}))
        inner = json.loads(messages.payload({"schema": 1, "messages": [], "withdrawn": ["old-one"]}, 5))
        self.assertEqual(["old-one"], inner["withdrawn"])

    def test_links_only_open_the_projects_pages(self):
        self.assertTrue(messages.allowed_link("https://hoangkien1703.github.io/dual-sub-replay/"))
        self.assertFalse(messages.allowed_link("https://linamiapp.com/"))  # installed versions would drop it
        self.assertTrue(messages.allowed_link("https://play.google.com/store/apps/details?id=com.kienhoang.dualsubreplay.play"))
        self.assertTrue(messages.allowed_link("https://groups.google.com/g/dualsub-replay-testers"))
        self.assertTrue(messages.allowed_link("https://discord.gg/qgcYvwvEw6"))
        self.assertFalse(messages.allowed_link("http://discord.gg/qgcYvwvEw6"))
        self.assertFalse(messages.allowed_link("https://discord.gg/other-invite"))
        self.assertFalse(messages.allowed_link("https://discord.gg/qgcYvwvEw6/extra"))
        self.assertFalse(messages.allowed_link("https://discord.gg/qgcYvwvEw6?foo=bar"))
        self.assertFalse(messages.allowed_link("https://discord.gg/qgcYvwvEw6#frag"))
        self.assertFalse(messages.allowed_link("https://github.com/hoangkien1703/dual-sub-replay-fake"))
        self.assertFalse(messages.allowed_link("https://user@github.com/hoangkien1703/dual-sub-replay"))
        self.assertFalse(messages.allowed_link("https://github.com:444/hoangkien1703/dual-sub-replay"))
        self.assertFalse(messages.allowed_link("http://github.com/hoangkien1703/dual-sub-replay"))

    def test_signing_round_trips_with_openssl(self):
        with tempfile.TemporaryDirectory() as folder:
            key = Path(folder) / "key.pem"
            subprocess.run(["openssl", "ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(key)], check=True, capture_output=True)
            public = subprocess.run(["openssl", "ec", "-in", str(key), "-pubout"], check=True, capture_output=True).stdout.decode()
            signed = messages.sign({"schema": 1, "messages": [message()]}, key, signed_at=1_800_000_000)
            self.assertTrue(messages.verify(signed, public))
            self.assertFalse(messages.verify(signed))  # not the app's key
            inner = json.loads(__import__("base64").b64decode(json.loads(signed)["payload"]))
            self.assertEqual(1_800_000_000, inner["signed_at"])
            self.assertEqual("hello", inner["messages"][0]["id"])

    def test_a_broken_file_is_never_signed(self):
        with self.assertRaises(SystemExit):
            messages.sign({"schema": 1, "messages": [message(id="Bad Id")]}, "unused.pem")

    def test_a_held_message_is_never_signed(self):
        source = {"schema": 1, "messages": [message(id="later", hold=True), message()]}
        self.assertEqual([], messages.problems(source))
        self.assertEqual(["hello"], [m["id"] for m in messages.filled(source)["messages"]])
        self.assertTrue(messages.problems({"schema": 1, "messages": [message(hold="yes")]}))

    def test_a_quiet_message_is_signed_with_its_flag(self):
        source = {"schema": 1, "messages": [message(quiet=True)]}
        self.assertEqual([], messages.problems(source))
        self.assertTrue(messages.filled(source)["messages"][0]["quiet"])
        self.assertTrue(messages.problems({"schema": 1, "messages": [message(quiet="yes")]}))

    def test_the_updated_day_is_written_in_each_language(self):
        status = messages.play_test_status(12, __import__("datetime").date(2026, 12, 9), __import__("datetime").date(2026, 12, 10))
        self.assertTrue(status["vi"][1].endswith("Cập nhật: 10/12/2026"))
        self.assertTrue(status["ja"][1].endswith("更新日: 2026年12月10日"))

    def test_the_play_test_status_is_filled_in_every_language(self):
        live = message(
            id="status",
            live="play-test",
            title={"en": "Google Play test: {status_title}", "vi": "Thử nghiệm Google Play: {status_title}"},
            body={"en": "Hi!\n\n{status_lines}\n\nThanks", "fr": "{status_lines}"},
        )
        source = {"schema": 1, "messages": [live]}
        with self.assertRaises(SystemExit):
            messages.filled(source)  # no numbers
        day = __import__("datetime").date
        cases = [
            ((9, None), day(2026, 12, 10), "Google Play test: 9 of 12 testers", "Testers: 9 of 12\nThe 14 days start at 12.\nUpdated: Dec 10, 2026"),
            ((12, day(2026, 12, 9)), day(2026, 12, 10), "Google Play test: 13 days left", "Testers: 12 of 12\nDays left: 13\nUpdated: Dec 10, 2026"),
            ((13, day(2026, 12, 9)), day(2026, 12, 9), "Google Play test: 14 days left", "Testers: 13 of 12\nDays left: 14\nUpdated: Dec 9, 2026"),
        ]
        for play_test, today, title, lines in cases:
            filled = messages.filled(source, play_test, today)["messages"][0]
            self.assertEqual(title, filled["title"]["en"])
            self.assertEqual(f"Hi!\n\n{lines}\n\nThanks", filled["body"]["en"])
            self.assertNotIn("live", filled)
            # A language without status words gets English ones.
            self.assertEqual(lines, filled["body"]["fr"])
        one = messages.filled(source, (12, day(2026, 12, 9)), today=day(2026, 12, 22))["messages"][0]
        self.assertEqual("Google Play test: 1 day left", one["title"]["en"])
        done = messages.filled(source, (12, day(2026, 12, 9)), today=day(2026, 12, 23))["messages"][0]
        self.assertEqual("Google Play test: done 🎉", done["title"]["en"])
        self.assertIn("The 14 days are done.", done["body"]["en"])
        self.assertTrue(messages.problems({"schema": 1, "messages": [message(live="weather")]}))

    def test_the_repository_file_fits_on_every_day_of_the_test(self):
        source = json.loads((ROOT / "remote-config/messages.json").read_text(encoding="utf-8"))
        day = __import__("datetime").date
        texts = messages.status_texts()
        self.assertEqual(messages.LANGUAGES, set(texts))
        for play_test, today in [((3, None), day(2026, 12, 9)), ((12, day(2026, 12, 9)), day(2026, 12, 22)), ((12, day(2026, 12, 9)), day(2027, 1, 5))]:
            out = messages.filled(source, play_test, today)
            self.assertEqual([], messages.problems(out))
            for item in out["messages"]:
                for field in ("title", "body"):
                    for text in item[field].values():
                        self.assertNotIn("{status_", text)
            self.assertLess(len(messages.payload(out, 1)) * 4 // 3 + 2000, messages.MAX_BYTES)

    def test_the_apps_public_key_is_found(self):
        self.assertIn("BEGIN PUBLIC KEY", messages.app_public_key())

    def test_only_the_send_workflow_gets_the_messages_environment(self):
        users = [
            path.name
            for path in sorted((ROOT / ".github/workflows").glob("*.yml"))
            if __import__("re").search(r"(?m)^\s*environment:\s*messages\s*$", path.read_text(encoding="utf-8"))
        ]
        self.assertEqual(["send-messages.yml"], users)
        text = (ROOT / ".github/workflows/send-messages.yml").read_text(encoding="utf-8")
        self.assertIn("refs/heads/main", text)
        # Only a hand run sends main's file; the daily run refreshes the numbers in what was sent.
        self.assertIn('if [[ "$EVENT" == workflow_dispatch ]]; then\n            cp remote-config/messages.json', text)
        self.assertNotIn("gradle", text.lower())


if __name__ == "__main__":
    unittest.main()
