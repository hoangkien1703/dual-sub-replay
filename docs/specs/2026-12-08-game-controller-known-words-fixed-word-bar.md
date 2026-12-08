# Game controller, known words on Progress, and a tap bar that stays put

## Status

Implemented. Waiting on PR CI, the owner's phone test, and the owner's merge (owner picked
"Controller, word count, fixed bar" on 2026-12-08).

## Context / problem

lion737's comments on Discussion #81 (2026-12-08):

- discussioncomment-20232302: control study with a game controller (EasySMX M05) without touching
  the screen: D-pad for the previous / next sentence, buttons to replay, play / pause, move between
  words, show a word's meaning and show or hide the translation; custom mapping. In the same comment,
  vocabulary levels 1–4, Known / Ignore, word goals and statistics.
- discussioncomment-20232747 and 20232830: keep the word popup in one fixed place above the
  subtitle, with no pointer, so it never covers the picked word or the sentence; only its content
  changes when another word is picked.
- discussioncomment-20241123: a Progress screen like another app's (level A0–C2, known words,
  streak, calendar and graphs).

Today the TV layout reads remote keys (`ui/TvRemote.kt`), but a phone ignores a controller; the tap
bar sits centered over the picked words, so it moves with every word; and Progress shows time,
streak, goal and saved words, but not known words.

## Goals

- A game controller works on the video in the phone layout, with a fixed button layout:
  D-pad ◀ ▶ previous / next line, ▼ or B replay the line, A or Start play / pause, X / Y (or L1 / R1)
  previous / next word of the line on the video box (the tap bar opens with its meaning, as a tap
  does), ▲ or Select show / hide the translation. A D-pad sent as hat axes works the same.
- The tap bar sits centered over the whole line, above it (below when there is no room or it would
  cover the other line's lit-up words), so it stays in one place while words of that line are picked.
- Progress lists known words per language (most first) when there are any.

## Non-goals

- No button mapping screen (one fixed layout keeps Settings simple); no controller support in the
  transcript panel or Practice; the TV layout keeps its own remote keys.
- No levels 1–4 (declined 2026-12-07), no word goals, no A0–C2 estimate, no copy of another app's
  Progress design. Known / Ignore already exist (Known words, Ignore words).
- Shadowing stays without the microphone (removed on purpose in #343).

## User-visible behavior

- With a controller connected and a video open, its buttons act as above; with no video they stay
  with Android (B goes back). Keyboards and TV remotes are not affected (only devices that report
  as a gamepad or joystick).
- Show / hide translation writes the same setting as the gear popup's Show while playing chips
  (translation Always ↔ Never).
- Tapping words one after another in the same line keeps the bar where it is.
- Progress → Known words: "Japanese — 1240 words marked as known" per language.

## Proposed approach / plan

- `ui/GameController.kt`: `controllerAction`, `isGameControllerSource`, `hatKeyCode`, `steppedWord`;
  `GameControllerKeys` (handler + press/release bookkeeping like `TvRemoteKeys`) called from
  `MainActivity.dispatchKeyEvent` after the TV keys and from `dispatchGenericMotionEvent` for hats;
  `BindGameController` in the phone layout next to `TvLayer`. Line moves reuse `tvLineStartMs`.
- `PhraseSelectionController.stepWord` / `wordStepper`; `SelectableSubtitleText(controllerWords)`,
  set only on the video box's original line.
- `TextLayoutResult.drawnTextBounds()` is what `PhraseActionBar` is placed over (`phraseBarPosition`
  is unchanged).
- `ProgressScreen` reads `KnownWordsRepository.allKnown()` once; `knownWordCounts` sorts it.
  Strings reuse `study_known_words_title` and `study_known_words_count` (all 9 languages already).

## Acceptance criteria

- [x] Unit: `GameControllerTest` (button layout, other keys left alone, gamepad sources only, hat
      directions, word stepping skips punctuation and stops at the ends, known-word counts order).
- [x] Unit: existing `PhraseSelectionTest` and `TvLayoutTest` still pass.
- [ ] Device (CI): `PhraseSelectionUiTest.theBarStaysInOnePlaceWhileOtherWordsArePicked`,
      `aControllersWordButtonsPickOneWordAtATime`, `LinkedWordsUiTest` (bar still moves below the glow),
      `ProgressScreenTest.knownWordsShowPerLanguage` / `noKnownWordsNoSection` with screenshots.
- [ ] Owner phone test (needs a Bluetooth or USB-C game controller for the controller part).

## Validation

- Local: `formatCheck`, `complexityCheck`, `lintDebug`, targeted unit tests.
- Not verified here: a real controller (no device in the cloud). Android synthesizes D-pad keys from
  hats and sticks only for motion events no view took, so hats are read in the activity first.
