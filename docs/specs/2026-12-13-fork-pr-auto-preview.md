# Auto-publish preview APKs for fork pull requests

## Status

Owner decision 2026-12-13, after PR #405 built a preview APK artifact but did not upload it to
the `preview` release because the `publish-preview` label was missing. Supersedes the
`publish-preview` label requirement from
[2026-11-18 security review fixes](archive/2026-11-18-security-review-fixes.md) while keeping package and
signing-key isolation intact.

## Context / problem

`pr-preview-auto.yml` skipped uploading fork PR preview APKs unless the owner added the
`publish-preview` label and re-ran Android CI. Because the repository requires the owner's manual
approval before fork PR workflows run (and the owner has agents review fork PRs first), requiring
a second label-and-rerun cycle added friction without adding a separate review step.

## Goals

- Publish `DualSub-Replay-PR<N>-build<run>-preview.apk` to the rolling `preview` release for every
  PR with app changes—including fork PRs—once its Android CI run passes (`verify-build` /
  `completed` success), with no `publish-preview` label required.
- Keep fork PR security isolation unchanged: fork PRs still build `com.kienhoang.dualsubreplay.forkpreview`
  and keep the CI runner's throwaway debug key (never re-signed with `PREVIEW_KEYSTORE_*`), and
  never run fork PR code in `publish-pr-preview`.
- Skip `.patch` generation for fork PRs (each fork CI run uses a new throwaway key and
  `.forkpreview` has no self-update channel, so binary patches cannot apply).
- Record this rule in `AGENTS.md`, `docs/agents/owner-preferences.md`, and `docs/releasing.md` so
  all agents know fork PRs auto-publish previews once CI is approved and passes.

## Non-goals

- Do not sign fork PR APKs with the `preview` environment signing key.
- Do not change the `.forkpreview` package name or allow fork previews to overwrite `.preview` or
  official release installs.
- Do not change `environment: preview` branch restrictions or `cleanup-pr-preview`.

## Proposed approach / plan

1. In `.github/workflows/pr-preview-auto.yml`:
   - Remove the `publish-preview` label check for fork PRs in `Verify the source PR is still open at the built commit`, keeping `fork=true`.
   - Pass `FORK` into `Package the versioned PR preview APK` and skip `.patch` creation when `FORK == "true"`.
2. In `tools/tests/test_pr_preview_workflow.py`:
   - Add regression tests checking that fork PRs publish without a `publish-preview` label, keep
     `com.kienhoang.dualsubreplay.forkpreview` and their throwaway key (never signed with
     `PREVIEW_KEYSTORE_*`), and skip patch creation.
3. Update `docs/releasing.md`, `docs/agents/owner-preferences.md`, and `AGENTS.md` to match the
   new rule and note the owner's security assumption (keep GitHub's fork-workflow approval set to
   require approval for all outside collaborators).

## Acceptance criteria

- `pr-preview-auto.yml` has no `publish-preview` label gate on fork PRs.
- Fork PRs still verify package `com.kienhoang.dualsubreplay.forkpreview` and exit before reading
  `PREVIEW_KEYSTORE_*`.
- Fork PRs skip `.patch` generation while own-branch PRs still build `.patch` assets.
- All Python workflow and release tests pass (`python3 -m unittest discover -s tools/tests -p 'test_*.py' -v`),
  including bash syntax validation of every `run:` block.
- `AGENTS.md`, `docs/agents/owner-preferences.md`, and `docs/releasing.md` state the updated rule.

## Risks and release intent

- **Risk:** If GitHub's fork-workflow approval setting is ever loosened from *all outside collaborators*
  to *first-time contributors only*, a returning contributor's fork PR could run CI and publish a
  `.forkpreview` APK to the rolling `preview` release before owner review. Keep the GitHub Actions
  setting on *Require approval for all outside collaborators*, and keep fork APKs isolated on
  `.forkpreview` with throwaway keys.
- **Release intent:** `release:skip` (only workflow, tests, and docs change; no APK file changes).
  Workflow/CI PRs are always merged by the owner (`docs/agents/owner-preferences.md`).

## Validation

- Local: `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` and YAML parse check.
- CI: `verify-build` and `managed-device-tests` on the PR's final head.
- Live end-to-end: `pr-preview-auto.yml` runs from `main`, so live upload is verified on the first
  fork PR with app changes after this PR merges.
