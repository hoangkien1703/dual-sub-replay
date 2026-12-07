# ⏮ / ⏭ between lines, and Listen first pause after the last play

## Status

Implemented. Waiting on the owner's pick and phone test (card posted 2026-12-07).

## Context / problem

lion737's replies on Discussion #81 (2026-12-07, under the 12-07 status reply):

- discussioncomment-20200681: with Study tools → Previous and Next buttons on the subtitle box on, the
  buttons vanish while the box says "Waiting for the next caption…". They only showed while a line
  was on screen (`content.segment != null`).
- discussioncomment-20201058: Listen first with Then replay it with subtitles plays each line without,
  then with subtitles, and then the video goes on. He wants it to stop after the play with subtitles
  and wait until he plays on.

## Goals

- ⏮ and ⏭ stay on the box between two lines: ⏮ plays the line that just ended, ⏭ the next one.
- Listen first → Then replay it with subtitles → Pause after the last play (off by default): after a
  line's last play the video pauses on that line.

## Non-goals

Declined in the same sweep (reply on #81): no action for a tap on empty box space (that tap is the
only way to the box's ⚙ and ✕), no button-spacing slider, no left/right tap zones or long-press
selection over the whole video or the area below it, no swipe-down to close, no gestures through
Touch lock.

## User-visible behavior

- Box between lines, buttons on: "Waiting for the next caption…" with ⏮ on the left and ⏭ on the
  right. Before the first line only ⏭ does something; after the last, only ⏮.
- Loading, error and no-captions states keep the box without the buttons.
- New switch under Listen first's play counts. When on, the last play of each line ends in a pause;
  play (or ⏭) goes on. Off keeps today's behavior.

## Proposed approach / plan

- `LearningOverlayContent.betweenLines` set only on the waiting status; `hasLineButtons()` decides
  the box's buttons.
- `lineBeforeTime` / `lineAfterTime` look lines up by `AppViewModel.playbackTimeMs()` when no line
  is on the box.
- `STUDY_LISTEN_PAUSE_AFTER_PREFERENCE` (`study_listen_first_pause_after`): `StudySettings`,
  reset keys, `SETTING_SPECS` (share), `SearchableSetting`, AI setting `study_listen_first_pause_after`,
  strings in all 9 interface languages. `StudyPlayback.listenAgain` returns `StudyAction.Pause` after
  the last play when on. The replay switch's description drops "and the video goes on".

## Acceptance criteria

- [x] Unit: `LearningPlayerRootTest.betweenTwoLinesTheBoxKeepsItsPreviousAndNextButtons`,
      `StudyPlaybackTest.betweenLinesTheBoxButtonsPlayTheLineJustHeardAndTheNextOne`,
      `StudyPlaybackTest.listenFirstReplayPausesAfterTheLastPlayWhenAsked`.
- [x] Existing Listen first replay tests still pass (video goes on with the switch off).
- [ ] Device (CI): `ListenPlaysAndLineButtonsUiTest` buttons-between-lines and switch screenshots.
- [ ] Owner phone test.
