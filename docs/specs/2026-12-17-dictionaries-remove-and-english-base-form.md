# Removable built-in dictionaries (long-press delete) and English base-form word lookup

## Status

In progress. Owner asked on 2026-12-17 to bundle both follow-ups into one PR:
- `jhonecard` (Discussion #81, comment 20377563, 2026-12-14): allow removing pre-installed dictionaries per language and hide the trash icon until long-press.
- `25kiuo` (Discussion #81, 2026-12-16): when tapping an inflected English word like `felt` in a sentence, show its base form (`feel`) and grammatical form (`Past tense` / `Past participle`) and avoid translating homograph verb forms as unrelated nouns (e.g. `felt` → "毛毡" fabric).

## Context / problem

1. **Dictionaries (`data/Dictionaries.kt`, `ui/DictionaryChooser.kt`):**
   - Today only learner-added dictionaries can be removed, and every own row permanently shows a trash icon.
   - Learners who want to replace a pre-installed dictionary with their own URL parameters (interface language, transcriptions, pronunciation variant) cannot remove the built-in entry, and always-visible delete buttons clutter the card and invite accidental taps.
2. **English inflected word lookup (`data/EnglishMorphology.kt`, `ui/PhraseSelection.kt`, `ui/WordLearningSheet.kt`):**
   - `EnglishMorphology` already computes `baseForm` (`feel`) and `conjugationForm` (`PAST` / `PP`), and `AnalyzedToken.meaningQuery` already lets a token translate its base form when the surface word alone reads as another word (used by Japanese `降ります` → `降る`).
   - However, `EnglishMorphology` never sets `meaningQuery` for homograph verb forms (`felt`, `left`, `saw`, `rose`, `led`, `leaves`, `lives`, etc.), the tap bar ignores `meaningQuery` and sends the raw surface word (`felt` → "毛毡"), the tap bar never displays the base form or inflection, and the word card has no English inflection line (unlike Spanish and German).

## Goals

- Let learners remove built-in dictionaries per language (and restore built-ins for that language when any are hidden).
- Keep the Dictionaries card clean by hiding the delete icon on every row until the learner long-presses that row.
- Translate homograph English verb forms (`felt` → `feel`, `left` → `leave`, `saw` → `see`, `rose` → `rise`, `leaves` → `leave`, etc.) using their verb base form in both the tap bar and word card, while keeping literal noun/adjective uses (`a piece of felt`, `turn left`, `a red rose`, `green leaves`) untouched.
- Show the word's base form and inflection in the tap bar (e.g. `feel · Past tense`) and the English form in the word card (`Form: Past tense`), localized across all 9 interface languages.

## Non-goals

- No bundled English root/affix (etymology) dictionary (`25kiuo`'s second idea would require a vetted, licensed offline dataset; learners can already add a web root/affix dictionary in Dictionaries). Update 2026-12-21: the project wrote its own list instead, see [word parts on the word card](2026-12-21-word-parts-on-word-card.md).
- No explanatory hint text in the Dictionaries card (owner UI rule, 2026-11-27).
- No change to non-homograph `-ing` verb queries (e.g. `looking` stays `looking` in quick translation).

## User-visible behavior

1. **Dictionaries card:**
   - Rows show only the book icon, name, and site domain by default (no trash icon).
   - Long-pressing any row for a known language (built-in or learner-added) triggers haptic feedback and reveals the delete icon on that row; tapping the delete icon removes it (built-ins are hidden for that language only). Tapping the row while its delete icon is visible cancels remove mode; tapping normally opens the dictionary page.
   - When at least one built-in dictionary is hidden for the current language, a **Restore built-in** button appears next to **Add a dictionary** to bring that language's built-in dictionaries back.
   - When the line language is unknown (`null`), only Wiktionary is listed and cannot be removed (so the card never becomes empty with no Add button).
2. **Tap bar & word card:**
   - When a single tapped token has `meaningQuery`, the tap bar translates `meaningQuery` (covering both English homograph verbs and Japanese context-disambiguated verbs) while keeping the original tapped word for Copy, Pronounce, Dictionaries, and linked-word highlighting.
   - When a single tapped word is inflected, the tap bar displays a compact secondary line below the translation: for English, `<baseForm> · <inflection>` (e.g. `feel · Past tense`, `feel · Past participle`, `child · Plural`, `big · Comparative`); for other languages with a `baseForm`, `Dictionary form: <baseForm>`. It disappears when selecting a phrase.
   - The word card keeps `Dictionary form: feel` and adds `Form: Past tense` (etc.) below it via `EnglishWordForm`, matching `SpanishVerbForm` and `GermanWordForm`.

## Technical constraints / invariants

- New preference key `HIDDEN_DICTIONARIES_PREFERENCE = "hidden_dictionaries"` registered in `SETTING_SPECS` (`data/SettingsTransfer.kt`) as `backup(S)` (backups only, never shared with friends).
- All new UI strings added across all 9 interface languages (`values`, `values-az`, `values-es`, `values-in`, `values-ja`, `values-ko`, `values-pt-rBR`, `values-vi`, `values-zh-rCN`).
- Use `ui/theme/MotionButtons.kt` components and `MaterialTheme.colorScheme` roles; verify Dark and Light screenshots in CI.
- `AMBIGUOUS_VERB_FORMS` only remaps `meaningQuery` when the base form itself translates cleanly as the verb (skipping base forms that are strong noun traps like `bear`, `wind`, `ring`, `sink`, `stick`, `fall`, `light`, `lie`).

## Plan

1. `data/Dictionaries.kt` + `data/SettingsTransfer.kt`: add `HiddenDictionary`, `HIDDEN_DICTIONARIES_PREFERENCE`, `parseHiddenDictionaries`, `encodeHiddenDictionaries`, `hasHiddenBuiltIns`, and `hidden` filter in `dictionariesFor`.
2. `ui/DictionaryChooser.kt` + `res/values*/strings_dictionaries.xml`: long-press `combinedClickable` to reveal delete icon per row, allow removing built-in entries per language, show **Restore built-in** when any are hidden.
3. `data/EnglishMorphology.kt` + `data/LanguageAwareTokenizer.kt`: add `AMBIGUOUS_VERB_FORMS` → `meaningQuery` for `VERB` tokens (plus `dive dove dived` in `IRREGULAR_VERBS`), expose `EnglishInflection`, `EnglishWordDetails`, `englishWordDetails`, `EnglishMorphology.wordDetails`, and `internal fun isEnglishCode`.
4. `ui/EnglishWordForm.kt`, `ui/WordLearningSheet.kt`, `ui/PhraseSelection.kt` + `res/values*/strings_practice.xml`: add `EnglishWordForm` in the word card, `rememberTapBarBaseForm` in the tap bar, and use `meaningQuery` in tap-bar quick translation.
5. Add unit tests (`DictionariesTest`, `EnglishMorphologyTest`) and device UI tests with `saveUiEvidence` (`DictionariesAndControllerGuideUiTest`, `PhraseSelectionUiTest`, `WordLearningDialogTest`). Update `docs/project/areas/study-tools-and-anki.md` and `docs/project/areas/learner-languages.md`.

## Acceptance criteria

- [ ] Built-in dictionaries can be removed per language without affecting other languages, persist across encode/parse, and can be restored (`DictionariesTest`, `DictionariesAndControllerGuideUiTest`).
- [ ] Delete icon is hidden by default and appears only after long-pressing a dictionary row (`DictionariesAndControllerGuideUiTest`, Dark & Light screenshots).
- [ ] `felt`, `left`, `saw`, `rose`, `led`, `leaves`, `lives`, etc. as `VERB` set `meaningQuery` to their base form (`feel`, `leave`, `see`, `rise`, `lead`, `leave`, `live`), while noun/adjective uses (`a piece of felt`, `turn left`, `a red rose`, `green leaves`) keep `meaningQuery == null` (`EnglishMorphologyTest`).
- [ ] `EnglishMorphology.wordDetails` distinguishes `PAST` (`I felt happy`) vs `PAST_PARTICIPLE` (`I have felt happy`), `-ing`, 3rd-person singular, plural, comparative, and superlative (`EnglishMorphologyTest`).
- [ ] Tap bar translates `meaningQuery` for `felt` (`feel`) and shows `feel · Past tense`, while `looking` still translates `looking` (`PhraseSelectionUiTest`).
- [ ] Word card shows `Dictionary form: feel` and `Form: Past tense` (`WordLearningDialogTest`).
- [ ] `HIDDEN_DICTIONARIES_PREFERENCE` is registered in `SETTING_SPECS` as `backup(S)` (`BackupSharingTest`).

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Formatting, complexity, lint, unit tests | PR CI `verify-build` (`formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleDebugAndroidTest`) | GitHub Actions CI (local Maven Central returned HTTP 429) |
| Device UI tests & screenshots | PR CI `managed-device-tests` + `ui-screenshots.yml` (inspect Dark & Light screenshots for Dictionaries, tap bar, and word card) | GitHub Actions CI |
| Real Google Translate / phone feel | Preview APK on owner's phone | Owner phone test |

## Release intent

Patch release (no `release:skip`; changes `app/src/main/**`). Ships in the next release after owner phone test and merge.
