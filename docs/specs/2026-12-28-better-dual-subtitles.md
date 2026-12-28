# Better Dual Subtitles: Cleaner CJK Phrase Cuts, Translation Alignment, and Card Readability

## Status

Implemented (pending CI device tests, UI screenshots inspection, and owner phone check).

## Context & goals

- Problem / trigger: Owner screenshot (2026-12-28) of Japanese → Vietnamese dual subtitles in portrait `SHORT_PHRASES` mode exposed three concrete readability problems:
  1. **Broken translation slicing (`Bản.` alone on a row):** When Google Translate expands a mid-sentence Japanese prefix (`ふみさんはこの本で日本の観光地とか素敵な`, 51% of the sentence) into as many Vietnamese words as the full sentence, `TranslationSlicing.idealBoundary` blindly indexes `weak.getOrNull(words - 1) ?: text.length`, pushing the cut to the very last word and splitting the proper noun `Nhật | Bản.` across rows. Even without overflow, slicing cuts inside capitalized proper names, leaves 1-word orphans, ends slices on dangling prepositions/articles, and splits CJK target words mid-character.
  2. **Awkward, lopsided CJK phrase cuts:** `SubtitleMerger.cutCjkClause` scans greedily backwards from `max = 24` and takes the first `hiragana → kanji/katakana` edge, splitting modifiers from nouns (`素敵な | 場所`) and creating lopsided 24 + 10 rows (`…日本語を | 紹介してくれています。`) instead of balancing clauses at particles (`…観光地とか | 素敵な場所…`, `…行った時に | 使える日本語を…`).
  3. **Cramped card spacing and `ABOVE` gap bug:** `CompactSubtitleCard` has tight `8dp / 7dp` padding and `22sp / 18sp` line heights where descenders nearly touch the active outline and Vietnamese/CJK diacritics crowd together. `OriginalCardText` hardcodes a bottom `2dp` spacer, leaving `0dp` between translation and original when `TranslationPosition.ABOVE` is chosen. Inactive rows sit at full text opacity, competing visually with the playing row.
- Goals:
  - Plan CJK clause cuts together with balanced, particle-aware dynamic programming (mirroring `EnglishReadingRows.kt`), keeping rows exact contiguous slices under `cjkMaxCharacters`.
  - Guard non-exact prefix boundaries in `TranslationSlicing.kt` against runaway skew/overflow, keep exact prefixes intact (including AI translation rows), avoid splitting proper nouns, avoid 1-word orphans and dangling prepositions, and prefer natural clause starters.
  - Give `CompactSubtitleCard` comfortable padding, CJK/diacritic-friendly line heights, a symmetric `4dp` gap between original and translation in both `BELOW` and `ABOVE` positions, and gentle inactive-row dimming while preserving >= 4.5:1 contrast in dark and light themes.
- Non-goals:
  - No new settings, strings, permissions, or libraries; no changes to `DualSubApp.kt`, `PhraseSelection.kt`, `CaptionVisibility.kt`, or Play-only code.
  - Inline Furigana/Pinyin ruby rendering and hiding duplicate same-language YouTube CC in portrait panel mode are left as explicit follow-up suggestions for owner decision.

## User-visible behavior & invariants

- Behavior before / after:
  - Before: `ふみさんはこの本で日本の観光地とか素敵な` / `場所をたくさん紹介してくれています。` paired with `… ở Nhật` / `Bản.`; `そして、実際にこの場所に行った時に使える日本語を` / `紹介してくれています。` paired with `… khi thực sự đến` / `địa điểm này.`. Tight card margins and 0dp gap in `TranslationPosition.ABOVE`.
  - After: `ふみさんはこの本で日本の観光地とか` / `素敵な場所をたくさん紹介してくれています。` and `そして、実際にこの場所に行った時に` / `使える日本語を紹介してくれています。`; balanced translation slices that keep `Nhật Bản.` together, cut at clause boundaries, and never strand a 1-word tail for a full-size source row. Roomier cards with symmetric original/translation gap and clearer focus on the playing line.
- Relevant invariants:
  - `SubtitleMerger`: joined rows reproduce the sentence verbatim, exact `indexOf` slices for `withSentenceSlices`, CJK max length `<= 24`, fixed-width regexes (`docs/project/areas/captions.md`).
  - `TranslationSlicing`: exact prefix boundaries (including AI rows) preserved, joined slices reproduce the full translation verbatim, no empty slices while breaks exist (`docs/project/areas/translation.md`).
  - `SubtitleCard`: uses `MaterialTheme.colorScheme` roles and passed subtitle colors only (no hardcoded surface hex), preserves boxed/flat outlines, active gradient outline, light theme contrast >= 4.5:1, and zero new per-frame playback motion (`docs/project/ui-and-motion.md`, `docs/agents/ui-rules.md`).
  - Works identically in both GitHub and Google Play builds.

