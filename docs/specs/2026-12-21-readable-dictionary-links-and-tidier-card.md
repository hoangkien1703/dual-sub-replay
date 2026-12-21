# Readable dictionary links, a word box, and a tidier Dictionaries card

## Status

Implemented (this PR). Owner said "Build both" on 2026-12-21 for `jhonecard`'s two ideas
(Discussion #81, comments 20569189 and 20569283, 2026-12-20).

## Context & goals

- Problem / trigger:
  1. A link copied from a dictionary site shows its word as %XX codes (`…/search/%E3%81%82`), so in
     Add a dictionary it is hard to see where the word is and where to put `{word}`.
  2. On the Dictionaries card, Add a dictionary and Restore built-in sit side by side and crowd it.
- Goals:
  - The address field shows a pasted link in real letters.
  - An optional **Word you searched** box: when the address has no `{word}`, that word (wherever it
    fills a whole part of the path or query) becomes `{word}`.
  - Add a dictionary gets its own row under the list; Restore built-in moves into a ⋯ menu beside it.
- Non-goals: no hint text (owner rule 2026-11-27); no change to built-in dictionaries or how a page opens.

## User-visible behavior & invariants

- Address field: non-ASCII %XX runs that are valid UTF-8 show as letters. ASCII codes (`%20`, `%2F`),
  broken UTF-8, spaces and invisible characters stay as codes; the host is never changed.
- Saved addresses stay plain ASCII: letters after the host are written back as uppercase UTF-8 %XX
  (`asciiDictionaryAddress`), so stored lists, backups and `dictionaryPage` work as before.
- Word you searched: matched case-insensitively, also with spaces as `+` or `%20`; every whole match is
  swapped. A `{word}` already in the address wins. A word that isn't there shows "That word isn't in
  the address". With no word and no `{word}`, the old "Put {word} …" message stays.
- Card: a divider, then Add a dictionary (full row) and, only when a built-in is hidden for this
  language, a ⋯ button whose menu holds Restore built-in.
- New strings in all 9 interface languages (`dictionaries_word`, `dictionaries_problem_word_not_found`,
  `dictionaries_more`).

## Plan

1. `data/Dictionaries.kt`: `readableDictionaryAddress`, `asciiDictionaryAddress`, `placeWordInAddress`,
   `dictionaryAddressToSave`, `NewDictionaryProblem.WORD_NOT_FOUND`, optional `word` in `newDictionaryProblem`.
2. `ui/DictionaryChooser.kt`: readable address field, Word you searched field, Add row + ⋯ menu.
3. Tests: `DictionariesTest` (decode, encode round trip, word placement, problems) and
   `DictionariesAndControllerGuideUiTest` (⋯ menu, readable link + word box, new evidence shots).

## Acceptance criteria

- [x] `%E3%81%82%E3%81%84` shows as `あい`; `%20` and broken bytes stay codes (`DictionariesTest`).
- [x] A saved address is ASCII and reads back the same (`DictionariesTest`).
- [x] "あい" in the word box turns `…/search/%E3%81%82%E3%81%84` into `…/search/{word}` (`DictionariesTest`, UI test).
- [x] Restore built-in is only in the ⋯ menu, and the ⋯ button shows only when something is hidden (UI test).
- [ ] Dark and Light screenshots in the PR's UI screenshots comment look right.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit | `./gradlew testDebugUnitTest --tests '*DictionariesTest*'` passes | CI |
| Device | `DictionariesAndControllerGuideUiTest` passes; shots `dictionaries-more-menu`, `dictionaries-add-readable-link`, `dictionaries-add-word-not-in-link` | CI emulator |
