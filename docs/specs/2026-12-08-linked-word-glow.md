# Light up the linked words across both lines

## Status

Implemented (device and phone checks open, see Results). Owner request in the project thread,
2026-12-08: "When you tap a word in the original subtitle, highlight its matching word or phrase in the
translation line at the same time (and vice versa) … only glowing on confident matches, never
guessing. For German separable verbs, both parts can glow together." Follow-up from the owner the
same day: `WordLinkStore` is only filled while the translation line is colored and has no tagger, so
the tap must also match through the single-word translation the tap bar already fetches. Merge and
release stay with the owner. Later the same day, after the first preview, the owner decided the
feature is not needed often: it becomes a Word learning setting, **off by default**.

## Context / problem

Word order differs a lot between Japanese, German or Chinese and English or Vietnamese, so a learner
who taps a word often cannot tell which words of the other line carry it. The app already knows
this in two places:

- `WordLinkStore` (`data/WordLinks.kt`, [better word colors](2026-12-07-better-word-colors.md)): the
  translation words of each original word, but only while Word colors color the translation line
  (Translation or Both; Original is the default) and the translation's language has no tagger
  (`needsWordLinks`). Off by default in practice.
- The tap bar (`ui/PhraseSelection.kt`) translates every selection right away: original words into
  the translation's language, translation words back into the original's. With Meaning in this
  sentence (AI) on, the AI also answers with "exactly the words of that translation that render" the
  selection.

## Goals

1. While Settings → Word learning → Light up matching words is on (off by default), selecting a word
   or phrase in one line of a subtitle lights up the words that carry it in the other line of the
   same subtitle, in both directions, with no extra request.
2. Only confident matches light up: a link or the bar's own translation found as whole words, in
   exactly one place of the other line. Anything else lights nothing.
3. German separable verbs: selecting either part ("stehe" or "auf" in "Ich stehe morgen auf") lights
   the other part too.

## Non-goals

- New translation or AI requests, or filling `WordLinkStore` at tap time (a new revision clears the
  open selection).
- The third line, the TV layout, the word card, English phrasal verbs.
- Position or substring guesses of any kind.

## User-visible behavior

- Tap "food" in "There are trends in food much as there are": the bar shows "thực phẩm", and
  "thực phẩm" in "Có những xu hướng trong thực phẩm cũng như có" gets a soft glow (the selection
  color, lighter than the selection). Tap "thực" in the translation: the bar translates it back; when
  that or a link points at one original word, that word glows.
- When the bar's translation is not in the other line, or is there twice, nothing glows.
- Closing the selection, moving it or playing on removes the glow.
- The tap bar normally sits above the selection. When that would cover the lit-up words (a tap on
  the translation line lights a word in the original line above it), it goes below the selection
  instead, if it fits there.
- Settings → Word learning → "Light up matching words" (`linked_word_glow`, off by default) turns
  it on; with it off nothing changes from before. No hint text on the lines.

## Technical constraints / invariants

- No new request: the glow reads `WordLinkStore`, the bar's translation (`PhraseActions.translate`)
  and, while it is on, the bar's Meaning in this sentence answer. AI stays off by default.
- Only `ui/` code changes; `WordLinkStore` and the translation pipeline stay as they are.
- The new switch is in `SETTING_SPECS` (SHARE: it spends no key), `SearchableSetting`,
  `RESETTABLE_SETTING_KEYS`, the AI assistant's settings (`AiSetting.LINKED_WORDS`), with strings
  in all 9 interface languages.
- Matching runs off the main thread (German grammar reads its tagger).

## Proposed approach / plan

1. `ui/LinkedWords.kt`: `LinkedTap` (the selected line, its tokens and the selected characters) and
   pure `linkedSpans` / `separableVerbParts` functions.
   - Original selected → translation line: the selection's links (`WordLinks.phrasesFor`, AI first),
     else the bar's answers split at `,` `;` `/` and new lines; each answer must match whole words
     (`LanguageAwareTokenizer.phraseSpans`) exactly once. An English answer may drop a leading
     "to", "the", "a" or "an"; a one-word answer may match one word's dictionary form (`baseForm`).
   - Translation selected → original line: each original word whose linked phrase is found once in
     the translation and overlaps the selection, if that word is in the line only once; else the
     bar's answers as above.
   - German: `germanGrammar` matches of `DE_TRENNBARES_VERB` whose evidence touches the selection.
2. `PhraseSelectionController` keeps the shared `linked` tap and the bar's answers for it; the bar's
   translate and meaning-in-sentence calls report their result there (same call, no new request).
3. `SelectableSubtitleText` publishes its selection, and every line of the same subtitle draws the
   glow it finds as a background span at 22 % of the highlight color.

## Acceptance criteria

- [x] Original word → its translation words glow when the bar's translation is found once (unit + UI test).
- [x] Translation word → original word glows through the bar's back translation or a link (unit + UI test).
- [x] Nothing glows when the answer is missing or found twice (unit + UI test).
- [x] Links from `WordLinkStore` win over the bar's answer (unit test).
- [x] German "Ich stehe morgen früh auf": "stehe" lights "auf" and the other way round (unit test on the bundled model).
- [ ] Screenshots checked on the CI emulator (light and dark).
- [ ] Owner's phone check with a real video.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest --tests "*LinkedWordsTest"` | cloud container |
| Android lint/build | `formatCheck complexityCheck lintDebug assembleDebug` | PR CI |
| Managed-device/emulator | `LinkedWordsUiTest` (glow spans + screenshots) | PR CI |
| Physical-device/manual | Tap words both ways on a Japanese/English and an English/Vietnamese video | owner's phone, preview APK |

## Risks / edge cases

- A translation that happens to use the bar's word for a different original word would glow the
  wrong place. The "found exactly once" rule keeps this rare; it is the same bar as word colors.
- A Vietnamese syllable tapped alone translates back to something else and usually glows nothing;
  a link or a selected two-syllable word does better.

## Results

- 2026-12-08, cloud container: `LinkedWordsTest` (11 tests, German on the bundled model),
  `PhraseSelectionTest`, `formatCheck`, `complexityCheck`, `lintDebug`, `assembleDebug` and
  `assembleDebugAndroidTest` pass.
- `LinkedWordsUiTest` (glow spans both ways, no glow without a confident match, glow off when the
  selection closes, dark and light screenshots) runs in PR CI; not run here (no emulator).
- First PR CI run (d2d79c8): all checks green, `LinkedWordsUiTest` 5/5. Screenshots: the glow shows
  in dark and light, but a translation-line tap put the bar right over the lit-up original word.
  Fixed in the next commit: `phraseBarPosition(avoid, windowHeight)` puts the bar below when above
  would cover the lit-up words (`PhraseSelectionTest`, and `LinkedWordsUiTest` now checks the bar
  sits under the translation line).
- Owner decision 2026-12-08 15:17Z: setting, off by default. Added `LINKED_WORDS_PREFERENCE`;
  `LinkedWordsUiTest` checks the switch is off by default in Word learning and that nothing lights
  up while it is off.
- Not checked yet: a real phone with a real video.
