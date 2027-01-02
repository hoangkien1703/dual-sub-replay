# Combine Google Play and GitHub downloads in README and website

## Status

Implemented (local validation passed; awaiting PR CI and owner merge because `.github/workflows/pages.yml` changed).

## Context & goals

- Problem / trigger: Linami is now live on Google Play (`com.kienhoang.dualsubreplay.play`), but the README badge (`downloads.json`) and website (`site/downloads.js`, English hero suffix `" GitHub downloads · "`) only count GitHub release downloads.
- Goals:
  - Combine GitHub release downloads (`.apk` and `.patch` assets on non-prerelease releases) with Google Play's install count in both the README badge (`downloads.json`) and the website (`download-stats.json` + `site/downloads.js`).
  - Keep a last-known fallback for the Google Play count so a transient fetch or markup change on `play.google.com` never breaks site deploys or drops the displayed count.
  - Update the English website hero suffix from `GitHub downloads` to `downloads` (matching the other 12 languages) and link the README Downloads badge to `#how-to-install`.
- Non-goals:
  - Adding in-app tracking or analytics (prohibited by `AGENTS.md` and `docs/project/user-estimates.md`).
  - Setting up Play Console Cloud Storage service-account exports in `dual-sub-replay-internal`.

## User-visible behavior & invariants

- Behavior before / after:
  - Before: README badge shows GitHub-only `downloads.json` (linked to GitHub Releases); English website hero shows `<count> GitHub downloads · No ads · Android 8.0+`, powered by live GitHub Releases API in `site/downloads.js`.
  - After: README badge shows combined GitHub + Google Play downloads via `downloads.json` (linked to `#how-to-install`); `pages.yml` also publishes `download-stats.json` (`{"github": ..., "play": ..., "total": ...}`); `site/downloads.js` shows `download-stats.json`'s total immediately and adds the daily Play count to the live GitHub count; English website hero shows `<count> downloads · No ads · Android 8.0+`.
- Relevant invariants:
  - No tracking or secrets; offline unit tests only for `tools/tests/test_download_badge.py` and `tools/tests/test_site.py`.
  - `downloads.json` keeps the strict Shields.io endpoint schema (`schemaVersion`, `label`, `message`, `color`).
  - Workflow change (`.github/workflows/pages.yml`) requires owner review and merge.

## Plan

1. Extend `tools/download_badge.py` with a `ds:5` `AF_initDataCallback` Google Play install parser, optional `--play-package`, `--previous-stats-url`, and `--stats-out` flags, monotonic fallback to the last published Play count on fetch/parse error, and non-blocking stderr warnings.
2. Update `.github/workflows/pages.yml` to pass those flags when building `_site/downloads.json` and `_site/download-stats.json`, and trigger on `tools/download_badge.py` pushes to `main`.
3. Update `site/downloads.js` (bump cache key to `v3`) to read `download-stats.json` and combine the daily Play count with live GitHub release counts (with fallback to `downloads.json` if `download-stats.json` is unavailable).
4. Update `tools/site_i18n/en.json` (`"download_suffix": " downloads · "`), rebuild `site/` with `python3 tools/build_site.py`, and update `README.md`'s Downloads badge link to `#how-to-install`.
5. Add unit tests in `tools/tests/test_download_badge.py` covering Play HTML parsing, malformed HTML fallback, previous-stats monotonic fallback, and stats JSON output.

## Acceptance criteria

- [x] `tools/download_badge.py` parses Google Play's `ds:5` install tuple (`[label, floor, exact, short]`) and adds it to GitHub `.apk`/`.patch` downloads.
- [x] Failed or changed Play Store fetches fall back to the previous published Play count (or `0` on first run) without failing the workflow.
- [x] `_site/downloads.json` stays a strict Shields.io endpoint payload, and `_site/download-stats.json` exposes `github`, `play`, and `total`.
- [x] `site/downloads.js` combines live GitHub counts with the daily Play count from `download-stats.json` without race conditions, and falls back gracefully if GitHub API or `download-stats.json` fails.
- [x] English website hero shows `downloads · ` (matching the other 12 languages), and `README.md` links the Downloads badge to `#how-to-install`.
- [x] All unit tests in `tools/tests/` pass.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` — all pass | Local VM |
| Live script dry run | Pipe real `gh api` releases + `--play-package com.kienhoang.dualsubreplay.play` into `tools/download_badge.py` — outputs combined badge and stats JSON | Local VM |
| JS behavior check | Run `node` unit check on `site/downloads.js` fetch ordering and fallback paths | Local VM |
| CI checks | All PR checks green on final head | GitHub Actions |

## Release intent

`release:skip` — changes only `tools/`, `site/`, `.github/workflows/pages.yml`, `README.md`, and `docs/specs/`; the shipped APK cannot change.

## Results (fill after implementation)

- Implementation & deviations: Implemented as planned across `tools/download_badge.py`, `tools/tests/test_download_badge.py`, `.github/workflows/pages.yml`, `site/downloads.js`, `tools/site_i18n/en.json`, `site/index.html`, and `README.md`.
- Validation (passed / failed / not run):
  - `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v`: passed (309 tests, 8 skipped).
  - `python3 -m unittest tools/tests/test_download_badge.py -v`: passed (11 tests).
  - Live dry run against GitHub Releases + Play listing (`com.kienhoang.dualsubreplay.play`): passed (`{"github": 17359, "play": 96, "total": 17455}`, badge `"17.5k"`).
  - Node VM checks on `site/downloads.js` (normal, GitHub-before-stats, GitHub 403, stats 404): all 4 passed.
  - Android Gradle/emulator checks: not run locally (no APK files changed; covered by PR CI).
