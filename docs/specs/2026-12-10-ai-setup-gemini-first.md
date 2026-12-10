# AI setup: service dropdown with Gemini recommended

## Status

Implemented. Owner request 2026-12-10 (thread "Simplify AI provider setup with Gemini first"); owner picked the
"safe limits tip + link" over a "make many projects for more free keys" tip (2026-12-10).

## Context / problem

The first-time **Connect AI** card in the assistant panel listed all six services as radio rows, which pushed the
setup steps and the key buttons below the fold on a phone. Most new users should pick Gemini: it has free keys and
it is the only service that can make AI subtitles for videos without captions (and the AI transcript for songs).

## Goals

- The Connect AI card shows the service as one dropdown row (the same `AiServiceMenu` as Settings → AI assistant),
  so the steps and Get a free key / Paste key sit right under it.
- Gemini stays first and carries a small **Recommended** tag, in the card and in Settings.
- Gemini's line says what it is for: free with a Google account, and the only one that makes subtitles for videos
  that have none.
- With Gemini chosen, one short tip under the key buttons: free keys have a daily limit, Flash-Lite (the default)
  gets the most free requests, and a link to the account's own limits in Google AI Studio
  (`https://aistudio.google.com/rate-limit`).

## Non-goals

- No tip telling people to make extra Google Cloud projects for more free keys. Google's APIs Terms of Service
  §2(d) say users "will not attempt to circumvent" API limits, and Gemini's limits are per project
  (<https://ai.google.dev/gemini-api/docs/rate-limits>), so that tip would tell users to do exactly that.
- No change to how keys rotate, to defaults, or to which service is selected for a new user (still Gemini).

## User-visible behavior

- Before: six radio rows, then three steps, then the buttons.
- After: one row "Google Gemini [Recommended] / Free with a Google account. Also makes subtitles for videos that
  have none." with a ▾; tapping it lists Gemini, OpenRouter, OpenAI, Claude, OpenCode Zen and OpenCode Go (Other
  stays in Settings only). The steps and buttons follow, then the Gemini limits tip (Gemini only).
- In all 9 interface languages.

## Proposed approach / plan

- `AiProvider`: `recommended` and `freeLimitsUrl` (both set on `GEMINI`).
- `AiAssistantSettings.kt`: drop the radio `AiServicePicker`; `AiServiceMenu(includeCustom = false)` in the card;
  `AiProviderName` draws the name with the tag; `AiFreeLimitsTip` under the key buttons in `AiSetupSteps` (so the
  Settings key section with no key shows it too).

## Acceptance criteria

- [x] With no key, the card's service row reads Google Gemini + Recommended, and the limits tip shows.
- [x] Choosing OpenAI / Claude / OpenCode Zen from the dropdown changes the saved provider and its steps; the tip
  hides for them; Other is not in the card's list.
- [ ] Screenshots of the card and the open list checked (light/dark) from CI evidence.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | Not applicable: UI-only change. | |
| Android lint/build | `formatCheck complexityCheck compileDebugAndroidTestKotlin` pass. | Cloud container |
| Managed-device/emulator | `AiAssistantPanelUiTest.withoutAKeyThePanelShowsTheProblemAndHowToConnect` (dropdown, tag, tip, other services); evidence `ai_panel_setup`, `ai_panel_setup_service_list`. | PR CI |
| Physical-device/manual | Owner's phone: open the panel with no key, pick services, tap the limits link. | Preview APK |

## Notes

- Owner asked for "Gemini (recommend - need for most Dual-subtitles features)". Most of the app needs no AI at all,
  so the line names the one thing only Gemini does instead.
