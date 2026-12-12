# AI live captions try a busy Gemini again

## Status

Implemented. Owner ask 2026-12-12 (phone screenshot: "Gemini is busy right now. Try again in a
minute." with Try again, Back to captions and "This model is currently experiencing high demand"):
"should we auto retry gemini after 1s, 2s, 5s, 10s?" Claude suggested longer waits for about 5
minutes and no error screen while trying; the owner had asked for automatic retry.

## Context / problem

`LiveAudioCaptionReader.streamWhilePlaying` tried a busy, unreachable or failed session three times,
3 s apart, then stopped listening and showed the stopped card. Gemini's "high demand" 503s often last
longer than that, so a short spike ended the captions and pushed the earlier sentences far down.

## Goals

- A busy Gemini (BUSY, NETWORK, FAILED) is tried again on its own for about 5 minutes.
- Nothing jumps: the live line and the earlier sentences stay, with a small status next to the
  heading.
- Each key stays within the AI request budget (10 a minute per key and model).

## Non-goals

- No change for problems that won't pass by waiting (no key, limit reached, refused, no sound).
- No retry while the video is paused or off screen.

## User-visible behavior

- While listening, when a session can't be opened or closes with a busy/network problem, the heading
  reads "AI live captions  Reconnecting to Gemini…" (box over the video: the same words until a line
  shows). The line and Earlier sentences stay.
- Tries come after 2, 5, 10, 20 and 30 s, then every 30 s: 13 tries, about 5 minutes
  (`liveAudioRetryWaitMs`). A session Gemini sets up starts the count again and hides the status.
- After the last try the stopped card shows why, with Try again and Back to captions, as before.
- A paused video waits for play before the next try (the wait between tries runs only after play).

## Acceptance criteria

- [x] Schedule 2, 5, 10, 20, 30, then 30 s, 13 tries (`LiveAudioSentencesTest`).
- [x] Within the budget (`AiRequestBudgetTest.aiLiveCaptionsRetryingABusyGeminiStayWithinTheBudget`).
- [x] Reconnecting shows with the sentences, not the stopped card (`NoCaptionsCardUiTest`, screenshot
      `live-ai-captions-reconnecting`).
- [x] "Reconnecting to Gemini…" in all 9 interface languages.

## Plan

1. `LiveAudioCaptions.kt`: `LiveAudioCaptionStatus.retrying`, `LiveAudioCaptionBridge.retrying`,
   `DualSubUiState.liveAudioRetrying`, `liveAudioRetryWaitMs`.
2. `LiveAudioCaptionReader.kt` (github): retry loop with the schedule; a ready session resets it.
3. `LiveSubtitleRecovery.kt`, `CaptionPresentation.kt`: the status.

## Validation

- Unit and device tests above; local format, complexity and unit tests pass, device tests in PR CI.
- Not checked: a real busy Gemini (can't be caused on demand); the owner's phone test.
