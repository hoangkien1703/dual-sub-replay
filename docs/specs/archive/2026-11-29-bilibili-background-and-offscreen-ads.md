# Bilibili background play and ads with the screen off

## Status

Implemented (owner pick 2026-11-29: "yes for all your recommendation"). Phone checks pending.

## Context / problem

Two reports in Discussion #81, 2026-11-28/29:

- 25kiuo: after v1.9.27, a Bilibili video (Beta) still stops when the screen turns off or the app goes to the
  background. PR #277 told Bilibili's page it stays visible, but `SingleYouTubePage` still published a media state
  only for YouTube pages (`refreshMediaState` checked `isYouTubeWebUrl`). With no playing video published, the
  lifecycle observer took its "nothing plays" branch at ON_STOP and paused the page (`controller.pause()`,
  `webView.onPause()`). Notification and earphone commands were also sent to YouTube pages only.
- lion737: listening with the screen off stops at every YouTube ad until the phone is unlocked. An ad (and the main
  video after it) is a new media load in a hidden page, and the app told WebView the page is shown only at ON_STOP
  and on play commands.

## Goals

- A Beta Bilibili watch page gets the media notification, earphone buttons and off-screen playback like YouTube.
- Off screen, a video left paused by an ad (or just after one) plays again without unlocking the phone.

## Non-goals

- "Repeat each line" on Bilibili (cause unknown; waiting for a link from 25kiuo).
- Blocking ads or changing YouTube's requests (Ads rule in AGENTS.md).

## User-visible behavior

- Bilibili (Beta on): the video keeps playing with the screen off; notification and earphones control it.
- YouTube, screen off: when an ad stops playback, the app tells the page it is shown and presses play; it keeps
  trying every 2 s while an ad was seen in the last 15 s. A pause sent from the notification or earphones (or
  earphones unplugged) is never undone; on screen nothing changes.

## Technical constraints / invariants

- Only scripts to the one page video ([Player](../../project/tech-stack.md#player-and-youtube-page)). The Play build
  has no screen-off playback: everything is behind `playsOffScreen()`.

## Proposed approach / plan

1. `isPlayableVideoPage(url)` = video site + a watch-page video; `refreshMediaState` uses it, `runCommand` uses
   `isVideoSiteUrl`, and the page-finished fallback injects `WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT` on every video site.
2. `WEB_VIDEO_STATE_SCRIPT` reports `ad` (`.ad-showing, .ad-interrupting`); `WebVideoPlayback.ad`.
3. `OffScreenAdResume` decides when to play again; `refreshMediaState` (1 s poll, also off screen) calls
   `keepPageShownOffScreen()` and the Play command script.

## Acceptance criteria

- [x] `isPlayableVideoPage` is true for a Bilibili watch page only while its Beta site is on (unit test).
- [x] The state script and parser carry `ad` (unit test).
- [x] `OffScreenAdResume`: plays again during/just after an ad off screen, at most every 2 s; never after a learner
      pause, on screen, without a recent ad, or at the video's end (unit tests).
- [ ] Phone: Bilibili video keeps playing with the screen off (owner or 25kiuo).
- [ ] Phone: a YouTube ad with the screen off no longer stops listening (owner or lion737).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `WebVideoPlaybackTest`, `PlaybackArchitectureTest` pass | cloud container |
| Android lint/build | PR CI `verify-build` | GitHub |
| Managed-device/emulator | PR CI `managed-device-tests` | GitHub |
| Physical-device/manual | Screen off on a Bilibili video; screen off on a YouTube video with ads | owner's phone |
| Live YouTube | as above | owner's phone |

## Risks / edge cases

- A system pause (phone call) during an ad could be followed by a play; the window is 15 s after an ad and the
  play request needs audio focus, so this is unlikely.
- If YouTube renames the ad classes, nothing changes from today's behavior.

## Follow-up 2026-11-30: Skip ads with the screen off

lion737 also asked that Skip ads work while listening with the screen off (owner pick 2026-11-29: check on the
laptop emulator first).

- Cause (laptop emulator, API 36, CDP + logcat, 2026-11-30): `AdSkipPageScripts` ran only while the activity was
  started (`active = lifecycleStarted`), so the status poll, the Skip target script and the app's real tap all
  stopped when the screen went off. The page script alone muted the ad and played it at 4x, but its own click is
  ignored by YouTube, so every ad played to its end. Off screen the page still works: the Skip button shows with a
  real size, `elementFromPoint` finds it, timers run (`requestAnimationFrame` slows to 1 to 3 fps; nothing uses it),
  and a `dispatchTouchEvent` tap on the hidden WebView reaches YouTube.
- Fix: the loop also runs off screen where the build plays off screen (`playsOffScreen()`), and rests while no video
  or ad plays (`adSkipRests`), so a backgrounded app with nothing playing makes no page calls.
- Checked on the emulator with the screen off: 2 of 2 skippable ads skipped 140 to 240 ms after the button showed
  (one a 278 s mid-roll), and the main video went on playing. The extra CPU was below the emulator's noise.
- Phone: not yet tried (owner or lion737).
