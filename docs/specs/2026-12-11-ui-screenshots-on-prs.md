# UI screenshots on PRs, and a test with every bug fix

## Status

Implemented. The owner agreed in chat on 2026-12-11 ("ok do both of that"): add automated tests for what broke,
add one with every bug fix from now on, show UI changes as before/after pictures on PRs, and have the agent look
at those pictures itself and fix what is wrong ("you will look yourself and fix if something wrong"). The
workflow change is the owner's to merge. The "test bundle" workflow (one PR and one preview APK for many open
PRs) is separate work.

## Context / problem

The app already has many tests: about 230 unit test files and 75 device test files, which save about 250
screenshots with `saveUiEvidence`. Today's bugs already came with their own tests in their PRs (the side menu
title on one line in #372, inbox Trash and Undo in #375). What is missing is seeing the pictures: they sit inside
a 25 MB CI artifact, so nobody looks at them unless they download it. The status bar clock also changes every
picture, so there is no way to tell which screens a PR really changed.

## Goals

- Every own-branch PR whose device tests changed a screenshot gets one comment with main's picture and the PR's
  picture side by side, updated in place on every new push.
- Unchanged screens give identical pictures, so the comment lists only real changes.
- Pictures that differ between two runs of the same main code (an animation caught mid-way) are listed apart,
  not blamed on the PR.
- Agents can open the pictures from their sessions, check them, and fix problems before the owner sees the PR.
- AGENTS.md says every bug fix adds a test that fails without the fix.

## Non-goals

- No new screenshot library (Paparazzi, Roborazzi): unit tests stay plain JUnit4 without Robolectric
  (AGENTS.md), and the existing device tests already render the real screens on an emulator.
- No pass/fail gate on pictures: a changed picture is information, not a failure.
- No coverage target.
- Fork PRs: their pictures come from code nobody has read yet, so they are not published.

## User-visible behavior

Infrastructure only; the APK does not change. On a PR that changes a screen, a **UI screenshots** comment
appears after Android CI with a table of changed screenshots (main | this PR), new screenshots, and lists of
pictures not shown. When a later push makes every screen match main again, the comment says so.

## Technical constraints / invariants

- `workflow_run` runs main's copy of the workflow with a write token; it treats the artifact as data only.
  `tools/ui_screenshots.py` accepts only PNG files with a plain name under `ui-evidence/`, at most 8 MB and
  4096 px a side, and runs nothing from the artifact.
- No secrets and no environment. The token can write contents (the `ui-screenshots` branch only) and PR comments.
- The `ui-screenshots` branch is rewritten as one commit each run (`--force-with-lease`, retried when another
  PR's run pushed first), keeps one folder per open PR, and drops closed PRs. Pushes with the workflow token start
  no other workflow.
- `android.yml` is unchanged.

## Proposed approach / plan

1. `saveUiEvidence` puts the emulator status bar in demo mode once per test process (12:00 clock, full battery
   and Wi-Fi, no notification icons).
2. `tools/ui_screenshots.py compare` sorts screenshots by file hash into changed, new, removed and unstable
   (also different between main's last two green runs), and copies up to 24 pictures. `comment` writes the
   Markdown, starting with `<!-- ui-screenshots -->`.
3. `.github/workflows/ui-screenshots.yml` runs after "Android build and releases" on own-branch PRs that are
   still open at the tested commit, downloads the PR's and main's `pixel2-api36-test-reports`, publishes the
   pictures and posts or updates the comment. No comment is posted when nothing changed and none exists yet.
4. AGENTS.md: a test with every bug fix; unique screenshot names; agents check the comment's pictures before
   handover. Owner preferences and tech-stack.md point to the comment.

## Acceptance criteria

- [x] `tools/tests/test_ui_screenshots.py`: sorting, file checks, picture limit, comment text.
- [x] `tools/tests/test_ui_screenshots_workflow.py`: triggers, permissions, no secrets, nothing run from the
      artifact, lease-protected pushes, comment updated in place, bash syntax.
- [x] The branch update script keeps open PRs' folders, replaces this PR's, drops closed PRs and refuses to
      overwrite a newer branch (checked locally against a bare repository).
- [ ] Device tests still pass with demo mode on (this PR's CI).
- [ ] First UI PR after merge: unchanged screens hash equal to main; the comment shows only the PR's screens.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passes | Local and PR CI |
| Android lint/build | `compileDebugAndroidTestKotlin` and `formatCheck` | PR CI |
| Managed-device/emulator | All shards pass with demo mode | PR CI |
| Documentation/process | AGENTS.md, owner preferences, tech-stack.md updated | This PR |
| Live workflow | Runs only from main (`workflow_run`), so it is first seen on the next PR after merge | After merge |

## Risks / edge cases

- If the emulator image ignores demo mode, the live clock makes every picture differ; they then also differ
  between main's two runs and land in the "unstable" list instead of the table, so the comment stays readable.
- A UI change merged into main between main's last two runs makes that screen look "unstable" until the next
  main run.
- The PR run tests the PR merged into the current main, so comparing with main's last green run is fair; a main
  run still in progress is not used.

## Later changes

- 2026-12-14: pictures that differ by a few color levels count as the same, and `saveUiEvidence`
  waits for the screen to settle ([spec](2026-12-14-stable-ui-screenshots.md)).

## Results

- Python tool and workflow tests pass locally (19 tests). Device tests and the workflow's first real run are
  pending, listed above.
