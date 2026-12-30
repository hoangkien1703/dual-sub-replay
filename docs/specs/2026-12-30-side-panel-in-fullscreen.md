# The subtitle panel beside a fullscreen video

## Status

Implemented

## Context & goals

- Problem / trigger: with the subtitle box off, fullscreen showed no app subtitles; YouTube's own captions were all
  there was ([spec](2026-12-30-fullscreen-captions-and-corner-camera.md)). Kien's pick (2026-12-30): "Yes, add it".
  This replaces that spec's non-goal on the panel.
- Goals: with the box off, a fullscreen video held sideways keeps the subtitle panel beside it.
- Non-goals: a new setting; a panel in upright fullscreen; any change on a TV or with the box on.

## User-visible behavior & invariants

- Before: fullscreen covered the panel. After: the same panel stays beside the video, with the same divider and the
  same remembered width as in landscape. The video gets 65 to 85 percent of the width (75 at first).
- The panel's X or a swipe gives the video the whole screen. The dimmed bubble brings the panel back. As everywhere,
  subtitles closed by hand stay closed after fullscreen until the bubble is tapped.
- YouTube's captions follow the panel's usual rule: hidden while the panel repeats them, shown while it is closed or
  has no lines.
- Unchanged, the video alone with YouTube's captions: upright fullscreen, **Landscape split view** off, and TVs.
  Unchanged: the subtitle box, when it is on for landscape or fullscreen.
- The video view is one call site, so opening or closing the panel only resizes it and never interrupts playback.
- A camera hole at the panel's edge never covers its buttons.

## Plan

1. `fullscreenPanel` decides between the panel, the bubble and nothing.
2. The fullscreen window lays out the video and the panel in a row; the window behind keeps an empty space.
3. `pageCaptions` counts as fullscreen only without the panel there.

## Acceptance criteria

- [x] Box off, held sideways: the panel shows beside the fullscreen video, once, and YouTube's captions hide.
- [x] Its X gives the full width back, YouTube's captions return, and the bubble reopens the panel.
- [x] The same video view stays in place throughout.
- [x] Upright, split view off, TV, box on: as before.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit | `FullscreenSidePanelTest`, `CaptionVisibilityTest` pass | CI |
| Device | `FullscreenSidePanelUiTest` passes; pictures saved | CI emulator |
| Manual | A real video in fullscreen: panel, X, bubble, divider, word tap | Real phone |

## Release intent

`release:patch` (no label): reaches the APK.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation (passed / failed / not run): see the PR. Live YouTube on a real phone: not run.
