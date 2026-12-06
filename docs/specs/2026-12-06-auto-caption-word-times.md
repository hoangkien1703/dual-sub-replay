# Spoken-word highlight for creator-written captions

## Status

Implemented. Owner pick 2026-12-06 ("A: borrow auto-caption times" on the decision card after the
research report). Merge and release stay with the owner.

## Context / problem

The owner (2026-12-05, Japanese vlog with creator-made subtitles): when speakers go fast and slow in
the same sentence, the spoken-word highlight lands on the wrong word. Creator-written (manual) tracks
carry no word times, so `estimateWordTimings` spreads each line's time by letter count. Auto-generated
tracks carry per-word offsets (`tOffsetMs`, srv3 `<s t>`), which the app already uses.

Research (report: https://claude.ai/artifact/AuCCxHkcX1gnCqdjrY21Tq): on 4 real videos recorded on the
owner's laptop and aligned with a CTC forced aligner, YouTube's auto-caption word starts were 41 to
80 ms (median) from the speech. Borrowing them took Japanese creator lines from about 42% to 76-79% of
the time on the right word, and the median word-start error from 0.8-0.9 s to about 0.1 s. An
on-device aligner (option B) stays a possible later add-on for videos without usable auto captions.

## Goals

- Creator-written lines highlight the word being spoken, following the speaker's real pace.
- Free, no key, no download, on by default; never slower to show lines than a few seconds.

## Non-goals

- Videos with no auto-generated track, or whose auto track YouTube sends as whole phrases without
  word times (seen on a Japanese talk video): they keep today's estimate. Option B would cover them.
- Any change to auto-generated tracks, AI transcripts, song lyrics or Bilibili.

## User-visible behavior

No new UI or setting. On a YouTube video showing a creator-written track that has an auto-generated
track in the same language, the highlight follows the spoken words. Lines that cannot be matched
behave as before. The first load of such a video can take up to 6 s longer when the auto track is
slow; a reopened video comes from the recent-tracks cache with its word times.

## Technical constraints / invariants

- Captions stay behind `CaptionProvider`; the second track is fetched through the same provider
  (page first, then the app's download), so no new request kind, address or page script.
- Remote switches carry switches only: `auto_caption_word_times: "off"` skips the second request.

## Proposed approach / plan

1. `AutoCaptionWordTimes` wraps the YouTube provider: after a creator track without word times, it
   asks for that language's `a.<code>` track (`companionAutoTrackId`) within 6 s, then
   `borrowWordTimes`.
2. `borrowWordTimes`: letters and digits of both tracks (NFKC, lower case, katakana as hiragana);
   per creator line, longest common subsequence against auto letters within 2.5 s of the line, keeping
   runs of 2+; each word (the same tokens as `estimateWordTimings`, via `timingTokens`) takes its first
   matched letter's time; gaps are spread between neighbours; starts stay inside the line, increasing,
   at least 40 ms apart. Under half the words matched: no words, so the merger estimates as before.
3. `RecentCaptionTracks` version 5, so cached creator tracks are fetched again with word times.

## Acceptance criteria

- [x] A creator line whose speaker slows down takes the auto track's word starts (unit test).
- [x] Japanese lines match across different word splits and katakana/hiragana (unit test).
- [x] Poorly matching lines and phrase-only auto tracks keep the estimate (unit tests).
- [x] `SubtitleMerger` keeps the borrowed times (unit test).
- [x] A slow auto track never holds the lines back more than 6 s; the remote switch and auto tracks
      skip the second request (unit tests, virtual time).
- [x] On the 4 real videos, the app's own code improves the right-word share (see below).
- [ ] Owner's phone test on a creator-subtitled video.

## Validation result

- Unit tests: `AutoCaptionWordTimesTest` (10), `RemoteSwitchesTest`, `SubtitleMergerTest`,
  `RecentCaptionTracksTest` pass locally (`./gradlew testDebugUnitTest --tests ...`).
- Real videos (offline replay of captions recorded 2026-12-06 in the owner's Chrome, scored against
  MMS forced alignment of the recorded audio; the app's tokens, 75 ms lead): right word / median
  start error, today vs this change: Dogo vlog (ja) 29% / 1.02 s -> 71% / 0.10 s; Tokyo vlog (ja)
  30% / 0.89 s -> 83% / 0.08 s; Beitou (en) 31% / 0.28 s -> 49% / 0.10 s; Japanese talk with
  phrase-only auto captions 36% -> 38% (3 of 12 lines matched, rest unchanged). The recordings are not
  committed.
- Full CI and the phone test: see the PR.

## Risks / edge cases

- One more timed-text request per creator-subtitled video; the remote switch turns it off.
- A creator translation in the same language code as the audio but different wording matches little
  and falls back per line.

## Release intent

`release:patch`: changes the APK.
