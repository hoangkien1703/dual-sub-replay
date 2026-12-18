# AI assistant panel motion and suggestions

## Status

Implemented (owner ask 2026-12-18; CI is the first compile, no Android SDK in the agent's workspace)

## Context & goals

- Problem / trigger: Kien asked for a much more animated, polished AI assistant panel with better UI/UX "like Claude
  Duet": opening, sending, waiting, short message suggestions.
- Goals: purposeful, smooth, quick motion for each moment of a chat; short suggestions to tap under an answer; keep
  every existing feature working in both build flavours.
- Non-goals: real network streaming of assistant answers (the assistant's tool loop asks for whole replies; streaming
  with tool calls across six services is its own change), new libraries, motion while nothing is happening.

## User-visible behavior & invariants

- **Open / close:** the panel slides in with the app's Move spring and a soft fade, and leaves faster (200 ms) than it
  came. The dim background fades with it. Pages inside the panel (settings, history, models, memory) slide in a quarter
  width from the right and the chat comes back from the left.
- **Empty chat:** a sparkle pops in, then the greeting, the line under it and the question chips come in one after
  another (55 ms apart). "Explain the current line" is the first chip when a video has a line on screen.
- **Send:** Send fills with the theme's colour once there is something to send. The question rises from the chat box
  into place (fade, 24 dp rise, scale 0.92 to 1 from the bottom right) and Send turns into Stop with a quick scale.
- **Waiting:** three dots rise and brighten one after another beside "Thinking…", in place of the old endless spinner.
  They draw without recomposing and stop when the answer arrives. Each agent step slides in as it is added.
- **Answer:** the answer appears word by word (one character at a time in Chinese, Japanese kana, Thai and other
  scripts without spaces): about 28 ms a word, never under 280 ms or over 1.4 s. What it did in the app, its sources
  and Copy / Report fade in once the words are all there.
- **Suggestions:** under the last answer, chips "Explain it more simply", "Give me an example" and, with a video line
  on screen, "Explain the current line". A tap sends it. They hide while an answer is on its way or after a failure.
- **Only once:** a message animates only when it arrives while the chat is in view. Opening the panel, opening a saved
  chat, switching chats or scrolling back shows messages as they are (`freshAiMessageIds`, `AiMessageMotion`).
- Invariants: Compose animation APIs only (no new library); every animation runs on Compose's frame clock, so
  Android's "Remove animations" makes it instant; no endless motion over a playing video except while an answer is on
  its way (the dots replace a spinner that already ran then); all new text is in `strings_ai.xml` in the 9 interface
  languages; the Play build keeps its hidden "Find YouTube videos" (untouched).

## Plan

1. `ui/AiAssistantMotion.kt`: reveal and freshness helpers (pure, unit-tested), arrive / stagger / pop modifiers,
   typing dots.
2. `ui/AiAssistantPanel.kt`: panel springs, page transitions, `Modifier.animateItem()` on chat items, follow-up chips.
3. `ui/AiAssistantChatParts.kt`: welcome, message bubble reveal, thinking row; `ui/AiAssistantComposer.kt`: Send fill
   and Send/Stop morph.
4. Tests: `AiAssistantMotionTest` (unit), two device tests in `AiAssistantPanelUiTest` with screenshots and motion
   clips (`ai-panel-open`, `ai-panel-send-and-wait`, `ai-panel-answer-reveal`).
5. Docs: this spec, `docs/agents/ui-rules.md`, `docs/project/ui-and-motion.md`.

## Follow-up: design A with the line card and theme chips (owner pick 2026-12-18)

The owner tried build 1510 and three designs, and picked A ("tidy chat box") with C's line card for "Explain the
current line", and asked to swap "How do I make subtitles bigger?" for "Change the app's theme" with theme chips that
switch the theme on tap. Header: sparkle, whole title, new chat, ⋮ menu (history, settings, memory), close. Chat box:
question on top, then +, model, thinking, memory (new chat only) and Send in one row inside the box. Tests:
`explainTheLineOpensTheLineCardAndItsButtonsAskAboutTheLine`, `changeTheAppsThemeSwitchesTheThemeWithoutAskingTheAssistant`
(screenshots `ai_panel_welcome`, `ai_panel_menu`, `ai_panel_line_card`, `ai_panel_theme_picker`, `ai_panel_theme_plum`).

## Acceptance criteria

- [x] Panel open/close, page changes, send, waiting, answer and suggestions animate as described.
- [x] Only messages that just arrived animate; a saved chat opens still (`AiAssistantMotionTest`).
- [x] Suggestions under an answer send with one tap (`anAnswerOffersShortQuestionsToTapNext`).
- [ ] CI green (`verify-build`, `managed-device-tests`) and UI screenshots / motion clips checked.
- [ ] Owner tries the preview APK on a phone.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest --tests "*AiAssistantMotionTest"` passes | CI |
| Device tests | `AiAssistantPanelUiTest`, `AiAgentStepsUiTest` pass | CI managed devices |
| Manual | Open the panel, send a question, wait, watch the answer appear, tap a suggestion; with "Remove animations" on, everything shows at once | Owner's phone |

## Release intent

`release:patch` (no label): the APK changes.

## Results (fill after implementation)

- Implementation & deviations: answers reveal on the phone after they arrive whole, since the assistant path does not
  stream.
- Validation: not compiled locally (no Android SDK); CI results in the PR.
