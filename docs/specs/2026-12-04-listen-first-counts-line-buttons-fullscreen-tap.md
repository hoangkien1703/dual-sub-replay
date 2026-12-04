# Listen first play counts, Replay/Next on the subtitle box, tap outside in fullscreen, Listening practice dots on the box

## Status

Implemented. lion737's Discussion #81 requests of 2026-12-03/04 (recommended option on the owner's decision card,
2026-12-04). Unit tests pass locally; UI tests and screenshots come from PR CI; phone checks are open.

## Context / problem

1. **Two-step listening with counts.** v1.9.38 added Listen first → Then replay it with subtitles: one play without
   subtitles, one with. lion737 wants both counts adjustable ("3 × without, then 1 × with"), with 0 to skip a step.
2. **Replay and Next beside the line.** lion737 watches with the box on the video and wants ↻ before the line (play it
   again) and ▶ after it (play the next line) without reaching for YouTube's controls.
3. **Tap outside closes the word bar.** A tap outside the subtitle lines already clears the selection
   (`clearPhraseSelectionOnTapElsewhere`, 2026-10-27), but fullscreen is a `Dialog` window of its own, so a tap on the
   video there never reached it and the bar stayed until its X.
4. **Listening practice dots on the box (owner report, 2026-12-04).** With both Original and Translation off while
   playing, the panel shows each line as tappable dots, but the box over the video and fullscreen showed nothing (the
   bubble), so there was no way to show the line without pausing.

Also asked, not done here: show only the current line (already the Scroll-friendly overlay), Netflix (Netflix plays
only in its own app on Android phones), a list of "as many steps as you want" (too much setup for a small gain).

## Goals

- Study tools → Listen first → Then replay it with subtitles: two counts under the switch, **Without subtitles** 1–10
  and **With subtitles** 0–10, both 1 by default (the v1.9.38 behavior). Each line plays hidden that many times, then
  shown that many times, then the video goes on. With subtitles 0 never shows them and still goes on.
- Study tools → **Replay and Next buttons on the subtitle box**, off by default (owner rule: settings over extra
  on-screen buttons). ↻ plays the shown line again from its start; ▶ plays the line after it. Both only while the box
  shows a line.
- In fullscreen, a tap anywhere outside the subtitle lines closes the word tap bar, as it does outside fullscreen.
- Listening practice on the box and in fullscreen: while the video plays, the line shows as dots like the panel's
  rows; a tap shows it (lines set to Never stay hidden). Paused, the box keeps Only when paused. The shown lines are
  the same set as the panel's, so a line shown in one place shows in the other.

## Non-goals

- A free list of steps (without, with, without…). Two counts cover lion737's three examples that make sense.
- Buttons on the transcript panel: tapping a line there already replays it.

## Technical constraints / invariants

- New settings follow the settings rules: `SETTING_SPECS` (shared), `SearchableSetting` for the switch, AI assistant
  get/set, strings in all 9 languages. Defaults keep today's behavior.
- Study playback stays in `StudyPlaybackDriver`; the buttons seek through the same `replayFrom` as a tapped line, so
  play modes treat them as the learner's own seek.

## Proposed approach / plan

- `StudyPlaybackDriver.listenAgain` counts ended plays of the line: under hidden + shown it plays the line again (shown
  once the count reaches hidden); at the total it returns nothing so the video goes on.
- `LearningSubtitleOverlay(lineButtons = OverlayLineButtons(...))` draws ↻ before and ▶ after the text column;
  `LearningPlayerRoot` passes it for both the box over the video and fullscreen. `lineAfter` finds the next line by
  time, since the lines are a window around the playing time.
- `YouTubeBrowserScreen`'s fullscreen `Dialog` box gets `clearPhraseSelectionOnTapElsewhere`.
- `learningOverlayContent(state, strings, listening)` returns a `HiddenOverlayLine` (dots + reveal) instead of the texts
  while `listeningInPanel()` and neither line shows; `ListeningPracticeState` moves from the study runner up to
  `LearningPlayerRoot`, which draws the box, and is provided to the panel from there.

## Acceptance criteria

- [x] 3 without + 1 with: three hidden plays, one shown, then the next line starts hidden (`StudyPlaybackTest`).
- [x] 2 without + 0 with: two hidden plays, never shown, no pause, the video goes on (`StudyPlaybackTest`).
- [x] Stored counts outside their ranges read back as 1 (`StudyPlaybackTest`); AI choice lists match the ranges
      (`AiAssistantActionsTest`).
- [x] ▶ finds the line after the shown one in an unordered window, and none after the last (`StudyPlaybackTest`).
- [ ] The two counts show under the switch, step within their ranges and save (`ListenPlaysAndLineButtonsUiTest`, PR CI).
- [ ] ↻ and ▶ show beside the line and call their actions (`ListenPlaysAndLineButtonsUiTest`, PR CI).
- [ ] Fullscreen: a tap on the video closes the tap bar, subtitles stay (owner's phone or emulator).
- [x] Both lines off and playing: the box has dots, not the bubble; a tap shows both lines, a Never line stays hidden;
      paused and Listen first keep their rules (`LearningPlayerRootTest`).
- [ ] The box draws the dots and a tap on them reveals (`ListenPlaysAndLineButtonsUiTest`, PR CI).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` for StudyPlayback, AiAssistantActions, SettingsSearch, BackupSharing, assistant tests | Cloud container |
| Android lint/build | `formatCheck`, `complexityCheck`; full build in PR CI | PR CI |
| Managed-device/emulator | `ListenPlaysAndLineButtonsUiTest` with screenshots | PR CI |
| Physical-device/manual | Listen first 3+1 on a real video; ↻/▶ in portrait box and fullscreen; tap outside in fullscreen | Owner's phone |
| Live YouTube | Not run in the cloud | Owner's phone |

## Risks / edge cases

- ▶ on the last line of the window does nothing until the window slides; the box hides both buttons between lines.
- A tap on the video in fullscreen also shows YouTube's controls, as before; only the bar closes in addition.

## Release intent

`release:patch` (owner rule: patch releases only). The APK changes.

## Implementation result

As planned. Thanks: @lion737 (requests 1 to 3); item 4 is the owner's report.

## Validation result

- Passed locally: `formatCheck`, `complexityCheck` (the baselined `LearningSubtitleOverlay` signature gained
  `lineButtons`), `compileDebugAndroidTestKotlin`, and `testDebugUnitTest` for StudyPlaybackTest,
  AiAssistantActionsTest, SettingsSearchTest, BackupSharingTest, AiAssistantPromptTest, PlayBuildTest and the
  assistant tests.
- Item 4: `formatCheck`, `complexityCheck`, `compileDebugAndroidTestKotlin` and the full `testDebugUnitTest` passed.
- Not run here: `lintDebug`, device tests and screenshots (PR CI), phone checks.
