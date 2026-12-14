# Stable UI screenshots: no "changed" pictures for unchanged screens

## Status

Implemented in this PR. The owner asked on 2026-12-14 to fix the screenshot tests after PR #410 (a CI-only PR
that changes no screen) got a UI screenshots comment with 10 "changed" pictures and 174 more listed as differing
between main's own runs. It changes `tools/ui_screenshots.py`, which the UI screenshots workflow runs, so the owner
merges it.

## Context / problem

Two causes, read from PR #410's pictures:

- **Status bar shading.** 9 of the 10 pictures differed only in the status bar's clock and icons, by 1 or 2 out of
  255 in color, in about 330 pixels. The emulator draws them a shade differently from one run to the next, and
  `tools/ui_screenshots.py` compared files by hash, so any shade counted as a change. The same shading is the likely
  reason most pictures also differed between main's last two runs.
- **Picture taken a frame early.** `settings` (SubtitleUiTest) showed the Settings home on one run and the
  Languages page on the other. The test's Compose assertions pass once the new state is composed, but
  `uiAutomation.takeScreenshot()` can catch the screen before it is drawn.
- **Wi-Fi icon.** On this PR's first run, 8 pictures still differed, all in the Wi-Fi icon (x 930–969,
  y 14–47): one run showed the demo Wi-Fi icon with a "no internet" mark, the other showed no Wi-Fi icon.

## Goals

- A screen that did not change gives "unchanged", so the comment shows only real changes.
- A real change in the app's colors or layout is still caught.

## Approach

1. `tools/ui_screenshots.py` decodes the PNGs (standard library only: zlib and the five PNG row filters) when
   two files differ, and counts them as the same when no color channel differs by more than `PIXEL_TOLERANCE` (4).
   It decodes only down to the last differing row, so a status-bar-only difference reads about 50 rows (about
   0.05 s a picture). The same check decides "unstable" against main's older run.
2. `saveUiEvidence` waits for the app to go idle, then takes pictures 60 ms apart until two in a row match
   (at most 8 tries), so the saved picture is the settled screen.
3. Status-bar demo mode hides the Wi-Fi icon, so it can no longer appear or disappear between runs.
4. Demo mode is entered again when System UI has restarted since it was last entered (its pid changed).
   On this PR's third run System UI stopped responding on one emulator; after it restarted, the later
   pictures on that emulator showed the live clock, signal and notification icons.

## Acceptance criteria

- [x] `tools/tests/test_ui_screenshots.py`: every PNG filter decodes to the same pixels (RGB and RGBA), a shade
      within the tolerance is the same picture, a real change anywhere is not, other sizes or unreadable files
      are not, existing sorting tests pass.
- [x] The decoder matches Pillow on real device-test screenshots, and 9 of PR #410's 10 pictures now count as
      unchanged; `settings` still differs (a picture taken a frame early, fixed in the test helper).
- [ ] Device tests pass with the settling wait (this PR's CI).
- [ ] After merge, the next PR that changes no screen gets no "changed" pictures.

## Risks / edge cases

- A color change of 4 or less in one channel is not shown. App theme colors differ far more than that.
- A "System UI isn't responding" dialog that is on screen when a picture is taken still shows as a change.
  It comes from the emulator, not the app, and a rerun clears it.
- A screen that never stops moving (a blinking cursor) still gives whichever frame the last try caught.
