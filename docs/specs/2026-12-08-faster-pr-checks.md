# Faster PR checks: parallel device tests, skipped for docs-only PRs

## Status

Implemented. The owner approved making PR CI faster this way on 2026-12-08 ("yes" to: split the device tests across
2 or 3 emulators, skip them for PRs that don't touch app code). It changes a workflow and the release check, so
the owner merges it.

## Context / problem

A PR waited about 30 minutes for `managed-device-tests`. In run 47928818861 (2026-12-07) its Gradle step took 27.5 min:
about 3 min to build the debug and test APKs, then 24.5 min running 333 tests on one emulator, one after another.
`verify-build` finished in 6 to 12 minutes on PRs, so the device tests were the whole wait. Docs, site and extension
PRs waited for them too, although nothing they change can reach a device test.

## Goals

- The device tests run on 3 emulators at the same time, so the PR checks finish in about 12 to 14 minutes.
- PRs that change only docs, the site, the browser extension or other workflows skip the emulators.
- Testing stays as strong: the same tests, the same one-time retry of failed tests, the same failed-test list,
  CPU report, memory report and report artifact; pushes to `main` always run every test.

## Non-goals

- Making `verify-build` faster (next step if the device tests stop being the slowest job).
- Changing which tests exist or the retry rule.

## User-visible behavior

Infrastructure only; the app does not change.

## Technical constraints / invariants

- The ruleset "Protect main with verified PR CI" requires the checks `verify-build` and `managed-device-tests` by name,
  so `managed-device-tests` stays a job of that name and is the one that passes or fails.
- `tools/automatic_release.py` releases a merged PR only when every job of its final CI run succeeded. Skipped shards
  must not block a docs-only PR (all `release:skip`, but the check still runs), and nothing else may be skipped.
- A path filter at the workflow level would leave the required checks missing, so the skip decision is a job.

## Proposed approach / plan

1. `changes` job: on a PR, list its files (with old names of renamed files) and ask `tools/device_tests_needed.py`.
   It answers `false` only when every path is on a short skip list (docs, site, browser extension, root Markdown,
   issue templates, site tools, workflows other than `android.yml`). An empty or incomplete list, or any unknown path,
   runs the tests. Pushes and manual runs always answer `true`.
2. `device-tests` matrix job (3 shards): each builds the APKs and runs its share. `tools/device_test_shards.py` gives
   each class to the least loaded shard, heaviest first, using seconds measured in CI (`tools/device_test_times.json`;
   an unknown class counts 5 s a test). Shards 1 and 2 run `class=` lists; shard 3 runs `notClass=` everything the others
   took, so a class the scan misses still runs. The retry step is unchanged except that a crashed run reruns only its shard.
3. `managed-device-tests` gathers the shards' results into `pixel2-api36-test-reports` (one folder per shard), writes the
   CPU and memory reports and `memory-use`, and fails unless every shard passed or `changes` decided to skip them.
4. `automatic_release.py`: `changes` becomes required; `device-tests` jobs may be skipped, never failed or cancelled.

## Acceptance criteria

- [x] With the measured times, the 3 shards get 478, 477 and 477 s of tests (hash sharding: 430/352/650 s).
- [x] Every test class runs in exactly one shard, and an unlisted class still runs (unit tests).
- [x] App, test, Gradle, `android.yml`, device-tool and unknown paths run the device tests; a file moved out of `app/` does too.
- [x] A skipped shard does not block a release; a failed or cancelled shard, or any other skipped job, does (unit tests).
- [ ] This PR's own CI: three shards pass and `managed-device-tests` is green, in about 12 to 14 minutes.
- [ ] A docs-only PR after merge: shards skipped, `managed-device-tests` green within a minute or two.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes | Cloud container |
| Workflow | YAML parses; every `run:` block passes `bash -n`; this PR's own CI run | Cloud container, GitHub Actions |
| Managed-device/emulator | This PR's CI runs every device test across 3 shards | GitHub Actions |
| Physical-device/manual | Not applicable: CI only | |

## Risks / edge cases

- Tests that only passed because an earlier class left state behind could fail in a different shard. That would be
  a real test bug; the retry and the failed-test list show it.
- Shards drift apart as tests grow. Refresh the times with
  `python3 tools/device_test_shards.py times <pixel2-api36-test-reports folder> > tools/device_test_times.json`.
- Three emulator jobs per run instead of one: more parallel runners from GitHub's free pool for public repos (20 at once).
  Several PRs pushing at the same moment can queue; that is still faster than the old 30 minutes each.
- The emulator builds the APKs in each shard (about 3 min each), so total runner minutes grow a little; wall time drops.

## Release intent

`release:skip`: workflow, tools and docs only; the APK cannot change.

## Implementation result

As planned. Added `tools/device_test_shards.py`, `tools/device_test_times.json` (from run 47928818861),
`tools/device_tests_needed.py` and their tests; rewrote the device-test part of `.github/workflows/android.yml`;
updated `tools/automatic_release.py`, `docs/releasing.md` and `AGENTS.md`.

## Validation result

- Unit tests: all 138 in tools/tests passed locally (cloud container), 14 of them new.
- Workflow YAML parsed and all `run:` blocks passed `bash -n`. actionlint was not run.
- CI timing and the docs-only skip: see the PR.
