# Test bundle: one preview APK for all open PRs

## Status

Implemented, waiting on the owner's merge. Owner request 2026-12-11 (dualsub-replay chat): "auto create 1 PR
with 1 preview APK to test when there is many PRs around", then "ok do both of that" to the plan of a button
plus a daily run. The owner also said the agents may press the button themselves when several PRs wait for
an APK test. Workflow and CI changes are the owner's to merge.

## Context / problem

When several PRs wait for a phone test, the owner installs one preview APK per PR. On 2026-12-10 an agent
combined four PRs by hand into test PR #376 so the owner could test them in one build. The
[owner preferences](../agents/owner-preferences.md) already ask for one PR for work going on at the same
time; this makes that a button.

## Goals

- **Test bundle of open PRs** (`.github/workflows/test-bundle.yml`), started by Run workflow on `main` and
  once a day at 06:00 Vietnam time, puts every open PR that is ready for a phone test on top of `main` in
  one draft test PR, `[Test bundle] Do not merge: #A, #B together`, on the `test-bundle` branch.
- A PR goes in when it is from a branch of this repository, not a draft, changes a file that reaches the
  APK (`tools/device_tests_needed.py`), changes no workflow, and every check on its head has finished with
  none failed. PRs merge oldest first; one that conflicts is left out with the files and PRs it conflicts with.
- The test PR lists what is in the build and what was left out and why. Each run replaces the branch and
  updates the same PR. With fewer than two PRs to bundle, the run closes the test PR and deletes the branch.
- The bundle gets one preview APK on the preview release, named like any PR preview
  (`DualSub-Replay-PR<test PR>-build<run>-preview.apk`), signed with the preview key, versioned so it updates
  over an older bundle build.
- A daily run with the same `main` and the same PR heads as the open test PR does nothing. **force** rebuilds.

## Non-goals

- Merging anything into `main`. Each change still merges through its own PR.
- Fork PRs: their code never goes into a build signed with the preview key.
- PRs that change workflows: a workflow's token may not push workflow files.

## User-visible behavior

Infrastructure only; the app does not change. The owner sees a draft test PR and, about as long as a normal
PR's `verify-build` later, its APK on the preview release.

## Technical constraints / invariants

- A push or PR made with a workflow's `GITHUB_TOKEN` starts no workflow, and a run started by that token's
  `workflow_dispatch` raises no `workflow_run` event (GitHub community discussion #48748). So the bundle job
  starts the Android build itself (`workflow_dispatch` on `test-bundle`, input `preview_pr`) and then starts
  `pr-preview-auto.yml` on `main` with input `ci_run`, the build's run number.
- `pr-preview-auto.yml` keeps the `preview` environment in `publish-pr-preview` only. With `ci_run` it first
  checks that the run is `android.yml`, event `workflow_dispatch`, branch `test-bundle`, from this repository,
  then waits for `verify-build` and publishes exactly as for a PR. Without `ci_run`, a manual run still only
  cleans up.
- The bundle job has `contents`, `pull-requests` and `actions` write and `checks` read, no secrets and no
  environment. It runs main's `tools/pr_test_bundle.py`; PR heads are only fetched and merged with git in a
  separate worktree, never run.
- Opening the test PR needs Settings > Actions > General > **Allow GitHub Actions to create and approve pull
  requests**. Without it the run stops with that message.

## Proposed approach / plan

1. `tools/pr_test_bundle.py`: pick, merge, push, open or update the PR, start the build and the upload.
2. `test-bundle.yml`: dispatch + daily schedule, `main` only, least privilege.
3. `android.yml`: optional `preview_pr` input versions a manual build like a PR preview.
4. `pr-preview-auto.yml`: a `Find the CI run` step reads the run from the event or from `ci_run`.
5. Tests in `tools/tests/test_pr_test_bundle.py`; docs in [releasing.md](../releasing.md) and owner preferences.

## Acceptance criteria

- [x] PR selection: drafts, forks, docs-only PRs, workflow PRs and PRs with failed, running or no checks stay
  out with a reason; ready PRs go in (unit tests).
- [x] The test PR body lists bundled and left-out PRs, cannot be broken by a PR title, and carries the
  fingerprint the daily run compares (unit tests).
- [x] Dry run against the real repository on 2026-12-11 picked #374 and #375, left out #372 (checks still
  running) and #376 (draft), and merged both on `main` without conflicts.
