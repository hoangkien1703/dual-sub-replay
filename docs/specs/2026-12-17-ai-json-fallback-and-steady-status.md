# AI translation JSON-object fallback, diagnostics, and removing the blinking nearby-translations status

## Status

Owner request 2026-12-17:
1. After seeing "AI translation paused — The AI reply has no JSON." on `gemini-flash-lite-latest`, fall back from `json_schema` to `json_object` before dropping JSON mode completely, and record privacy-safe reply-shape diagnostics in `ProblemLog`.
2. Remove the `"Preparing nearby translations…"` status line, which kept blinking on and off under the subtitle panel header whenever the playback window slid forward during normal playback.

## Context / problem

- In `AiTranslationAccess.completeWhenBusy`, a model that refuses `response_format: { type: "json_schema", ... }` dropped `response_format` directly to `null` for the rest of the app session. Without JSON mode, small models like `gemini-flash-lite-latest` sometimes answer in plain text. Neither `AiTranslationAccess` nor `AiSubtitleTranslator` logged anything to `ProblemLog`, so screenshots of `"The AI reply has no JSON."` could not distinguish a dropped schema, a plain-text refusal, or a stream cut off before `}`.
- In `SubtitleTranslationPipeline.publishSubtitleWindow`, every sliding-window step with at least one untranslated row set `statusMessage = "Preparing nearby translations…"` and then cleared it moments later when those rows finished, causing the panel header (and between-lines overlay state) to blink repeatedly even while every visible line on screen was already translated.

## Goals

- Step `response_format` down from `json_schema` → `json_object` → `none` on `FORMAT_REFUSALS`, pacing every attempt through `AiKeyPacer`, remembering the stepped-down level in `AiRefusedSettings` only when that level succeeds, and restoring the starting level if all attempts fail.
- Capture `choices[0].finish_reason` on `AiReply` (both non-streamed and SSE-streamed) and record privacy-safe `ProblemArea.AI_TRANSLATION` entries in `ProblemLog` when a format fallback succeeds or when `parseAiTranslationReply` fails (metadata only: format level, finish reason, reply length, brace presence, retry stage — never subtitle or reply text).
- Remove `"Preparing nearby translations…"` from `SubtitleTranslationPipeline` (`publishSubtitleWindow`, `showTranslationModelDownload`), `AppViewModel.restartTranslation`, and all 9 `strings_status.xml` files. Preserve initial loading, on-device model download, and translation-error status messages.
- Record the new UI rule in `docs/agents/ui-rules.md` and update `docs/project/areas/translation.md`.

## Non-goals

- Changing AI models, prompts, `AI_PROMPT_VERSION`, or the user-facing notice wording (`"The AI reply has no JSON."`).
- Changing the browser extension.

## Acceptance criteria

- [x] A model refusing `json_schema` with HTTP 400 falls back to `{"type":"json_object"}` and remembers `json_object` for subsequent requests without dropping to plain text (`AiTranslationAccessTest`).
- [x] A model refusing both `json_schema` and `json_object` falls back to `null` and remembers `null` (`AiTranslationAccessTest`).
- [x] An unrelated 400 that fails at every level restores `json_schema` for later requests (`AiTranslationAccessTest`).
- [x] All format fallback retries respect the ≤10 requests/min/key budget (`AiRequestBudgetTest`).
- [x] `parseAiReply` and SSE streaming populate `AiReply.finishReason` (`AiChatClientTest`).
- [x] Unusable/no-JSON AI replies log a privacy-safe diagnostic in `ProblemLog` with no reply text (`AiSubtitleTranslatorTest`).
- [x] `windowStatusMessage` returns `null` during normal window preparation, preserves active model download status, and shows original-captions-only on translation errors (`TranslationFailureTest`).
- [ ] `status_preparing_nearby_translations` is removed from all 9 locales with zero lint unused-resource warnings (verified in PR CI `lint`).

## Release intent

Patch in the next regular app release (no version or signing changes).

## Validation plan

- Local: targeted Gradle unit tests (`AiTranslationAccessTest`, `AiSubtitleTranslatorTest`, `AiChatClientTest`, `AiRequestBudgetTest`, `TranslationFailureTest`, `ProblemLogTest`), `formatCheck`, `complexityCheck`.
- CI: full `verify-build` (unit tests, lint, preview APK, Play bundle) and `managed-device-tests` on the final head, plus preview APK for phone testing.
