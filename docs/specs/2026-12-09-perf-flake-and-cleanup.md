# Reliability, build/runtime performance, and AppViewModel cleanup

## Status

Approved for implementation. Owner approved on 2026-12-09 ("ok do all what you recommend"). Ships all app-side improvements in one PR so the owner can verify one preview APK (`docs/agents/owner-preferences.md`).

## Context / problem

A codebase and CI audit on 2026-12-09 identified four high-value app improvements:

1. **Recurring shard-1 device-test flake (`LinkedWordsUiTest`):** 3 of the last 10 CI runs (`48223767398`, `48198608039`, `48189121598`) failed all 7 tests in `LinkedWordsUiTest` on the first try and passed on retry. Root cause: `BackgroundLoaded` in `data/LearnerData.kt` latches `failed = true` permanently for the process if any earlier test triggers `EnglishMorphology` before `LearnerData.useAssets(...)` is called.
2. **Slow debug builds and R8 shrinking from `material-icons-extended`:** `app/build.gradle.kts` pulls in `material-icons-extended` (~11,123 Compose icon classes) even though the app uses only 93 icons (23 already in `material-icons-core` and 70 from `extended`).
3. **Excessive root recompositions and per-row overhead during video playback:**
   - `DualSubUiState` holds 78 fields, including fast-changing `currentIndex`, `activeWordIndex`, `liveOriginal`, and `liveTranslated`. Every spoken-word tick updates `_state`, recomposing `LearningPlayerRoot`, `DualSubApp`, and `DualSubExperience` (56 parameters).
   - `LearningPlayerRoot` also collects `WebVideoBridge.playback` directly at the root just to check `looksLikeSong(...)`, triggering a root recomposition every 1 second while video position advances.
   - `SubtitleWordHighlight.kt` compiles `Regex("\\s+")` per word inside `subtitleWordSpans` and collects 7 separate `StateFlow`s inside `tokenizerRevision()` for every subtitle card.
4. **Monolithic `AppViewModel.kt` (`3,067` lines, 159 methods):** Settings loading/writing/reset, browser tab management, word-learning/AI-meaning lookups, and the subtitle translation pipeline all live in one file, making changes noisy and prone to merge conflicts.

## Goals

- Eliminate the `LearnerData` / `BackgroundLoaded` failure latch when `useAssets()` is called after an early access, fixing the `LinkedWordsUiTest` flake permanently.
- Remove `material-icons-extended` from `app/build.gradle.kts`, keeping `material-icons-core` plus the exact 70 extended Apache-2.0 icons in `ui/AppIcons.kt` with zero visual changes.
- Isolate hot playback ticks (`currentIndex`, `activeWordIndex`, `liveOriginal`, `liveTranslated`) into a dedicated `PlaybackCursor` `StateFlow`, narrow `WebVideoBridge.playback` in `LearningPlayerRoot`, combine `tokenizerRevision()` into 1 `StateFlow`, and hoist `WHITESPACE_RUN` out of `subtitleWordSpans`.
- Extract cohesive collaborators (`AppSettingsStore`, `BrowserTabController`, `WordLearningController`, `SubtitleTranslationPipeline`) out of `AppViewModel.kt` while preserving every public/internal API, settings key, and migration.

## Non-goals

- Changing user-visible UI, settings defaults, backup/share format, or feature behavior.
- Splitting GitHub release APKs by ABI (separate product/updater decision).
- Replacing `material-icons-core` or adding new third-party dependencies.

## User-visible behavior

No intended visual or feature changes. Subtitles, icons, word learning, overlay/fullscreen, AI assistant, and settings behave identically, with fewer unnecessary UI recompositions during playback.

## Technical constraints / invariants

- [Player invariants](../project/areas/player.md): keep exactly one `SingleYouTubePage` WebView; do not alter page scripts or origin checks (`PlaybackArchitectureTest`).
- [Learner data invariants](../project/areas/learner-languages.md): `BackgroundLoaded` must still treat `OutOfMemoryError` as permanent so low-memory devices keep the heuristic rather than crash; Material icons stay Apache-2.0 (already credited in `THIRD_PARTY_NOTICES.md` and `assets/licenses/libraries.txt`).
- [Settings & first launch invariants](../project/areas/settings-and-first-launch.md): keep every `*_PREFERENCE` constant, `SETTING_SPECS`, `SearchableSetting`, and the `initialGuideCompleted` / `initialDailyGoalPromptCompleted` migration intact (`BackupSharingTest`, `SettingsSearchTest`).
- [AI invariants](../project/areas/ai.md): keep `AiKeyPacer` routing and `AiRequestBudgetTest` unchanged.
- [Testing & quality](../quality-and-performance.md): zero new ktlint/detekt violations (`formatCheck`, `complexityCheck`).

