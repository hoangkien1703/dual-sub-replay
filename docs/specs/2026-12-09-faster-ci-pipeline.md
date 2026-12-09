# Faster Android CI: parallel build jobs, 6 device-test shards, and docs-only Gradle skip

## Status

Implemented. Owner approved on 2026-12-09 ("ok do all what you recommend") after reviewing CI timings and proposing parallelizing `verify-build`, fixing preview cache-busting on `main`/docs-only PRs, and scaling device-test shards. Changes workflows and release checks, so the owner reviews and merges.

## Context / problem

After [2026-12-08-faster-pr-checks.md](2026-12-08-faster-pr-checks.md) split managed-device tests into 3 shards, `verify-build` became the slowest job and full CI runs still took **15.7–16.3 minutes** (run `48346960289` on `main`: `943s`, `verify-build`: `939s`; run `48338446401` on PR: `979s`, `verify-build`: `951s`, `device-tests (2 of 3)`: `952s`):

1. `verify-build` ran three heavy Gradle builds sequentially in one job: checks + unit tests + `lintDebug` + `assembleDebugAndroidTest` (`419s`), `assembleRelease` (`230s`), and `bundlePlay` (`235s`).
2. `assembleRelease` stamped the current Unix timestamp (`preview_version_code`) and `GITHUB_RUN_NUMBER` even on `push: main` and docs-only PRs, busting Gradle's cache on every run (`248s` on docs-only PR `48333830167`, while `bundlePlay` took `12s` from cache).
3. `verify-build` assembled `assembleDebugAndroidTest` and discarded it even though `device-tests` compiles and runs it.
4. Three `device-tests` shards ran ~514s of tests each (total `1,541s` across 70 classes) plus ~3 min of `--no-parallel --max-workers=2` compilation per shard.

## Goals

- Cut code PR CI wall-clock time by ~50% (target: **~7–8 minutes**, down from ~16 minutes), and publish PR preview APKs in **~5 minutes** instead of ~16 minutes.
- Cut docs/site/extension/other-workflow PR CI time from **~6 minutes** down to **<1 minute** by skipping Gradle builds (`lint`, `build-preview-release`, `build-play-bundle`) when `changes` decides no app/build/test files changed, while still running Python tool tests.
- Keep `main`'s `build-preview-release` Gradle cache warm by using constant preview version properties on `push: main` (PRs keep monotonic preview `versionCode` and `-pr<N>-build<run>` suffix so previews update smoothly on phones).
- Keep the exact same test coverage, lint/R8/Play checks, preview signing security boundary, and release gates.

## Non-goals

- Changing app code, Gradle build scripts, or which tests exist (those belong in the separate app PR).
- Modifying production release workflows (`release-on-main.yml`, `play-bundle.yml`) or environment/signing rules.

## User-visible behavior

Infrastructure only; the shipped APK does not change.

## Technical constraints / invariants

- Branch protection ruleset "Protect main with verified PR CI" requires checks named `verify-build` and `managed-device-tests`. Both stay top-level jobs in `.github/workflows/android.yml`.
- `.github/workflows/pr-preview-auto.yml` waits for job `verify-build` to complete with `success`, then downloads artifact `DualSub-Replay-preview`. `verify-build` must depend on `build-preview-release` so the artifact is already uploaded when `verify-build` succeeds. `pr-preview-auto.yml` must also gracefully skip publishing when no `DualSub-Replay-preview` artifact was produced (future docs-only PRs after merge), without changing `environment: preview`, secrets, or signing steps.
- `tools/automatic_release.py` (`REQUIRED_JOBS` / `SKIPPABLE_JOBS`) must match every job in `.github/workflows/android.yml` (`test_every_android_ci_job_is_required`). No app-changing PR may skip `lint`, `build-preview-release`, `build-play-bundle`, or `device-tests`.
- No inline `${{ ... }}` inside `run:` blocks (`test_pr_preview_workflow.py` and workflow safety).

## Proposed approach / plan

