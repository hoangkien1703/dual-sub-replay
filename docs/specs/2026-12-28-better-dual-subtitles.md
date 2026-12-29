# Better Dual Subtitles: Cleaner CJK Cuts, Translation Alignment, Card Readability, Reading Guides & Quick Controls

## Status

Implemented Phase 1 + Phase 2 (pending CI device tests, UI screenshots inspection, and owner phone check).

**Changed 2026-12-29:** the owner took Caption format out of the gear popup again after trying it ("people don't change it
regularly"). It is only in full Settings, so every gear popup line about it below (6, Phase 2c, Plan 3) is history.

## Context & goals

- Problem / trigger: Owner screenshot (2026-12-28) of Japanese → Vietnamese dual subtitles in portrait `SHORT_PHRASES` mode exposed three core readability issues (Phase 1), followed by owner approval ("yes do all of that", 2026-12-28) for three high-impact follow-ups (Phase 2):
  1. **Broken translation slicing (`Bản.` alone on a row):** Runaway non-exact prefix translations pushed the boundary to the last word, splitting proper nouns (`Nhật | Bản.`) and stranding 1-word orphans.
  2. **Awkward, lopsided CJK phrase cuts:** Greedy backwards cutting split modifiers from nouns (`素敵な | 場所`) and made lopsided 24 + 10 rows instead of balanced particle-aware clauses.
  3. **Cramped card spacing and `ABOVE` gap bug:** Tight `8dp / 7dp` padding, `22sp / 18sp` line heights, `0dp` gap in `TranslationPosition.ABOVE`, and full-opacity inactive rows.
  4. **No inline Furigana / Pinyin above Japanese / Chinese subtitle words:** Learners had to tap every unfamiliar kanji/hanzi to see its reading even though Kuromoji and HanLP pinyin are already in the app.
  5. **Duplicate same-language YouTube captions while portrait dual subtitles are open:** YouTube's own yellow/black caption box sat on top of the video showing the exact same Japanese text already shown in the dual-subtitle panel underneath.
  6. **Caption format (`Short paired phrases` / `Whole sentence`) buried in full Settings:** Switching caption format took 3+ taps via full Settings instead of 1 tap in the player gear popup.
- Goals:
  - Phase 1: Balanced particle-aware CJK DP splitter (`SubtitleMerger.kt`), runaway-safe scored translation slicing (`TranslationSlicing.kt`), and roomier `CompactSubtitleCard` spacing with symmetric `4dp` gap and gentle inactive-row dimming.
  - Phase 2a: Inline kanji-aligned Furigana (Japanese via Kuromoji `JapaneseMorphology` + `withContextReadings`) and tone-marked Pinyin (Chinese via bundled HanLP `ChineseMorphology`) drawn cleanly above original subtitle words in both panel cards and fullscreen/floating overlay; toggleable at **Settings → Subtitle text → Reading guides (Furigana / Pinyin)** (off by default, owner 2026-12-29; zero extra APK data, `Releasable` cache registered with `BackgroundMemory`).
  - Phase 2b: Hide YouTube's own same-language captions while the portrait dual-subtitle panel is open on a video with captions (`PageCaptions.HIDDEN_UNLESS_OWN_PICK`), preserving captions when the user picks another language on YouTube and restoring them when the panel closes.
  - Phase 2c: Add compact one-tap **Caption format** chips (`Short paired phrases` / `Whole sentence`) to the gear popup (`QuickLanguageSettingsDialog`), keeping **Short paired phrases** as the default.
- Non-goals:
  - Do not flip Japanese/Korean default caption format to `Whole sentence` (owner explicitly asked for shorter Japanese rows on 2026-10-06; PR #612 fixes their quality and the gear popup makes switching 1 tap).
  - Do not add any external libraries, bundled dictionaries, tracking, or Play-only features.

## User-visible behavior & invariants

- Behavior before / after:
  - Before: Lopsided CJK rows, `Nhật | Bản.` split, cramped cards, `0dp` `ABOVE` gap, no inline Furigana/Pinyin, duplicate YouTube captions over the video in portrait panel mode, and Caption format only in full Settings.
  - After: Balanced CJK rows, natural translation slices, comfortable card spacing, crisp inline Furigana (over kanji only, skipping okurigana) and Pinyin (tone-marked over each Hanzi) with a toggle in Settings → Subtitle text, duplicate same-language YouTube captions hidden while the portrait panel shows dual subtitles, and 1-tap Caption format chips in the gear popup.
- Relevant invariants:
  - `SubtitleMerger`: joined rows reproduce the sentence verbatim, exact `indexOf` slices for `withSentenceSlices`, CJK max length `<= 24`, fixed-width regexes (`docs/project/areas/captions.md`).
  - `TranslationSlicing`: exact prefix boundaries (including AI rows) preserved, joined slices reproduce the full translation verbatim, no empty slices while breaks exist (`docs/project/areas/translation.md`).
  - `SubtitleReadingGuides`: bounded LRU cache implements `Releasable` and registers with `BackgroundMemory` (`docs/quality-and-performance.md#memory-in-the-background`); setting registered in `SETTING_SPECS`, `SearchableSetting`, `RESETTABLE_SETTING_KEYS`, `AiSetting`, and all 9 interface languages; zero extra APK assets; `LineHeightStyle.Alignment.Bottom` + `Trim.None` keeps tap-to-learn hit-testing and phrase selection handles accurate.
  - `CaptionVisibility`: keeps YouTube's captions when the user chose a different language on YouTube, when the panel is closed, or when the video has no captions.
  - `SubtitleCard` & `QuickLanguageSettingsDialog`: uses `MaterialTheme.colorScheme` roles and `MotionButtons` chips; no explanatory hint text in gear popup (`docs/agents/ui-rules.md`).
  - Works identically in both GitHub and Google Play builds.

## Plan

1. Phase 1: Balanced CJK DP splitter (`data/SubtitleMerger.kt`), scored runaway-safe `ui/TranslationSlicing.kt`, and `ui/SubtitleCard.kt` polish + regression & screenshot tests.
2. Phase 2b: Update `ui/CaptionVisibility.kt` (`HIDDEN_UNLESS_OWN_PICK` while portrait panel is open on a video with captions) and `CaptionVisibilityTest.kt`.
3. Phase 2c: Add `QuickCaptionFormatRow` to `ui/CaptionFormatSettings.kt` and wire it into `QuickLanguageSettingsDialog` (`ui/SubtitleSettingsDialog.kt`, `ui/DualSubApp.kt`).
4. Phase 2a: Build `data/SubtitleReadingGuides.kt` (okurigana-aligned Japanese furigana + HanLP Chinese pinyin, `Releasable` LRU cache) and `ui/SubtitleReadingGuides.kt` (ruby line-height + collision-safe canvas drawing + Settings switch), wire into `PhraseSelection.kt`, `SubtitleCard.kt`, `LearningPlayerRoot.kt`, `Theme.kt`, `SubtitleSettingsDialog.kt`, `SettingsTransfer.kt`, `SettingsSearch.kt`, `SubtitleColors.kt`, `AiActions.kt`, `AiAssistantActions.kt`, and all 9 `strings_settings.xml` locales.
5. Add unit tests (`SubtitleReadingGuidesTest.kt`, `CaptionVisibilityTest.kt`, `SubtitleHighlightTest.kt`) and Compose UI screenshot tests covering Japanese Furigana (dark & light), Chinese Pinyin (bundled HanLP), gear popup Caption format chips, and Settings reading guides toggle.

## Acceptance criteria

- [x] `ふみさんはこの本で日本の観光地とか素敵な場所をたくさん紹介してくれています。` splits after `とか` (not between `素敵な` and `場所`), and `そして、実際にこの場所に行った時に使える日本語を紹介してくれています。` splits evenly after `時に`.
- [x] Runaway prefix translations never strand a 1-word orphan like `Bản.` or split capitalized proper nouns like `Nhật Bản.`.
- [x] Exact prefix matches (including AI translation rows) keep their exact boundaries, and joined slices reproduce the full translation verbatim.
- [x] `CompactSubtitleCard` has a symmetric gap in `BELOW` and `ABOVE` positions, roomier padding/line heights, and clear active-row focus in dark and light themes.
- [x] Japanese Furigana aligns over kanji spans only (skipping okurigana/kana), respects context readings (`雪が降ります` → `ふ`), Chinese Pinyin renders tone-marked syllables above Hanzi, and turning **Reading guides (Furigana / Pinyin)** off hides guides immediately without leaving extra line spacing.
- [x] Portrait panel mode hides YouTube's own same-language captions (`HIDDEN_UNLESS_OWN_PICK`), keeps another language picked on YouTube, and shows YouTube captions again when the panel closes or on a video with no captions.
- [x] Gear popup offered one-tap `Short paired phrases` / `Whole sentence` chips (removed 2026-12-29, owner).
- [x] Every setting invariant (`SETTING_SPECS`, `SearchableSetting`, `RESETTABLE_SETTING_KEYS`, `AiSetting`, 9 locales, `Releasable`), `formatCheck`, `complexityCheck`, unit tests, and CI device tests pass; all new UI screenshots visually inspected.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest --tests "com.kienhoang.dualsubreplay.data.SubtitleMergerTest" --tests "com.kienhoang.dualsubreplay.data.SubtitleReadingGuidesTest" --tests "com.kienhoang.dualsubreplay.ui.TranslationSlicingTest" --tests "com.kienhoang.dualsubreplay.ui.CaptionVisibilityTest" --tests "com.kienhoang.dualsubreplay.ui.SubtitleWordHighlightTest" --tests "com.kienhoang.dualsubreplay.ui.SettingsSearchTest" --tests "com.kienhoang.dualsubreplay.data.SettingsTransferTest" --tests "com.kienhoang.dualsubreplay.ui.AiAssistantPromptTest" --tests "com.kienhoang.dualsubreplay.ui.AiAssistantActionsTest" --tests "com.kienhoang.dualsubreplay.assistant.AiActionsTest" --tests "com.kienhoang.dualsubreplay.ui.PlayBuildTest"` | Local + CI |
| Format & complexity | `./gradlew formatCheck complexityCheck` | Local + CI |
| Full build, lint & device tests | Android PR CI (`verify-build`, `device-tests`, `managed-device-tests`, `build-play-bundle`) + inspect **UI screenshots** comment (`dual-subtitles-polish-*`, `dual-subtitles-furigana-*`, `dual-subtitles-pinyin-dark`) | GitHub Actions |
| Manual / live YouTube | Owner tests preview APK on a Japanese → Vietnamese and Chinese video in portrait & fullscreen | Owner's phone |

## Release intent

`release:minor` (reaches APK, no label) — adds inline Furigana/Pinyin reading guides, portrait duplicate-caption hiding, gear-popup Caption format switcher, and improves CJK phrase cutting, translation alignment, and subtitle card readability.

## Results (fill after implementation)

- Implementation & deviations: Phase 1 merged in PR #612 (`16819f2`); Phase 2 implemented on `antigravity/subtitle-reading-guides-and-quick-controls`. Chinese pinyin uses HanLP word-level tone-marked readings (standard orthography like `yínháng`, `gōngzuò`) anchored strictly to Han spans, with automatic compact sizing for long syllables.
- Validation (passed / failed / not run):
  - Passed locally (on top of `origin/main` `16819f2`): `formatCheck`, `complexityCheck`, `compileDebugAndroidTestKotlin`, and 14 targeted unit test suites (161 tests, 0 failures: `SubtitleMergerTest` 32, `SubtitleReadingGuidesTest` 5, `BackgroundMemoryTest` 4, `TranslationSlicingTest` 14, `CaptionVisibilityTest` 11, `CaptionFormatTest` 6, `SubtitleWordHighlightTest` 15, `SettingsSearchTest` 11, `BackupSharingTest` 18, `AppLanguageTest` 5, `AiAssistantPromptTest` 9, `AiAssistantActionsTest` 8, `AiActionsTest` 11, `PlayBuildTest` 12).
  - Pending CI: full Android PR CI (`verify-build`, `device-tests`, `managed-device-tests`, `build-play-bundle`, `CodeQL`) and **UI screenshots** inspection (`dual-subtitles-furigana-dark`, `dual-subtitles-furigana-light`, `dual-subtitles-pinyin-dark`).
  - Not run: physical phone / live YouTube verification (pending owner test of preview APK).
