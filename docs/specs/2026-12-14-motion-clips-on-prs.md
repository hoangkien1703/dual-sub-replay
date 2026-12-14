# Animation clips in the UI screenshots comment

## Status

Implemented, waiting for CI and the owner's merge (workflow change). Owner pick 2026-12-14 ("okk for all") from the
ideas that keep the owner's part light ([governance plan](../project/governance-plan.md#keeping-the-owners-part-light)):
for UI and animation PRs, CI records the change so the owner can reject an obvious miss from a video before
installing anything.

## Context / problem

The **UI screenshots** comment ([spec](2026-12-11-ui-screenshots-on-prs.md)) shows still pictures. A still can't show
motion: how the ☰ menu slides, how a page rises in, how long an effect lasts. Today the owner only sees motion after
installing a preview APK, and an agent can only check it by downloading frames by hand (the holiday effect tests
already save `frames-*.webp` for that).

## Goals

- A device test can save a short clip of an animation with one call, `saveUiMotion(name, compose) { start it }`.
- After Android CI on an own-branch PR, the UI screenshots comment shows every clip that changed, or is new, as an
  animated GIF next to main's, the same way it shows changed screenshots.
- Unchanged clips stay out of the comment; clips that also differ between main's last two green runs are listed
  apart, not blamed on the PR.
- First clips: the ☰ menu opening and closing. The holiday effect frames already saved become clips too.

## Non-goals

- No screen recording of the whole test run (`adb screenrecord`): it is long, real-time (so not repeatable) and
  would make the comment heavy. Clips play on the Compose test clock, so the same code gives the same frames.
- No pass/fail gate on clips. No change to the APK, Gradle files or the device-test job.
- Fork PRs stay out, as for screenshots.

## User-visible behavior

Infrastructure only; the APK does not change. On an own-branch PR whose clips changed, the UI screenshots comment
gets an **Animations** table: name, main's GIF, this PR's GIF.

## Technical constraints / invariants

- `ui-screenshots.yml` runs main's copy after Android CI with `contents: write` and `pull-requests: write`, no secrets.
  It must keep treating the artifact as data: `tools/ui_screenshots.py` checks every frame (WebP RIFF header, size,
  plain name, contiguous numbering) before copying it, and only the copies are turned into GIFs. ffmpeg only decodes
  those images; nothing from the artifact runs.
- Frames use the existing `frames-*.webp` pattern that `collectUiEvidence` already copies into the
  `ui-evidence` folder of the `pixel2-api36-test-reports` artifact, so no Gradle change is needed.

## Proposed approach / plan

1. `UiMotion.kt` (androidTest): pause the Compose test clock, run the start lambda, then save a frame every 40 ms
   for the given length (default 640 ms), scaled to 360 px wide, as `frames-<name>.40ms-NNN.webp`.
   Without `additionalTestOutputDir` it still plays the animation, so the test behaves the same locally.
2. `NavigationRecoveryUiTest`: clips `menu-open` and `menu-close`.
3. `tools/ui_screenshots.py`: collect clips (name, frame interval, frames), compare them by their frames' SHA-256 with
   main's last green run and the run before it, copy at most 6 changed or new clips, and add them to `result.json`
   and the comment. A name without `.<N>ms` (the holiday frames) has 100 ms frames.
4. `ui-screenshots.yml`: install ffmpeg when missing, turn each copied clip into a 270 px GIF at its own frame rate,
   publish GIFs with the screenshots, and count clips when deciding whether to publish and post.
5. Docs: AGENTS.md UI conventions line; tests for the tool and workflow.

## Acceptance criteria

- [ ] `python3 -m unittest discover -s tools/tests -p 'test_ui_screenshots*.py'` passes, covering: clip collection
      (bad names, non-WebP files, gaps in numbering, too many frames are skipped with a note), clip comparison
      (changed, new, removed, unstable, unchanged), copying limits, and the comment's Animations table.
- [ ] The workflow keeps its existing guarantees (tests in `test_ui_screenshots_workflow.py`) and its scripts pass
      `bash -n`.
- [ ] This PR's own device tests pass with the two new clips saved (CI).
- [ ] After merge, the first app PR that touches the menu shows its clips (checked then; the workflow runs main's copy,
      so this PR itself can't show the new table).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Tool tests | `python3 -m unittest discover -s tools/tests -p 'test_ui_screenshots*.py' -v` | Local + PR CI |
| Device tests | `NavigationRecoveryUiTest` with the clip test | PR CI (no KVM locally) |
| GIF making | ffmpeg command run locally on generated WebP frames | Local |
| End to end | First PR after merge that changes the menu | After merge |

## Release intent

`release:skip`: no file that reaches the APK changes.

## Results

- Tool and workflow tests: `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passed locally (237 tests,
  including 8 new clip tests and 1 new workflow test).
- GIF step: the workflow's own script, run locally on 17 WebP frames made by ffmpeg, wrote a 270 x 480 GIF at
  25 frames a second (63 KB) for each side and removed the frame folders.
- ktlint 1.7.1 on `UiMotion.kt` and `NavigationRecoveryUiTest.kt`: no new findings.
- Device tests (the two menu clips): pending PR CI.
- End to end (comment with GIFs): only after merge, because `workflow_run` uses main's copy of the workflow.
