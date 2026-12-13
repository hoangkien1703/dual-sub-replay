#!/usr/bin/env python3
"""
Keep the Google Play tester count in Discussion #259 and the README badge.

Google's Play Developer API does not report how many testers opted in to a closed test (its
edits.testers resource returns only the Google Group address), so the owner reads the number in
Play Console and types it into the "Update Play tester count" workflow (play-testers.yml).

    update COUNT [DAYS_DONE]
                   reads the Discussion body on stdin, prints it with the count block replaced
                   (or added at the top the first time). DAYS_DONE is Play Console's "opted in for
                   N days continuously": it moves the 14-day clock to match Play
    badge          reads the Discussion as JSON (REST `GET /repos/.../discussions/N`) on stdin,
                   prints the shields.io endpoint file that pages.yml publishes as testers.json
    status         reads the Discussion as JSON on stdin, prints "COUNT SINCE" for the inbox's live
                   status message (send-messages.yml), with "-" for a missing part

The count lives only in the Discussion body, between the two markers below, so the site reads it
back from there and nothing has to be committed to update it.

Once the count reaches GOAL, the block also keeps the day it did (`goal-since`), and Google's
14-day clock runs from there. The badge counts the days left down by itself: pages.yml rebuilds
the site every day, and site.js reads the days from the badge. The Discussion shows the end date
and the same live badge, so nobody has to edit it daily. If the count drops below GOAL, the day
is dropped too and the clock starts again the next time it reaches GOAL.

Play Console counts the days itself, and its count can trail the day we typed GOAL (owner ask
2026-12-13: Play said 3 days on 13 Dec while the badge counted from 9 Dec). Typing Play's days as
DAYS_DONE sets the day to today minus those days, so every countdown matches Play again.
"""

import datetime
import json
import re
import sys

GOAL = 12
TEST_DAYS = 14
BADGE_IMAGE = (
    "https://img.shields.io/endpoint?url="
    "https%3A%2F%2Fhoangkien1703.github.io%2Fdual-sub-replay%2Ftesters.json"
)
START = "<!-- tester-count:start (the Update Play tester count workflow writes this part) -->"
END = "<!-- tester-count:end -->"
COUNT_MARK = re.compile(r"<!-- testers: (\d+) -->")
SINCE_MARK = re.compile(r"<!-- goal-since: (\d{4}-\d{2}-\d{2}) -->")
# Blocks written before goal-since existed: "(updated 9 Dec 2026)".
UPDATED = re.compile(r"\(updated (\d{1,2} [A-Z][a-z]{2} \d{4})\)")
BLOCK = re.compile(r"<!-- tester-count:start[^>]*-->.*?<!-- tester-count:end -->\r?\n?", re.DOTALL)


def short_date(day):
    return f"{day.day} {day:%b %Y}"


def render_block(count, today, since=None):
    date = short_date(today)
    if count >= GOAL:
        since = since or today
        ends = since + datetime.timedelta(days=TEST_DAYS)
        if today < ends:
            line = (
                f"**{count} testers: we reached Google's {GOAL}!** 🎉 Google's {TEST_DAYS}-day test runs "
                f"until **{short_date(ends)}**, so please keep the test app installed until then. "
                f"(updated {date})\n\n![Google Play testers and days left]({BADGE_IMAGE})"
            )
        else:
            line = (
                f"**{count} testers stayed for Google's {TEST_DAYS} days!** 🎉 Thank you! Next we ask Google "
                f"to let the app go public. (updated {date})"
            )
        marks = f"<!-- testers: {count} -->\n<!-- goal-since: {since.isoformat()} -->"
    else:
        bar = "🟩" * count + "⬜" * (GOAL - count)
        line = f"**Testers so far: {count} of {GOAL}** {bar} (updated {date})"
        marks = f"<!-- testers: {count} -->"
    return f"{START}\n{marks}\n{line}\n{END}\n"


def replace_block(body, block):
    body = body.replace("\r\n", "\n")
    if BLOCK.search(body):
        return BLOCK.sub(lambda _: block, body, count=1)
    return block + "\n" + body


def count_in(body):
    """The count the workflow last wrote, or None before its first run."""
    match = COUNT_MARK.search(body or "")
    return int(match.group(1)) if match else None


def since_in(body):
    """The day the count reached GOAL, or None while it is below GOAL."""
    match = SINCE_MARK.search(body or "")
    if match:
        return datetime.date.fromisoformat(match.group(1))
    # A block from before goal-since existed that already had GOAL: the day it was written.
    count = count_in(body)
    block = BLOCK.search(body or "")
    updated = UPDATED.search(block.group(0)) if block else None
    if count is not None and count >= GOAL and updated:
        return datetime.datetime.strptime(updated.group(1), "%d %b %Y").date()
    return None


def update(body, count, today, days_done=None):
    if count < GOAL:
        since = None
    elif days_done is not None:
        since = today - datetime.timedelta(days=min(days_done, TEST_DAYS))
    else:
        since = since_in(body)
    return replace_block(body, render_block(count, today, since))


def days_left(since, today):
    return max(0, (since + datetime.timedelta(days=TEST_DAYS) - today).days)


def badge(count, since=None, today=None):
    if count is None:
        message, color = "wanted", "orange"
    else:
        message = f"{count} of {GOAL}"
        color = "brightgreen" if count >= GOAL else "orange"
        if count >= GOAL and since and today:
            left = days_left(since, today)
            if left:
                message += f" · {left} day{'' if left == 1 else 's'} left"
            else:
                message += f" · {TEST_DAYS} days done"
    return {
        "schemaVersion": 1,
        "label": "Google Play testers",
        "message": message,
        "color": color,
        "logo": "googleplay",
    }


def utc_today():
    return datetime.datetime.now(datetime.timezone.utc).date()


def main(argv):
    if len(argv) in (3, 4) and argv[1] == "update":
        if not re.fullmatch(r"\d{1,4}", argv[2]):
            sys.exit("COUNT must be a whole number, like 5.")
        days_done = argv[3] if len(argv) == 4 and argv[3] != "" else None
        if days_done is not None and not re.fullmatch(r"\d{1,2}", days_done):
            sys.exit("DAYS_DONE must be a whole number, like 3.")
        body = sys.stdin.read().rstrip("\n")  # jq -r adds a newline; don't let the body grow each run
        days = int(days_done) if days_done is not None else None
        sys.stdout.write(update(body, int(argv[2]), utc_today(), days))
    elif len(argv) == 2 and argv[1] == "badge":
        # Never break the site: an unreadable answer gives the "wanted" badge.
        try:
            body = json.loads(sys.stdin.read()).get("body")
        except (ValueError, AttributeError):
            body = None
        try:
            since = since_in(body)
        except ValueError:
            since = None
        print(json.dumps(badge(count_in(body), since, utc_today())))
    elif len(argv) == 2 and argv[1] == "status":
        try:
            body = json.loads(sys.stdin.read()).get("body")
        except (ValueError, AttributeError):
            body = None
        count = count_in(body)
        try:
            since = since_in(body)
        except ValueError:
            since = None
        print(f"{'-' if count is None else count} {since.isoformat() if since else '-'}")
    else:
        sys.exit("usage: play_testers.py update COUNT [DAYS_DONE] < body.md | play_testers.py badge|status < discussion.json")


if __name__ == "__main__":
    main(sys.argv)
