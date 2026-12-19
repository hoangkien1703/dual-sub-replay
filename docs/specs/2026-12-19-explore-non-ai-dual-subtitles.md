# Explore: Non-AI Dual Subtitles, Subtitle Sync, and Web Video Replay

## Context

In Explore (beta), both **Browse any website** and **Open a video on this phone** already support optional AI captions, but learners who do not use an AI key (or use the Play build where live AI audio captions are stripped) hit two practical gaps:

1. On general websites, many video players serve subtitles from extensionless CDN URLs (`text/plain`), embed `<video>` inside same-origin `<iframe>` elements, or have no caption track at all (leaving only the GitHub-only Live AI chip). Tapping the web subtitle overlay also did not seek/replay the line.
2. When loading an external `.srt`/`.vtt`/`.lrc` subtitle file for either a local video or a web video, there was no way to nudge subtitle timing if the file was slightly ahead or behind the audio.

## Acceptance Criteria

- **Manual subtitle file on any web video (no AI, no new permissions):** When a `<video>` is detected in `WebBrowserScreen`, users can attach a local `.srt`, `.vtt`, or `.lrc` file via `OpenDocument` (`WebSubtitleTier.FILE`). Loaded cues sync to `video.currentTime`, translate automatically through the user's selected non-AI (or AI) translator, and are not overwritten by background DOM/track events until removed or the page navigates.
- **Stronger non-AI web subtitle detection:** `WebBrowserScripts` inspects extensionless `text/plain` / empty content-type responses for WebVTT/SRT signatures (`WEBVTT` or `-->`), checks same-origin `<iframe>` documents for `<video>` elements, and proactively fetches `<track src="...">` when `textTracks` cues have not populated.
- **Tap-to-replay on web videos:** Tapping the dual-subtitle overlay seeks the active web `<video>` back to the active cue's start time (adjusted for any sync offset).
- **Subtitle timing sync (`-0.5s` / `+0.5s` / reset):** Available for both local videos (`ExplorePlayer` / `ExploreSession`) and web videos with track or file subtitles (`WebBrowserScreen` / `WebBrowserSession`), clamped to `±30s`.
- **All 9 interface languages:** All new UI strings exist in `values*/strings_explore.xml` across all 9 locales.
- **Play-build safe:** Zero new permissions, zero new dependencies, works identically on GitHub and Play builds without requiring any AI key.

## Plan

1. Update `WebBrowserScripts.kt` with content-based subtitle sniffing, same-origin iframe `<video>` lookup, `<track src>` fallback fetch, and `window.__dsrSeekVideo(ms)` + `webSeekVideoScript`.
2. Update `WebBrowserSession.kt` with `WebSubtitleTier.FILE`, `useSubtitleFile`/`useSubtitleText`, `clearFileSubtitles`, `subtitleOffsetMs` sync helpers (`shiftedPositionMs`, `formatSubtitleOffset`), and file-tier precedence.
3. Update `WebBrowserScreen.kt` to wire `OpenDocument` subtitle picking, sync offset controls, and tap-to-replay seek in both inline and fullscreen overlays.
4. Update `ExploreSession.kt` and `ExplorePlayer.kt` with `subtitleOffsetMs` sync controls for local videos.
5. Add localized strings in all 9 `strings_explore.xml` files and add JVM unit tests (`WebBrowserSessionTest.kt`, `ExploreLinesTest.kt`).

## Release Intent

Include in the next normal release (Explore beta improvement); no Play manifest or permission changes.

## Validation

- Unit tests: `WebBrowserSessionTest`, `ExploreLinesTest`, `WebSubtitleParserTest`, `WebBrowserUrlTest`.
- CI checks: `formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleDebugAndroidTest`.
