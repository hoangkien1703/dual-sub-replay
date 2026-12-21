"""Checks for tools/discord_release.py, the #announcements post for each release."""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import discord_release  # noqa: E402

URL = "https://github.com/hoangkien1703/dual-sub-replay/releases/tag/v1.11.0"
BODY = """Download **DualSub-Replay.apk** below.

<!-- Release notes generated using configuration in .github/release.yml -->

## What's Changed
### App changes
* Mailbox: opening the inbox clears the dot by @hoangkien1703 in https://github.com/hoangkien1703/dual-sub-replay/pull/423
* [Claude] Deep Ocean theme and a Brighter playing line switch by @hoangkien1703 in https://github.com/hoangkien1703/dual-sub-replay/pull/435
* [Antigravity] Faster WebView startup by @dependabot[bot] in https://github.com/hoangkien1703/dual-sub-replay/pull/432
* [Codex] Calmer welcome screen by @hoangkien1703 in https://github.com/hoangkien1703/dual-sub-replay/pull/433
### Website, docs and tools (not in the app)
* Add a UI and motion guide for agents by @hoangkien1703 in https://github.com/hoangkien1703/dual-sub-replay/pull/427

<!-- automatic-release-v1 {"version": "1.11.0"} -->"""


class DiscordReleaseTest(unittest.TestCase):
    def post(self, body=BODY):
        return discord_release.payload({"tag_name": "v1.11.0", "html_url": URL, "body": body})

    def test_lists_only_app_changes_in_plain_words(self):
        text = self.post()["embeds"][0]["description"]
        self.assertIn("• Mailbox: opening the inbox clears the dot\n", text)
        self.assertIn("• Deep Ocean theme and a Brighter playing line switch\n", text)
        self.assertIn("• Faster WebView startup\n", text)
        self.assertIn("• Calmer welcome screen\n", text)
        self.assertNotIn("UI and motion guide", text)
        self.assertNotIn("[Claude]", text)
        self.assertNotIn("@", text)
        self.assertTrue(text.endswith(f"[Read the full release notes]({URL})"))

    def test_never_sends_hidden_comments_or_pings(self):
        post = self.post(BODY + "\n* @everyone <!-- secret -->")
        self.assertNotIn("automatic-release", str(post))
        self.assertNotIn("secret", str(post))
        self.assertEqual({"parse": []}, post["allowed_mentions"])

    def test_names_the_version(self):
        post = self.post()
        self.assertEqual("**DualSub Replay v1.11.0 is out!** Update from the app, or download it from GitHub.", post["content"])
        self.assertEqual("What's new in v1.11.0", post["embeds"][0]["title"])
        self.assertEqual(URL, post["embeds"][0]["url"])

    def test_long_lists_are_cut(self):
        body = "### App changes\n" + "\n".join(f"* Change {n} by @a in https://x/{n}" for n in range(15))
        text = self.post(body)["embeds"][0]["description"]
        self.assertIn("• Change 9\n", text)
        self.assertNotIn("Change 10", text)
        self.assertIn("…and 5 more", text)
        self.assertLessEqual(len(text), 4096)

    def test_a_release_without_app_changes_still_posts(self):
        text = self.post("## What's Changed\n")["embeds"][0]["description"]
        self.assertEqual(f"Fixes and small improvements. [Read the release notes]({URL})", text)


if __name__ == "__main__":
    unittest.main()
