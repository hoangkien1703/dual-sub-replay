# Live Google Play test status in the inbox, and a "Messages from us" switch

> **Both messages ended 2026-12-25** (owner): Google approved the app, so `play-test-status` and `play-test-invite` are
> listed under `withdrawn`. The daily run has nothing to refresh until a new `"live": "play-test"` message is sent.

Owner requests 2026-12-09 (thread "Prepare testers for Play production review"):

1. Show the Google Play closed test's status (testers, days left) live in the in-app mail, and ask testers for one piece of feedback before we apply for production on 23 Dec.
2. Let people turn off messages from us in Settings.

Owner picks: "Daily re-signed message" (not an app change that reads `testers.json`), and "do everything you recommend" for the rest (section renamed **Updates & messages**, shown in both builds, instead of putting the switch in YouTube tabs).

## Design

**Live status, no app update.** Two signed messages in `remote-config/messages.json`, marked `"live": "play-test"`:

- `play-test-status` (Play build): thanks testers, shows the status, asks for one thing (a bug, an idea, or "it works"), with buttons to the Play page (private feedback) and Discussion #259.
- `play-test-invite` (GitHub build): the same status, with Join the group / Join the test / Talk on GitHub.

Their `{status_title}` and `{status_lines}` are filled in per language from `remote-config/play-test-status.json` by `tools/messages.py`, from the count and goal day that `play-testers.yml` writes into Discussion #259 (`tools/play_testers.py status`). Stages: under 12 ("10 of 12 testers", "The 14 days start at 12."), counting down ("13 days left", "Days left: 13"), done ("done 🎉", "Next, we ask Google to let the app go public."). Numbers are written as "Days left: 1" so no language needs plural words (English, Spanish and Portuguese titles have a 1-day form).

**Workflow.** `send-messages.yml` keeps its hand run (signs main's file, now also keeps it as `source.json` on the `messages` branch) and gains a daily run (00:23 UTC) and a run after "Update Play tester count". Those re-sign only the `source.json` that was already sent, so they never send anything new from main, and they push nothing when the signed messages are unchanged. Phones keep a message's read state when its text changes (same id), so the daily update pings nobody.

**Hold.** A message with `"hold": true` is never signed. The Christmas letter has it, so sending the tester messages now doesn't send the letter early; take the hold off when the owner OKs the letter.

**Messages from us.** Settings → **Updates & messages** (was App updates), now in both builds; the Play build shows only this switch there. On by default. Off: no new message arrives, no number on the envelope, no dot on ☰, the app stops asking GitHub for messages; messages already in the inbox stay until deleted. The safety switches file is still read. Search, the settings summary line, Reset all settings, backups and the AI assistant (`messages_from_us`) know it.

## Acceptance criteria

- [x] `tools/messages.py` fills both messages in all 9 languages for every stage within the phone's limits; held messages never reach the signed file (tests in `tools/tests/test_messages.py`).
- [x] The daily run refreshes only what was sent and skips unchanged files (workflow text, test checks the hand-run path).
- [x] Play build: Updates & messages shows only Messages from us; Search and the assistant don't offer the GitHub update switches there (`PlayBuildTest`).
- [x] Off: nothing new arrives and nothing counts as new (`MailboxTest`).
- [ ] Owner's phone test of the preview APK: switch off hides the number and dot, on brings new messages back.
- [ ] After merge and the owner's OK: hand-run "Send messages"; check the inbox shows the status in the Play and GitHub builds.
