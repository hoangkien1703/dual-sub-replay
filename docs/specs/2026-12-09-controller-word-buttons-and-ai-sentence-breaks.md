# Controller word buttons, AI sentence breaks, and sound descriptions off by default

## Status

Implemented, waiting on the owner's phone test and merge. Owner picks on 2026-12-09: "Fixed buttons +
skip known" (no mapping screen) for lion737's controller asks, "Build it, off by default" for issue
#355, and "Hide sound descriptions should be off by default".

## Context / problem

- lion737, Discussion #81 (discussioncomment-20247157, 2026-12-09): the game controller from
  [the 2026-12-08 spec](2026-12-08-game-controller-and-known-words.md) has no mapping screen; they
  want Mark as known, Ignore word, Save to Practice and Send to Anki on controller buttons, and Next
  word to skip words already marked known or ignored, so they never touch the screen.
- ya-hu666, issue #355: English auto-generated captions often come without punctuation. Even with
  Whole sentence and Natural subtitle flow, a sentence's first or last words land in the neighbouring
  row ("…melting / it this moss…", "I could could" before "eat snow"), which spoils both the whole-sentence
  translation and the sentence replay. They ask for optional AI punctuation / segmentation that keeps
  every word and its timing.
- The owner wants "Hide sound descriptions" off by default.

## Goals

- Controller (phone layout, gamepad/joystick only), on the picked word of the video box's original line:
  L1 Save to Practice, R1 Send to Anki, L2 Ignore word, R2 Mark as known (pressing again takes the mark
  off). L2/R2 work as keys and as trigger axes (`AXIS_LTRIGGER`/`AXIS_RTRIGGER`, or BRAKE/GAS), one
  action per pull, also when a controller reports both. X/Y keep previous/next word; L1/R1 are no longer
  aliases for them.
- While Known words is on, X/Y pass over words that are known or ignored. A word just marked still steps on.
- A line under the tap bar says what a shoulder button did: "Saved. Find it any time in the Practice
  tab.", or a check with "I know this word" / "Ignore this word" (existing strings).
- Settings → Captions & translation → **Fix sentence breaks with AI** (off by default, AI-key features
  stay off by default): for auto-generated tracks in languages written with spaces that have almost no
  sentence ends (fewer than one per 40 words), the AI translation's service adds punctuation and
  capitals to the raw caption lines. Words, their order and their timing never change; the existing
  sentence rules (`SubtitleMerger`, whole-sentence translation units) then cut rows at the right place.
- "Hide sound descriptions" defaults to off (state, preference read, Reset settings, settings dialog).

## Non-goals

- No button mapping screen (owner declined again 2026-12-09) and no other new controller buttons.
- No AI segmentation that moves words or invents rows, and no separate request format: one prompt
  asks only for punctuation, and the answer is checked word by word.
- No punctuation for creator-written tracks, or for Japanese, Chinese, Thai and other unspaced scripts.
- No migration for "Hide sound descriptions": only a saved choice is kept.

## User-visible behavior

- Controller: as in Goals. Save uses the bar's meaning (as Add to Anki does), the word card's video
  example setting and the word card's last deck; Send to Anki is the bar's own Add to Anki (Send to must
  be on). Known / Ignore need Known words on and a single word of the original line.
- Fix sentence breaks with AI: the video opens with the rule-based rows at once. In the background,
  250-word parts go to the AI translation model one at a time (`AiKeyPacer`, background priority), and
  the captions reload after the first 3 parts (about 5 minutes of speech) and again at the end. Answers are
  kept in `files/ai-sentence-breaks/` (newest 300 tracks), so a video opened again costs no requests.
  With no AI key, nothing is sent. Three failed parts in a row stop the work until the next app run.

## Proposed approach / plan

- `ui/GameController.kt`: new `ControllerAction`s and `ControllerWordAction`; `triggerPressed`
  (press at 0.6, release at 0.3); `GameControllerKeys` tracks trigger axes and drops the second report
  of one pull (key + axis within 300 ms); `steppedWord(skip)`.
- `ui/PhraseSelection.kt`: `PhraseSelectionController.wordActions`, set by the tap bar of the video
  box's line (`ControllerWords`, `BindControllerWordActions`, `ControllerWordNote`); `controllerSkip`
  reads `StudyTools.known/ignored`. `PhraseActions.saveToPractice` → `AppViewModel.saveFromTapBar`.
- `data/AiSentenceBreaks.kt`: `needsAiSentenceBreaks`, `aiSentenceBreakChunks`, `aiSentenceBreakRequest`
  (rows as quoted JSON data, the AI translation JSON shape Gemini/OpenAI are held to),
  `parseAiSentenceBreakReply`, `punctuatedRows` (word cores must match exactly), `withPunctuatedText`
  (timed words take the new spelling when they line up one to one), `AiSentenceBreakCache`,
  `punctuateTrack`. `AppViewModel.persistCaptionTrack` applies saved rows; `startAiSentenceBreaks`
  runs the rest and stops when another video opens.

## Validation scenarios

- Unit: `GameControllerTest` (shoulder mapping, trigger hysteresis, skipping known words),
  `AiSentenceBreaksTest` (issue #355 example ends as "I could, could eat snow, … melting it." and
  "This moss…", refused changed/dropped/extra words, timed words, cache), `AiRequestBudgetTest`
  (an hour of captions, 50 parts, within 10 requests/min per key).
- Phone (owner): controller L1/R1/L2/R2 on a word, X/Y skipping known words; an English video with
  unpunctuated auto captions with an AI key and the setting on.

## Results

- Local: format, complexity and the new unit tests pass. Full unit suite, lint and device tests: see the PR checks.
- Not tested on a phone or with a real controller or a real AI service.
