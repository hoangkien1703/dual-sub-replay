# Simpler AI live captions panel

## Status

Implemented. Owner asked 2026-12-12 (phone screenshot of a live stream): stop AI captions on their
own while the video is paused so the Stop and Copy buttons can go, and bring the earlier sentences
up. Claude recommended pausing and resuming on their own, the panel's X ending them, and not showing
the newest sentence twice; the owner said "do all what you recommend, but still remove the Copy
button since no one use it (they can still choose multiple word to copy)".

## Context / problem

On the owner's screenshot the AI live captions panel showed, top to bottom: the live line in a big
card, **Stop AI captions**, a gap, **Earlier sentences** with **Copy**, and then the same sentence as
the live line again. The earlier sentences started below the middle of the screen.

Sending already stops while the video is paused (`LiveAudioCaptionReader.sendWhileOpen`: nothing goes
to Gemini; after 12 s the session closes and a new one opens when the video plays), so the Stop
button only mattered for leaving AI captions for good.

## Goals

- No Stop AI captions and no Copy button in the panel.
- The earlier sentences start right under the live line, and the newest sentence shows once.
- The person can see that captions are paused while the video is.
- The panel's X hides and pauses AI captions, so nothing more goes to Gemini while they are closed, and
  they come back with their sentences.

## Non-goals

- No change to how audio is captured, sent or turned into sentences.
- No change to the stopped state (why it stopped, Try again, Back to captions).
- Copying stays possible by selecting words (tap bar Copy).

## User-visible behavior

- While listening, the panel shows "AI live captions" with the live line under it, then a small
  "Earlier sentences" heading and the earlier sentences, newest first, each with its ▶ (tap-to-seek).
  No Copy, no Stop. (The heading was dropped in the first version and put back on the owner's
  phone test, 2026-12-12: without it the newest-first order wasn't clear.)
- A finished sentence that is still on the live line shows only in the live line
  (`sentencesBelowLine`, the same "on the line" test as `lineTranslation`).
- While the video is paused, the heading reads "AI live captions  Paused"; the list stays and can be
  scrolled, tapped and replayed. When the video plays again captions go on with no tap.
- Closing the subtitles (the panel's X, swiping the panel down, or the box's X) only hides them: AI live
  captions pause (nothing is sent, `LiveAudioCaptionBridge.hidden`) and keep the line and sentences;
  the bubble shows them again and listening goes on. (The first version ended them on X; the owner's
  phone test, 2026-12-12, found the list gone after reopening.)
- No "Translating…" under an AI live line that is still being said (panel card and box): its
  translation shows when a sentence on it ends.
- On a live stream, the box over the video (fullscreen) has no Retry full transcript, and its
  "Live subtitles · …" line shows only until the first line (owner fullscreen screenshot 2026-12-12).
- Picking anything in Original language still ends them, as before.

## Acceptance criteria

- [x] Listening panel has no "Stop AI captions" or "Copy"; "Earlier sentences" sits right under the live line (device test).
- [x] Paused shows `live_audio_paused` and keeps the sentences (device test, screenshot).
- [x] The sentence on the live line is not repeated in the list (unit test + device test).
- [x] `closeSubtitles` pauses AI live captions and the bubble brings them back with their sentences
      (device test `closingTheSubtitlesPausesAiLiveCaptionsAndTheBubbleBringsThemBack`).
- [x] No "Translating…" under an unfinished AI line; a live stream's box has no Retry or status line once a
      line shows (`LiveSubtitleRecoveryTest`).
- [x] "Paused" in all 9 interface languages; removed strings dropped from every copy.

## Plan

1. `LiveAudioCaptions.kt`: `sentencesBelowLine(line, sentences)`.
2. `LiveSubtitleRecovery.kt`: drop `LiveAudioStopButton`, `LiveTranscriptHeader` and
   `formatLiveTranscriptForCopy`; list from `sentencesBelowLine`; "Paused" in `LiveAudioPanelStatus`.
3. `AppViewModel.closeSubtitles`/`reopenSubtitles` set `LiveAudioCaptionBridge.hide`; the reader sends
   only while not hidden. `CaptionPresentation.kt`: no placeholder for AI lines, no live-stream Retry/status.
4. Strings: add `live_audio_paused`, remove `live_audio_stop` and `live_audio_earlier`.

## Validation

- Unit: `LiveAudioSentencesTest.theListLeavesOutSentencesAlreadyOnTheLiveLine`.
- Device: `NoCaptionsCardUiTest` (listening, paused, transcript, light theme screenshots) and
  `SubtitlesStayClosedTest.closingTheSubtitlesEndsAiLiveCaptions`, in PR CI.
- Not checked here: a real live stream on a phone (needs the owner's phone with the PR preview).
