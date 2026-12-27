# The earphone button works when the app is a moment behind the page

## Status

Implemented

## Context & goals

- Problem / trigger: the owner's Bluetooth earphones sometimes do not pause or continue the video, at any
  time (GitHub build, Android 17).
- What is proved: the app learns whether the page's video plays from a look once a second, every five
  seconds off screen with the video paused. Its media session offered Android only Play while it thought
  the video paused and only Pause while it thought it played. Android drops a press the session does not
  offer, and picks play or pause for a one-button press from the same old state. So a press soon after the
  video paused or started in another way (a tap on the page, a tapped word, an ad) did nothing.
- Found in the code, not seen happening: when the page's video cannot be read for a moment (moving to the
  next video), the session ended at once. Off screen, Android 12 and newer refuse to start it again, so
  the button would stay dead until the app is opened.
- After the owner's test of that fix (same day: pausing works, continuing fails only sometimes, screen on or
  off): Android's Bluetooth code tells earphones "playing" while any sound output is open, whatever the media
  session says ([source](https://android.googlesource.com/platform/packages/apps/Bluetooth/+/a07c05e%5E%21/)).
  WebView keeps its output open for some seconds after a video pauses (`EarphoneButtonTest` checks it). So a
  press soon after a pause arrives as Pause, and Pause on a paused video did nothing.
- Proved on the owner's phone (his problem report from build 1812, 11:44 UTC): his earphones do send Pause for
  "continue", and the video then played. He still had to press twice. The first of the two left no line, because
  the next press within 3 s replaced its check.
- Found in the code: step 5 then ignored any Pause within 1.5 s of the last one, so a quick press to continue did
  nothing. Likely the owner's first press, **not** proved. Also closed: the few seconds after the sound output
  closes, when the Bluetooth stream can still run (assumed, not measured).
- Goals: every press that reaches the app acts on the video as it is now; the next failed press leaves a
  trace.
- Non-goals: earphone buttons for Explore's own players (they have no media session); taking the button from
  another app that played sound last.

## User-visible behavior & invariants

- Before / after: no UI change. Report a problem can show a line such as
  `Earphone button: play while paused: still paused`.
- Invariants kept: once the sound output grace period ends, Pause never starts a video (many earphones send it when taken
  out of the ear); only one page video and no second player; the log holds no video ID or title and is only
  sent by the person.
- A one-button press acts at once instead of after Android's wait for a second tap, which did nothing here.

## Plan

1. The session always offers both Play and Pause.
2. The app reads the key itself; a one-button press becomes `Toggle`, decided by the page's own video. The
   notification button, the TV remote and the game controller use the same `Toggle`.
3. `PlaybackGap` keeps the last state for up to 15 s while a video page has no readable video. Only the media
   session sees it (`WebVideoBridge.sessionPlayback`); subtitles and the rest still read `playback`. Leaving
   the video page still ends the session at once.
4. Three seconds after a key press, a line in the problem log if the video did not do what was asked,
   already did it, or was switched back since (a tap on the video counts too); at most five per app run. A new
   press checks the last one at once instead of dropping its check. A line ends with the time since the last
   press and whether sound was open. The
   line goes by what the page's own video did before and right after the press, never by the app's last look.
   A failed key press without a line never reached the app. Lock screen and notification buttons are not
   logged: they are not earphones.
5. A Pause key while sound output is open, or closed less than 5 s ago (`SoundOutput`), is a one-button press
   (`Toggle`). One within 0.5 s of the last key stays a Pause: it is the same press sent twice.

Cost of step 5: an earphone taken out within about 15 s after a pause can start the video again, and so can
two taken out one after the other. The app cannot tell it from a press. When the earphones then disconnect,
the video pauses (`EarphonesUnplugged`), so it does not play out loud. Rejected: letting every Pause start a paused video, which would do that at
any time.

### Earphone removal after a button pause

Keep one-press resume when a Bluetooth button sends Pause twice. The media session can receive the same
key when an earphone is removed without disconnecting. With the same timing and sound state, the
callback cannot tell those actions apart. Extending the echo cutoff would also block deliberate presses.

The window depends on how long audio stays open. If output stays open for 10 s after pausing, a Pause at
12 s still toggles playback. At 15 s the 5 s grace period has expired and Pause leaves the video paused.
Other active audio can extend the window. The unrelated 15 s in `PlaybackGap` covers missing video.

The test-only follow-up (`release:skip`) uses a fake clock and the real `SoundOutput` in
`EarphoneButtonTest` to check both outcomes on an offline page. It also checks one-press pause and resume
with both dedicated toggle keys. Playback stays unchanged.

## Acceptance criteria

- [x] Play, Pause, Play/Pause and the one-button headset key work while the session shows the old state.
- [x] Pause on a paused video leaves it paused once the sound output grace period ends.
- [x] Pause soon after a pause, while sound output is open, continues the video, also when pressed quickly.
- [x] A short gap keeps the session; leaving the video page or 15 s without a video ends it.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `WebVideoPlaybackTest` | JVM, CI |
| CI / device tests | `EarphoneButtonTest` sends real key presses through a media session to an offline page; fails without the fix | GitHub Actions, Android 16 emulator |
| Manual | Bluetooth earphones: press right after a tap on the video, with the screen off, after the next video starts | Phone |

## Release intent

`release:patch` (reaches the APK, no label).

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: see the PR.
- Removal follow-up: all eight assertions passed in a local Kotlin harness using the callback and
  simulated Android events and page state. Android execution remains for CI.
