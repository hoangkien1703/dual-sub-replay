# AI translation lines left in the source language

## Status

Implemented (owner report 2026-12-11; fix asked for by the owner: "sometimes the AI translation don't translate, why is this, and can you fix this?"). Merging is the owner's decision.

## Context / problem

With Translate with AI on, a Japanese (auto-generated) → Vietnamese video showed some lines whose "translation" was Japanese:

- a copy of the line: `[笑い]はい。`, `あの、`;
- the messy speech-recognition line cleaned up instead of translated: `あの、普段そのあまり寝られないからはい。` → `普段そんなに寝られないから、はい。`, `たくさん寝た時ははい。` → `たくさん寝られた時は、はい。`.

Cause, in `translation/AiSubtitleTranslator.kt`:

1. The prompt asks the model to translate "what the speaker most likely said" when a word was misheard. Some models take that as "fix the caption" and write the fixed Japanese.
2. The app's only guard was the source-echo check (`isSourceEcho`), which catches an exact copy of three words, or four characters of a script written without spaces, that starts with a letter of that script. `あの、` (3 characters) and `[笑い]はい。` (starts with `[`) were too short or did not count, and a rewrite is not an exact copy at all.
3. Whatever passed was cached in memory and on disk (`ai-translations`), so the wrong line stayed for that video.

## Goals

- A row the AI wrote in the source language is never shown or cached as a translation.
- Those sentences are asked once more, in one request, with a stricter instruction; if still untranslated, Google's line shows, as for any sentence the AI leaves out.
- Lines already cached in the source language by older versions are asked again instead of staying.

## Non-goals

- The browser extension's AI translation (separate code).
- Raising `AI_PROMPT_VERSION`: that would translate every cached line again and spend the user's AI requests; the check below already re-asks only the broken lines.

## User-visible behavior

Before: some rows showed Japanese under the Japanese line. After: those rows show the AI's Vietnamese (after one more request), or Google's Vietnamese if the AI still does not translate them.

## Proposed approach / plan

- `translation/AiTranslationLanguageCheck.kt`: `isRowInSourceLanguage(row, source, target)` — more than half of the row's letters, and at least two, are in a script the source uses and the target language never does (Latin always allowed, for kept names and brands; Japanese allows Han and kana, Chinese Han, Korean Hangul and Han, and so on). Codes the app does not list are not checked.
- `AiSubtitleTranslator.translateNow`: an answer with such a row is not kept or cached; the sentences are sent once more (`askAgain`, one request, `aiTranslationSystemPrompt(..., again = true)`), then left to Google. The retry goes through the same model, so the key pacer (`AiKeyPacer`) still limits it.
- Cache reads (`cachedTranslation`, `shownTranslation`, the pending filter) treat a cached line in the source language as missing.
- Prompt: every row in the target language only; never correct or rewrite the source in its own language; translate fillers and bracketed sound tags.

## Acceptance criteria

- [x] `[笑い]はい。`, `あの、` and the Japanese rewrites count as untranslated for Vietnamese; `Đúng vậy.`, `[Cười] Vâng.`, a kept kanji name, Latin brand names in Japanese and Han in Chinese do not.
- [x] Sentences answered in Japanese are asked again once in one request with the stricter prompt and the second answer is cached; the first answer never is.
- [x] Still untranslated after the second try: nothing cached, no third request, Google keeps the line.
- [x] A line cached in Japanese by an older version is asked again.
- [x] A model that always answers in the source language stays within the per-key request budget (`AiRequestBudgetTest`).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `AiSubtitleTranslatorTest`, `AiRequestBudgetTest` | PR CI (no Android SDK in the agent's cloud machine; the script check was run by hand in plain Java on the screenshot lines) |
| Android lint/build | `verify-build` | PR CI |
| Physical-device/manual | Owner: preview APK, Japanese (auto-generated) → Vietnamese video with Translate with AI; the lines from the screenshots show Vietnamese | Owner's phone |

## Risks / edge cases

- A line that is only a name in the source script (two or more letters, nothing else) is asked again and then shows Google's line.
- One extra AI request per request that had untranslated lines; never more than one.
