# Fix Local Video tap bar pause, language isolation, AI panel, and center play button

## Status

Approved for implementation (owner OK 2026-12-22: "let's do as your suggestion and decide on your own. I will test later.").

## Context & goals

- Problem / trigger: `@jhonecard` reported three bugs and two suggestions in [Discussion #81](https://github.com/hoangkien1703/dual-sub-replay/discussions/81#discussioncomment-20634046) for Explore → Open Local Video:
  1. Tapping a word in a local video subtitle does not pause the local video (`LocalPhraseSelection` remained bound to YouTube's `webController::pause`).
  2. AI features appear to do nothing in Local Video (`Study → Sentence → Explain the Grammar with AI` and `Tap Bar → Translate → Ask AI`): `ExplorePage` renders inside a `FullScreenPage` `Dialog` window above the Activity window where `AiAssistantOverlay` is drawn, so the panel opens behind `ExplorePage`.
  3. Tap Bar functions (Dictionaries, Pronunciation, Default Translation, Meaning in this Sentence) mix up languages across videos: `LocalPhraseSelection` used YouTube's `state.resolvedSourceLanguage` / `state.targetLanguage` instead of `ExploreSession.spoken` / `ExploreSession.target`, and `WordLearningController.meaningInContext` matched `segment.id` (`0, 1, 2…`) against YouTube's `state.value.segments`.
  4. Suggestion: add a center Play/Pause button on the local video overlay (matching YouTube mode).
- Goals:
  - Scope Local Video's `LocalPhraseSelection` controller and `PhraseActions` to the active `ExploreSession` (local `VideoView` pause/resume/play-mode hold, local `spoken`/`target` languages, local `segments`, local Dictionaries dialog).
  - Prevent `WordMeaningInContext` / `WordLearningController` from matching another video's segment by index ID alone.
  - Render `AiAssistantOverlay` inside `ExplorePage`'s `FullScreenPage` while Explore is open (and suppress the Activity-level one so strictly one instance is mounted), pausing local playback when the panel opens and supplying the local line context.
  - Add a center Play/Pause button on `LocalVideoPlayerSurface` while controls are visible.
- Non-goals:
  - `.mp3` audio-only playback in Explore (tracked separately).
  - Changing YouTube player behavior or Play build hooks (Explore is GitHub build only).

## User-visible behavior & invariants

- Behavior before / after:
  - Tapping a word in Local Video pauses the local video immediately; dismissing the tap bar resumes it if the tap bar was what paused it.
  - Dictionaries, Pronunciation, Default Translation, Meaning in this Sentence, Save to Practice, and Add to Anki in Local Video always use the current local video's spoken and target languages (updating immediately when switching videos or changing languages).
  - Tapping **Explain the Grammar with AI** (in Study → Sentence) or **Ask AI** (in Tap Bar → Translate) opens the AI assistant panel visibly on top of Local Video and pauses playback.
  - Tapping the local video shows a centered circular Play/Pause button alongside the bottom seek/controls bar.
- Relevant invariants:
  - GitHub build only for Explore (`ui-rules.md#explore-videos-on-the-phone`); no new permissions; `DualSubTheme` and `ui/theme/MotionButtons.kt` `IconButton`; video overlay stays dark on both Light and Dark themes.
  - Strictly one `AiAssistantOverlay` mounted at any time so pending questions are never double-sent.
  - No new automatic AI paths (`AiKeyPacer` invariant unchanged).

## Plan

1. Add `ExplorePhraseActions.kt` with a pure `buildLocalPhraseActions(...)` factory and `BindLocalPhraseActions` composable that scopes `PhraseSelectionController`, `PhraseActions`, `DictionaryChooserDialog`, and pause/resume/language wiring to one `ExploreVideo` session.
2. Extend `ExploreActions` (`ExploreSession.kt` / `AppViewModel.kt`) with `translateText`, `meaningInContext`, and `saveSelection` callbacks using explicit languages and local segments; guard `WordLearningController.meaningInContext` and `WordMeaningInContext.meaningContext` against cross-video segment ID collisions (`it.originalText == segment.originalText` and `emptyList()` when `videoId == null`).
3. Wire `LocalPhraseSelection` + `clearPhraseSelectionOnTapElsewhere` into `ExploreVideo` (`ExplorePlayer.kt`), add the centered Play/Pause button to `LocalVideoPlayerSurface`, and report the active local `AiScreenLine` + pause on AI panel open.
4. Hoist `AiAssistantOverlay` into `ExplorePage`'s `FullScreenPage` while `showExplore` is true (`LearningPlayerRoot.kt`, `DualSubApp.kt`, `ExplorePage.kt`, `AiAssistantUi.kt`) so AI features open visibly above Local Video, with proper `BackHandler` / `backClosesPage` handling.
5. Add unit tests (`ExplorePhraseActionsTest.kt`, `WordMeaningInContextTest.kt`) and instrumented UI test coverage in `ExploreUiTest.kt` that fail without the fixes.

## Acceptance criteria

- [ ] Tapping a word in Local Video pauses local playback and uses the local video's spoken/target languages for Dictionaries, Pronunciation, Default Translation, Meaning in this Sentence, Save, and Anki.
- [ ] Switching local videos or changing spoken/target language immediately updates Tap Bar languages without leaking YouTube or previous-video languages.
- [ ] `meaningContext` never mixes a local video segment with a YouTube segment sharing the same numeric `id`.
- [ ] Opening AI assistant from Local Video (`Explain the Grammar with AI` or `Ask AI`) displays `AiAssistantPanel` above `ExplorePage` and closes cleanly on Back.
- [ ] Local video controls show a centered Play/Pause button (`explore_center_play_pause`) when controls are visible.
- [ ] Failing-without-fix unit tests and Compose UI tests pass in CI, and Light/Dark UI screenshots look clean.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest --tests "com.kienhoang.dualsubreplay.ui.ExplorePhraseActionsTest" --tests "com.kienhoang.dualsubreplay.ui.WordMeaningInContextTest" --tests "com.kienhoang.dualsubreplay.ui.ExploreLinesTest"` | Local VM |
| Formatting & complexity | `./gradlew formatCheck complexityCheck` | Local VM |
| Full CI & device tests | PR CI (`verify-build`, `managed-device-tests`, `ui-screenshots`) | GitHub Actions |
| Manual / physical phone | Owner tests preview APK on phone with Arabic/Hebrew local videos, Tap Bar, AI, and center Play/Pause | Owner's phone |

## Release intent

`release:patch` (no label) — reaches the shipped APK (`app/src/main/**`).

## Results (fill after implementation)

- Implementation & deviations:
- Validation (passed / failed / not run):
