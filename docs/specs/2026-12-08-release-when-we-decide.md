# Release only when we decide

## Status

Implemented. Owner request 2026-12-08: "we still release the review apk when the app changes so i can test it on
real phone, but only release new official version when we decide it is a good time to do (you can suggest to
release yourself)". The owner OKed merging this PR once checks pass.

## Context / problem

Every owner merge of an APK-changing PR published an official release. On 2026-12-07 alone that was six releases
(v1.9.52 to v1.9.57). Each one sends every installed app an update banner, makes patches from the last 15 releases,
and adds noise to the releases page, while most of those changes had already been tested from the PR preview APK.

## Goals

- PR preview APKs stay exactly as before.
- Merging into `main` publishes nothing.
- One running list of what is merged but not released, with the `Thanks:` credits.
- An official release when the owner says so, or when an agent suggests it and the owner agrees. Crash and
  security fixes can go out at once.
- Keep every existing release safeguard (owner-only, green PR CI, signing checks, reservations, rollback guard).

## Non-goals

- Release branches or cherry-picked hotfixes: a hotfix ships `main` as it is.
- Changing Google Play uploads (still only when the owner asks) or PR preview publishing.
- A scheduled release: the owner decides, agents suggest.

## User-visible behavior

Users get fewer, bigger updates. Release notes list every PR since the previous release, app changes first.

## Technical constraints / invariants

- Only `hoangkien1703` can start a release (`GITHUB_TRIGGERING_ACTOR`); the `release` environment stays main-only.
- Every first-parent commit since the latest `vX.Y.Z` tag must come from a PR merged by `hoangkien1703`, and the
  latest Android CI run on each PR's final head must pass (`verify_ci`, unchanged).
- Versions and `versionCode`s still only go up; drafts still reserve them; a re-run resumes the same draft.

## Proposed approach / plan

1. `release-on-main.yml` ("Release app") runs only on `workflow_dispatch` on `main`, with a `version` input
   (`patch` default, `minor`, `major`, or exact `X.Y.Z`). PR labels no longer choose a version.
2. `automatic_release.py prepare` releases `GITHUB_SHA` (main when started): collects the PRs merged since the
   latest tag (`git rev-list --first-parent`), checks each, refuses when nothing or only `release:skip` PRs are new,
   joins their `Thanks:` lines, and marks the release as a security release if any PR has `security:critical`.
3. `next-release-notes.yml` runs `automatic_release.py next-notes` on every push to `main` and after each release.
   It keeps one draft release, tag `next-release`, "Next release vX.Y.Z (not published)", listing what waits, or
   removes it when nothing does. It has no automation marker, so it never counts as a reservation.
4. `.github/release.yml` groups generated release notes into app changes and website/docs/tools.
5. `pages.yml` follows the renamed workflow. AGENTS.md, owner preferences, releasing.md, the spec README, the PR
   template and CONTRIBUTING describe the new flow.

Considered and rejected: keeping per-merge releases but marking PRs `release:skip` by default. It would keep the
version choice on PRs, but a release would still need a PR merge, and credits from earlier PRs would be lost.

## Acceptance criteria

- [x] A push to `main` starts no release build.
- [x] A hand run releases everything merged since the last release, only for the owner, only with green PR CI.
- [x] The next-release draft is created, updated, and removed after a release; it never counts as a release.
- [x] Release-automation unit tests cover the above.

## Validation plan

- `python3 -m unittest discover -s tools/tests -p 'test_*.py'`.
- Read-only run of `unreleased`, `next_notes_body` and `verify_ci` against the live repository.
- After merge: the merge's **Next release notes** run creates the draft; the first real release is the first
  end-to-end check of `prepare` (a failed run publishes nothing and can be re-run).

## Risks / edge cases

- A hotfix ships whatever else is on `main`. That is fine while merged PRs are preview-tested; if something
  half-done is merged, fix or revert it before releasing.
- A PR whose CI run is gone or red blocks the whole release, with its number in the error.
- A failed release followed by more merges reserves a new version; the failed draft keeps its number.

## Release intent

`release:skip`: workflows, tools and docs only; the APK cannot change.

## Implementation result

As planned.

## Validation result

- Unit tests: pass (all `tools/tests`).
- Live read-only check on 2026-12-08: latest tag v1.9.58, one PR waiting (#339, `release:skip`), predicted next
  version 1.9.59, #339's final-head CI accepted by `verify_ci`.
