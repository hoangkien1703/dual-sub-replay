# Plain-text AI answers for word meanings

## Status

Implemented

## Context & goals

- Problem / trigger: lion737 (#81, 2026-12-13, screenshot): with Meaning in this sentence (AI) on and Gemini as the AI service, tapping "estimated" in an English video showed `{"sentences": [{"id": 1, "rows": ["təxminən"]}]}` as the Azerbaijani meaning instead of "təxminən". Every request through `KeyedAiTranslationModel` carried the subtitle translations' strict JSON schema (`aiTranslationResponseFormat`, Gemini and OpenAI only), so even the plain-text requests were held to it.
- Goals: word meanings, a line's word meanings and Translate again are sent without the subtitle JSON schema; a reply that still comes in that shape shows its row, not the JSON.
- Non-goals: no change to subtitle translation or Fix sentence breaks with AI, which keep the schema; no change to which keys, models or priorities are used.

## User-visible behavior & invariants

- Before: the bar and the word card could show the raw JSON as the meaning (any language; reported for Azerbaijani). After: they show the meaning.
- Invariants (`docs/project/areas/ai.md`): same keys, model, pacer priority and request count; only the `response_format` of plain-text requests is dropped.

## Plan

1. `AiReplyShape` (`SUBTITLE_JSON` default, `PLAIN_TEXT`) on `aiTranslationModel`; a plain-text model sends no `response_format`.
2. `WordLearningController` asks for plain text in Meaning in this sentence, line meanings and Translate again.
3. `cleanContextMeaning` reads the first row of a reply in the subtitle JSON shape.

## Acceptance criteria

- [x] A plain-text model's request has no `response_format`; a subtitle model's still has it (`AiTranslationAccessTest.aPlainTextRequestCarriesNoJsonSchema`).
- [x] `{"sentences": [{"id": 1, "rows": ["təxminən"]}]}` cleans to "təxminən" (`WordMeaningInContextTest.aReplyInTheSubtitleJsonShapeGivesItsRow`).
- [x] Existing schema refusal tests unchanged.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `./gradlew testDebugUnitTest --tests "*AiTranslationAccessTest" --tests "*WordMeaningInContextTest"` | CI |
| CI / device tests | Full PR checks | CI |
| Manual / live YouTube | Gemini key, Meaning in this sentence on, Azerbaijani target, tap a word in an English video: the bar shows a word, not JSON | Test build |

## Release intent

`release:patch` (reaches APK, no label): changes AI requests in `app/src/main`.

## Results (fill after implementation)

Unit tests added; CI pending.