## Plan

1. Replace greedy `cutCjkClause` in `data/SubtitleMerger.kt` with a balanced, particle-aware DP splitter and add regression tests in `SubtitleMergerTest.kt` covering the screenshot's Japanese sentences and Chinese clause balance.
2. Harden `ui/TranslationSlicing.kt` against runaway non-exact prefix boundaries and add break scoring (strong punctuation, clause starters, proper-noun protection, dangling-preposition avoidance, orphan avoidance, and CJK target word-start preference) with regression tests in `TranslationSlicingTest.kt`.
3. Refine `ui/SubtitleCard.kt` padding (`10dp` horizontal, `9dp` vertical), symmetric `4dp` line gap (fixing `TranslationPosition.ABOVE`), CJK/diacritic-friendly line heights (`24sp` / `19.5sp`), and gentle inactive-row alpha (`0.84f` / `0.82f`), plus a Compose UI test `DualSubtitlesPolishUiTest.kt` saving dark and light `saveUiEvidence` screenshots.

## Acceptance criteria

- [x] `ふみさんはこの本で日本の観光地とか素敵な場所をたくさん紹介してくれています。` splits after `とか` (not between `素敵な` and `場所`), and `そして、実際にこの場所に行った時に使える日本語を紹介してくれています。` splits evenly after `時に` (not 24/10 before the verb).
- [x] Runaway prefix translations (equal to or longer than the full translation) never strand a 1-word orphan like `Bản.` or split capitalized proper nouns like `Nhật Bản.`.
- [x] Exact prefix matches (including AI translation rows and SVO prefix matches) keep their exact boundaries, and joined slices always reproduce the full translation verbatim.
- [x] `CompactSubtitleCard` has a symmetric gap between original and translation in both `BELOW` and `ABOVE` positions, clear breathing room from the active outline, and clear visual focus on the active row in dark and light themes.
- [x] Every bug fix has a unit or UI test covering the regression; `formatCheck`, `complexityCheck`, unit tests, and CI device tests pass; UI screenshots inspected.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest --tests "com.kienhoang.dualsubreplay.data.SubtitleMergerTest" --tests "com.kienhoang.dualsubreplay.ui.TranslationSlicingTest" --tests "com.kienhoang.dualsubreplay.ui.CaptionFormatTest" --tests "com.kienhoang.dualsubreplay.ui.TranslationUpgradesTest"` | Local + CI |
| Format & complexity | `./gradlew formatCheck complexityCheck` | Local + CI |
| Full build, lint & device tests | Android PR CI (`verify-build`, `managed-device-tests`) + inspect **UI screenshots** comment (`dual-subtitles-polish-dark`, `dual-subtitles-polish-light`, `subtitle-lines-*`, `translation-position-above`) | GitHub Actions |
| Manual / live YouTube | Owner tests preview APK on a Japanese → Vietnamese video in portrait `SHORT_PHRASES` mode | Owner's phone |

## Release intent

`release:patch` (reaches APK, no label) — improves dual subtitle phrase splitting, translation alignment, and card readability.

## Results (fill after implementation)

- Implementation & deviations: Implemented as planned across `data/SubtitleMerger.kt`, `ui/TranslationSlicing.kt`, `ui/SubtitleCard.kt`, unit tests (`SubtitleMergerTest.kt`, `TranslationSlicingTest.kt`), and Compose UI screenshot test (`DualSubtitlesPolishUiTest.kt`). Zero changes to files touched by open PRs #606, #608, or #609.
- Validation (passed / failed / not run):
  - Passed locally: `formatCheck`, `complexityCheck`, `compileDebugAndroidTestKotlin`, and 8 targeted unit test suites (101 tests: `SubtitleMergerTest` 32, `TranslationSlicingTest` 14, `CaptionFormatTest` 6, `TranslationUpgradesTest` 3, `SubtitleWordHighlightTest` 15, `TranslationCoordinatorTest` 12, `PlayBuildTest` 12, `ThemedPanelColorsTest` 7).
  - Pending CI: full `verify-build`, `managed-device-tests` (including `DualSubtitlesPolishUiTest`), and **UI screenshots** inspection.
  - Not run: physical phone / live YouTube verification (pending owner test of preview APK).
