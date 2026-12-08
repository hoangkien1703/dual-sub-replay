# Estimate users without tracking: daily download snapshots

## Status

Implemented. Owner request 2026-12-08: estimate how many people use the app without tracking, then
"yes do what you recommend" to a daily job that saves the download counts, plus a page so agents know
past numbers and how to work them out again.

## Context / problem

GitHub shows only today's running total for each release asset, so daily numbers had to be guessed
by spreading each release's counts over the time it was newest. Robots (our own Release app runs and
the site build) also download assets, and nobody had written down how to take them out.

## Goals

- One row of running totals saved every day, so two rows give exact daily numbers.
- One tool that saves the row, turns rows into daily numbers, and estimates any past period from the releases.
- A permanent page ([user-estimates](../project/user-estimates.md)) with the method, limits and numbers so far.

## Non-goals

- Anything in the app or on the site. No tracking, server, SDK or prompt.
- Reading GitHub's traffic page (views, referrers): needs a signed-in browser.

## User-visible behavior

Infrastructure and docs only; the APK and the site do not change.

## Technical constraints / invariants

- The job writes only to the `usage-stats` branch (not protected; no workflow runs on pushes to it).
  It has `contents: write` and no secrets beyond `github.token`; checkout keeps `persist-credentials: false`.
- Robot corrections must match `release-on-main.yml` (15 earlier releases downloaded per run).

## Implementation

- `tools/usage_estimate.py` (`snapshot`, `daily`, `estimate`) and `tools/tests/test_usage_estimate.py`.
- `.github/workflows/usage-snapshot.yml`: daily 16:41 UTC plus `workflow_dispatch`, on `main` only.
- `tools/device_tests_needed.py`: the new tool and its test skip the device tests.
- `docs/project/user-estimates.md`, linked from `AGENTS.md`.

## Acceptance criteria

- [x] Unit tests for totals, same-day replacement, robot corrections and the weekly estimate pass.
- [x] `estimate` on the real releases (2026-12-08) gives the weekly table on the page.
- [ ] After merge, a manual run creates `usage-stats` with `usage/snapshots.csv` holding one row.
- [ ] The next scheduled run adds a second row and `daily` prints one day.

## Release intent

`release:skip`: workflows, tools and docs only.
