# Better word colors (part-of-speech colors)

## Status

Implemented (device and live checks open, see Results). Approved for implementation. The owner asked how word colors work and whether they deserve their own
settings section (project thread, 2026-12-07, screenshots of "There are trends in food much as there are"
with its Vietnamese line), then picked "Fix accuracy + own section, plus AI word matching" on the
decision card. Merge and release stay with the owner.

## Context / problem

Word learning mode colors each word by its part of speech (issue #42, the
[2026-10-07 spec](archive/2026-10-07-pos-original-default-and-tappable-words.md)). On the original line it works
well for the five languages with a real tagger (English, Spanish, German, Japanese, Chinese). The
translation line is mostly guessed:

- `alignAndTokenizeTranslation` splits the translation by spaces (Vietnamese per syllable), then colors
  each piece by: a Vietnamese filler list (gray), a substring match against any original word, a small
  Vietnamese word list, and otherwise the original word at the same relative position.
- The substring match is wrong for short words: the original "I" or "a" (or Spanish "o", "y") matches
  every translated word that contains that letter, so Vietnamese "đi" becomes a pronoun.
- The position guess breaks as soon as word order differs (Japanese → English is close to random), and
  the translation never uses its own language's tagger, even for English, Spanish, German, Japanese or
  Chinese translations.
- Vietnamese two-syllable words ("xu hướng", "thực phẩm", "cũng như") come out in two colors.
- In the owner's example the English line is 9/9 right, the Vietnamese 3 of 10 syllables wrong
  ("xu" verb, "phẩm" adverb, "như" pronoun), and most right ones right by luck.
- Every other original language (French, Korean, Russian, Portuguese, …) runs through English word
  lists and endings, so most words come out "Noun", on the line and on the word card.
