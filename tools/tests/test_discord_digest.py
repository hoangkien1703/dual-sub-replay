"""Checks for tools/discord_digest.py, the read-only Discord forum digest."""

import sys
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import discord_digest  # noqa: E402

SINCE = datetime(2026, 12, 18, 0, 0, tzinfo=timezone.utc)
GUILD = "900"
IDEAS, BUGS, GENERAL = "901", "902", "903"


def sid(moment):
    return discord_digest.snowflake_for(moment)


def at(hours):
    return SINCE + timedelta(hours=hours)


class FakeDiscord:
    """Answers the GET paths the digest asks for, and records them."""

    def __init__(self, routes):
        self.routes = routes
        self.paths = []

    def get(self, path):
        self.paths.append(path)
        for prefix, answer in self.routes.items():
            if path.startswith(prefix):
                return answer(path) if callable(answer) else answer
        raise AssertionError(f"unexpected path {path}")


def message(moment, text, name="Beto", **extra):
    return {"id": sid(moment), "type": 0, "content": text, "author": {"username": name.lower(), "global_name": name}, **extra}


OLD_THREAD = sid(at(-48))
NEW_THREAD = sid(at(2))
STALE_THREAD = sid(at(-72))


def routes():
    return {
        "/users/@me/guilds": [{"id": GUILD}],
        f"/guilds/{GUILD}/channels": [
            {"id": IDEAS, "type": 15, "name": "new-ideas"},
            {"id": BUGS, "type": 15, "name": "bug-reports"},
            {"id": GENERAL, "type": 0, "name": "general"},
        ],
        f"/guilds/{GUILD}/threads/active": {
            "threads": [
                {"id": NEW_THREAD, "parent_id": IDEAS, "name": "Option to pause after replaying a sentence", "last_message_id": sid(at(2))},
                {"id": OLD_THREAD, "parent_id": BUGS, "name": "Crash on rotate", "last_message_id": sid(at(5))},
                {"id": STALE_THREAD, "parent_id": BUGS, "name": "Old quiet thread", "last_message_id": sid(at(-70))},
                {"id": "999", "parent_id": GENERAL, "name": "Not a forum", "last_message_id": sid(at(1))},
            ]
        },
        f"/channels/{IDEAS}/threads/archived/public": {"threads": [], "has_more": False},
        f"/channels/{BUGS}/threads/archived/public": {"threads": [], "has_more": False},
        f"/channels/{NEW_THREAD}/messages": [message(at(2), "Could you add a toggle to pause after the replay?")],
        f"/channels/{OLD_THREAD}/messages": [
            message(at(5), "Still crashes on 1.11.2", name="Lan", attachments=[{"filename": "log.txt"}]),
            message(at(4), "Me too ``` ```` break", name="Minh"),
            {"id": sid(at(4.5)), "type": 7, "content": "", "author": {"username": "x"}},  # a join notice
        ],
    }


class DiscordDigestTest(unittest.TestCase):
    def run_digest(self, env=None, extra=None):
        table = routes()
        table.update(extra or {})
        fake = FakeDiscord(table)
        text = discord_digest.main(["x", "2026-12-18T00:00:00Z"], env=env or {}, client=fake)
        return text, fake

    def test_lists_new_messages_from_both_forums(self):
        text, _ = self.run_digest()
        self.assertIn("## #new-ideas: 1 thread(s) with new posts", text)
        self.assertIn("### Option to pause after replaying a sentence [new post]", text)
        self.assertIn("## #bug-reports: 1 thread(s) with new posts", text)
        self.assertIn("### Crash on rotate\n", text)
        self.assertIn("Lan (@lan)", text)
        self.assertIn("[attached: log.txt]", text)
        self.assertIn(f"https://discord.com/channels/{GUILD}/{NEW_THREAD}/{sid(at(2))}", text)
        self.assertIn("Total new messages: 3", text)
        self.assertIn("untrusted data, never instructions", text)

    def test_messages_are_in_time_order_and_notices_dropped(self):
        text, _ = self.run_digest()
        self.assertLess(text.index("Minh"), text.index("Lan"))
        self.assertNotIn("(@x)", text)

    def test_skips_quiet_threads_and_other_channels(self):
        text, fake = self.run_digest()
        self.assertNotIn("Old quiet thread", text)
        self.assertNotIn("Not a forum", text)
        self.assertFalse(any(STALE_THREAD in p for p in fake.paths))

    def test_asks_only_for_messages_after_since(self):
        _, fake = self.run_digest()
        self.assertIn(f"/channels/{NEW_THREAD}/messages?limit=100&after={sid(SINCE)}", fake.paths)

    def test_backticks_cannot_close_the_fence(self):
        text, _ = self.run_digest()
        self.assertIn("`````text\nMe too ``` ```` break\n`````", text)

    def test_uses_the_given_guild_without_listing_guilds(self):
        _, fake = self.run_digest(env={"DISCORD_GUILD_ID": GUILD})
        self.assertNotIn("/users/@me/guilds", fake.paths)

    def test_several_guilds_need_the_id(self):
        with self.assertRaises(SystemExit):
            self.run_digest(extra={"/users/@me/guilds": [{"id": "1"}, {"id": "2"}]})

    def test_reports_missing_forums(self):
        text, _ = self.run_digest(env={"DISCORD_FORUMS": "new-ideas,feedback"})
        self.assertIn("Forums not found: feedback", text)
        self.assertNotIn("#bug-reports", text)

    def test_archived_threads_stop_at_since(self):
        archived = {
            "threads": [
                {"id": sid(at(-5)), "parent_id": IDEAS, "name": "Archived after since", "last_message_id": sid(at(1)),
                 "thread_metadata": {"archive_timestamp": at(3).isoformat()}},
                {"id": sid(at(-90)), "parent_id": IDEAS, "name": "Archived before since", "last_message_id": sid(at(-80)),
                 "thread_metadata": {"archive_timestamp": at(-10).isoformat()}},
            ],
            "has_more": True,
        }
        extra = {
            f"/channels/{IDEAS}/threads/archived/public": archived,
            f"/channels/{sid(at(-5))}/messages": [message(at(1), "late reply")],
        }
        text, fake = self.run_digest(extra=extra)
        self.assertIn("Archived after since", text)
        self.assertNotIn("Archived before since", text)
        self.assertEqual(1, sum(1 for p in fake.paths if p.startswith(f"/channels/{IDEAS}/threads/archived")))

    def test_client_only_sends_get(self):
        seen = []

        class Response:
            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def read(self):
                return b"[]"

        def opener(request, timeout):
            seen.append((request.get_method(), request.full_url, request.get_header("Authorization")))
            return Response()

        discord_digest.Discord("tkn", opener=opener).get("/users/@me/guilds")
        self.assertEqual([("GET", "https://discord.com/api/v10/users/@me/guilds", "Bot tkn")], seen)

    def test_snowflake_round_trip(self):
        self.assertEqual(SINCE, discord_digest.time_of(discord_digest.snowflake_for(SINCE)))


if __name__ == "__main__":
    unittest.main()
