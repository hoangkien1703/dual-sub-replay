# AI translation paused with "The AI reply has no JSON." while the keys work

## Status

Implemented (owner report 2026-12-11: "I have three api keys, and somehow it still show it can't use Gemini. Is this a bug?"). Merging is the owner's decision.

## Context / problem

With Translate with AI on and Gemini (`gemini-flash-lite`), the top-right notice said "AI translation paused … Check your AI key and its daily limit", with the detail "The AI reply has no JSON.", while Settings showed all three Gemini keys as working.

That detail means a key worked: Gemini answered, but in plain text, without the JSON object the app reads (`parseAiTranslationReply`). Likely cause, in `assistant/AiTranslationAccess.kt` (`completeWhenBusy`):

1. Gemini is asked with a JSON schema (`response_format`), which keeps its answer in that shape.
2. Any 400 or unknown-model error dropped the schema and remembered that for the whole app run (`AiRefusedSettings.formatRefused`), even when the error had nothing to do with the schema (the request without it failed too).
3. Without the schema, a small model sometimes answers in plain text or with a bare list, and the app gave up on that request at once.

And the notice always told the user to check the key, though the key worked.

## Goals

- The schema is only remembered as refused when the request without it then works.
- A reply that is a bare JSON list (`[{"id":1,"rows":[…]}]`, `["…","…"]` or `[["…"],["…"]]`) is read.
- A reply that still is not the JSON asked for is asked once more, in one request, with a stricter instruction; then the lines stay with Google.
- When the AI answered but not usably (not JSON, or still in the source language), the notice says the key works instead of sending the user to check it.

## Non-goals

- The browser extension's AI translation.
- Changing the model or the prompt version (`AI_PROMPT_VERSION`).

## User-visible behavior

Before: "AI translation paused … Check your AI key and its daily limit" with working keys, and the schema could stay off until the app restarted. After: fewer such failures; when one happens, the notice says the AI's answer was not usable, Google's lines show for those lines, the app keeps asking the AI, and the key works.

## Proposed approach / plan

- `completeWhenBusy`: on a format refusal, retry once without the schema; call `AiRefusedSettings.formatRefused` only if that retry succeeds; if it fails, put the schema back for later requests.
- `parseAiTranslationReply`: read a bare list before looking for `{"sentences": …}` (`aiBareAnswerList`); a bracketed sound tag such as `[笑い] はい` is text, not a list.
- `AiSubtitleTranslator.translateNow`: on an unreadable reply with nothing translated, `askAgain(..., AiAskAgain.NOT_JSON)` sends the same sentences once with "Answer with that JSON object only"; the retry uses the same model and key pacer.
- `AiSubtitleTranslator.answerProblem` (true after an `AiTranslationException`) → `DualSubUiState.aiTranslationAnswerProblem` → `TranslationIssue.AiPaused(answer = true)` → `translation_issue_ai_reply_message` (all 9 languages) in the top-right details and the AI assistant's problems list.

## Acceptance criteria

- [x] A 400 that also happens without the schema leaves the schema on for the next request and for a new model (`AiTranslationAccessTest`).
- [x] Bare lists are read; `[笑い] はい。` is still a failure (`AiSubtitleTranslatorTest`).
- [x] A plain-text reply is asked once more with the stricter prompt; the second answer is cached; a second plain-text reply fails with no third request.
- [x] An answer problem shows the new message; a reach problem (HTTP 429) keeps the old one (`TranslationIssueTest`, `AiSubtitleTranslatorTest`).
- [x] A model that always answers in plain text stays within the per-key request budget (`AiRequestBudgetTest`).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `AiTranslationAccessTest`, `AiSubtitleTranslatorTest`, `AiRequestBudgetTest`, `TranslationIssueTest` | PR CI (no Android SDK in the agent's cloud machine) |
| Android lint/build | `verify-build` | PR CI |
| Physical-device/manual | Owner: preview APK, Gemini `gemini-flash-lite`, Translate with AI on a long video; the "no JSON" pause is rare, and if it shows, the message no longer asks to check the key | Owner's phone |

## Risks / edge cases

- The cause is inferred from the code and the message; no device log was available. If plain-text replies continue with the schema on, the retry and the new message still apply.
- One extra AI request per unreadable reply; never more than one.