1. Refresh `tools/device_test_times.json` from run `48346960289` (`pixel2-api36-test-reports`, 70 classes, `1,541s` total).
2. Refactor `.github/workflows/android.yml`:
   - Keep `changes` as the entry gate (`device-tests` output, `true` on pushes, manual runs, or any PR touching files outside `tools/device_tests_needed.py`'s skip list).
   - Split the old monolithic `verify-build` into four parallel jobs (`needs: changes`):
     - `checks-and-tests`: always runs `tools/tests` Python suite; runs `formatCheck complexityCheck testDebugUnitTest` when `device-tests == 'true'` (dropping redundant `assembleDebugAndroidTest`).
     - `lint` (`if: needs.changes.outputs.device-tests == 'true'`): runs `lintDebug`.
     - `build-preview-release` (`if: needs.changes.outputs.device-tests == 'true'`): runs `assembleRelease`, reflection-keep check, package ID check, uploads `DualSub-Replay-preview`, runs `report_apk.py`, uploads `release-size-and-r8-mapping`. Uses monotonic `previewVersionCode` + `-pr<N>-build<run>` on `pull_request`, and constant `-main` / default `appVersionCode` on non-PR runs so `main`'s cache stays reusable.
     - `build-play-bundle` (`if: needs.changes.outputs.device-tests == 'true'`): runs `bundlePlay`, Play manifest and DEX checks, uploads `DualSub-Replay-play-bundle`.
   - Keep `verify-build` as the required aggregator job (`needs: [changes, checks-and-tests, lint, build-preview-release, build-play-bundle]`, `if: ${{ !cancelled() }}`), failing unless `changes` and `checks-and-tests` passed and (when `device-tests == 'true'`) `lint`, `build-preview-release`, and `build-play-bundle` all passed.
   - Scale `device-tests` from 3 to 6 shards (`[1, 2, 3, 4, 5, 6]`, ~257s of tests per shard) and split APK assembly (`assembleDebug assembleDebugAndroidTest` with default parallel workers) from emulator execution (`pixel2Api36DebugAndroidTest --no-parallel --max-workers=2`) so builds finish faster without starving the emulator.
3. Update `.github/workflows/pr-preview-auto.yml` so `Verify the source PR` checks whether `DualSub-Replay-preview` exists on the run before setting `publish=true` (skipping cleanly on docs-only PRs once merged to `main`).
4. Update `tools/automatic_release.py` (`REQUIRED_JOBS`, `SKIPPABLE_JOBS`) and `tools/tests/` (`test_automatic_release.py`, `test_device_test_shards.py`, `test_pr_preview_workflow.py`).
5. Update `docs/releasing.md` and `AGENTS.md` to document the parallel build jobs and 6 device-test shards.

## Acceptance criteria

- [x] `tools/device_test_times.json` reflects all 70 measured device-test classes and splits evenly across 6 shards (`max - min < 10%` of total, ~257s/shard).
- [x] `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes, including workflow job sync (`test_every_android_ci_job_is_required`), bash syntax checks, and preview workflow checks.
- [x] `.github/workflows/android.yml` and `.github/workflows/pr-preview-auto.yml` pass `bash -n` on every `run:` block with no inline `${{` expressions.
- [x] This PR's own Android CI passes (`verify-build` and `managed-device-tests` green, all 6 device-test shards green, preview APK published) with measured wall-clock time well below the ~16 min baseline.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes | Cloud VM + PR CI |
| Workflow syntax | `bash -n` on every `run:` block in `android.yml` and `pr-preview-auto.yml` + GitHub Actions PR run | Cloud VM + GitHub Actions |
| PR CI (full) | This PR modifies `android.yml`, so all parallel build jobs, 6 device-test shards, `verify-build`, `managed-device-tests`, and preview upload run and pass | GitHub Actions |
| Physical-device/manual | Not applicable: CI/tooling only; APK unchanged | N/A |

## Risks / edge cases

- **Parallel runner concurrency:** A code PR runs ~13 Android jobs (including 6 `device-tests` shards) plus CodeQL (4) and dependency review (~19 jobs total). On free GitHub accounts (20 concurrent runners), two PRs pushed simultaneously will queue; the ~8.5 min wall time applies to a single active PR. Dropping to 4–5 shards is a one-line change if queueing becomes common.
- **`pr-preview-auto.yml` runs `main`'s copy:** On this PR itself, `android.yml` changes so `build-preview-release` runs and uploads `DualSub-Replay-preview` as `main`'s copy expects. Skipping preview upload on docs-only PRs takes effect once this PR merges into `main`.
- **10 GB GitHub Actions cache budget:** After merging #358 and #359, inspecting `actions/caches` showed all 5 Gradle jobs writing separate ~530–650 MB dependency/transform caches on `main` (~3.0 GB per `main` commit), which together with CodeQL (~2–4 GB) reached 9.92 GB / 10 GB. Follow-up sets `cache-read-only: true` on `lint` and `build-play-bundle`, and keeps only `device-tests` shard 1 writing on `main`, so `checks-and-tests` (~618 MB), `build-preview-release` (~613 MB) and shard 1 (~650 MB) write caches on `main` (~1.9 GB per `main` commit instead of ~3.0 GB), while the read-only jobs restore those shared `main` caches (`gradle-home-cache-strict-match: false`). Shard 1 keeps writing because it is the only job that resolves the androidTest classpath (Espresso, Compose ui-test, managed-device/UTP artifacts); without it all 6 shards would download those from Maven on every run once the old entry expires.
- **Backward compatibility for waiting PRs:** `checks-and-tests` is placed in `SUB_JOBS` (enforced when present, never skippable) rather than `REQUIRED_JOBS`, so PRs already merged since `v1.9.60` (before this workflow split) still satisfy `tools/automatic_release.py`.

## Release intent

`release:skip`: touches only `.github/workflows/**`, `tools/**`, and docs (`docs/**`, `AGENTS.md`); no file that can affect the shipped APK changes.

## Implementation result

Implemented as planned:
- Split `.github/workflows/android.yml` into parallel `checks-and-tests`, `lint`, `build-preview-release`, `build-play-bundle` (aggregated by `verify-build`) and expanded `device-tests` from 3 to 6 shards with parallel APK assembly before `--no-parallel --max-workers=2` emulator runs.
- Skipped Gradle builds on docs/site/extension/other-workflow PRs via `changes`, kept constant preview version properties on `push: main` so release caches stay warm, and updated `.github/workflows/pr-preview-auto.yml` to skip publishing when no `DualSub-Replay-preview` artifact exists.
- Refreshed `tools/device_test_times.json` from run `48346960289` (70 classes, 1,541s total, 6 shards balanced at `[257, 257, 257, 257, 257, 256]`s).
- Updated `tools/automatic_release.py` (`SUB_JOBS` + `SKIPPABLE_JOBS`), `tools/tests/*`, `docs/releasing.md`, and `AGENTS.md`.
- Follow-up (`antigravity/ci-cache-read-only`): set `cache-read-only: true` on `lint` and `build-play-bundle` (and on every `device-tests` shard except shard 1 on `main`) in `.github/workflows/android.yml` with a unit test in `tools/tests/test_pr_preview_workflow.py` so only `checks-and-tests`, `build-preview-release` and device-tests shard 1 write Gradle caches on `main`.

## Validation result

- PR #358 (run `48372359077`, commit `51c1728`): all 19 checks green in **8m 43s** total wall time (`verify-build` in 5m 36s, down from ~16m 20s). Merged to `main` (`31606a0`); post-merge `main` run `48389702835` passed in **9m 06s** even while PR #359 ran concurrently.
- PR #359 (run `48390187395`, commit `62e642f`): tested the new 6-shard pipeline on a full app PR; all 19 checks green (`verify-build` ~5m 35s).
- Follow-up (`antigravity/ci-cache-read-only`): local Python tool tests + PR CI verification pending.
- Physical-device / live YouTube: not applicable (CI/tooling only; APK unchanged).
