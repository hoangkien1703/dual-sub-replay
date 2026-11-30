# Reopen a video where it was left

## Status

Implemented. Owner report 2026-11-30: after quitting a video midway and coming back, the video "usually" starts earlier than where it was left (screenshot of a 1:05:48 video at 49:20). The owner picked the recommended fix (the app keeps each video's time itself, like NewPipe) and the cap of 1,000 videos after Claude pushed back on 20,000. Merge and release need the owner's OK.

## Context / problem

Before this change the app saved a video's time only when the person switched tabs (`rememberActiveTabPosition` adds `t=Ns` to the tab's address). Leaving the app, pausing, or Android stopping the app in the background saved nothing. Two things then picked the start time on return:

1. **A stale `t=` in the tab's address.** YouTube's mobile site keeps a link's `&t=…` in the page address (checked 2026-11-30 with Chromium as a Pixel 7: `watch?v=…&t=10s` stays `…&t=10s&pp=…` after load). `onYouTubePageChanged` saves the page address to the tab and `last_browser_url`, so the old start time from a tab switch or shared link stays in the tab after the video moved on, and every cold start reopens there: earlier.
2. **YouTube's own resume time**, when the address has no `t=`. YouTube's servers learn the watch time from the page's watch-time reports, sent only every 10 to 40 seconds and less often while the page is hidden or the screen is off, so it is behind too.

How others solve it: NewPipe keeps a local watch history and saves the position on every progress tick while playing and on pause, seek and close (`Player.saveStreamProgressState`, `HistoryRecordManager.saveStreamState`). Browser extensions such as "YouTube Playback Continuity" and "Video Resumer" save `currentTime` locally and seek on page load. None rely on YouTube's resume time.

## Goals

- A video the person comes back to (reopening the app, a tab, or tapping it in YouTube's history or home) starts within about 5 seconds of where it was last playing in the app.
- No setting, no new UI, no hint text.

## Non-goals

- Syncing positions across devices, or into YouTube's own history.
- Remembering Shorts, live streams or ads.

## User-visible behavior

- A watch page started earlier than the saved time jumps forward to the saved time once, when the video's length is known (after an ad if one plays first).
- A page that YouTube started later than the saved time (watched further on another device) is left alone.
- A link with its own start time (a shared link, a card's "DualSub Replay 1:23" link) starts where it says.
- A video left within its last 15 seconds starts over next time. Videos under 1 minute are not remembered.

## Technical constraints / invariants

- One WebView, scripts only (tech-stack "Player and YouTube page"): the jump is the existing `WebVideoCommand.SeekTo` script on the page video.
- Reuses the existing 1-second media poll (`refreshMediaState` in `ui/YouTubeBrowserScreen.kt`); no new timer.
- Its own SharedPreferences file `video_positions.xml`, so the saves never rewrite `dual_sub_preferences.xml`. Not a setting: not in `SETTING_SPECS`.

## Proposed approach / plan

- `playback/VideoResume.kt`: `VideoPositionStore` (newest 1,000 videos, JSON in its own preferences file, in memory after the first read), `resumeTargetMs` (the jump rule) and `VideoResumeKeeper` (per page: save every 5 seconds of movement while playing and at once on pause, video change, leaving the screen and page disposal; check once per load whether to jump).
- `SingleYouTubePage`: tell the keeper about each load the app makes (`expectLoad`: an address with `t=` is the app's own start time), feed it each media poll, flush it when the screen stops.
- `AppViewModel`: a tab (cold start or switch) loads at the saved time (`urlAtSavedPosition` → `watchUrlAt`), which replaces any stale `t=`; a tab switch also saves the time it leaves.

## Acceptance criteria

- [x] Reopened video with a saved time later than where the page started jumps there once (`VideoResumeTest.reopenedVideoJumpsToTheSavedTimeOnce`).
- [x] A later YouTube start, a link's own start time, Shorts, live streams, watched ends and ads are left alone (`VideoResumeTest`).
- [x] Saves while playing every 5 s of movement, at once on pause, on leaving the screen and on moving to another video (`VideoResumeTest`).
- [x] At most 1,000 videos kept, newest first; unreadable text reads as none (`VideoResumeTest.savedPositionsKeepTheNewestAndSurviveEncoding`).
- [ ] Phone: watch a long video to minute N, leave the app, swipe it away, reopen: the video starts at N (±5 s). Same after the screen was off for a while.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `VideoResumeTest`, `BrowserTabsTest` pass | Cloud container |
| Android lint/build | `formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug` | PR CI |
| Managed-device/emulator | Existing device tests stay green; the jump needs a live video, so it is checked by hand | PR CI |
| Physical-device/manual | The phone scenario above, plus opening the video from YouTube's history | Owner's phone (preview APK) |
| Live YouTube | Whether YouTube applies its own resume before the video's length is known (if it applied later, it could undo the jump) | Phone or laptop emulator |

## Risks / edge cases

- If YouTube applied its own resume time after the length is known, it could move the video back after the jump. Not seen in code reading; to check on the phone.
- Positions are local only, so a video watched further elsewhere keeps YouTube's later time only when YouTube's time is later at load.
