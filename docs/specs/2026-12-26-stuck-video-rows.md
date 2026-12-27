# Rows of videos that do not move sideways

## Status

Approved for implementation (owner report 2026-12-25; test APK wanted 2026-12-26)

## Context & goals

- Problem / trigger: on YouTube's You page the History row does not follow a sideways swipe in the app. In Chrome on
  the same phone it does.
- Goals: the row moves in the GitHub build, and the problem log says what kept it still, so a later version can fix
  the cause instead of stepping in.
- Non-goals: YouTube's look, its own arrows or paging, the menu and the tabs. The Play build leaves the page as it is.

## What is known

- The cause is not proven. Reading the app found nothing that takes a sideways swipe from the page: the side menu
  listens only while it is open, and the Blur Box only inside its box. No script or style of ours touches the rows.
- Signed out, YouTube sends a WebView and Chrome nearly the same page. A made-up row built with YouTube's own list
  component moved with and without our scripts (test browser, 360 px, touch).
- Likely, not proven: signed in, YouTube gives the app a row that moves in pages (hidden overflow, and a scroll is
  set straight back) and waits for arrows that a phone does not show.

## User-visible behavior & invariants

- Before: the row stays where it is. After: it follows the finger; there is no fling yet.
- Only when a row stays still: a row that moves by itself is never touched.
- Page events are only watched, never held back. Up and down scrolling, taps, the long press on a video and the Blur
  Box stay as they are.
- A row is found by its shape (links side by side, wider than the screen), not by YouTube's class names.
- The problem log gets element names and sizes only: no title, channel, link or account.
- GitHub build only (`movesStuckRows`), like the other changes to YouTube's page.

## Plan

1. `WEB_STUCK_ROW_SCRIPT` waits until a sideways swipe went 28 px in 90 ms or more. If the touched video did not move, it
   scrolls the row; if the page scrolls the row back, it slides the row's videos along instead.
2. `OffScreenPlaybackWebView.touchWatch` counts what Android gave the page. 0.6 s after a sideways swipe
   `noteStuckRows` compares that with what the page saw and writes a "Video row swipe" line, 5 at most.

## Acceptance criteria

- [ ] A row that scrolls is left to the page and writes nothing, also in the whole app.
- [ ] A row with hidden overflow and a row that is scrolled back follow the finger, go on from where they were, and
      stop at both ends.
- [ ] A swipe opens no video; a tap still does. Up and down scrolling stays.
- [ ] On the owner's phone: the History row moves, and Report a problem shows a "Video row swipe" line.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `StuckRowSwipeTest` | CI |
| CI / device tests | `StuckRowSwipeWebViewTest` (real touches on made-up rows, alone and in the whole app) | CI emulator |
| Manual / live YouTube | Signed in: You, swipe History; then menu, Report a problem | Owner's phone |

## Release intent

`release:patch` (reaches the APK, no label): a bug fix in the GitHub build.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation: the script moved all three kinds of made-up rows in a test browser with touch (2026-12-26). CI: see the
  PR. Owner's phone: not run yet.
