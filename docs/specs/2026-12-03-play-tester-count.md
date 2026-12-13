# Show the Google Play tester count

## Status

Built; unit tests pass locally. Waiting for the owner's OK (it changes workflows and uses the `discussions` environment).

## Problem

Google lets the Play version go public only after 12+ testers stay opted in to the closed test for 14 days. The owner
wants the current number shown in the tester guide (Discussion #259) and an invitation in the README, so people can see
how close we are and join.

Google's Play Developer API can't give the number: its `edits.testers` resource returns only the Google Group address
(`{"googleGroups": [...]}`), and the opted-in count shows only in Play Console (Dashboard → "N testers currently
opted-in"). Personal Google Groups have no member API either. So a person has to read the number.

## Design

- **Update Play tester count** (`.github/workflows/play-testers.yml`, `workflow_dispatch`, one input `count`). The owner
  opens it in the GitHub app, types the Play Console number, taps Run. The `update` job (main-only `discussions`
  environment, owner's `DISCUSSIONS_TOKEN`) reads #259's body, and `tools/play_testers.py update` replaces the block
  between the `tester-count` markers, or adds it at the top on the first run. Then a separate job with only
  `actions: write` starts `pages.yml`, so the site job never sees the owner's token.
- The block: `Testers so far: N of 12` with a 12-square bar and the date; at 12 or more it thanks people and asks them to
  stay opted in for 14 days. The number is also kept as `<!-- testers: N -->` so it can be read back.
- **README badge.** `pages.yml` reads #259 over REST and `tools/play_testers.py badge` writes `testers.json`, a shields.io
  endpoint file (`Google Play testers | N of 12`, orange, green at 12). A failed read gives "wanted" instead of a
  failed deploy. The badge sits above the "Become a tester" line and links to #259.
- Nothing is committed to update the count, so it never starts a release.

## Acceptance criteria

- First run with 1: #259 starts with "Testers so far: 1 of 12" and the rest of the post is unchanged.
- Second run with 6: the same block now says 6; no second block; the rest is unchanged.
- 12 or more: the thank-you line, no empty squares; the badge turns green.
- Before any run, and when the REST read fails, the badge says "wanted" and the site still deploys.
- `python3 -m unittest discover -s tools/tests` passes (`test_play_testers.py`).

## Validation

- Local: unit tests; dry run of `update 1`, then `update 6`, on #259's real body (one block, rest identical).
- After merge: one run with the current Play Console number, then check #259 and the README badge.

## Addendum 2026-12-13: match Play's days

Owner ask: the badge said "10 days left" while Play Console said "12 testers have currently been opted in for 3 days
continuously" (11 left). Play counts the days itself, and its count trailed the day we typed 12 (9 Dec).

- *Update Play tester count* gains an optional `days_done` input. `tools/play_testers.py update COUNT DAYS_DONE` sets
  `goal-since` to today (UTC) minus DAYS_DONE (capped at 14; ignored below 12), so the Discussion's end date, the README
  badge, the site meter and the live in-app status (re-signed by `send-messages.yml` after the run) all follow Play.
  Leaving it empty keeps the old behaviour.
- In-app read state is kept by message id, so the re-signed status doesn't show as unread again.
- Validation: unit tests (`test_play_testers.py`); dry run on #259's real body with `update 12 3` on 13 Dec gives
  `goal-since: 2026-12-10`, "runs until 24 Dec 2026" and the badge "12 of 12 · 11 days left", rest of the post unchanged.
- After merge: run *Update Play tester count* with count 12 and days done 3, then check #259, the README badge and the site.
