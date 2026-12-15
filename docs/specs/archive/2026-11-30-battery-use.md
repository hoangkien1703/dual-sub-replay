# Battery use: lighter page polling and nothing left running off screen

## Status

Implemented and green in CI (shipped inside PR #286 with the screen-off ad Skip); CI numbers below. The owner's phone check is still open. On 2026-11-30 the owner
asked for a CI check for battery use because the app "drains the battery like crazy" in real use
(project thread "Cut battery drain and add a CI check"). He watches with the screen on.

## Context / problem

The owner's phone (OnePlus Ace 5, ColorOS 16) showed for the last 24 hours: 350 mAh in 1 h 27 min
on screen (about 240 mA) and 9 mAh in 8 h 50 min in the background. So the drain is almost all
on screen, where most of it is the video itself (decoding, data, the page's own player) and the
screen. The app's own share was measured in two places:

- **Real m.youtube.com page** (cloud Chromium, phone user agent, 412 px wide, a video playing):
  the style and layout reads of `WEB_PLAYBACK_SNAPSHOT_SCRIPT` took a median 0.9 ms per run
  (p90 1.2 ms). The poll runs every 100 ms while a video plays, so about 9 ms of the page's main
  thread a second on a fast desktop core, likely two to four times that on a phone core. The
  offline CI fixture page is far lighter, so `PageCpuUseTest` did not show this.
- **Code reading** found that the "on screen" check of the page helpers never turned off.
  `PageTranscriptReader`, `PageTranslationReader`, `StudyPageScripts`, `LineAudioPageScripts`,
  `AdSkipPageScripts`, `TvPageScripts` and the live caption switch were `LaunchedEffect`s keyed on
  `lifecycleStarted`. Compose's window recomposer pauses its frame clock at `ON_STOP`, so nothing
  recomposes while the app is stopped, and those effects kept running with `active = true` in the
  background (ad skip sent its 10 KB script every 0.5 to 2 s, forever). The 2026-10-22 spec's
  "all polling stops when the app leaves the screen" was not true. The owner's 9 mAh shows this
  costs little on his phone (ColorOS keeps the app alive under "Allow background activity"), but
  it never should have run.

Also: the media-session poll read the page every second off screen also while paused, and the
playback poll woke ten times a second off screen even when it had nothing to read.

## Goals

- Less page work on screen while a video plays, without changing what the learner sees.
- Off screen with the video paused, none of the app's page work keeps running.
- A CI check that catches page work that keeps running off screen.

## Non-goals

- A battery saver setting, or a cap on video quality (a visible trade-off; offered to the owner
  separately).
- A CI check on battery (mAh) numbers: the emulator has no power model, and `batterystats` there
  only turns CPU time into estimates. CPU time of the app and the page is the honest measure.

## User-visible behavior

None. YouTube's controls showing or hiding is noticed within 0.3 s instead of 0.1 s when nothing
was touched (a touch, scroll, resize or full-screen change is noticed at the next poll, as before).
Off screen, a video paused for 30 s stops the page helpers; play from the notification or
earphones starts them again. An ad that stops a hidden video is still skipped and played past
(30 s is longer than the 15 s ad resume window).

## Plan

1. `WEB_PLAYBACK_SNAPSHOT_SCRIPT` keeps the class checks every poll but reuses its style and layout
   reads (`isVisible` of the controls, the player's place) for `PAGE_LAYOUT_READ_MS` (300 ms),
   reading again at once after `touchstart`, `pointerdown`, `click`, `keydown`, `scroll`, `resize`
   or `fullscreenchange`. The dialog check stays on every poll (cheap when no dialog is open).
2. `ui/PageWork.kt`: `pageWorkWanted` (on screen, or off screen while the video plays) and
   `StateFlow<Boolean>.whileOn`, which starts and cancels work as the flow changes, with no
   recomposition. `YouTubeBrowserScreen` keeps `onScreen` and `pageActive` flows; the page helpers
   take `active: StateFlow<Boolean>`; `pageActive` turns off `PAGE_WORK_STOP_DELAY_MS` (30 s) after
   the wish to stop. The live caption switch follows `onScreen`.
3. The media-session poll reads every 5 s while the page helpers are off; the playback poll waits
   1 s between checks when it has nothing to read (an app command still wakes it at once).
4. Ad skip sends its 10 KB install script only to a page that lacks it (the config call answers
   `false` there), not on every check.
5. `PageCpuUseTest` gains `off_screen_paused`: the activity moves to `CREATED` (stopped) with the
   video paused, waits 40 s, and takes the lowest of three 15 s windows against a budget.

## Acceptance criteria

- Unit: `PageWorkTest` (start, stop and restart; a block that ends by itself is not rerun until
  the flow goes off and on).
- Unit: `PlaybackArchitectureTest` still passes.
- Device: `PageCpuUseTest` passes, including `off_screen_paused`.
- No visible change on screen.

## Validation

- CI `PageCpuUseTest` before the fix (test only) and after: see results below.
- Phone: compare Settings > Battery > Battery usage > DualSub Replay over a similar day.

## Results

`PageCpuUseTest`, ms of CPU a second (app + page), on the CI emulator:

| Scenario | Before (88840a9, test only) | After (147493a) |
| --- | --- | --- |
| off_screen_paused (lowest of 3) | 0.7 (windows 0.9 / 2.1 / 0.7) | 0.3 (windows 0.5 / 0.4 / 0.3) |
| paused (lowest of 3) | 1.7 | 1.5 |
| no_video (lowest of 3) | 1.8 | 1.6 |
| playing | 18.0 (app 8.4, page 9.7) | 15.9 (app 6.9, page 9.0) |

Runs vary by about a third, so the on-screen numbers are within noise; the fixture page is light,
so the layout-read saving shows on the real page (0.9 ms per run measured there), not here. Off
screen, the app's own CPU fell from 0.7 to 0.3 ms a second. The off-screen budget is 1.5 ms a
second on the lowest of three windows: a page script on a short timer that keeps running off
screen costs several ms a second and fails it. The leak this PR fixed (0.7) was smaller than
that on CI hardware, so the budget guards against bigger regressions, not that exact one;
`PageWorkTest` covers the stopping itself.

Phone: not checked yet. Compare Settings > Battery > Battery usage > DualSub Replay over a
similar day of use.
