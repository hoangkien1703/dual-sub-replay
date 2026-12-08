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

    def test_a_good_message_passes(self):
        links = [{"label": {"en": "Open"}, "url": "https://github.com/hoangkien1703/dual-sub-replay/releases"}]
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
        self.assertTrue(messages.allowed_link("https://play.google.com/store/apps/details?id=com.kienhoang.dualsubreplay.play"))
        self.assertTrue(messages.allowed_link("https://groups.google.com/g/dualsub-replay-testers"))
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
        self.assertNotIn("gradle", text.lower())


if __name__ == "__main__":
    unittest.main()
