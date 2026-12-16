# Post each release to Discord

## Status

Implemented

## Context & goals

- Problem / trigger: the owner opened the DualSub Replay (DR) Discord server and asked for new releases to show up in #announcements (2026-12-16).
- Goals: after the Release app workflow publishes an official release, post its app changes to #announcements once, with no pings.
- Non-goals: posting previews, drafts or the `next-release` notes; posting anywhere else.

## User-visible behavior & invariants

- No app change. A Discord post: "**DualSub Replay vX.Y.Z is out!** …" with up to 10 app changes in plain words and a link to the release.
- The webhook address is a secret in the main-only `discord` environment (`DISCORD_RELEASES_WEBHOOK`), set by the owner.
- `allowed_mentions` is empty, and HTML comments in the notes are never sent.
- A re-run of an old Release app run posts nothing (only a release published after that run started counts).

## Plan

1. `tools/discord_release.py payload` builds the webhook body from the release JSON; tests in `tools/tests/test_discord_release.py`.
2. `.github/workflows/discord-release.yml` runs on `workflow_run` of Release app (and by hand with a tag) and posts with curl.
3. Document it in `docs/releasing.md`.

## Acceptance criteria

- [x] Payload lists only "App changes", without agent tags, logins or PR links.
- [x] No mentions; no hidden comments.
- [x] Missing secret: the job warns and posts nothing.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` | Local + CI |
| Real post | Next official release appears in #announcements | GitHub Actions |

## Release intent

`release:skip`: workflow and tools only, no APK change.