## Proposed approach / plan

1. **`data/LearnerData.kt` + `TokenizerRevisions`:**
   - Add an `assetsGeneration` counter incremented in `LearnerData.useAssets(...)` so `BackgroundLoaded` retries after `useAssets()` is attached (while keeping OOM permanent).
   - Add `TokenizerRevisions` single `StateFlow<Int>` bumped by `BackgroundLoaded`, `JapaneseMorphology`, and `WordLinkStore` so `tokenizerRevision()` subscribes to 1 flow instead of 7.
2. **Icons (`ui/AppIcons.kt`, `app/build.gradle.kts`, `ui/*.kt`):**
   - Extract the exact 70 extended icons from `androidx.compose.material:material-icons-extended-android:1.7.8` (Apache-2.0) into `ui/AppIcons.kt` as compact `ImageVector` extension properties in `com.kienhoang.dualsubreplay.ui` using `addPathNodes(...)`.
   - Swap `material-icons-extended` for `material-icons-core` in `app/build.gradle.kts` and remove the 70 extended icon imports in `ui/*.kt`.
3. **Hot playback state & hot-path cleanup (`DualSubUiState.kt`, `AppViewModel.kt`, `DualSubApp.kt`, `LearningPlayerRoot.kt`, `SubtitleWordHighlight.kt`, etc.):**
   - Add `@Immutable data class PlaybackCursor` and `AppViewModel.playbackCursor: StateFlow<PlaybackCursor>` plus `LocalPlaybackCursor` (falling back to `state` when not provided so standalone Compose tests keep working).
   - Update spoken-word ticks, segment index changes, and live caption updates on `_playbackCursor` instead of `_state`; keep `AppViewModel.currentStateSnapshot()` for imperative readers (`studyRunner`, `AiAssistantActions`, `GameController`, `TvExperience`).
   - Move overlay content calculation in `LearningPlayerRoot` into a child overlay host collecting `playbackCursor`, and map `WebVideoBridge.playback` to `looksLikeSong(...)` with `.distinctUntilChanged()`.
   - Hoist `WHITESPACE_RUN = Regex("\\s+")` out of `subtitleWordSpans`.
   - Update `PageCpuUseTest`, `LandscapeLiveCaptureTest`, and `CaptionRecoveryStateTest` to read `playbackCursor` where they assert live cursor values.
4. **Extract collaborators from `AppViewModel.kt`:**
   - Extract `ui/AppSettingsStore.kt` (initial state loading with preserved guide/goal migration, typed write helpers, `resetAllSettings`).
   - Extract `ui/BrowserTabController.kt` (tabs, saved video position, `leftTabUrl` guard).
   - Extract `ui/WordLearningController.kt` (`prepareWordLinks`, `prepareMeaningsAhead`, `meaningInContext`, `LineMeanings`, `translateLineAgain`, `saveFromTapBar`, `saveWord`).
   - Extract `ui/SubtitleTranslationPipeline.kt` (caption persistence, Google/AI/on-device/YouTube translation window loops and window publishing).
5. **Unit tests:**
   - Add `LearnerDataTest.kt`, `AppIconsTest.kt`, and `PlaybackCursorTest.kt`.

## Acceptance criteria

