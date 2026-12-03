#!/usr/bin/env python3
"""
Keep the Google Play tester count in Discussion #259 and the README badge.

Google's Play Developer API does not report how many testers opted in to a closed test (its
edits.testers resource returns only the Google Group address), so the owner reads the number in
Play Console and types it into the "Update Play tester count" workflow (play-testers.yml).

    update COUNT   reads the Discussion body on stdin, prints it with the count block replaced
                   (or added at the top the first time)
    badge          reads the Discussion as JSON (REST `GET /repos/.../discussions/N`) on stdin,
                   prints the shields.io endpoint file that pages.yml publishes as testers.json

The count lives only in the Discussion body, between the two markers below, so the site reads it
back from there and nothing has to be committed to update it.
"""

import datetime
import json
import re
import sys

GOAL = 12
START = "<!-- tester-count:start (the Update Play tester count workflow writes this part) -->"
END = "<!-- tester-count:end -->"
COUNT_MARK = re.compile(r"<!-- testers: (\d+) -->")
BLOCK = re.compile(r"<!-- tester-count:start[^>]*-->.*?<!-- tester-count:end -->\r?\n?", re.DOTALL)


def render_block(count, today):
    date = f"{today.day} {today:%b %Y}"
    if count >= GOAL:
        line = (
            f"**{count} testers: we reached Google's {GOAL}!** 🎉 Please keep the test app installed "
            f"for 14 days so Google lets it go public. (updated {date})"
        )
    else:
        bar = "🟩" * count + "⬜" * (GOAL - count)
        line = f"**Testers so far: {count} of {GOAL}** {bar} (updated {date})"
    return f"{START}\n<!-- testers: {count} -->\n{line}\n{END}\n"


def replace_block(body, block):
    body = body.replace("\r\n", "\n")
    if BLOCK.search(body):
        return BLOCK.sub(lambda _: block, body, count=1)
    return block + "\n" + body


def count_in(body):
    """The count the workflow last wrote, or None before its first run."""
    match = COUNT_MARK.search(body or "")
    return int(match.group(1)) if match else None


def badge(count):
    if count is None:
        message, color = "wanted", "orange"
    else:
        message = f"{count} of {GOAL}"
        color = "brightgreen" if count >= GOAL else "orange"
    return {
        "schemaVersion": 1,
        "label": "Google Play testers",
        "message": message,
        "color": color,
        "logo": "googleplay",
    }


def main(argv):
    if len(argv) == 3 and argv[1] == "update":
        if not re.fullmatch(r"\d{1,4}", argv[2]):
            sys.exit("COUNT must be a whole number, like 5.")
        today = datetime.datetime.now(datetime.timezone.utc).date()
        body = sys.stdin.read().rstrip("\n")  # jq -r adds a newline; don't let the body grow each run
        sys.stdout.write(replace_block(body, render_block(int(argv[2]), today)))
    elif len(argv) == 2 and argv[1] == "badge":
        # Never break the site: an unreadable answer gives the "wanted" badge.
        try:
            body = json.loads(sys.stdin.read()).get("body")
        except (ValueError, AttributeError):
            body = None
        print(json.dumps(badge(count_in(body))))
    else:
        sys.exit("usage: play_testers.py update COUNT < body.md | play_testers.py badge < discussion.json")


if __name__ == "__main__":
    main(sys.argv)
