#!/usr/bin/env python3
"""
Turn an official GitHub release into a Discord post for #announcements.

    payload        reads the release as JSON (REST `GET /repos/.../releases/ID`) on stdin, prints
                   the JSON body for a Discord webhook

Used by discord-release.yml after the Release app workflow publishes a release (owner ask
2026-12-16). The post lists the release's "App changes" in plain words: agent tags such as
[Claude] and the "by @login in URL" tails are dropped, and the hidden HTML comments are never sent.
Mentions are switched off, so nothing in the notes can ping @everyone.
"""

import json
import re
import sys

MAX_ITEMS = 10
MAX_DESCRIPTION = 3800  # Discord allows 4096 characters in an embed description.
COLOR = 0x26C6DA  # The site's teal.
AGENT_TAG = re.compile(r"^\[(Claude|Antigravity|Codex|Gemini)\]\s*")
BY_TAIL = re.compile(r"\s+by @[\w-]+(?:\[bot\])? in https://\S+$")


def app_changes(body):
    """The release's "### App changes" bullets, in plain words."""
    body = re.sub(r"<!--.*?-->", "", body or "", flags=re.S)
    items, inside = [], False
    for line in body.splitlines():
        if line.startswith("#"):
            inside = line.strip().lower() == "### app changes"
            continue
        if inside and line.startswith("* "):
            text = BY_TAIL.sub("", line[2:].strip())
            text = AGENT_TAG.sub("", text)
            if text:
                items.append(text)
    return items


def description(items, url):
    if not items:
        return f"Fixes and small improvements. [Read the release notes]({url})"
    shown = items[:MAX_ITEMS]
    lines = [f"• {item}" for item in shown]
    if len(items) > len(shown):
        lines.append(f"…and {len(items) - len(shown)} more")
    text = "\n".join(lines)
    if len(text) > MAX_DESCRIPTION:
        text = text[: MAX_DESCRIPTION - 1].rstrip() + "…"
    return f"{text}\n\n[Read the full release notes]({url})"


def payload(release):
    tag = release["tag_name"]
    url = release["html_url"]
    return {
        "content": f"**DualSub Replay {tag} is out!** Update from the app, or download it from GitHub.",
        "embeds": [
            {
                "title": f"What's new in {tag}",
                "url": url,
                "description": description(app_changes(release.get("body")), url),
                "color": COLOR,
            }
        ],
        "allowed_mentions": {"parse": []},
    }


def main(argv):
    if argv[1:] != ["payload"]:
        sys.exit(__doc__)
    json.dump(payload(json.load(sys.stdin)), sys.stdout, ensure_ascii=False)


if __name__ == "__main__":
    main(sys.argv)
