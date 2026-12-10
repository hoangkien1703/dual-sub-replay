# Gmail-style inbox and signed messages

## Status

Implemented. Owner request 2026-12-08 ("make the mailbox work like Gmail… choose mail to read, or delete… auto
check every hour"); after prototypes (`mailbox-inbox` mockups) the owner picked **signed messages file** on
2026-12-08. Defaults taken from the proposal: envelope icon with a number (option A), no "pick several".

## Context / problem

The mailbox (PR #292, 2026-12-01) was one dialog
listing every message in full, and opening it marked everything read. Each message's text lived in app strings
(remote switches never carry text, owner decision 2026-10-30), so a new message, such as a Christmas greeting,
needed a release. The owner wants to send more messages, let people pick which to read, and delete them.

## Goals

- Inbox page: messages newest first, unread ones bold with a dot; tap one to read it on its own page.
- Delete from the reader (trash icon) or by swiping a row either way; an Undo bar, no confirm dialog. A deleted
  message never comes back while it is still being sent.
- The menu's envelope shows the number of unread messages (faint with no number when none); ☰ keeps its dot.
- New messages without a release: text written in `remote-config/messages.json`, signed by a hand-run workflow,
  read by the app only when the project's key signed it.
- Arrival days, so a holiday letter can be sent early and arrives only on its days (owner: Christmas letter
  arrives Dec 23 to 26). Once arrived, a letter stays 6 months or until deleted (owner rule 2026-12-08), unless it
  sets an earlier `keep_until` day (owner OK 2026-12-08, e.g. Jan 31 for the Christmas letter).
- Checks every hour while the app stays open, as well as when it opens.

## Non-goals

- No push notifications and no background checks while the app is closed (that would need the notification
  permission prompt on Android 13+, and a message nobody is told about can wait until the app opens).
- No pictures, formatting, or links outside the project's own pages. No "pick several" (few messages).
- No per-user targeting or read tracking: nothing is sent back.

## User-visible behavior

- Menu → envelope (with number) → full-screen **Messages** page (X closes). Empty: faint envelope + "No messages yet."
- A row: dot (unread), title (bold while unread), date, two lines of the text. Tap → reader: ← back, trash, X;
  title, date, full text, link buttons. Opening a message marks only that one read.
- Swipe a row left or right → it goes, "Message deleted · Undo" shows briefly.
- A signed message arrives on a phone that checks between its `from` and `until` days (both included, the phone's
  own calendar). It then stays 180 days, or until deleted, or until its `keep_until` day ends, or until a later file
  lists its id under `withdrawn`. Its text is saved on the phone when it arrives, so it stays after the file changes.
- Text follows the interface language (`pt-BR`, then `pt`, then English).

## Technical constraints / invariants

- Signature: ECDSA P-256 / SHA-256 over the exact payload bytes; public key `MESSAGES_PUBLIC_KEY` in
  `data/RemoteMessages.kt`; private key only in the main-only `messages` environment (`send-messages.yml` only).
- The file is fetched with the switches (`update/RemoteSwitchFetcher.kt`): same host check, no redirects, no
  cookies, 64 KiB cap, only while Tell me about new versions is on (always in the Play build). A file signed
  before the saved one is refused (no rollback). A missing branch (nothing sent yet) is not logged as a problem.
- Each message is checked in the app and in `tools/messages.py` with the same rules: id `[a-z0-9-]{1,40}`,
  English title and text, title ≤ 100, text ≤ 1500, ≤ 3 links with labels ≤ 30, links only https to the GitHub
  repository, the site, the Play app / closed test, or the testers group; ≤ 20 messages. A bad message is dropped.
- Text is shown as plain text; nothing in a message runs or loads anything.
- Saved state stays in the `mailbox` preferences file (Reset all settings keeps it): `entries`, `read`, `deleted`
  (forgotten after 400 days), `signed` (the arrived signed messages' text). The old `last_opened` is migrated once: what arrived by then counts as read.

## Proposed approach / plan

1. `data/RemoteMessages.kt`: envelope verify, payload parse, link allow-list, day/build/version filter, language pick.
2. `data/Mailbox.kt`: entries by string id (`r.` prefix for signed ones), per-message read and delete, migration.
3. `ui/MailboxUi.kt`: badge, `FullScreenPage` inbox, `SwipeToDismissBox` rows, reader, snackbar Undo; hourly re-check.
4. `MainActivity`: `repeatOnLifecycle(STARTED)` calls the fetcher every hour while the app is open.
5. `tools/messages.py` (check / sign / verify), `send-messages.yml`, `remote-config/messages.json` (Christmas draft).

## Acceptance criteria

- [x] A file signed by another key, or with a changed payload, shows nothing (`RemoteMessagesTest`).
- [x] Messages breaking a rule are dropped one by one; links outside the project are refused (unit + Python tests).
- [x] Arrival days are both included; build and version limits apply; `keep_until` ends a letter early
  (`RemoteMessagesTest`). A letter stays 180 days after arrival while its text is kept (`MailboxTest`).
- [x] A deleted message never returns while still on offer; deletions are forgotten after 400 days (`MailboxTest`).
- [x] The old "last opened" time migrates to per-message read (`MailboxTest`).
- [x] Python signer output verifies with Java's `SHA256withECDSA` and the app's public key (checked locally).
- [ ] Inbox, reader, swipe delete, Undo, number on the icon (`MailboxUiTest`, PR CI screenshots).
- [ ] Owner: phone test of the preview build; after the key is set up, a sent message reaches the phone.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest --tests "*.MailboxTest" --tests "*.RemoteMessagesTest" --tests "*.RemoteSwitchesTest"` | Local + CI |
| Tools | `python3 -m unittest tools/tests/test_messages.py`; `tools/messages.py check remote-config/messages.json` | Local + CI |
| Android lint/build | CI parity command | CI |
| Managed-device/emulator | `MailboxUiTest` (4 tests, screenshots) | CI |
| Physical-device/manual | Preview APK on the owner's phone; then run Send messages and see the message arrive | Owner |

## Risks / edge cases

- Losing the private key means a release with a new public key; a leaked key lets someone sign text that only
  links to the project's own pages. Rotation = new key pair + release.
- Phones on older versions never see signed messages; a holiday message needs a release well before its day.
- Clock set wrong on the phone shifts which days a message shows.

## Release intent

Patch (changes the APK). Workflow and secret changes need the owner (AGENTS.md); ships in the next release.

## Implementation result

As planned. The `messages` environment and `MESSAGES_SIGNING_KEY` secret must be created before the first send.

## Validation result

- Unit tests above: passed locally (2026-12-08). Python tests: passed. Signer ↔ Java verify: passed.
- `formatCheck`, `complexityCheck`: passed locally. Lint, device tests: see the PR's CI.

## Quiet messages and the "Updated" line (owner ask 2026-12-10)

- `"quiet": true` on a message in `remote-config/messages.json`: phones (v1.9.62+) show it bold with the
  unread dot inside the inbox, but it adds nothing to the envelope's number and no dot on ☰. Older versions
  ignore the flag and show it like any message. Use it for news that can wait.
- Live Play test messages end their status lines with "Updated: <day it was signed>", in each language
  (`line_updated` and `date` in `remote-config/play-test-status.json`), so readers can see the numbers are
  live. The daily "Send messages" run moves it each day; read state stays, so nobody is notified again.
