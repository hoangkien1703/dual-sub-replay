# Ignore words, saved-word subtitle highlight, and portrait touch lock below video

## Status

**Touch lock below video removed (2026-12-09).** The owner found it not helpful and asked to remove it. The switch, the shield, its strings, the assistant setting, settings search and backup entry, and its tests are gone; Ignore words and Mark saved words stay. A saved `bottom_touch_lock` value on old installs is no longer read, exported or imported, so it does nothing.

Implemented. Owner authorization on 2026-12-06 ("yes do what you recommend") after reviewing `@lion737`'s Discussion #259 requests from 2026-12-06. Local CI-parity checks (`formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleDebugAndroidTest`, and Python tools tests) all pass; managed-device Compose tests and screenshots run on PR CI; live YouTube / physical-device verification remains open.

## Context / problem

In Discussion #259 (2026-12-06), `@lion737` asked for:

1. **Vocabulary tracking enhancements** (Sluka-style New / Learning subtitle colors, Levels 1–4, Ignore, Known).
   - DualSub Replay already has `KnownWords` (`data/KnownWords.kt`, new-word subtitle marks, `"I know this word"`, Automatic encounters) and FSRS-5 spaced repetition (`#319`).
   - Adding a separate manual Level 1–4 progression would duplicate FSRS-5 and drift out of sync, so we keep FSRS-5 as the single review model and implement the high-value pieces that fit the existing architecture: **Ignore this word** (to exclude proper nouns/names/noise without inflating Known words) and optional **Mark saved words in subtitles** (a warm highlight distinct from new-word marks).
2. **Protective transparent bottom panel** to prevent accidental taps on YouTube's title, comments, and recommended videos below the player in portrait mode (especially when tapping outside the word bar to dismiss and resume playback).
   - Scoped to an opt-in **Touch lock below video** toggle (off by default) for portrait view when the transcript panel is not covering the bottom area, with a visible translucent border and a compact badge (`✕` to unlock, restore pill to lock again) so users never think the page froze.
3. **Declined in this pass:** Manual Level 1–4 buttons (overlaps FSRS-5) and Sluka-style 10-slot left/right swipe/tap Touch Controls (conflicts with native YouTube `WebView` gestures and subtitle word taps). Clarifying question queued for `@lion737` on whether their `0:00` accidental-tap restart note reflects a bug in `v1.9.46` or tapping a recommended video / scrub bar.

## Goals

- **Ignore words (`KnownWordsRepository`):**
  - Store ignored word keys per language in `files/known-words/<language>.ignored` (preserved across Reset all settings, included in full backups under optional `"ignoredWords"`, cleared by Clear known words).
  - Mutually exclusive with Known words (`setKnown(..., true)` un-ignores; `setIgnored(..., true)` un-knows and clears automatic encounter counts).
  - Ignored words are skipped in `videoComprehension` (not counted in total/known/learning/new words or one-new-word lines), skipped in Automatic `countEncounters`, not marked as new or learning in subtitles, and excluded from pre-watch Key words (`WholeTranscriptSheet`).
  - Word card's `More` menu shows **Ignore this word** right under **I know this word** while Known words is on.
- **Mark saved words in subtitles (`mark_learning_words`, off by default):**
  - Switch under `Settings → Word learning`, works whenever the video has a known-word language (even if Known words is off).
  - Tints saved (Practice) words that are neither known nor ignored with a warm amber background from `MaterialTheme.colorScheme.tertiary` (set explicitly in `Theme.kt` for both dark and light themes), visually distinct from new-word highlight tint.
- **Touch lock below video (`bottom_touch_lock`, off by default):**
  - Switch under `Settings → Study tools`.
  - Active only in portrait mode with an active video, outside fullscreen, Shorts, TV layout, YouTube native dialogs, and when the transcript panel is not covering the bottom area.
  - Starts right under the YouTube player (`fittedPortraitPanelTopPx`) and absorbs all pointer events underneath so YouTube comments/recommendations never open by mistake, while `clearPhraseSelectionOnTapElsewhere` on the root `Initial` pass still dismisses the word bar and resumes playback.
  - Sits underneath `LearningSubtitleOverlay` and `AiAssistantOverlay` so floating subtitles remain fully interactive even when dragged over the bottom half of the screen.
  - Shows a subtle outline and a compact top-right lock pill with `✕` to temporarily unlock, plus a bottom-right restore button while unlocked.

