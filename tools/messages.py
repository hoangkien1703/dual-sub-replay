#!/usr/bin/env python3
"""
Check and sign the mailbox's messages (owner pick 2026-12-08, docs/specs/2026-12-08-gmail-style-inbox.md).

Messages are written in remote-config/messages.json through normal PRs. The hand-run "Send messages"
workflow (send-messages.yml) signs that file with the key in the main-only `messages` environment and
puts the result on the `messages` branch, where the app reads it. The app shows only what that key
signed, and drops any message that breaks the rules below, which mirror data/RemoteMessages.kt.

    check FILE                 prints every rule a message breaks; exits 1 if there is one
    sign FILE KEY_PEM          prints the signed file (needs openssl); checks first
    verify ENVELOPE            verifies a signed file against the app's public key (needs openssl)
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
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[1]
APP_SOURCE = ROOT / "app/src/main/java/com/kienhoang/dualsubreplay/data/RemoteMessages.kt"
REPOSITORY = "hoangkien1703/dual-sub-replay"
APPLICATION_ID = "com.kienhoang.dualsubreplay"
MAX_BYTES = 64 * 1024
MAX_MESSAGES = 20
MAX_LINKS = 3
MAX_TITLE = 100
MAX_BODY = 1500
MAX_LABEL = 30
MESSAGE_ID = re.compile(r"^[a-z0-9-]{1,40}$")
LANGUAGE_KEY = re.compile(r"^[a-z]{2,3}(-[A-Za-z0-9]{2,4})?$")
LANGUAGES = {"en", "vi", "es", "pt-BR", "id", "ja", "ko", "zh-CN", "az"}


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
    if host == "hoangkien1703.github.io":
        return under("/dual-sub-replay")
    if host == "play.google.com":
        return path.startswith("/apps/testing/" + APPLICATION_ID) or (
            path == "/store/apps/details" and parts.query.startswith("id=" + APPLICATION_ID)
        )
    if host == "groups.google.com":
        return under("/g/dualsub-replay-testers")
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
        if not allowed_link(str(link.get("url", ""))):
            problems.append(f"{where}.links[{number}].url: only https pages of this project (GitHub repo, site, Play, testers group)")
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


def sign(source, key_path, signed_at=None):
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


def main(argv):
    if len(argv) == 2 and argv[0] == "check":
        found = problems(json.loads(Path(argv[1]).read_text(encoding="utf-8")))
        for line in found:
            print(f"error: {line}")
        print("ok" if not found else f"{len(found)} problem(s)")
        return 1 if found else 0
    if len(argv) == 3 and argv[0] == "sign":
        sys.stdout.write(sign(json.loads(Path(argv[1]).read_text(encoding="utf-8")), argv[2]))
        return 0
    if len(argv) == 2 and argv[0] == "verify":
        good = verify(Path(argv[1]).read_text(encoding="utf-8"))
        print("signed by the app's key" if good else "NOT signed by the app's key")
        return 0 if good else 1
    print(__doc__, file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
