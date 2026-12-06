# Clear PR preview APKs automatically on merge

## Status

Implemented (awaiting PR CI and owner merge). Owner request 2026-12-06: "the review apks don't automatically cleared after the PRs are merge. can you fix it?". Workflow change — owner reviews and manually merges.

## Context / problem

In PR #308 ([2026-12-05-off-pull-request-target.md](2026-12-05-off-pull-request-target.md)), `pr-preview-auto.yml`'s `cleanup-pr-preview` job moved off `pull_request_target` (which GitHub began blocking on public repositories on 2026-12-02) to a once-a-day `schedule` (`cron: "23 3 * * *"`) plus `workflow_dispatch`.

In practice, that daily schedule leaves merged PRs' preview APKs and `.patch` files on the rolling `preview` release for up to ~24 hours—compounded by GitHub Actions cron lag (both the 2026-12-05 and 2026-12-06 runs for `03:23 UTC` actually started at `12:15 UTC`, nearly 9 hours late). On 2026-12-06, merged PRs #321–#325 (9 files, ~157 MB) remained on the `preview` release after merging.

## Goals

- Remove merged PRs' preview APKs and `.patch` files from the `preview` release immediately after any PR (own-branch or fork) merges into `main`.
- Keep sweeping PRs closed without merging via the daily `schedule` and manual `workflow_dispatch`, and eliminate races between back-to-back merges or a late preview upload.
- Keep `pr-preview-auto.yml` strictly running from `main` without `pull_request_target`.

## Non-goals

- Re-enabling `pull_request_target` or adding a `pull_request` trigger to `pr-preview-auto.yml` (which would run PR branch copies of the workflow and prompt for approval on fork PR closes).
- Changing how preview APKs are built, signed, or named.

## User-visible behavior

No app change. On GitHub:

- Merging any PR into `main` triggers `cleanup-pr-preview` immediately on `push` to `main`, deleting preview `.apk` and `.patch` assets for all closed PRs on the `preview` release.
- PRs closed without merging are cleaned up on the next merge to `main`, by the daily scheduled sweep (`23 3 * * *`), or by manual `workflow_dispatch`.
- If a PR is merged while `publish-pr-preview` is still packaging/signing its APK, the upload step re-checks PR state before uploading and skips the stale upload.

## Technical constraints / invariants

- [Releases](../project/areas/releases.md) and [docs/releasing.md](../releasing.md): `environment: preview` stays exclusive to `publish-pr-preview` on `workflow_run` (never given to `cleanup-pr-preview` or a Gradle step).
- `AGENTS.md` / `NoPullRequestTargetTests`: no workflow uses `pull_request_target`.
- `push` to `main` always executes `main`'s copy of `.github/workflows/pr-preview-auto.yml` with a write token (`contents: write`), never PR code; `cleanup-pr-preview` checks out no repository code and deletes only assets whose PR GitHub reports as `closed`.
- `pr-preview-auto.yml` runs from `main`, so the new `push` trigger takes effect when this PR merges into `main`.

## Proposed approach / plan

1. Update `.github/workflows/pr-preview-auto.yml`:
   - Add `push: branches: [main]` to `on:`.
   - Include `github.event_name == 'push'` in `cleanup-pr-preview`'s `if:` condition.
   - Change workflow `concurrency.group` from `pr-preview-${{ github.event.workflow_run.id || github.event.pull_request.number || github.run_id }}` to `pr-preview-${{ github.event.workflow_run.id || 'cleanup' }}` (`cancel-in-progress: false`) so back-to-back merges or overlapping schedule/dispatch runs serialize instead of racing on `gh release delete-asset` (404).
   - Re-check `gh api "repos/${GH_REPO}/pulls/${PR_NUMBER}" --jq '.state'` right before uploading in `publish-pr-preview` so a PR merged mid-packaging does not upload an orphaned preview.
2. Add unit tests in `tools/tests/test_pr_preview_workflow.py` covering the workflow triggers, job guards, concurrency group, `preview` environment isolation, commit-pinned actions, cleanup asset regex, and shell syntax (`bash -n`).
3. Update `docs/releasing.md` to match the merge + daily-sweep cleanup behavior.

## Acceptance criteria