- Pronoun (#4DD0E1) and Noun (#4FC3F7) look the same; Particle and Preposition are close.
- "Word learning mode" is a master switch: turning colors off also turns off Tap word for definition.

## Goals

1. A color on the screen is a color we are confident in; a word we cannot place stays plain.
2. The translation line uses its own language's tagger when we have one, and otherwise colors only words
   matched by meaning (one batched word translation per few lines through the chosen translator), or by
   the AI when the learner turns on AI word matching.
3. Languages without a tagger show no colors and the word card shows "Other", not a guessed "Noun".
4. Word colors get their own settings section ("Word colors", Study group) with: the switch, the colored
   lines chips, playing line only, one chip per word type in its own color (tap to hide that color;
   the chips also show which color means what), and Match words with AI.
5. Tap word for definition works with colors off; it stays in Word learning.
6. A clearer palette: every pair of part-of-speech colors at least ΔE2000 ≈ 18 apart on dark cards
   (was 11.5) and ≈ 12.8 on light cards (was 8.9).

## Non-goals

- New taggers for more languages (Vietnamese word segmentation, French, Korean): later, as data files.
- Changing the browser extension's colors.
- Changing which words are tappable or how phrases are selected.

## User-visible behavior

- Settings → Study → Word colors (new section, after Word learning): "Color words by part of speech"
  switch (same preference as before, still on by default), Colored subtitle lines (Original by default),
  Playing line only, the word type chips, Match words with AI (off by default; shown when the
  translation is colored). Word learning keeps Tap word for definition and no longer hides it when
  colors are off.
- The translation line (Translation or Both): words matched to an original word take that word's
  color; unmatched words are gray once the line's matches have arrived, plain before. Translations into
  English, Spanish, German, Japanese or Chinese are colored by their own tagger.
- Lines in a language without a tagger are not colored; the word card's part of speech says "Other".
- New palette: Pronoun yellow, Conjunction teal, Particle coral; the other colors stay.

## Technical constraints / invariants

- Translation: Google's web endpoint or on-device ML Kit, never a service key. Word matching uses the
  same translator the learner picked, through the existing caches; a failure leaves words plain and
  never moves the video off Google.
- AI: Match words with AI is off by default and uses the user's own key only while on. It reuses
  `LineMeanings` (one request per line, only the newest line waits, `AiKeyPacer`), the path
  `AiRequestBudgetTest.preparingMeaningsAheadWhilePlayingStaysWithinTheBudget` already covers; the
  answers also fill the Meaning in this sentence cache.
- Settings: every new setting goes in `SETTING_SPECS` (AI setting: not SHARE) and `SearchableSetting`;
  the new section has a stable key `word_colors`. Strings in all 9 interface languages.
- No hint text in the UI.

## Proposed approach / plan

1. `PartOfSpeech` palette; `LanguageAwareTokenizer`: unknown explicit languages → `OTHER`;
   `hasWordTagger(text, languageCode)`; new `colorTranslationTokens` (own tagger, links, exact whole-word
   matches, Vietnamese word lists incl. two-syllable entries, gray for unmatched once linked, no
   substring or position guess).
2. `data/WordLinks.kt`: `WordLinkStore` (by translation text: original word → translated phrases,
   AI phrases first) with a revision flow used as a `remember` key.
3. `AppViewModel`: when a line starts playing and the translation is colored, translate the original
   words of that line and the next two in one batch and store the links; with Match words with AI on,
   `lineMeanings.prepare` the line and store each answer as a link.
4. Settings: `MoreSettingsSection.WORD_COLORS`, `WordColorSettings`, hidden word types preference,
   Match words with AI preference, search entries, summaries, AI assistant setting, backup specs.
5. Tap word for definition no longer depends on the colors switch.

## Acceptance criteria

- [ ] "There are trends in food much as there are" → "Có những xu hướng trong thực phẩm cũng như có" with
      links trends→xu hướng, food→thực phẩm: "xu hướng" and "thực phẩm" are each one noun span; no syllable
      takes a color by position (unit test).
- [ ] Original "I want a car" never colors "đi"/"nay" through a one-letter substring (unit test).
- [ ] A translation into English is colored by the English tagger (unit test).
- [ ] French and Korean lines get no part-of-speech colors (`OTHER`); English, Spanish, German, Japanese
      and Chinese still do (unit test).
- [ ] Palette pairs stay apart (unit test with the ΔE threshold).
- [ ] Settings search finds every new switch; the section lists under Study (existing tests).
- [ ] Tap word for definition shows and works with colors off.
- [ ] Unit tests, lint, format and complexity checks pass; PR CI green; screenshots dark + light.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest` targeted classes, then PR CI full run | Cloud container, PR CI |
| Android lint/build | `formatCheck complexityCheck lintDebug` | PR CI |
| Managed-device/emulator | Existing settings and word learning UI tests | PR CI |
| Physical-device/manual | Owner's phone: the example video, Both, then Match words with AI on | Owner |
| Live YouTube | Same as above | Owner |

## Risks / edge cases

- One more Google request per few lines while the translation is colored (not the default): words are
  cached, so repeats cost nothing.
- A single-word translation may not be the word the sentence uses ("food" → "đồ ăn" while the line
  says "thực phẩm"): that word stays gray. AI word matching fixes most of these.
- Users who never turned colors off see no change on the original line.

## Release intent

`release:patch` — changes the APK; owner's standing rule is patch releases only.

## Results

- Implemented as planned. Deviation: the AI word matching reuses `LineMeanings` and its numbered
  line-meanings prompt (which already asks for the exact words of the translation), so its answers
  also fill the Meaning in this sentence cache; no new request path.
- Passed locally (cloud container, JDK 21): `WordColorsTest`, `WordLinkingTest`, plus the 35 existing
  unit test classes that touch tokens, settings search/summaries/transfer and the AI assistant
  (377 tests), `formatCheck`, `complexityCheck`.
- PR CI: full unit tests, lint, managed-device tests including the new `WordColorsUiTest` screenshots.
- Not verified: the owner's phone and live YouTube (word-translation request timing, AI matching).
