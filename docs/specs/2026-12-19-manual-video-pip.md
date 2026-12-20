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
- **Supported non-YouTube web videos:** helpers exist (`BindWebVideoPip`, excluding `youtube.com`,
  `*.youtube.com` and `youtu.be`) but are not connected to a screen yet.
- **YouTube tabs (`YouTubeBrowserScreen.kt`):** Excluded from PiP and unchanged from main. The
  earlier workarounds (forcing play, pause diagnostics, background-audio and Next actions) were
  removed.

## Acceptance criteria and validation

- Settings → Explore → Floating window (PiP) offers opt-in Automatic PiP (off by default);
  Settings → Explore → PiP subtitles picks the lines, position, size and opacity.
- YouTube URLs never arm or enter PiP (`canWebVideoPip` returns `false`).
- Local Explore videos arm PiP when opted in and playing on phones
  (never on TV, never when paused).
- Aspect ratio is clamped into Android's valid PiP range (`0.42..2.39`) with `16:9` fallback.
- Native PiP controls expose clean Play/Pause actions bound directly to `VideoView` or the
  non-YouTube web `<video>`.
- Unit tests cover source gating, aspect ratio clamping, PiP action selection, and caption lines.

## Release intent

Patch. No signing or version changes.