- [x] `.github/workflows/pr-preview-auto.yml` triggers `cleanup-pr-preview` on `push` to `main` as well as `schedule` and `workflow_dispatch`, without `pull_request_target` or `pull_request`.
- [x] `publish-pr-preview` still runs only on `workflow_run`, keeps `environment: preview` exclusive to itself, and skips upload if the PR closed while packaging.
- [x] Cleanup runs share one non-cancelling concurrency group (`pr-preview-cleanup`) so concurrent merges cannot race on deleting the same asset.
- [x] `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes, including new tests in `tools/tests/test_pr_preview_workflow.py` and existing `NoPullRequestTargetTests`.
- [x] Workflow YAML parses cleanly and every `run:` block passes `bash -n`.
- [ ] After merge to `main`: the `push` to `main` automatically runs `cleanup-pr-preview` and clears existing closed PR previews (PRs #321–#325 and this PR's preview).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes (including new workflow checks and `bash -n` on embedded scripts) | Local VM and Android PR CI |
| Workflow YAML & shell check | Parse `.github/workflows/pr-preview-auto.yml` and validate every `run:` script with `bash -n` | Local VM |
| Live GitHub Actions | After owner merges to `main`, confirm *Automatic PR preview APK* runs `cleanup-pr-preview` on `push` and deletes closed PR assets from `preview` release | GitHub Actions on `main` (post-merge; `pr-preview-auto.yml` runs from `main`) |
| Android lint/build & managed-device | Not applicable to workflow/test/doc logic, but PR CI runs full `verify-build` and `managed-device-tests` automatically | GitHub Actions PR CI |

## Risks / edge cases

- **Back-to-back merges**: Two merges seconds apart would race on `gh release delete-asset` (404) if cleanup used `github.run_id`. Grouping all cleanup events under `pr-preview-cleanup` with `cancel-in-progress: false` serializes them (and collapses 3+ queued runs into the latest sweep, which checks all closed PRs anyway).
- **PR merged while `publish-pr-preview` is packaging (~30 s)**: Re-checking PR state right before `gh release upload` avoids re-uploading an asset after `cleanup-pr-preview` already ran; the daily `schedule` sweep remains as a safety net.
- **Direct push / non-PR push to `main`**: Runs a fast (<10 s) read-only check of the `preview` release assets and exits cleanly with `Removed 0 preview file(s) of closed PRs.`
- **Fork repository pushes to `main`**: `gh release view preview ... || true` returns empty when no `preview` release exists, so `cleanup-pr-preview` exits 0 harmlessly.

## Release intent

`release:skip` — per standing owner decision (2026-10-28, `AGENTS.md`), no file affecting the shipped APK changes (only `.github/workflows/pr-preview-auto.yml`, `tools/tests/`, and `docs/`). No official release is published when merged.

## Implementation result

Implemented as planned with no deviations:
- `.github/workflows/pr-preview-auto.yml`: added `push: branches: [main]` trigger, included `github.event_name == 'push'` in `cleanup-pr-preview`'s `if:` guard, serialized cleanup runs under `pr-preview-cleanup` (`cancel-in-progress: false`), and re-checked PR `state == "open"` right before uploading in `publish-pr-preview`.
- `tools/tests/test_pr_preview_workflow.py`: added 8 unit tests verifying triggers, job guards, `preview` environment isolation, concurrency, late-upload guard, commit-pinned actions, cleanup asset regex, and `bash -n` syntax on all embedded `run:` blocks.
- `docs/releasing.md`: documented immediate cleanup on merge to `main` plus daily sweep / manual dispatch for unmerged closes.

## Validation result

- **Unit tests (passed):** `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` — 124 tests passed (including 8 new tests in `tools/tests/test_pr_preview_workflow.py` and `NoPullRequestTargetTests`).
- **Workflow YAML parse (passed):** `/usr/bin/python3 -c "import yaml; yaml.safe_load(open('.github/workflows/pr-preview-auto.yml'))"` succeeded with triggers `['workflow_run', 'push', 'schedule', 'workflow_dispatch']` and jobs `['publish-pr-preview', 'cleanup-pr-preview']`.
- **Shell syntax (passed):** all `run: |` blocks in `.github/workflows/pr-preview-auto.yml` passed `bash -n` (verified by `test_all_run_scripts_pass_bash_syntax_check_without_inline_expressions`).
- **Read-only cleanup dry run against live `preview` release (passed):** verified the exact `cleanup-pr-preview` loop identifies all 9 stale assets from merged PRs #321–#325 as `closed` and would delete them.
- **Live post-merge run (pending owner merge):** `pr-preview-auto.yml` runs from `main`, so the new `push` trigger will run for the first time when this PR is merged into `main`.
- **Android lint/build & managed-device:** not applicable to workflow/test/doc edits locally; full Android PR CI (`verify-build` and `managed-device-tests`) runs on the PR.

