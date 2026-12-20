# Automatic picture-in-picture for supported video sources

## Status and plan

Device diagnostics (`ProblemLog`, 2026-12-20 on OnePlus Android 16) confirmed that
YouTube mobile web (`m.youtube.com`) explicitly invokes `HTMLMediaElement.pause()` from
its own web player script immediately after `playing` in PiP (matching Chrome on Android,
where YouTube mobile web does not support PiP).

To stay compliant with YouTube Terms of Service and Google Play policies and avoid a broken
resume loop, automatic PiP is scoped strictly to supported sources:

- **Local videos in Explore (`ExplorePlayer.kt`):** Native Android `VideoView` + `MediaPlayer`
  with clamped video aspect ratio, Play/Pause PiP remote actions, and dual-subtitle overlay.
- **Supported non-YouTube web videos (`WebBrowserScreen.kt`):** Standard `http`/`https` HTML5
  videos, explicitly excluding `youtube.com`, `*.youtube.com`, and `youtu.be`.
- **YouTube tabs (`YouTubeBrowserScreen.kt`):** Explicitly excluded from PiP (`autoEnterEnabled`
  remains `false`).

## Acceptance criteria and validation

- Settings → Video → Picture-in-picture & playback offers opt-in Automatic PiP (off by default).
- YouTube URLs never arm or enter PiP (`canAutoPip` and `canWebVideoPip` return `false`).
- Local Explore videos and non-YouTube web videos arm PiP when opted in and playing on phones
  (never on TV, never when paused).
- Aspect ratio is clamped into Android's valid PiP range (`0.42..2.39`) with `16:9` fallback.
- Native PiP controls expose clean Play/Pause actions bound directly to `VideoView` or the
  non-YouTube web `<video>`.
- Unit tests cover source gating, aspect ratio clamping, PiP action selection, and caption lines.

## Release intent

Patch. No signing or version changes.
