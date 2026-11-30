# Sentence translation on the card's front (Fill the gap hint)

## Status

Implemented (owner pick 2026-11-30, thread "Review new GitHub comments": one setting for the translation hint;
no word audio on the Fill the gap front, no top/bottom choice).

## Context / problem

lion737 (Discussion #81, comment 20004603, 2026-11-29) asked for a Fill the gap card with switches for sentence
audio, word audio, sentence translation and translation audio, the translation at the bottom by default with an
option to move it to the top, and the word hidden on the front. Sentence and word sound places, Play first, Read
aloud (translation) and the picture already exist under Settings → Flashcards & Anki. The missing part is the
sentence's translation on the front, as a hint for the hidden word; today it is always on the back.

## Goals

- Settings → Flashcards & Anki → Sentence translation: Back (default, as today), Front, or Off.

## Non-goals

- Word audio on a Fill the gap front (it says the hidden word); top/bottom position of the translation.
- Changing the Meaning front, which asks with the translation.

## User-visible behavior

- Back: unchanged cards. Front: the translation shows under the sentence on the front (under the gap on Fill the
  gap) and is not repeated on the back. Off: no translation on the card. The pick is hidden on a Meaning front.
- The note type's template updates on the next Send to, like the other places (template key suffixes
  `+translationfront` / `+translationoff`; Back keeps today's keys, so nothing changes for current users).

## Technical constraints / invariants

- Every setting in `SETTING_SPECS` and `SearchableSetting`; strings in all 9 interface languages; the assistant can
  read and change it (`AiSetting.CARD_TRANSLATION`).

## Acceptance criteria

- [x] `ankiCardTemplate`/`cardTemplateKey` follow the place on every front except Meaning (`AnkiCardLayoutTest`).
- [x] Default Back keeps today's templates and keys (`AnkiCardLayoutTest`, existing tests).
- [x] The chips save `anki_card_translation_place` and hide on a Meaning front (`StudyToolsUiTest`, screenshot
      `flashcards-fill-gap-translation-front`).
- [ ] Phone: a Fill the gap card sent with Front shows the translation under the gap in AnkiDroid.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | Anki*, SettingsSearchTest, SubtitleHighlightTest, assistant tests | cloud container |
| Android lint/build | PR CI `verify-build` | GitHub |
| Managed-device/emulator | PR CI `managed-device-tests` incl. the new StudyToolsUiTest | GitHub |
| Physical-device/manual | Send a word with Fill the gap + Front to AnkiDroid | owner's phone |

## Risks / edge cases

- A note type the learner edited in Anki is left alone (existing `cardFrontNeedsUpdate` rule).
