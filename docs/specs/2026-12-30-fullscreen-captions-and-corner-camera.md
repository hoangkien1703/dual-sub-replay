# YouTube's captions in fullscreen, and a level top bar beside a corner camera

## Status

Implemented

## Context & goals

- Problem / trigger: a user's report by mail (v1.13.5, Android 12), checked on Kien's word (2026-12-30).
  1. With the subtitle box off in fullscreen, no subtitles showed at all. Fullscreen is a separate window that
     covers the subtitle panel, but the app still counted the panel as showing its lines, so it hid YouTube's
     captions too (since PR #613).
  2. With a camera hole in a top corner, only the button under it moved down, so ☰ and the AI button sat at
     different heights.
- Goals: always some subtitles in fullscreen; both buttons on one line.
- Non-goals: showing the subtitle panel beside a fullscreen video (the owner's choice, not built); making the side
  panel follow **Fullscreen text size**. That size is for the box over the video, so people can make it very big to
  cover burned-in subtitles ([spec](2026-12-09-fullscreen-text-size.md)); the panel keeps the normal size.

## User-visible behavior & invariants

- Before: fullscreen with the box off hid YouTube's captions while the panel was open behind it. After: YouTube's
  captions show there, if they are on in YouTube. They hide again when fullscreen ends and the panel is back.
- Unchanged: with the box on, YouTube's captions still hide where they would repeat it; a study mode that hides the
  lines (Dictation, Listen first) still hides them everywhere.
- Before: a hole over one corner button moved that button down. After: both buttons, and what runs behind them, move
  down by the same amount. The bar was already that tall. Held sideways, only the button at the hole moves inwards.
- A camera in the middle, or no hole, changes nothing. No new setting or text.

## Plan

1. `pageCaptions` takes `fullscreen`; `DualSubApp` passes `youtubeFullscreenActive`.
2. `topBarRoom` gives both buttons one shared top; `TopBarCorners` lays out the bar with it.

## Acceptance criteria

- [x] Fullscreen without the box shows YouTube's captions, also while the app reads live captions.
- [x] Fullscreen with the box, and hiding study modes, are unchanged.
- [x] A hole over either corner leaves both buttons at the same height, below it.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit | `CaptionVisibilityTest`, `CornerCutoutTest` pass | CI |
| Device | `TopBarCameraUiTest`: both buttons level with a pretend hole; pictures saved | CI emulator |
| Manual | Fullscreen with the box off and YouTube's captions on; the bar on a phone with a corner camera | Real phone |

## Release intent

`release:patch` (no label): reaches the APK.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation (passed / failed / not run): see the PR. Live YouTube and a real corner camera: not run.
