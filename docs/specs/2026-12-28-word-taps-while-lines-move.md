# Word taps that open nothing while the lines move

## Status

Implemented

## Context & goals

- Problem / trigger: a user reports that a tapped word's popup sometimes doesn't come at once. The popup itself
  doesn't wait for anything: it opens with "Translating…" and fills in later. Reading the path from tap to popup
  found three ways a tap, or the popup it opened, gets lost while the video plays, so the learner taps again:
  1. **The transcript is scrolling to the playing line.** A scrolling Compose list takes each press for itself (to stop
     under the finger), so the word never sees it. With the playing line kept in the middle that is about 0.3 s at
     every line; otherwise at each page turn.
  2. **The line in the box on the video changes** while the finger is down, or in the moment between the tap and the
     video's pause. The new text dropped the tap or closed the popup.
  3. **A word tapped right after play.** The page's "playing" report arrives after the tap and closed the new popup.
- Goals: a tap on a word opens the popup every time, at once.
- Non-goals: the translation's own speed; taps on the space between words (still a tap on the line, as before).

## User-visible behavior & invariants

- Before / after: no new control or text. Taps that opened nothing now open the popup.
- A tap that stops the learner's own fling still only stops it.
- The box goes on with the video as soon as the popup closes or the finger lifts. A seek or another video is never
  held back.
- Playing the video still closes the popup.

## Plan

1. `ui/TappedLine.kt`: `FollowScroll` marks scrolls that follow the video, and `tapsDuringFollowScroll` counts a tap the
   list took during one.
2. `TappedLineHold` / `heldCursor` keep the box's line (its neighbours only) while it is touched or selected.
3. `PhraseSelectionController.videoPlays` waits up to 1 s for the pause a fresh tap asked for before closing.

## Acceptance criteria

- [ ] A tap while the list follows the video selects the word; a tap during the learner's own scroll doesn't.
- [ ] The popup stays when the next line starts before the pause, and a line change under the finger keeps the tap.
- [ ] A seek, another video and pressing play behave as before.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit | `TappedLineTest`, `PhraseSelectionTest` | CI |
| Device | `TappedLineUiTest`, `PhraseSelectionUiTest`, `SubtitleUiTest` | CI emulator |
| Manual / live YouTube | Tap words quickly while the video plays: in the box, and in the transcript with the playing line in the middle | Owner's phone |

## Release intent

`release:patch`: changes the app.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: unit and device tests run in the PR's CI; live YouTube on a phone not run yet.
