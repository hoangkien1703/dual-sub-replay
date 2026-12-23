# Keep YouTube captions the learner picked in another language

## Status

Implemented

## Context & goals

- Problem / trigger: [issue #538](https://github.com/hoangkien1703/dual-sub-replay/issues/538), comment of
  2026-12-23. A learner of three languages sets YouTube's own CC to one language and reads the app's two lines with it.
  In landscape YouTube's captions disappear, so the third language is gone.
- Cause: with the subtitle box over the video the app hides YouTube's captions, so the same line does not show twice.
  It hid them whatever their language.
- Goals: captions in a language the app is not showing stay visible in landscape, fullscreen and the
  scroll-friendly overlay.
- Non-goals: styling or enlarging YouTube's captions (they belong to YouTube's player), loading a second
  caption track in the app, a new setting.

## User-visible behavior & invariants

- Before: YouTube's CC disappears over the subtitle box. After: it stays when the learner chose another language (or
  YouTube's auto-translate) in YouTube's CC menu. The subtitle box can be dragged up, away from it.
- Unchanged: captions in the app's own language still hide there. Live subtitles read YouTube's captions, so
  those still hide, and listening practice, dictation and lines set to Only when paused or Never still hide everything.
- Unchanged: on a new video the app first moves YouTube's CC to the spoken language
  (`webCaptionTrackSyncScript`), and only a pick made after that counts as the learner's.
- The page's playback, controls and caption settings are never changed by this.

## Plan

1. `sync.run()` already knows when the page shows another track than the app's because the user picked it. It
   now puts `data-dual-sub-own-captions` on the page's root element while that track is in another language.
2. The style that hides YouTube's captions leaves out a page with that mark (`PageCaptions.HIDDEN_UNLESS_OWN_PICK`).

Rejected: a "Keep YouTube's captions" switch. The app can tell by itself, and few would find the switch.

## Acceptance criteria

- [x] A pick in another language stays visible over the subtitle box; the app's own language stays hidden.
- [x] Live subtitles and the study modes hide every caption as before.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `CaptionVisibilityTest` | JVM, CI |
| CI / device tests | `BrowseWebViewLifecycleTest.captionsPickedInAnotherLanguageStayOverTheVideo` in a real WebView | GitHub Actions |
| Manual / live YouTube | Play a video with several caption languages, choose another one in YouTube's CC menu, turn the phone: both show | Phone |

## Release intent

`release:patch` (reaches the APK, no label): fixes captions that disappear in landscape.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: CI; not tried on a phone yet.
