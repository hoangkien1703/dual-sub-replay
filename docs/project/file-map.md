# Codebase file map

Fast lookup for coding agents—jump straight to the right file before searching the repo.
Kotlin paths are under `app/src/main/java/com/kienhoang/dualsubreplay/` unless noted.

## App entry, player & YouTube WebView (`areas/player.md`)

| Concern | Files |
| --- | --- |
| Process startup / WebView async warmup | `DualSubApplication.kt`, `app/src/main/AndroidManifest.xml` |
| Activity, intents, immersive mode, splash | `MainActivity.kt`, `ui/AppOpenMotion.kt`, `ui/AppOpenSplash.kt` |
| Root UI & layout orchestration | `ui/LearningPlayerRoot.kt`, `ui/DualSubApp.kt` |
| Main ViewModel & state controllers | `ui/AppViewModel.kt`, `ui/AppSettingsStore.kt`, `ui/BrowserTabController.kt`, `ui/WordLearningController.kt`, `ui/SubtitleTranslationPipeline.kt` |
| Persistent WebView (`SingleYouTubePage`) | `ui/YouTubeBrowserScreen.kt`, `ui/PagePollPacing.kt`, `ui/PageWork.kt`, `ui/YouTubeTabAccounts.kt`, `ui/WebTabIcons.kt`, `ui/StuckRowSwipe.kt` |
| Page JS scripts (snapshot, captions, unmute) | `ui/YouTubeWebScripts.kt`, `ui/AutoUnmuteScript.kt`, `ui/PageTranscriptReader.kt`, `ui/ScreenTextScripts.kt`, `ui/LineAudioScripts.kt` |
| Off-screen playback & resume | `playback/WebVideoPlayback.kt`, `playback/VideoResume.kt`, `playback/AdHold.kt`, `app/src/github/java/.../playback/WebVideoPlaybackService.kt`, `EarphoneSessionCallback.kt` (button presses) |
| Ad & sponsor skipping (GitHub build only) | `app/src/github/java/.../ui/AdSkipScripts.kt`, `app/src/github/java/.../data/SponsorSegments.kt` |

## Captions, translation & study (`areas/captions.md`, `areas/translation.md`, `areas/study-tools-and-anki.md`)

| Concern | Files |
| --- | --- |
| Caption fetching & merging | `data/CaptionProvider.kt`, `data/YouTubeCaptionProvider.kt` (+ GitHub-only `src/github/.../data/YouTubeCaptionDownload.kt`), `data/PageFirstCaptionProvider.kt`, `data/SubtitleMerger.kt`, `data/SubtitleStore.kt` |
| Translators | `translation/GoogleWebTranslator.kt`, `translation/OnDeviceTranslator.kt`, `translation/BergamotCatalog.kt`, `translation/BergamotModelStore.kt`, `translation/BergamotNative.kt`, `translation/BergamotTranslator.kt`, `data/ChineseScriptConverter.kt`, `translation/AiSubtitleTranslator.kt`, `translation/SubtitleTranslator.kt` |
| Word tap, selection, Anki & Practice | `ui/PhraseSelection.kt`, `ui/TappedLine.kt` (taps while lines move), `ui/WordCardActions.kt`, `ui/PracticeSession.kt`, `data/VocabularyRepository.kt`, `data/AnkiCardLayout.kt` |
| Explore | `ui/ExplorePage.kt`, `ui/ExploreVideoShelves.kt`, `data/ExploreVideos.kt`, `update/ExploreVideoList.kt` (both builds); GitHub only: `src/github/.../ui/WebBrowser*.kt` and `ui/Web*.kt` (website browser, stub in `src/play`), `mods/` |
| Learner tokenizers & grammar | `data/LanguageAwareTokenizer.kt`, `data/JapaneseMorphology.kt`, `data/GermanGrammar.kt`, `data/GrammarMeaning.kt`, `app/src/main/learner-data/`, packed by `app/learner-data-packing.gradle.kts` (`data/PosModel.kt`, `data/PackedStrokes.kt`) |

## AI assistant, settings, theme & updates (`areas/ai.md`, `areas/settings-and-first-launch.md`, `areas/updates-and-reports.md`)

| Concern | Files |
| --- | --- |
| AI assistant & actions | `assistant/AiAssistantController.kt`, `assistant/AiActions.kt`, `assistant/AiChatClient.kt`, `assistant/AiKeyStore.kt`, `ui/AiAssistantActions.kt`, `app/src/main/assets/ai/assistant-guide.md` |
| Settings UI, summaries, search & transfer | `ui/SubtitleSettingsDialog.kt`, `ui/SettingsSummaries.kt`, `ui/SettingsSearch.kt`, `data/SettingsTransfer.kt` |
| Theme, motion buttons, dialogs & holidays | `ui/theme/Theme.kt`, `ui/theme/MotionButtons.kt`, `ui/FullScreenPage.kt`, `ui/DialogClose.kt`, `ui/HolidayCalendar.kt` |
| Updates, Play build & remote switches | `data/PlayBuild.kt`, `update/RemoteSwitchFetcher.kt`, `data/RemoteMessages.kt`, `app/src/github/java/.../update/AppUpdater.kt`, `app/src/play/java/.../update/AppUpdater.kt` |

## Tests, CI & tooling

| Concern | Files |
| --- | --- |
| Key playback/architecture tests | `app/src/test/.../ui/PlaybackArchitectureTest.kt`, `AutoUnmuteScriptTest.kt`, `BrandMotionRulesTest.kt` |
| Key device tests | `app/src/androidTest/.../ui/PageCpuUseTest.kt`, `PlaybackClockWebViewTest.kt`, `UiEvidence.kt`, `UiMotion.kt` |
| Android CI & previews | `.github/workflows/android.yml`, `pr-preview-auto.yml`, `ui-screenshots.yml` |
| Shard planner & Python tests | `tools/device_test_shards.py`, `tools/device_test_times.json`, `tools/tests/test_*.py` |
| Quality & formatting config | `quality.gradle.kts`, `config/quality/detekt.yml`, `config/quality/format-budget.json` |
