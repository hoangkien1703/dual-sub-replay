# AI assistant: agent upgrade and the assistant exam

- Status: Approved for implementation (owner picked "Agent upgrade + assistant exam", 2026-12-10)
- Release intent: patch (APK changes); the exam workflow needs the owner's Gemini key secret
- Owner constraint (2026-12-10): only free Gemini keys. Nothing here may add model requests a
  user did not ask for; the exam must fit a free key's limits.

## Problem

Kien's screenshot: "can you reset the default setting of the app" got good steps; the follow-up
"can you do that for me" got "Could you please let me know what you would like me to do?".

1. **It forgot the chat.** The request kept 24,000 characters *counting the system prompt*, and
   the guide plus the settings list is ~26,000 characters, so only the newest message was ever
   sent (fixed first in this PR).
2. **It could not act.** Reset, the assistant's own settings, keys and saved-word edits are
   offered only with Full access (off by default), so the model had no tool and gave up.
3. **It reads everything every time.** The whole 23,000-character guide goes with every request,
   so each round is slow and a small model loses the rules in it.
4. **Short leash.** At most 6 requests and 3 changes per answer; older messages past 16 are
   dropped without a trace; the user sees only "Thinking…" while it works.
5. **Nothing tests real chats.** Bugs 1 and 2 shipped unnoticed for weeks.

## What modern agent harnesses do (and what fits a phone app)

From Anthropic's harness and context-engineering notes and how Claude Code works: a lean system
prompt with details loaded on demand (skills / progressive disclosure), compaction of old turns
instead of dropping them, typed tools for sensitive actions with a confirmation the harness owns,
visible progress while the agent works, stable content first so caches hit, and evals that run
real conversations. Shell, files and sub-agents do not fit this app and stay out.

## Behavior

1. **Guide on demand.** `assistant-guide.md` keeps its core (how to answer, memory, safety, what the
   app does) and moves details into topics headed `## key: summary`. With tools, the system prompt
   carries the core plus a list of topics; the new read-only tool `read_app_guide` returns one
   topic (at most 4 per answer). Without tools (a model that refuses them), the whole guide goes,
   as before. Reading the guide is the app's own text, not other people's.
2. **Chat digest.** When older messages no longer fit (16 messages / 24,000 characters), the first
   kept question starts with "Earlier in this chat": the user's own earlier questions (shortened)
   and the actions that were done. Built on the phone: no extra model request. The assistant's
   own old answers are not copied into it, so subtitle or web text can't ride along.
3. **More steps, visible.** Up to 10 requests and 6 changes per answer. While it works, the
   Thinking row lists each step done so far (guide topics read, searches, changes).
4. **Allow instead of the Full access wall.** Without Full access, the assistant's own settings,
   adding or removing a key, editing or deleting a saved word, and Reset are offered too, but each
   shows a button and runs only when the user taps it. With Full access, behavior is unchanged.
   Reading the saved words still needs Full access (its result goes straight to the model).
5. **Assistant exam.** A JVM test (`AssistantExamTest`) runs ~30 scripted asks through the real
   prompt, tools and `AiAnswerRun` against a real Gemini model, with fake app actions, and grades
   which tools it called. It skips itself without a key. A weekly workflow (and a manual run with
   a model choice) runs it with the `ASSISTANT_EXAM_GEMINI_KEY` secret, paced under free limits,
   and writes the report to the job summary; it fails when the score drops below the bar.

## Acceptance criteria

- A follow-up ("can you do that for me") sends the earlier messages (unit test with the real guide).
- With tools, the system prompt is at most half its old size and lists every topic; `read_app_guide`
  returns a topic's text; every settings section is still in the guide file.
- A dropped part of the chat appears as a digest of the user's questions and done actions only.
- Without Full access, Reset and the other former Full-access changes are offered and wait for a tap.
- The exam runs here on Gemini and reports a Flash-Lite score (and Flash where the key allows); failures
  found are fixed or listed below.
- `testDebugUnitTest`, `formatCheck`, `complexityCheck`, `lintDebug` pass in CI.

## Plan

1. Split the guide; `aiGuide()` parser + `read_app_guide` tool + prompt builders; fallback to whole guide.
2. Digest in `buildAiRequestMessages`.
3. Raise limits; `onStep` callback from `AiAnswerRun` to the panel's Thinking row.
4. `aiOfferedTools` offers change tools without Full access; `aiActionAsks` makes them wait.
5. Exam test + Gemini native adapter for local runs + `assistant-exam.yml`.
6. Update `docs/project/areas/ai.md` and AGENTS.md's AI rule.

## Results

Measured 2026-12-10 in a cloud session (Gemini's own API, free key).

- Exam, gemini-flash-lite-latest: old main 24 of 30 (49 requests), this change 29 of 30 (62 requests).
  Old main failed `follow_up_reset` (the reported screenshot: "Please let me know what you would like me
  to do"), `follow_up_bigger`, `change_model`, `memory_off`, `delete_word` and `reset_positions`.
  The one new failure, `word_colors_off`, was fixed by describing `word_learning_mode`; a rerun of it and
  both follow-up cases passed 3 of 3.
- 7 of 30 asks read a guide topic, so the change costs about a quarter more requests a run (49 to 62);
  some of that is the assistant now doing the change instead of answering with steps.
- System prompt: about 26,500 characters before, about 12,500 after (about half).
- Flash could not be scored: a free key gets only 20 `gemini-flash-latest` requests a day (429 "requests
  per day ... limit: 20"), and one exam run needs about 60. The exam now stops a model whose daily limit
  ran out and reports it unscored instead of retrying. The weekly run stays on Flash-Lite.

