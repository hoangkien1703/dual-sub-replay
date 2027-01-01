# Keep AI translations beside the spoken row

## Status

Implemented following the owner's report of shifted translations.

## Context and goals

English to Vietnamese subtitles showed names and events several rows early. A model can
redivide a long sentence, and the old reader even accepted a different row count.
Preserve contextual translation and the existing Google fallback in both AI modes.

## Plan and acceptance criteria

- Give each timed row its own ID in the same batched request. Keep sentence grouping and
  earlier context, with explicit instructions for fragments, names and numbers.
- Assemble replies by ID in streaming and whole reads. Publish and cache a sentence only
  when all its rows are usable. Reject clear shifts of preserved names or numbers inside
  a sentence. Leave unusable answers to the existing fallback without extra calls.
- Apply precise AI boundaries even if the earlier translation has identical wording.
  Refresh the AI cache version. Keep defaults, key pacing, timestamps and UI unchanged.

## Validation plan

Run AiSubtitleTranslatorTest, TranslationUpgradesTest, TranslationSlicingTest and
AiRequestBudgetTest. Use synthetic fragmented narration, reordered and missing IDs,
misplaced names, streaming and replay. A live phone check should compare the same
English and Vietnamese rows during playback and after seeking.

## Release intent

`release:patch` for the Android app.

## Results

A standalone Kotlin/JUnit run passed all 53 tests in AiSubtitleTranslatorTest,
TranslationUpgradesTest and AiBackgroundPrefetchTest using the production translator
and playback code with Android dependencies stubbed. The old code failed the
misplaced-detail and identical-wording regressions. Ktlint passed for the four
changed Kotlin files. Full Android checks are tracked on the PR. No live model,
YouTube or physical phone test. The checks cannot catch every semantic shift.

Claude's review (2027-01-01) kept one older behavior: a row that is only a long name
written as it is ("Lord of the Mysteries") no longer sends its whole sentence to the
fallback. Only a sentence made of copies does. The number of requests is unchanged. Replies
are longer, because every row now carries its own ID, and videos translated before are
translated once more when they are watched again.
