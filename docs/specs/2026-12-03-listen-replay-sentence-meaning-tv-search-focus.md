# Listen first replay, sentence-only meaning, TV search focus

## Status

Implemented. Owner pick 2026-12-03 ("Bugs + Two-step + Dictionary") from the #81 comments of lion737 and 25kiuo.
Unit tests and offline checks pass locally; device screenshots and UI tests come from PR CI. Phone and TV checks are
still open. lion737's "subtitles not showing" report is not part of this change: it happens only on mobile data
(works on Wi-Fi), and its cause is still being looked for.

## Context / problem

Three requests from Discussion #81:

1. **TV search freeze** (25kiuo, Android TV without Google services): after "Search failed" on the TV start page the
   remote does nothing. Nothing on screen holds focus: the search box dialog closed, and the Try again button never
   asked for focus. Where YouTube is blocked the search also waited 20 s before failing.
2. **Two-step listening** (lion737): play a line without subtitles, then the same line again with subtitles, then go
   on to the next line, without touching the phone.
3. **Dictionary meaning** (lion737): the word card and the Anki card show the dictionary meaning under the meaning in
   the sentence; they want only the meaning in the sentence.

## Goals

- TV: after a failed search, focus lands on Try again; after the search box closes (search or dismiss), focus goes
  back to the start page. The search gives up after 10 s.
- Settings → Study tools, with play mode Listen first: **Then replay it with subtitles** (off by default). Each line
  plays without subtitles, then once more with them, and the video goes on.
- Settings → Word learning → Show first: a third choice **Only the meaning in this sentence**. The word card, the tap
  bar and the saved meaning (also the Anki back) leave out the dictionary meaning when the AI gave a meaning in the
  sentence. Without one, the dictionary meaning still shows, so a card never ends up empty.

## Non-goals

- A Google sign-in or server sync (declined in #81).
- Changing Listen first without the new switch, or other play modes.

## User-visible behavior

- Listen first with the switch on: line 1 plays with subtitles hidden; at its end the video jumps back to its start
  and plays it with subtitles shown; at the second end the video plays on to line 2, hidden again. A seek or tap of
  the learner's own ends the replay. Subtitles set to Never stay hidden.
- Show first → Only the meaning in this sentence: "Dictionary: …" under the meaning goes away on the word card and in
  the tap bar; the saved meaning is just the sentence meaning.
- TV: the remote keeps working after a failed search; OK on Try again searches again.

## Technical constraints / invariants

- New settings follow [settings rules](../project/tech-stack.md#settings-backup-and-sharing): `SETTING_SPECS`
  (shared), `SearchableSetting`, AI assistant get/set, strings in all 9 languages. Defaults stay as before.
- Study playback stays in `StudyPlaybackDriver` (pure, unit-tested); captions hide through `studyCaptionVisibility`.

## Proposed approach / plan

- `StudyPlaybackDriver.listenAgain`: on Listen first's first line end, seek back to the line start as the driver's own
  replay seek; on the second end return nothing so the video goes on. `showsLinesWhilePlaying` reports the replay;
  `StudyPlaybackRunner.onReplayShowsLines` → `AppViewModel.setStudyReplayShowsLines` → `DualSubUiState` →
  `studyCaptionVisibility(…, replayShowsLines)` shows the lines while it plays.
- `meaning_order = sentence_only`: `readDictionaryMeaningShown`, `combinedMeaning(…, withDictionary)`, passed to the
  word card, tap bar and Anki card.
- `TvHome`: `FocusRequester` on Try again requested when the Failed state shows; focus back to the first card when the
  search box closes. `YOUTUBE_SEARCH_TIMEOUT_MS` 20 s → 10 s.

## Acceptance criteria

- [x] Listen first + replay: first line end asks `PlayFrom(line start)` and shows lines; second end asks nothing and
      hides them; the next line replays too (`StudyPlaybackTest`).
- [x] Replay shows lines unless set to Never (`StudyPlaybackTest`).
- [x] Listen first without the switch still pauses after each line (existing test).
- [x] `sentence_only` is stored and read back; `combinedMeaning` drops the dictionary only when a sentence meaning
      exists (`WordMeaningInContextTest`).
- [ ] Word card hides the dictionary line and saves only the sentence meaning (`WordLearningDialogTest`, PR CI).
- [ ] The Show first chip writes `sentence_only` (`LearningPlayerUiTest`, PR CI).
- [ ] TV remote works after "Search failed" (25kiuo's TV or the owner's emulator).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` on StudyPlayback, WordMeaningInContext, assistant, settings search/transfer tests | Cloud container |
| Android lint/build | `formatCheck`, `complexityCheck`; full build in PR CI | Cloud + PR CI |
| Managed-device/emulator | WordLearningDialogTest, LearningPlayerUiTest | PR CI |
| Physical-device/manual | Listen first replay on a real video; TV search failure with the remote | Owner's phone, 25kiuo's TV |
| Live YouTube | Not run in the cloud | Owner's phone |

## Risks / edge cases

- The replay seek must not count as the learner's own seek (it uses the driver's `OwnSeek(replay = true)`, like
  Repeat line).
- Requesting focus on a TV where the button is not yet laid out is wrapped in `runCatching`.

## Release intent

`release:patch` (owner rule: patch releases only). The APK changes.

## Implementation result

As planned. Thanks: @lion737 (two-step mode, sentence-only meaning), @25kiuo (TV search freeze report).

## Validation result

- Passed locally: `formatCheck`, `complexityCheck`, `testDebugUnitTest` for StudyPlaybackTest,
  WordMeaningInContextTest, AiAssistantActionsTest, SettingsSearchTest, RepeatPauseAndSlowReplayTest,
  SettingsTransferTest, assistant and TV unit tests.
- Not run here: device tests and screenshots (PR CI), phone and TV checks.
