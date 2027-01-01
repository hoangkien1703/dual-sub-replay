# Automatic character glossary for AI subtitles

## Status

Implemented as a follow-up to the subtitle alignment fix at the owner’s request.

## Goals and invariants

Keep character names consistent across windows of narration, including plausible
speech recognition errors. Preserve timed rows, user settings, the shared JSON
schema and the existing request budget. No new online service or AI call.

## Plan and acceptance criteria

- Ask for consistent spellings within a batch and optional name pairs at the end
  of the same reply. Keep metadata separate from positive subtitle IDs.
- Accept a pair only when its source and translated spellings appear in a matching
  accepted row. Bound the glossary, keep the established spelling and treat it as
  quoted context. Never replace text mechanically or show metadata in the player.
- Separate the AI cache by video, model, thinking level and language pair. Reuse
  the bounded translation cache on replay. Never send the video ID to the model.
- Missing or malformed glossary data must leave normal streaming and fallback intact.

## Validation plan

Use synthetic replies and targeted Gradle tests for aliases, non-Latin names,
isolation, invalid entries, replay, request counts, streaming and alignment. Check
a recurring name over multiple windows when testing with a live model.

## Release intent

`release:patch` for Android AI subtitles.

## Results

All 83 alignment, budget, prefetch and glossary tests passed against main
(73c828b8). On top of the alignment changes in #651 (b322c0dd), 117 targeted Gradle
unit tests passed with no skips. Suites covered AiCharacterGlossary,
AiSubtitleTranslator, TranslationUpgrades, TranslationSlicing, AiRequestBudget,
AiBackgroundPrefetch and AiTranslationAccess. Ktlint passed on all four Kotlin
files. No live AI or phone test. The model may omit names or choose an incorrect
spelling. The first AI load for a video in the new cache scope may use quota.
