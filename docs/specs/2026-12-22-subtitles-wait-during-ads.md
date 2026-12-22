# Subtitles wait while a YouTube ad plays

## Status

Implemented

## Context & goals

- Problem / trigger: owner report 2026-12-22 with two phone screenshots: "when the ad in YouTube is playing, the
  subtitles run with it too and didn't match the real video at that time (because ad don't have subtitles and users
  don't need them either)".
- Cause: YouTube plays an ad in the page's own `<video>`, with the ad's own clock. The page snapshot already said that
  an ad showed, and the play modes used it, but the subtitles, spoken-word highlight, translation order and watch time
  still took the ad's time for the video's. A line tapped during an ad also moved the ad itself, and the jump was lost.
- Goals: while an ad plays the subtitles keep the line they had; when the video is back they go on at the right line.
- Non-goals: skipping, muting, hiding or changing ads in any way. The GitHub build's Skip ads setting stays as it is;
  the Play build has none.

## User-visible behavior & invariants

- Before: lines scroll and highlight by the ad's time. After: they stand still, then follow the video again.
- No notice is shown (no explanatory hint text in the UI, ui-rules.md).
- A line tapped, or a speed picked, during an ad takes effect when the video is back. The last tap wins, and another
  video forgets it. A seek from the notification, headset or TV remote during an ad does nothing.
- During an ad before the video, its first lines are translated already, so they are ready.
- The app only reads the page: it never seeks, pauses for a seek, slows, covers or presses anything on an ad because of
  this change. One WebView, one video, scripts keep checking the origin (`docs/project/areas/player.md`).
- Never stuck: after the ad the wait ends when the video's own source plays, 0.7 s after the ad when that source was
  there already, and after 5 s in any case. If the player's ad class stays on over a video of 3 minutes or more, that
  video's own length shows that it is not an ad.

## Plan

1. `playback/AdHold.kt`: the wait, and the page function `adPlays(video)`.
2. The snapshot and the seek scripts use `adPlays`; the ticker gives `AdHold`'s answer to `YouTubeWebController`.
3. `StudyPlaybackRunner.afterSecond` keeps an ad's time from the view model.

## Acceptance criteria

- [x] Ad before the video, in the middle, two in a row, and one skipped early: subtitles hold, then go on (`AdHoldTest`).
- [x] The view model gets no time from an ad (`StudyPlaybackTest`).
- [x] No replay, seek, slow-down or speed script touches an ad; the learner's own ask runs once after it
      (`AdControllerTest`, `AdPlaybackWebViewTest`).
- [x] Slow loading, a class left on, and another video never leave the subtitles waiting (`AdHoldTest`,
      `AdPlaybackWebViewTest`).

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `testGithubDebugUnitTest`: the tests above pass | PR CI |
| CI / device tests | `AdPlaybackWebViewTest` on an offline page that acts like YouTube around an ad | PR CI |
| Manual / live YouTube | A real ad before and in the middle of a video: subtitles wait and go on at the right line | Owner's phone |

## Release intent

`release:patch`: a bug fix that reaches the APK.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: see the pull request. A real YouTube ad was not seen by the agent; the owner's phone check is open.
- Known limits: if an ad's source starts a moment before YouTube marks the ad, one tick of the ad's time may show. On
  live streams and videos under 3 minutes the player's class alone decides.