- [x] `publish-pr-preview` accepts only a test-bundle Android run by number; cleanup still runs on a manual
  run without it (workflow tests).
- [ ] First real run after merge opens the test PR, its Android build passes and its APK appears on the
  preview release.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v`: all pass | Cloud container |
| Workflow lint | `actionlint` on the three changed workflows: no findings | Cloud container |
| Dry run | `python3 -I tools/pr_test_bundle.py --repo hoangkien1703/dual-sub-replay --dry-run` | Real PRs, pushes nothing |
| End to end | Run workflow on `main` after merge, with two or more ready PRs | Only possible after merge: both workflows run from `main` |
| Android build/device | Not applicable to this PR's own code; the bundle's run is the bundle's test | |

## Risks / edge cases

- If GitHub rejects the push because the force-push brings in `main` commits that changed workflows, the run
  fails with git's message; not seen in the dry run, which pushes nothing.
- A bundle build that takes longer than `publish-pr-preview`'s 35-minute wait gets no preview; run the
  workflow again with **force**.
- A PR that gets a new commit while the run merges is left out with "run the workflow again".

## Results

- 2026-12-11: unit tests 189/189 pass; actionlint clean; dry run as above. End-to-end run pending merge.

## Refresh when a bundled PR closes (2026-12-12)

Owner request 2026-12-12 (dualsub-replay chat): test PR #399 bundled #397 and #398 and stayed open after
both were no longer open, waiting for the next daily run. Asked whether the workflow should rebuild or close
the bundle as soon as one of its PRs is merged or closed, the owner said "Change the workflow".

- **Refresh the test bundle when a bundled PR closes** (`.github/workflows/test-bundle-refresh.yml`) runs on
  `pull_request` `closed` into `main`. If the open test PR's marker lists that PR (`#N@sha`), it starts
  **Test bundle of open PRs** on `main` with `workflow_dispatch`, the one event a `GITHUB_TOKEN` may start.
  That run rebuilds the bundle without the closed PR, or closes the test PR and deletes its branch when fewer
  than two PRs are left. The schedule and the button stay as they were.
- It checks out and runs nothing from the PR and puts no PR text into a `run:` block; the PR number comes in
  through `env` and must be digits. Permissions: `actions: write` and `pull-requests: read` only.
- No loop: the test PR itself (branch `test-bundle`) is skipped, and `test-bundle.yml` closes the test PR
  with its own token, which starts no workflow. Fork PRs are skipped (never bundled, and their token can't
  start a workflow), and so are PRs that Dependabot closes itself (its runs get a read-only token).
- Several bundled PRs merged in a row each start a run; `test-bundle.yml`'s `cancel-in-progress` keeps
  only the newest, which sees all of them closed.

Limits:

- A `pull_request` run uses the workflow file from the PR's merge commit. For a merged PR that is `main`
  with the PR in it, so it always works once this file is on `main`. For a PR closed without merging,
  GitHub uses the PR's last test merge, which may be older than this file; then nothing runs and the
  daily run closes or rebuilds the bundle as before.
- A fork PR from a first-time contributor may leave a run waiting for approval when it closes; the job
  is skipped either way.
- Merging this change does not refresh a bundle that is already open (this PR is not in it); close it
  by hand or let the daily run do it.

Validation (2026-12-12): `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passes, including
new tests that run the workflow's script against a stand-in `gh` (a bundled PR starts the run; other PRs,
a number that is only a prefix, a sha, PR text outside the marker and no open test PR do nothing; a
non-numeric PR number stops). `actionlint` reports nothing on both workflows. End-to-end: after merge, the
next time a PR in an open bundle is merged or closed.
