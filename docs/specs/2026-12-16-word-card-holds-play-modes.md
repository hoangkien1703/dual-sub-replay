# A word card holds the play modes

## Status

Implemented

## Context & goals

- Problem / trigger: 25kiuo (#81, 2026-12-15): tapping a word opens its card and stops the sentence, but three or four times in ten the card shows, the video plays on to the next sentence, and the card closes. Playing the video again closes the tap bar (`BindPhraseActions`), and the play modes start playback from timers and ticks that knew nothing of the card: Shadowing's turn ends after `shadowingWaitMs`, Pause between repeats plays again after its wait, and a Repeat or Listen first replay could come from a tick read just before the card's pause took hold. A word tapped during one of those pauses kept its card only until the wait ran out.
- Goals: while a selection shows, the play modes start no playback; their wait goes on once the card closes.
- Non-goals: playing by hand (YouTube's controls, Done, a tapped line) still plays and closes the card. No new setting.

## User-visible behavior & invariants

- Before: a card opened during Shadowing's turn or a pause between repeats closed when the wait ran out. After: the video stays paused while the card shows and plays on about 0.3 s after it closes.
- Invariants (`docs/project/areas/study-tools-and-anki.md`): a seek, a tapped line or playing by hand still calls off a waiting play mode; the card still closes when the video plays.

## Plan

1. `YouTubeWebController.playModesHeld`, set by `PhraseSelectionController` through `PhraseActions.holdPlayModes` when a selection opens or closes, and cleared when the player screen leaves.
2. `StudyPlaybackRunner` runs Shadowing's end and Pause between repeats' replay through `whenPlayModesFree`, which checks again every 300 ms while the card is open; `StudyAction.PlayFrom` is dropped while held.
3. The runner takes an optional scheduler so the timers can be tested.

## Acceptance criteria

- [x] A Shadowing turn whose wait runs out with the card open does not play, and plays once the card closes (`StudyPlaybackTest.aWordCardHoldsShadowingsTurnUntilItCloses`).
- [x] Opening and closing a selection holds and frees the play modes (`StudyPlaybackTest.aSelectionHoldsThePlayModesUntilItCloses`).
- [x] Existing play mode tests unchanged.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `./gradlew testDebugUnitTest --tests "*StudyPlaybackTest"` | CI |
| CI / device tests | Full PR checks | CI |
| Manual / live YouTube | Shadowing or Repeat each line with Pause between repeats; tap a word during the pause: the card stays until closed, then the video plays on | Test build |

## Release intent

`release:patch` (reaches APK, no label).

## Results (fill after implementation)

Unit tests added; CI pending.
