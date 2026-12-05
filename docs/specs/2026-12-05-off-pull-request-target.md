# Move workflows off pull_request_target

## Status

Implemented (awaiting owner merge). Owner request 2026-12-05: the "Run failed at startup: Outside PR checks" emails keep arriving. Workflow change, so the owner OKs the merge.

## Context / problem

Since 2026-12-03 08:36Z every run triggered by `pull_request_target` ended as `startup_failure` with no jobs, and GitHub emailed the owner each time. The run page's annotation: "GitHub restricts `pull_request_target` on public repositories by default. To allow the event trigger, configure an Actions policy." GitHub's [default policy](https://docs.github.com/en/actions/reference/security/securely-using-pull_request_target#default-policy-for-pull_request_target) moved from evaluate to enforced on 2026-12-02 for public repositories without their own event policy. Nothing in the repository changed; the last successful run was 2026-12-02 14:18Z, after PR #296.

Two workflows used the event, and three things had silently stopped:

- `outside-pr-flags.yml` `dependency-review`: no advisory check on any PR (and one failure email per push).
- `outside-pr-flags.yml` `flag-risky-files`: no `needs careful review` label on fork PRs (no fork PR was opened in that time).
- `pr-preview-auto.yml` `cleanup-pr-preview` (closed PRs): previews of PRs #299 to #306 (15 files, about 450 MB) stayed on the `preview` release; one failure email per merge.

## Goals

- No workflow uses `pull_request_target`, so no more startup failures or emails, without asking the owner to loosen an Actions policy.
- The three jobs work again with the same safety rules: nothing from a PR is checked out or run with a write token.

## Non-goals

- An Actions policy that allows `pull_request_target` again (the alternative the owner can still pick; it would keep instant fork labels but re-opens the event GitHub now blocks by default).
- Changing what `pr_review_flags.py` flags.

## User-visible behavior

No app change. On GitHub:

- *Dependency review* is its own workflow on `pull_request`; it shows on every PR as before. A fork PR's run waits for the owner's approval, like the Android CI.
- *Outside PR checks* runs every 30 minutes (and by hand) instead of on each push. It labels and comments on open fork PRs as before, at most about 30 minutes after a push, which is still before the owner usually approves CI. It edits its comment only when the list changed.
- Closed PRs' preview APKs go once a day (03:23 UTC, or by hand) instead of right at close.

## Technical constraints / invariants

- Scheduled and hand-started runs use `main`'s copy of the workflow with a write token, like `pull_request_target` did, so the 2026-11-15 rules stay: only `main`'s `tools/` is checked out (`persist-credentials: false`), PR files and diffs come from the API and are read by `python3 -I`, and no PR text goes into an expression in a `run:` block (PR numbers come from the API and are checked as digits).
- The sweep only deletes the files of a PR GitHub reports as `closed`; on an API error it keeps them.
- `tools/tests/test_pr_review_flags.py` keeps the workflow-safety tests and adds one that fails if any workflow uses `pull_request_target`.

## Acceptance criteria

- [x] No `.github/workflows/*.yml` names `pull_request_target` (new unit test).
- [x] The fork-PR loop, run by hand against fork PR #253 with read-only calls, computes `risky=true` and finds its existing bot comment identical (no edit).
- [x] The sweep, run by hand read-only, would delete exactly the 15 files of closed PRs #299 to #306 and keep open PR #307's.
- [ ] After merge: a hand-started *Automatic PR preview APK* run removes those 15 files; the next PR shows *Dependency review* passing and no *Outside PR checks* startup failure.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passes | Cloud container |
| Workflow lint | `actionlint` (with shellcheck) clean on the three changed workflows | Cloud container |
| Live | After merge, dispatch both workflows on `main`; check their logs | GitHub Actions |