## Non-goals

- Manual Level 1–4 progression pills or modifying FSRS-5 scheduling.
- 10-slot left/right swipe/tap gesture configuration over the YouTube `WebView`.
- Fullscreen touch lock (fullscreen has no feed below the video).

## Release intent

`release:patch` (default patch — modifies `app/src/main/**`). Latest stable tag is `v1.9.50`, so expected release version after merge is `v1.9.51` (estimate until reserved).

## Plan

1. `ui/theme/Theme.kt`: set `tertiary` role on dark and light color schemes for warm learning-word highlight.
2. `data/KnownWords.kt`: add `.ignored` persistence, `ignored(language)`, `setIgnored`, `allIgnored`, mutual exclusion with `known`, and `ignored` parameter in `videoComprehension` & `countEncounters`.
3. `data/SettingsTransfer.kt` & `ui/BackupSharing.kt`: add `mark_learning_words` and `bottom_touch_lock` to `SETTING_SPECS` (`SHARE`), and optional `ignoredWords` to `BackupContents` backup/restore.
4. `ui/StudySettings.kt`, `ui/StudyTools.kt`, `ui/SubtitleWordHighlight.kt`, `ui/WordCardActions.kt`, `ui/WholeTranscriptSheet.kt`: wire `markLearningWords`, `bottomTouchLock`, `ignored`, `isLearning`, `learningWordTint`, `"Ignore this word"` menu item, and key-word exclusion.
5. `ui/PortraitBottomTouchLock.kt` & `ui/DualSubApp.kt`: add `shouldShowBottomTouchLock` and `PortraitBottomTouchLock` composable wired below `LearningSubtitleOverlay`.
6. `ui/StudyToolsSettings.kt`, `ui/SettingsSearch.kt`, `assistant/AiActions.kt`, `ui/AiAssistantActions.kt`, `res/values*/strings_study.xml` (all 9 locales): add switches, search entries, AI settings, and localized strings.
7. Update `docs/project/areas/study-tools-and-anki.md`.
8. Add unit tests (`KnownWordsTest`, `SubtitleHighlightTest`, `BackupSharingTest`, `PortraitBottomTouchLockTest`) and Compose UI test with screenshots (`BottomTouchLockAndWordStatusUiTest`).

## Acceptance criteria

1. Marking a word ignored persists across restarts, clears its known/seen status, removes it from `videoComprehension` / `countEncounters` / new-word marks / pre-watch key words, and round-trips through backup/restore; marking it known un-ignores it.
2. Turning on **Mark saved words in subtitles** tints saved (non-known, non-ignored) words distinctly from new words in both dark and light themes; off by default.
3. Turning on **Touch lock below video** blocks touches below the portrait video while allowing `✕` to unlock and the restore pill to re-lock; inactive in landscape, fullscreen, Shorts, TV, native dialogs, or when the transcript panel covers the bottom; off by default.
4. All new settings are in `SETTING_SPECS`, `STUDY_SETTING_KEYS`, `SearchableSetting`, and `AiSetting`, with translations in all 9 interface languages.

## Validation

- **Passed (local):**
  - `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` — 124/124 passed.
  - `./gradlew formatCheck complexityCheck testDebugUnitTest --no-daemon --max-workers=2` — passed (0 formatting violations, 0 code smells across 288 Kotlin files, all unit tests green including `KnownWordsTest`, `SubtitleHighlightTest`, `BackupSharingTest`, `SettingsSearchTest`, `AppLanguageTest`, and `PortraitBottomTouchLockTest`).
  - `./gradlew lintDebug assembleDebug assembleDebugAndroidTest --no-daemon --max-workers=2` — passed (0 lint errors across all 9 locales, debug APK and androidTest APK built).
- **Pending (PR CI):** `verify-build` and `managed-device-tests` (`pixel2Api36DebugAndroidTest`, including `BottomTouchLockAndWordStatusUiTest` with Dark/Light UI evidence screenshots).
- **Not run locally (open):** Physical-device / live YouTube verification (confirming portrait touch lock overlays cleanly under live YouTube videos and pairs smoothly with tapping outside the word bar to resume).
