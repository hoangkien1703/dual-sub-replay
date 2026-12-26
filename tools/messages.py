#!/usr/bin/env python3
"""
Check and sign the mailbox's messages (owner pick 2026-12-08, docs/specs/2026-12-08-gmail-style-inbox.md).

Messages are written in remote-config/messages.json through normal PRs. The hand-run "Send messages"
workflow (send-messages.yml) signs that file with the key in the main-only `messages` environment and
puts the result on the `messages` branch, where the app reads it. The app shows only what that key
signed, and drops any message that breaks the rules below, which mirror data/RemoteMessages.kt.

    check FILE                 prints every rule a message breaks; exits 1 if there is one
    sign FILE KEY_PEM [--play-test COUNT SINCE]
                               prints the signed file (needs openssl); checks first
    preview FILE COUNT SINCE   prints the English text of each message as phones will show it
    verify ENVELOPE            verifies a signed file against the app's public key (needs openssl)

A message with "hold": true stays out of the signed file until the hold is taken off (owner rule: a
letter goes out only once Kien OKs it, so a hand run for another message never sends it early).

A message with "live": "play-test" carries the Google Play test status (owner pick 2026-12-09): its
{status_title} and {status_lines} are filled in, per language, from remote-config/play-test-status.json,
the tester COUNT and the day the count reached the goal (SINCE, YYYY-MM-DD, or - before that). The
"Send messages" workflow reads both from Discussion #259 (tools/play_testers.py) and runs every day, so
the countdown moves without anyone sending anything. The last status line says the day it was signed.

A message with "quiet": true (owner ask 2026-12-10) shows as unread inside the inbox, but puts no number
on the envelope and no dot on the menu button (app v1.9.62 and later; older versions show it as usual).
"""

