# Official Discord mailbox announcement and site redirect

## Status

Implemented

## Context & goals

- Problem / trigger: the owner opened the official DualSub Replay Discord server (`https://discord.gg/qgcYvwvEw6`) and asked to announce it in the in-app mailbox with a join button, reaching users on currently installed versions of the app without waiting for an APK update. Existing installed builds reject `discord.gg` links in `RemoteMessages.kt` (`isAllowedMessageLink`), allowing only the GitHub repository, `hoangkien1703.github.io/dual-sub-replay/...`, Google Play, and the testers Google Group.
- Goals:
  - Add a static `noindex` redirect page at `https://hoangkien1703.github.io/dual-sub-replay/discord/` (`site/discord/index.html`) that immediately forwards to `https://discord.gg/qgcYvwvEw6` with a clean fallback "Join our Discord" button.
  - Add the signed-mailbox announcement `discord-2026` in `remote-config/messages.json` in all 9 interface languages (`en`, `vi`, `es`, `pt-BR`, `id`, `ja`, `ko`, `zh-CN`, `az`) for both GitHub and Play builds, arriving through `2027-01-17` and linking to `https://hoangkien1703.github.io/dual-sub-replay/discord/`.
  - Align `README.md`'s "Join the community" section with the owner's direction (2026-12-16): Discord is mainly for sharing experiences using the app and learning languages, while GitHub Issues is the main place for bug reports.
- Non-goals:
  - Allowing `https://discord.gg/qgcYvwvEw6` directly in `RemoteMessages.kt` and `tools/messages.py` (handled in a separate APK PR so this no-APK announcement can ship immediately).
  - Running `send-messages.yml` automatically (the owner runs it manually on `main` after GitHub Pages publishes `/dual-sub-replay/discord/`).

## User-visible behavior & invariants

- Behavior before / after:
  - Before: no `/dual-sub-replay/discord/` redirect page exists, and no Discord announcement is in `remote-config/messages.json`.
  - After: `https://hoangkien1703.github.io/dual-sub-replay/discord/` redirects cleanly to `https://discord.gg/qgcYvwvEw6` with a fallback button; once the owner runs **Send messages**, phones on both GitHub and Play builds (including older installed versions) receive the `discord-2026` inbox message in their interface language through `2027-01-17`.
- Relevant invariants (`docs/project/areas/updates-and-reports.md`, `docs/agents/owner-preferences.md`):
  - No tracking, external scripts, or iframes on `site/discord/index.html`.
  - `site/discord/index.html` uses `<meta name="robots" content="noindex">` and stays out of `site/sitemap.xml` (same pattern as `site/setup/index.html`).
  - Keep `site/discord/index.html` and the mailbox text Play-safe (no mention of GitHub-only features).
  - Message obeys all limits in `tools/messages.py` (title ≤ 100, body ≤ 1500, link label ≤ 30, allowed link, total signed envelope ≤ 64 KiB).

## Plan

1. Add `site/discord/index.html` with `<meta name="robots" content="noindex">`, `<meta http-equiv="refresh" content="0; url=https://discord.gg/qgcYvwvEw6">`, and a styled fallback button matching `site/styles.css`.
2. Add a test in `tools/tests/test_site.py` verifying `site/discord/index.html` stays `noindex`, points to `build_site.DISCORD_URL`, has no external scripts, and stays out of `sitemap.xml`.
3. Add `discord-2026` to `remote-config/messages.json` in all 9 interface languages with `until: "2027-01-17"` and a link to `https://hoangkien1703.github.io/dual-sub-replay/discord/`.
4. Update `README.md` "Join the community" so Discord highlights sharing experiences and language learning while GitHub Issues is the primary place for bug reports.

## Acceptance criteria

- [x] `site/discord/index.html` redirects to `https://discord.gg/qgcYvwvEw6`, includes a visible fallback button, carries `<meta name="robots" content="noindex">`, uses no external scripts/trackers, and is absent from `site/sitemap.xml`.
- [x] `remote-config/messages.json` contains `discord-2026` in all 9 interface languages (`en`, `vi`, `es`, `pt-BR`, `id`, `ja`, `ko`, `zh-CN`, `az`), passes `python3 tools/messages.py check remote-config/messages.json`, and fits within the 64 KiB signed payload limit.
- [x] `README.md` clearly directs bug reports primarily to GitHub Issues and frames Discord around sharing app experiences and language learning.
- [x] `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes with the new site redirect test.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `python3 tools/messages.py check remote-config/messages.json` → `ok`; `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` → all pass | Local & CI |
| CI / device tests | No APK change (`release:skip`); GitHub Actions workflow checks pass on PR head | CI |
| Manual | After merge, wait ~1 min for GitHub Pages deploy, verify `https://hoangkien1703.github.io/dual-sub-replay/discord/` redirects to Discord, then run **Send messages** on `main` | Owner |

## Release intent

`release:skip` — changes only `site/`, `remote-config/`, `README.md`, `tools/tests/`, and `docs/specs/`; cannot change the shipped APK.

## Results (fill after implementation)

- Implementation & deviations: Added `site/discord/index.html`, `discord-2026` in `remote-config/messages.json` (all 9 interface languages), updated `README.md` community section, and added `test_discord_redirect_page_stays_noindex_and_forwards_to_invite` in `tools/tests/test_site.py`. No deviations.
- Validation (passed / failed / not run):
  - Passed locally: `python3 tools/messages.py check remote-config/messages.json` (`ok`); `python3 tools/messages.py preview remote-config/messages.json 12 2026-12-09`; `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` (245 tests, OK).
  - Pending: PR CI checks; live GitHub Pages redirect check and manual **Send messages** workflow run after merge.
