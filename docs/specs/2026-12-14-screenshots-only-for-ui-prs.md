# Device-test screenshots only on PRs that change a screen

## Status

Implemented in this PR. The owner asked on 2026-12-14 whether taking screenshots on every CI run was needed and
chose "Only for UI changes". It changes workflows, so the owner merges it.

## Context / problem

The device tests save about 260 screenshots (`saveUiEvidence`) on every run, and after Android CI the
**UI screenshots** workflow downloads them with main's and posts a before/after comment
([spec](2026-12-11-ui-screenshots-on-prs.md)). Docs, site, extension and other-workflow PRs already skip the device
tests and so take no pictures ([spec](2026-12-08-faster-pr-checks.md)). A PR that changes only app logic (data,
translation, assistant, playback, unit tests, tools) still ran the device tests with every screenshot, and the
comment workflow then compared pictures that could not have changed.

## Goals

- Logic-only PRs run every device test as before, but take no screenshots and get no UI screenshots comment.
- PRs that can change a screen keep the pictures and the comment.
- Pushes to `main` and manual runs (the test bundle) always take them, since main's pictures are the "before".

## Non-goals

- Skipping device tests on logic-only PRs: they test flows, not only looks.
- Making screenshots a pass/fail check.

## Technical constraints / invariants

- No job is added or skipped, so the required checks `verify-build` and `managed-device-tests` behave as before.
- When the changed-file list is incomplete or unknown, screenshots are taken (the safe side).

## Approach

1. `tools/device_tests_needed.py --ui-screenshots` prints `true` when any changed path can change a screen:
   `app/src/*/java/**/ui/**` (every source set, the device tests' `ui` folder included), `MainActivity.kt`,
   `app/src/*/res/**`, `app/src/*/assets/**`, any `AndroidManifest.xml`, the Gradle build files and `gradle/`
   (Compose and Material versions), and `.github/workflows/android.yml`. A rename counts both paths.
2. `android.yml`'s `changes` job outputs `ui-screenshots`; each device-test shard passes
   `uiEvidence=off` as an instrumentation argument when it is `false`, and `saveUiEvidence` then returns without
   a picture (and without the status-bar demo mode).
3. `ui-screenshots.yml` makes the same decision from the PR's files and posts nothing when it is `false`.

## Acceptance criteria

- [x] `tools/tests/test_device_tests_needed.py`: screen files take pictures, logic-only files don't, skipped
      device tests take none, a file moved out of `ui` still takes them, an empty list takes them.
- [ ] This PR's CI passes (it changes `android.yml`, so its device tests take pictures).
- [ ] After merge, the first logic-only PR shows "Device-test screenshots skipped" in the `changes` summary and
      gets no UI screenshots comment.

## Risks / edge cases

- A logic change that alters what a screen shows (a formatting function in `data/`) gets no pictures. The
  agent then checks the screen with a local device test or on a phone, as AGENTS.md already asks.
- An existing UI screenshots comment is left as it was if a later push removes every screen change.
