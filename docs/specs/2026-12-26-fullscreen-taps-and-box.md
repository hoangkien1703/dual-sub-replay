# Fullscreen: a tap hides the buttons, and the subtitle box reaches the bottom

## Status

Implemented (owner report with a recording, 2026-12-26). The owner
tried build 1911 on a phone on 2026-12-27: both parts work.

## Context & goals

- Problem / trigger: in full screen a tap on the video hides YouTube's buttons and they come straight back. The
  floating subtitle box cannot be dragged to the bottom of the screen.
- Goals: one tap hides the buttons and they stay hidden; the box rests at the very bottom while no buttons show.
- Non-goals: a touch lock, changing YouTube's look, hiding anything of YouTube's.

## What is known

- **Box, proven.** The box moves up 88 dp while YouTube's buttons show. The app read that from YouTube's older player
  (`ytp-autohide`), but the mobile page draws its buttons in a layer of its own (`#player-control-overlay`), which has
  the class `fadein` exactly while they show. The older player could say "shown" with nothing on screen, so the box
  stayed 88 dp up. In the recording its lowest place is 89 dp above the bottom, with and without buttons.
- **Taps, likely.** In full screen YouTube's page hides its buttons on any finger movement, as it may be the start of
  its pull gesture; the tap that ends the touch then finds them hidden and shows them. A slide of 0.3 or 1 px handed to
  the live page did this every time, with none of our scripts there, with the same timing as the recording. That the
  owner's phone hands over such small slides is not proven.
- The touch lock of 2026-12-06 is not the cause: it was removed on 2026-12-09.

## User-visible behavior & invariants

- Both builds: the snapshot's `controlsVisible` follows `fadein` where that layer exists. Shorts and other pages
  without it keep the older checks. The box still moves up for the buttons and goes back after them.
- Both builds (Play added 2026-12-27; the owner left that choice to Claude): in full screen, a one-finger slide
  under 10 px on the player's empty areas does not reach YouTube. A longer one reaches it from there on. Buttons, the
  seek bar, two fingers and everything outside full screen are untouched, and no tap is stopped or made up.

## Plan

1. `WEB_PLAYBACK_SNAPSHOT_INSTALL_SCRIPT` asks `#player-control-overlay` first.
2. `WEB_FULLSCREEN_TAP_SCRIPT` (`ui/FullscreenTapHelp.kt`), at document start and again when a page finishes.

## Acceptance criteria

- [ ] `controlsVisible` is true exactly while the buttons show, whatever the older player's classes say.
- [ ] A tap that slides a little hides the buttons for good; a long pull, buttons and portrait work as before.
- [x] On the owner's phone: tap to hide the buttons in full screen, then drag the box to the bottom edge.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `FullscreenTapHelpTest` | CI |
| CI / device tests | `FullscreenControlsWebViewTest` (made-up page with YouTube's names and rules) | CI emulator |
| Manual / live YouTube | Full screen: tap, tap, drag the box, pull to leave full screen; then portrait and Shorts | Owner's phone |

## Release intent

`release:patch` (reaches the APK, no label): two bug fixes.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: on the live signed-out page in a test browser (2026-12-26), full screen: a tap with a 0.3 to 6 px slide hid the
  buttons for good 4 of 4 times (before: back 4 of 4). Plain taps, double tap to seek, a tap while paused, and portrait
  taps worked, and long pulls gave the page the same result with and without the script. `fadein` matched the visible
  buttons each time. Owner's phone, GitHub build 1911 (2026-12-27): both work.
  The Play build was not tried on a phone.
