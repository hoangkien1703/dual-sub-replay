# Spec: Shrink subtitles into the floating bubble and keep the bubble visible

- **Date:** 2026-12-18
- **Status:** Implementing
- **Trigger:** User problem report (v1.11.2, via `dualsubreplay.help@gmail.com`) saying subtitles disappear with no obvious button to bring them back after swiping down or tapping `X`, plus owner idea (2026-12-18) to animate the subtitle panel shrinking into the floating logo bubble so users immediately see where the bubble is.
- **Release intent:** Reaches the APK — patch in the next release.

## Problem

1. **Missing-bubble bug in overlay mode:** In `LearningOverlayLayer`, `learningOverlayContent(...) ?: return` ran before checking `overlayState.subtitlesClosedByUser`. Whenever captions had no active line/status text (for example while loading or switching videos), the closed-subtitles floating bubble (`MovableSubtitleFab`) returned early and disappeared completely.
2. **Hard-to-notice bubble on minimize:** Tapping `X` made the subtitle panel or box vanish instantaneously, and swiping the subtitle panel down slid it off the bottom edge—pulling the user's eye away from the floating DualSub logo bubble on the right side. Users could easily think subtitles were gone permanently.

## Acceptance criteria

1. In `LearningOverlayLayer`, when `subtitlesClosedByUser` is true and the bubble is allowed (`isFullscreen || showClosedBubble`), `MovableSubtitleFab` always renders even when `learningOverlayContent(...)` returns `null`.
2. Closing subtitles from `SubtitlePanel` (tap `X` or swipe down), `SideSubtitlePanel` (tap `X` or swipe right), or `LearningSubtitleOverlay` (tap `X`) animates the surface smoothly (~260 ms, `Motion.BrandEasing`, read in `graphicsLayer` only) shrinking and translating straight to the floating bubble's exact saved/default target center before calling `onHide`/`onClose`.
3. When the floating bubble appears right after a user-initiated close, it lands with a brief spring pop (`Motion.pop()`) and a single bounded accent halo ring (~360 ms, `drawBehind`, zero loop during playback).
4. Android's "Remove animations" (animator duration scale 0) makes the shrink and arrival pop instant, and double-tapping `X` during the animation never fires `onHide`/`onClose` twice.
5. No explanatory hint text is added to the UI; all existing closed-subtitle tests stay green, plus new unit tests and a Compose UI regression test + `saveUiMotion` clip cover the fix and animation.

## Plan

1. Add `ui/SubtitleMinimizeMotion.kt` with pure target/transform math (`bubbleTargetCenterPx`, `subtitleMinimizeTransform`, `shouldShowClosedOverlayBubble`) and Compose modifier/state (`rememberSubtitleMinimizeState`, `Modifier.subtitleMinimizeEffect`).
2. Add one-shot `arrivalPulseKey` arrival pop + bounded single-pass ring to `MovableSubtitleFab.kt` (read only in `graphicsLayer`/`drawBehind`).
3. Wire `SubtitleMinimizeMotion` into `SubtitlePanel`, `SideSubtitlePanel` (`DualSubApp.kt`), and `LearningSubtitleOverlay` (`LearningPlayerRoot.kt`), and move the `subtitlesClosedByUser` bubble check in `LearningOverlayLayer` ahead of `learningOverlayContent(...) ?: return`.
4. Record the new UI rule in `docs/agents/ui-rules.md`.
5. Add JUnit4 tests in `SubtitleMinimizeMotionTest.kt` and Compose UI test + `saveUiMotion` clip in `SubtitlesStayClosedTest.kt`.

## Validation

- Local: `./gradlew formatCheck complexityCheck testDebugUnitTest --tests "com.kienhoang.dualsubreplay.ui.SubtitleMinimizeMotionTest" --tests "com.kienhoang.dualsubreplay.ui.MovableSubtitleFabTest" --tests "com.kienhoang.dualsubreplay.ui.SubtitlesClosedByUserTest" lintDebug assembleDebug assembleDebugAndroidTest`
- CI: full `verify-build` and `managed-device-tests` on the PR, plus visual inspection of the PR's **UI screenshots** comment GIF (`subtitle-panel-minimize-to-bubble`).
- Remaining gap: physical phone feel/timing tested by the owner on the PR preview APK.
