# Previous line on the subtitle box, play on after the word bar, Saved words keeps its place

## Status

Implemented. Owner pick on the decision card, 2026-12-06 ("List fix + Previous + resume"), from lion737's
Discussion #81 / #259 comments of 2026-12-04/05 and rim3l's Discussion #313. Unit tests pass locally; UI tests and
screenshots come from PR CI; phone checks are open.

## Context / problem

1. **Previous instead of Replay.** v1.9.39 added Study tools → Replay and Next buttons on the subtitle box (↻ / ▶).
   lion737, who asked for them, changed the request: ◀ Previous line on the left instead of ↻ Replay, ▶ Next kept,
   both bigger.
2. **Play on after the word bar.** Tapping a word pauses the video (so the line stays put). A tap outside the lines
   closes the word tap bar (`clearPhraseSelectionOnTapElsewhere`), but the video stays paused, so the learner has to
   find YouTube's play button every time. lion737 wants it to play on from the same spot, in normal view and
   fullscreen, with the subtitles kept.
3. **Saved words loses its place.** With a long list, opening a word far down and going back put the list at the
   top: the `LazyColumn` leaves composition while a word is open, and its scroll state went with it.

Asked, not done: sending a word to Anki automatically after N misses in Practice (owner pick: declined; Anki keeps
its own schedule, and the word card's Anki button already sends the word, meaning, sentence and its sound).

## Goals

- Study tools → **Previous and Next buttons on the subtitle box** (same preference `overlay_line_buttons`, still off
  by default): ⏮ before the line plays the line that starts before the shown one (`lineBefore`, by time, like
  `lineAfter`); ⏭ after it plays the next line. Buttons 44 dp with 30 dp icons (were 36 / 22).
- Closing the word tap bar (a tap elsewhere, or its ✕) plays the video on **only when the selection's first word
  paused a playing video**. Already paused: it stays paused. A word in another line while the bar is open keeps that
  first answer. Playing the video while the bar is open closes it as before, with nothing left to resume.
- Saved words: opening a word and going back shows the list where it was. One scroll position per deck and video
  filter, kept while the Saved words window is open.

## Non-goals

- A setting for the play-on behavior: it only undoes the pause the word tap itself made.
- Remembering the list position after the Saved words window closes.

## Plan

- `CaptionPresentation.kt`: `lineBefore`. `LearningPlayerRoot.kt`: `OverlayLineButtons.onPrevious`, SkipPrevious /
  SkipNext icons, bigger buttons; strings renamed in all 9 interface languages (`study_overlay_previous_line`).
- `PhraseSelection.kt`: `PhraseActions.play` / `isPlaying`; `PhraseSelectionController` remembers whether its first
  select paused a playing video and `dismiss()` plays on; the tap-elsewhere modifier and the bar's ✕ call `dismiss()`.
  `YouTubeWebController.play()` runs `webPlayScript()` (the page's loaded video, same host check as pause).
- `SavedWordsScreen.kt`: `LazyListState` held above the dialog, per (deck, video filter).

## Acceptance criteria

1. With the setting on, the box shows ⏮ before the line and ⏭ after it; ⏮ plays the line before, ⏭ the line after.
2. A word tapped while the video plays, then a tap elsewhere (or ✕): the bar closes, the subtitles stay, the video
   plays on from where it paused. The same with the video paused first: it stays paused.
3. Saved words with 40 words: scroll to the 31st, open it, Back: the 31st word is on screen.

## Validation

- Unit: `StudyPlaybackTest.theBoxPreviousButtonPlaysTheLineStartingBeforeTheShownOne`,
  `PhraseSelectionTest.closingASelectionPlaysOnOnlyWhenItPausedAPlayingVideo`, `ShortsOverlayTest` (new button room).
- Device (PR CI): `ListenPlaysAndLineButtonsUiTest.theBoxShowsPreviousBeforeTheLineAndNextAfterIt` (screenshot),
  `SavedWordsScreenTest.closingAWordComesBackToItsPlaceInTheList` (screenshot).
- Open: phone check on live YouTube (play on after the bar, in fullscreen too).