import base64
import datetime
import json
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import play_testers  # noqa: E402
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[1]
APP_SOURCE = ROOT / "app/src/main/java/com/kienhoang/dualsubreplay/data/RemoteMessages.kt"
REPOSITORY = "hoangkien1703/dual-sub-replay"
APPLICATION_ID = "com.kienhoang.dualsubreplay.play"
STORE = f"https://play.google.com/store/apps/details?id={APPLICATION_ID}"
JOIN = f"https://play.google.com/apps/testing/{APPLICATION_ID}"
# Keep in sync with messageDestination in CommunityLinks.kt, including the old Discord redirect.
PLAY_LINKS = {
    STORE, JOIN,
    f"https://github.com/{REPOSITORY}/tree/main/app/src",
    f"https://github.com/{REPOSITORY}/discussions/259",
    "https://groups.google.com/g/dualsub-replay-testers",
    "https://hoangkien1703.github.io/dual-sub-replay/privacy/",
    "https://hoangkien1703.github.io/dual-sub-replay/discord/",
    "https://discord.gg/qgcYvwvEw6",
}
MAX_BYTES = 64 * 1024
MAX_MESSAGES = 20
MAX_LINKS = 3
MAX_TITLE = 100
MAX_BODY = 1500
MAX_LABEL = 30
MESSAGE_ID = re.compile(r"^[a-z0-9-]{1,40}$")
LANGUAGE_KEY = re.compile(r"^[a-z]{2,3}(-[A-Za-z0-9]{2,4})?$")
LANGUAGES = {"en", "vi", "es", "pt-BR", "id", "ja", "ko", "zh-CN", "az"}
STATUS_FILE = ROOT / "remote-config/play-test-status.json"
LIVE_KINDS = {"play-test"}
STATUS_KEYS = {
    "title_testers",
    "title_days",
    "title_done",
    "line_testers",
    "line_start",
    "line_days",
    "line_done",
    "line_updated",
    "date",
}
MONTHS = ("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
# Keys that steer this tool and never reach phones.
TOOL_KEYS = {"hold", "live"}


def allowed_link(url):
    try:
        parts = urlsplit(url)
        port = parts.port
    except ValueError:
        return False
    if parts.scheme != "https" or parts.username or parts.password or port is not None:
        return False
    host, path = parts.hostname, parts.path

    def under(prefix):
        return path == prefix or path.startswith(prefix + "/")

    if host == "github.com":
        return under("/" + REPOSITORY)
    # Not linamiapp.com: versions up to v1.13.2 drop a message that links there; this address forwards.
    if host == "hoangkien1703.github.io":
        return under("/dual-sub-replay")
    if host == "play.google.com":
        return url in (STORE, JOIN)
    if host == "groups.google.com":
        return under("/g/dualsub-replay-testers")
    if host == "discord.gg":
        return path == "/qgcYvwvEw6" and "?" not in url and "#" not in url
    return False


def text_problems(where, texts, limit):
    if not isinstance(texts, dict) or not texts:
        return [f"{where}: needs text, like {{\"en\": \"...\"}}"]
    problems = []
    if "en" not in texts:
        problems.append(f"{where}: needs English (\"en\"), shown when the phone's language is missing")
    for key, value in texts.items():
        if not LANGUAGE_KEY.match(key):
            problems.append(f"{where}: \"{key}\" is not a language tag")
        if not isinstance(value, str) or not value.strip():
            problems.append(f"{where}.{key}: is empty")
        elif len(value) > limit:
            problems.append(f"{where}.{key}: {len(value)} characters, the most is {limit}")
    return problems


def day_problem(where, value):
    try:
        datetime.date.fromisoformat(value)
        return []
    except (TypeError, ValueError):
        return [f"{where}: \"{value}\" is not a YYYY-MM-DD date"]


def message_problems(index, message):
    where = f"messages[{index}]"
    if not isinstance(message, dict):
        return [f"{where}: is not an object"]
    problems = []
    if not MESSAGE_ID.match(str(message.get("id", ""))):
        problems.append(f"{where}.id: use 1-40 lowercase letters, digits or '-'")
    else:
        where = f"messages[{index}] ({message['id']})"
    problems += text_problems(f"{where}.title", message.get("title"), MAX_TITLE)
    problems += text_problems(f"{where}.body", message.get("body"), MAX_BODY)
    missing = LANGUAGES - set(message.get("body") or {})
    if missing and isinstance(message.get("body"), dict):
        print(f"note: {where} has no text in {', '.join(sorted(missing))}; those phones show English", file=sys.stderr)
    links = message.get("links", [])
    if not isinstance(links, list) or len(links) > MAX_LINKS:
        problems.append(f"{where}.links: at most {MAX_LINKS} links")
        links = []
    for number, link in enumerate(links):
        link = link if isinstance(link, dict) else {}
        problems += text_problems(f"{where}.links[{number}].label", link.get("label"), MAX_LABEL)
        url = str(link.get("url", ""))
        if message.get("build") != "github" and url not in PLAY_LINKS:
            problems.append(f"{where}.links[{number}].url: choose a reviewed Play link or target github only")
        elif not allowed_link(url):
            problems.append(f"{where}.links[{number}].url: only https pages of this project (GitHub repo, site, Play, testers group, official Discord)")
    for name in ("from", "until", "keep_until"):
        if name in message:
            problems += day_problem(f"{where}.{name}", message[name])
    if "from" in message and "until" in message and not day_problem("", message["from"]) and not day_problem("", message["until"]):
        if message["until"] < message["from"]:
            problems.append(f"{where}: until is before from")
    if "keep_until" in message and not day_problem("", message["keep_until"]):
        for name in ("from", "until"):
            if name in message and not day_problem("", message[name]) and message["keep_until"] < message[name]:
                problems.append(f"{where}: keep_until is before {name}")
    if message.get("build", "github") not in ("github", "play"):
        problems.append(f"{where}.build: \"github\" or \"play\", or leave it out for both")
    for name in ("min_version_code", "max_version_code"):
        if name in message and not isinstance(message[name], int):
            problems.append(f"{where}.{name}: a whole number")
    for name in ("hold", "quiet"):
        if name in message and not isinstance(message[name], bool):
            problems.append(f"{where}.{name}: true or false")
    if "live" in message and message["live"] not in LIVE_KINDS:
        problems.append(f"{where}.live: only \"play-test\"")
    return problems


def problems(source):
    if not isinstance(source, dict) or source.get("schema") != 1:
        return ["the file needs \"schema\": 1"]
    messages = source.get("messages")
    if not isinstance(messages, list):
        return ["the file needs a \"messages\" list (it may be empty)"]
    found = []
    if len(messages) > MAX_MESSAGES:
        found.append(f"at most {MAX_MESSAGES} messages; take old ones out")
    ids = [m.get("id") for m in messages if isinstance(m, dict)]
    for duplicate in sorted({i for i in ids if ids.count(i) > 1 and i}):
        found.append(f"two messages use the id \"{duplicate}\"")
    for index, message in enumerate(messages):
        found += message_problems(index, message)
    withdrawn = source.get("withdrawn", [])
    if not isinstance(withdrawn, list) or not all(isinstance(i, str) and MESSAGE_ID.match(i) for i in withdrawn):
        found.append("\"withdrawn\" is a list of message ids")
    elif set(withdrawn) & set(ids):
        found.append("a withdrawn id is still in \"messages\"")
    return found


def status_texts():
    """The Play test status words in each language, checked: English and every key."""
    texts = json.loads(STATUS_FILE.read_text(encoding="utf-8"))["texts"]
    if "en" not in texts:
        raise SystemExit("play-test-status.json needs English")
    for language, words in texts.items():
        missing = STATUS_KEYS - set(words)
        if missing:
            raise SystemExit(f"play-test-status.json: {language} has no {', '.join(sorted(missing))}")
    return texts


def play_test_status(count, since, today, texts=None):
    """{language: (status_title, status_lines)} for COUNT testers that reached the goal on SINCE (or None)."""
    texts = texts or status_texts()
    goal = play_testers.GOAL
    days = play_testers.days_left(since, today) if since and count >= goal else None
    result = {}
    for language, words in texts.items():
        if days is None:
            title, second = words["title_testers"], words["line_start"]
        elif days == 0:
            title, second = words["title_done"], words["line_done"]
        else:
            title = words.get("title_day", words["title_days"]) if days == 1 else words["title_days"]
            second = words["line_days"]
        values = {"count": count, "goal": goal, "days": days}
        # "Updated: Dec 10, 2026" (owner ask 2026-12-10): shows the numbers are live.
        date = words["date"].format(d=today.day, m=today.month, y=today.year, mon=MONTHS[today.month - 1])
        lines = [words["line_testers"].format(**values), second.format(**values), words["line_updated"].format(date=date)]
        result[language] = (title.format(**values), "\n".join(lines))
    return result


def filled(source, play_test=None, today=None):
    """The file as phones get it: held messages left out, live ones filled in, tool keys dropped."""
    messages = [m for m in source.get("messages", []) if not (isinstance(m, dict) and m.get("hold") is True)]
    status = None
    if any(isinstance(m, dict) and m.get("live") == "play-test" for m in messages):
        if play_test is None:
            raise SystemExit("a live play-test message needs --play-test COUNT SINCE")
        count, since = play_test
        status = play_test_status(count, since, today or play_testers.utc_today())
    out = []
    for message in messages:
        if not isinstance(message, dict):
            out.append(message)
            continue
        live = message.get("live") == "play-test"
        message = {key: value for key, value in message.items() if key not in TOOL_KEYS}
        if live:
            for field in ("title", "body"):
                texts = message.get(field)
                if not isinstance(texts, dict):
                    continue
                message[field] = {
                    language: str(text)
                    .replace("{status_title}", status.get(language, status["en"])[0])
                    .replace("{status_lines}", status.get(language, status["en"])[1])
                    for language, text in texts.items()
                }
        out.append(message)
    return {**source, "messages": out}


def payload(source, signed_at):
    data = {"schema": 1, "signed_at": signed_at, "messages": source["messages"]}
    if source.get("withdrawn"):
        data["withdrawn"] = source["withdrawn"]
    return json.dumps(data, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


def envelope(payload_bytes, signature):
    return json.dumps(
        {
            "schema": 1,
            "payload": base64.b64encode(payload_bytes).decode("ascii"),
            "signature": base64.b64encode(signature).decode("ascii"),
        },
        indent=1,
    ) + "\n"


def app_public_key():
    match = re.search(r'MESSAGES_PUBLIC_KEY =\s*"([A-Za-z0-9+/=]+)"', APP_SOURCE.read_text())
    if not match:
        raise SystemExit("MESSAGES_PUBLIC_KEY not found in RemoteMessages.kt")
    der = base64.b64decode(match.group(1))
    body = "\n".join(base64.b64encode(der).decode()[i : i + 64] for i in range(0, len(base64.b64encode(der)), 64))
    return f"-----BEGIN PUBLIC KEY-----\n{body}\n-----END PUBLIC KEY-----\n"


def sign(source, key_path, signed_at=None, play_test=None, today=None):
    found = problems(source)
    if found:
        raise SystemExit("\n".join(found))
    source = filled(source, play_test, today)
    # The filled-in text must keep to the same limits phones check.
    found = problems(source)
    if found:
        raise SystemExit("\n".join(found))
    data = payload(source, signed_at or int(time.time()))
    signature = subprocess.run(
        ["openssl", "dgst", "-sha256", "-sign", str(key_path)], input=data, capture_output=True, check=True
    ).stdout
    signed = envelope(data, signature)
    if len(signed.encode()) > MAX_BYTES:
        raise SystemExit(f"the signed file is larger than {MAX_BYTES // 1024} KiB; shorten or remove messages")
    return signed


def verify(signed_text, public_pem=None):
    signed = json.loads(signed_text)
    data = base64.b64decode(signed["payload"])
    signature = base64.b64decode(signed["signature"])
    with tempfile.TemporaryDirectory() as folder:
        folder = Path(folder)
        (folder / "key.pem").write_text(public_pem or app_public_key())
        (folder / "payload").write_bytes(data)
        (folder / "signature").write_bytes(signature)
        result = subprocess.run(
            ["openssl", "dgst", "-sha256", "-verify", str(folder / "key.pem"), "-signature", str(folder / "signature"), str(folder / "payload")],
            capture_output=True,
        )
    return result.returncode == 0


def parse_play_test(count, since):
    if not re.fullmatch(r"\d{1,4}", count):
        raise SystemExit("COUNT must be a whole number")
    return int(count), None if since == "-" else datetime.date.fromisoformat(since)


def main(argv):
    if len(argv) == 2 and argv[0] == "check":
        found = problems(json.loads(Path(argv[1]).read_text(encoding="utf-8")))
        for line in found:
            print(f"error: {line}")
        print("ok" if not found else f"{len(found)} problem(s)")
        return 1 if found else 0
    if argv[:1] == ["sign"] and len(argv) in (3, 6) and (len(argv) == 3 or argv[3] == "--play-test"):
        play_test = parse_play_test(argv[4], argv[5]) if len(argv) == 6 else None
        sys.stdout.write(sign(json.loads(Path(argv[1]).read_text(encoding="utf-8")), argv[2], play_test=play_test))
        return 0
    if len(argv) == 4 and argv[0] == "preview":
        source = filled(json.loads(Path(argv[1]).read_text(encoding="utf-8")), parse_play_test(argv[2], argv[3]))
        for message in source["messages"]:
            print(f"== {message['id']} ({message.get('build', 'both builds')})\n{message['title']['en']}\n\n{message['body']['en']}\n")
        return 0
    if len(argv) == 2 and argv[0] == "verify":
        good = verify(Path(argv[1]).read_text(encoding="utf-8"))
        print("signed by the app's key" if good else "NOT signed by the app's key")
        return 0 if good else 1
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
