# Game controller button guide and tap bar dictionary links

## Status

Implemented. Owner picked "Build both, one PR" and "do all your recommendation" on 2026-12-12:
the guide is listed only once a controller is used (not under Beta), and the dictionaries come
built in per language plus the learner's own.

## Context / problem

- lion737 (Discussion #81, comment 20295272, 2026-12-10) forgets which controller button does what
  and asked for an in-app reference under Settings → Game Controller.
- jhonecard (#81, comment 20328390 + sketch 20328546, 2026-12-11) modded the app with a Pealim button
  and asked for a tap bar button that opens a card of dictionary websites, with the word already
  searched, and with a separate list per study language.

## Goals

- A read-only button guide in Settings that matches the fixed controller map.
- People without a controller never see it (owner: few users have one).
- Look up the selected word on a dictionary website in two taps, with useful dictionaries for
  common languages without any setup, and room for the learner's own per language.

## Non-goals

- No button mapping screen (owner declined it 2026-12-08 and 2026-12-09).
- No dictionary button on the word card or Practice yet (jhonecard's other two places); the ▾ list
  and the Tap bar buttons chip cover it first.
- No dictionary content inside the app, no downloads, no scraping: the page opens in a browser tab.

## User-visible behavior

- Settings → Video → **Game controller** (after Playback) appears once a controller button has
  reached the app, or while a controller is connected, and never in the TV layout. Its line says
  "What each button does"; its page lists A · Start, B · ▼, ◀ ▶, ▲ · Select, X · Y, L1, R1, L2, R2
  with what each does.
- Tap bar ▾ list → **Dictionaries** (its chip in Tap bar buttons can put the icon in the bar). It
  opens "Look up “word”": the line language's built-in dictionary (Cambridge, Jisho, MDBG, Naver,
  SpanishDict, WordReference fr/it, DWDS, Priberam, OpenRussian, Pealim), Wiktionary for every
  language, then the learner's own for that language with a remove button. **Add a dictionary**
  asks for a name and an address with `{word}`; wrong input gets one error line (no name, not an
  https address, no `{word}`, no room). A tap opens the page in a browser tab and closes the list.

## Technical constraints / invariants

- Strings in all 9 interface languages; button names are not translated.
- New keys in `SETTING_SPECS`: `tap_bar_dictionaries` (share), `own_dictionaries` (backup only: a
  shared setup must not add websites a friend didn't choose), `game_controller_seen` (never).
- Only http(s) addresses with a host and `{word}` outside the host; `intent:`, `javascript:` and
  `file:` are refused on save and when read back from a backup.
- The stored list stays under the 4,000-character backup limit (NO_ROOM).

## Plan

1. `data/Dictionaries.kt`: built-ins, language codes (iw → he), page address, checks, JSON store.
2. `ui/DictionaryChooser.kt` (list + add dialog), `TapBarButton.DICTIONARIES`, `PhraseActions.openDictionaries`
   with the line's language, the list hosted by `BindPhraseActions`.
3. `ui/GameControllerSettings.kt`, `MoreSettingsSection.GAME_CONTROLLER`, `GameControllerKeys.onSeen`
   from `MainActivity`.
4. Icons MenuBook and SportsEsports in `ui/AppIcons.kt`.

## Acceptance criteria

- [x] Every `ControllerAction` is named once in the guide (`GameControllerSettingsTest`).
- [x] Game controller is hidden on Settings home without a controller and shows its rows once one
      was used (`DictionariesAndControllerGuideUiTest`, picture `settings-game-controller`).
- [x] Hebrew (`iw`) lists Pealim + Wiktionary; adding one without `{word}` shows the error; saving
      lists it for Hebrew only, and it can be removed (`DictionariesAndControllerGuideUiTest`).
- [x] Dictionaries is in the ▾ list, not the bar, and hands over the word, its line and language
      (`PhraseSelectionUiTest`).
- [x] Address checks, encoding, language codes, storage round trip and size limit (`DictionariesTest`).

## Validation

- Local: compile, targeted unit tests (DictionariesTest 10, GameControllerSettingsTest 3,
  AppIconsTest, Settings*, PlayBuildTest, BackupSharingTest, Phrase*), formatCheck, complexityCheck.
- Device tests and screenshots: PR CI.
- Not verified here: a real controller turning the section on (no controller in CI), and the
  built-in sites' pages on a phone (checked by hand with curl 2026-12-12: WordReference answers
  bots with 418, browsers load it).

## App theme at the root (owner phone test, 2026-12-12)

The first preview showed the Dictionaries window in Material's default light purple: its host
(`BindPhraseActions` in `DualSubApp`) is composed before `DualSubApp`'s own `DualSubTheme`, and the
device test wrapped the window in `DualSubTheme` itself, so the screenshots looked right. `MainActivity`
now wraps the whole app in `DualSubTheme` once, which also themes the Beta site offer window that sat
in the same spot. `AppThemeRootTest` fails if a `setContent` starts outside the theme or code outside
`Theme.kt` makes its own color scheme.

## ▾ actions join the bar after 3 picks a day (owner pick 2026-12-12)

Kien asked whether Dictionaries should stay in the bar once it is used a lot. Add to Anki already did
this (3 picks from the ▾ list in one day turn its chip on, unless the learner set it); the same rule now
covers every action that starts in the ▾ list (`TapBarButton.joinsBarAfterPicks`: Add to Anki, Open in
Google Translate, Dictionaries). Each counts on its own (`tap_bar_<name>_picks`, never in backups; Anki
keeps its old `tap_bar_anki_picks`). `countPickedFromList` replaces `countAnkiPickedFromList`.
