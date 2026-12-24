# Fewer caption tries when a video opens, and a note when opening is slow

## Status

Implemented

## Context & goals

- Problem / trigger: the owner reports that a new video sometimes lags for several seconds after opening,
  then runs normally (1.13.0, Android 17). The app's problem log had no line about it.
- What is proved: with the word highlight on auto captions (on by default) or in live captions, the app
  turns on the page's captions. YouTube's player loads that part a while after it is asked. Until it
  answered, every page poll (up to ten a second) pressed the CC button, loaded the caption part and set
  the track again, and searched the whole page for the button. On a video without captions the search
  never stopped. On an offline page whose caption part takes 4 s: 40 presses, 40 loads and 40 track
  changes.
- What is **not** proved: that this is the owner's lag. The repeats fall in the right seconds and only on
  some videos, but what each one costs inside YouTube's real player was not measured, and the app's own
  scripts alone paused the test page no longer than without them. YouTube's page or the network can cause
  the same feeling.
- Goals: ask YouTube's player for captions a few times, not dozens; let the next slow open say where the
  time went.
- Non-goals: changing when captions are turned on; making YouTube's page load faster.

## User-visible behavior & invariants

- Before / after: no UI change. Captions come on as before. Report a problem can show a line such as
  `Slow video open: page 4 s from 2 s, app 0 s; page token at 1 s; captions at 2 s`.
- Invariants kept: captions the person had on or off are restored as before; the first try is immediate;
  the problem log holds no video ID, title or text, stays on the phone and is only sent by the person.

## Plan

1. `ensureCaptions` waits between tries: 1 s, 1 s, 2 s, 4 s, 8 s, then 15 s; nothing to turn on yet means
   another look after 1 s; a new video starts over at once. The CC button switches on *and* off, so it is
   pressed once per video where the player also takes the track directly.
2. `VideoOpenWatch` follows the first 15 s of each video: the longest wait for the page's answer, the
   longest hold-up of the app's own thread, and when caption capture and the page token started. It writes
   one line when the page took 2 s or the app 1 s, at most five lines per app run.

Rejected: stopping after a fixed number of tries (a live stream's captions can come much later).

## Acceptance criteria

- [x] A caption part that loads late is asked for at most five times and still comes on.
- [x] The button is pressed once; the next video on the same page starts over at once.
- [x] A normal open writes no line; a page pause and an app pause are told apart.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `VideoOpenWatchTest`, `PlaybackArchitectureTest` | JVM, CI |
| CI / device tests | `LateCaptionsTest.captionsThatLoadLateAreAskedForOnlyAFewTimes` fails without the fix; Android CI green | GitHub Actions |
| Manual | Open 10 to 15 new videos in a row with auto captions; after a lag, read Report a problem | Phone |

## Release intent

`release:patch` (reaches the APK, no label).

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: the real page scripts in desktop Chromium on an offline page, 10 s, caption part ready after
  4 s: 40 presses / 40 loads before, 1 press / 4 loads after, captions on in both; without captions 92
  whole-page searches before, 10 after. The device test's page run the same way: 26 presses and loads
  before (fails), 1 and 4 after (passes). Not tried on a phone or on live YouTube yet.
- Trade-off: captions that load late can come on up to a second or two later than before.

## Follow-up (2026-12-24): an ad before the video

- Problem: the tries also ran while an ad played before the video. If YouTube's player keeps no caption track
  during an ad, the waits had grown by the time the video started, so the word highlight and live captions
  could begin up to 15 s into it. Before this spec's change they asked ten times a second, so they began at once.
- Change: when an ad ends (`AD_PLAYS_FUNCTION`), the tries start over at once. Tries during the ad stay as they
  were, and the CC button is still pressed once per video.
- Checked: the real script on an offline page (jsdom) that takes no track during the ad. Captions came on 3 s
  after a 5 s ad and 11 s after a 20 s ad before, at once after. `LateCaptionsTest.captionsAreAskedForAgainAsSoonAsAnAdEnds`
  covers it on CI. **Not proved:** what YouTube's real player does with a caption request during an ad.