- [x] `BackgroundLoaded` recovers after `LearnerData.useAssets(...)` advances generation, while permanent OOM failures stay latched (`LearnerDataTest`).
- [x] `material-icons-extended` is absent from `app/build.gradle.kts`; all 70 local extended icons build valid 24×24 `ImageVector`s (`AppIconsTest`) and the entire app compiles cleanly (`debug`, `release`, `play`). *(CI compile/tests pending PR run.)*
- [x] Updating `activeWordIndex` / `currentIndex` / live captions updates `playbackCursor` without emitting a new `DualSubUiState` (`PlaybackCursorTest`).
- [x] `AppViewModel.kt` drops below 1,800 lines (`3,067` → `1,783` lines) with settings, browser tabs, word learning, and translation pipeline cleanly extracted.
- [ ] Android PR CI is green (`verify-build` and `managed-device-tests`, zero retries in `LinkedWordsUiTest`, `formatCheck`, `complexityCheck`, `lintDebug`, release APK + Play bundle checks).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` (including new `LearnerDataTest`, `AppIconsTest`, `PlaybackCursorTest`, `BackupSharingTest`, `SettingsSearchTest`, `PlaybackArchitectureTest`, `AiRequestBudgetTest`) | PR CI (Maven Central rate-limited on VM) |
| Format & complexity | `formatCheck`, `complexityCheck` | PR CI |
| Lint & release builds | `lintDebug`, `assembleRelease` (reflection + size checks), `bundlePlay` (Play manifest + DEX checks) | PR CI |
| Managed-device/emulator | Full 357-test suite (`managed-device-tests`), verifying `LinkedWordsUiTest` passes without retry and `PageCpuUseTest` stays within CPU budget | PR CI |
| Physical-device/manual | Owner tests the preview APK on a phone (icons, subtitle playback, overlay, word learning, settings) | Owner phone (not run by agent) |

## Risks / edge cases

- **Imperative readers of `currentIndex` / `liveOriginal`:** Any code reading `viewModel.state.value.currentIndex` or `liveOriginal` directly instead of `currentStateSnapshot()` / `playbackCursor.value` would see stale `-1`/`null`. Every call site in `app/src/main` and `app/src/androidTest` is audited and updated.
- **No-captions live-stream transition:** When `liveFallback` is active and a live stream suddenly starts emitting captions (`liveOriginal` changes from `null` to non-null), both `LiveSubtitlePanel` and `LearningOverlayLayer` observe `playbackCursor` so the no-captions card hides immediately.
- **Settings key scans in tests:** `BackupSharingTest` scans `src/main/java/**/*.kt` for `const val *_PREFERENCE` and `RESETTABLE_SETTING_KEYS`, so moving helpers to `AppSettingsStore.kt` preserves all constant names (`LEARNING_LANGUAGE_PREFERENCE`, `RESETTABLE_SETTING_KEYS`) and `BackupRulesTest` keeps `japanese-dictionary` in `AppViewModel.kt`.

## Release intent

`release:patch` (reaches the shipped APK: `app/src/main/**` and `app/build.gradle.kts` change). Ships in the next release the owner decides on.

## Implementation result

- **`data/LearnerData.kt`, `JapaneseMorphology.kt`, `WordLinks.kt`:** Added `LearnerData.generation` incremented in `useAssets(...)`, generation-scoped failure retry in `BackgroundLoaded` (keeping `OutOfMemoryError` permanent), and single combined `TokenizerRevisions.revision` `StateFlow<Int>`. Added `LearnerDataTest.kt`.
- **Icons (`app/build.gradle.kts`, `ui/AppIcons.kt`, 41 `ui/*.kt` files):** Replaced `material-icons-extended` with `material-icons-core` + exact 70 extended Apache-2.0 icons in `ui/AppIcons.kt` via `PathParser().parsePathString(...).toNodes()` + lazy cache (`AppIconsTest.kt`).
- **Hot playback state & micro-optimizations (`DualSubUiState.kt`, `AppViewModel.kt`, `DualSubApp.kt`, `LearningPlayerRoot.kt`, `LiveSubtitleRecovery.kt`, `SubtitleWordHighlight.kt`, `StudyTools.kt`, `Dictation.kt`, `WholeTranscriptSheet.kt`, `GameController.kt`, `TvExperience.kt`, `AiAssistantUi.kt`, `AiAssistantActions.kt`, 4 `androidTest` files):** Split `PlaybackCursor` `StateFlow` + `LocalPlaybackCursor` out of `DualSubUiState`; added `StateFlow.mapState` (`MappedStateFlow`) so narrowed flows (`keyReady`, `song`, `panelOpen`, `currentPlaybackIndex`) seed frame 1 from the live `StateFlow` value without calling `StateFlow.value` in composition; documented the four cursor fields on `DualSubUiState` and in `docs/project/areas/player.md`; extracted `LearningOverlayLayer` to isolate overlay recompositions; collapsed `tokenizerRevision()` from 7 flows to 1; hoisted `WHITESPACE_RUN`, `LIVE_LANGUAGE_CODE`, `LIVE_WHITESPACE`, and `SHARED_HTTPS_URL` regexes. Added `PlaybackCursorTest.kt` (including a guard against raw `viewModel.state.value.<cursor>` reads).
- **`AppViewModel.kt` cleanup (`3,067` → `1,783` lines):** Extracted `AppSettingsStore.kt`, `BrowserTabController.kt`, `WordLearningController.kt`, and `SubtitleTranslationPipeline.kt` while keeping every public/internal API, setting key, guide/goal migration, and `BackupRulesTest` invariant intact.

## Validation result

- Local Python tool suite (`python3 -m unittest discover -s tools/tests -p 'test_*.py' -v`): passed.
- PR #359 run `48383375058` (`cae3ad9`): `verify-build` (12m 47s), `managed-device-tests` (all 357 tests; `LinkedWordsUiTest` zero retries across both runs), and `CodeQL` / `Analyze (java-kotlin)` all green; release APK `30.23 MB` (`-33 KB` vs `v1.9.60`), emulator App PSS `-14%` total PSS vs `main`.
- Merged `main` (including PR #358's 6-shard parallel CI) and pushed review fixes; final 6-shard PR CI verification pending.

