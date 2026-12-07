# Motion and Practice polish

## Status

Implemented (owner asked 2026-12-07 "do you have any ideas to improve our app's animation, UI, UX?", then "and do what
you recommend"; this is the recommended set). Merge and release wait for green PR CI and the owner's OK.

## Context / problem

A review of the Compose UI on main `3736a42` found very little motion and a few rough edges:

- Practice, Progress, Settings and Whole transcript are `Dialog` windows. Practice and Progress float as a 96 % × 90 %
  box over the dimmed YouTube page; Settings and Whole transcript fill the window but leave the status and navigation
  bar strips showing the dimmed page behind (visible in CI screenshots as a light grey band). They pop in with the
  platform dialog animation and get no predictive back (Compose dialogs never get the system one).
- Practice's review has no sense of progress, four look-alike outlined answer buttons inside the scrolling card (they
  can scroll out of reach on a long card), no transition between cards, and ends on "Session complete" plus a paragraph.
- The playing subtitle row's fill and gradient outline jump from one row to the next; the subtitle panel pops in when it
  reopens; first-launch steps hard-cut; Save to Practice gives no physical feedback.

## Goals

1. **Full pages own the screen**: Practice, Progress, Settings and Whole transcript draw edge to edge (content padded by
   the safe-drawing insets), rise in (260 ms) and sink out (160 ms), and on Android 14+ predictive back the page shrinks
   to 90 % with the swipe, rounds its corners and leans away from the swipe edge, so the player shows before letting go.
   Settings shrinks only when Back would close it (not on a sub-page, while peeking, or with search focused).
2. **Practice review**: a progress bar with "3 / 12" replaces the title during a session; answers sit in a fixed place
   under the card, in colors learners know from Anki (Again soft red, Hard amber, Good solid accent, Easy tonal
   accent), each with its wait under the name; "Show meaning" sits in the same place; each card slides in, the
   revealed side fades in; Back from a word or a finished session returns to the list; the finish screen shows a check,
   "12 words reviewed", Remembered / Again counts and one short confetti burst (the milestone card's).
3. **Subtitle list**: the playing row's fill and outline ease in and out over 200 ms; the portrait panel rises into place
   when it opens or comes back.
4. **First launch**: languages → guide → daily goal slide in one after another (ready for the planned "Get started / I
   already have an account" step from the [accounts plan](2026-12-07-accounts-and-sync-plan.md)).
5. **Feedback**: a light haptic tick on each answer (a softer one for Again) and when Save to Practice lands, with the
   bookmark icon popping.

## Non-goals

- No new settings, buttons, hint text or explanatory notes (owner rules). No animation toggle: Compose animations
  already follow the system "Remove animations" / animator duration scale.
- No infinite or looping animation anywhere, no shimmer, no animated gradient on the playing row (battery: they would
  draw every frame while the video plays). No Lottie or other library.
- Word card stays a centred dialog; no undo snackbar for deleting (later idea).

## User-visible behavior

As in Goals. With "Remove animations" on, every motion is instant (pages appear and close at once, rows switch at once,
confetti does not show); predictive back still follows the finger because it is driven by the gesture.

## Technical constraints / invariants

- One shared `FullScreenPage` (`ui/FullScreenPage.kt`): `Dialog` with `decorFitsSystemWindows = false`,
  `scrimAlpha = 0`, no window animation, status/navigation bar icon colors from the page's background, and
  `PredictiveBackHandler` registered before the content so the content's own `BackHandler`s keep priority.
- The playing-row fade is read only in `drawBehind` (`ui/SubtitleLineSurface.kt`), so row text never recomposes per
  frame; it runs only when the playing line changes. Panel rise and card enter are `graphicsLayer` reads.
- Colors come from `MaterialTheme.colorScheme`; `errorContainer` and `tertiaryContainer` (+ `on…`) are now set in
  `Theme.kt` for both themes.
- Strings: `practice_session_complete(_body)` and `practice_rating_with_interval` removed; `practice_progress_count`
  (not translatable), `practice_session_reviewed` (plural) and `practice_session_remembered` added in all 9 languages.

## Acceptance criteria

- [x] `MotionPolishTest`: back-swipe scale/shift/corner math, progress fraction, tally, answer haptics, setup step order.
- [x] `SavedWordsScreenTest` still reveals, rates (answers now outside the scroll, so no `performScrollTo`) and reaches
      `practice_complete`.
- [x] CI `saveUiEvidence` screenshots (run 47802740963) of Practice review, Settings (dark and light) and Whole
      transcript fill the screen with dark status/navigation bars, no grey strips. The first Practice list shot was
      taken mid-rise; the test now advances the clock past the rise before its screenshot.
- [x] `PageCpuUseTest` within noise of main: playing 15.5 vs 15.0 ms/s, paused lowest 2.1 vs 1.5 (samples 2.3/2.2/2.1
      vs 2.2/1.5/2.1; the page counter steps in 0.6–0.7 ms), off screen 0.3 vs 0.3, no video 1.5 vs 1.5.
- [ ] Owner's phone (Android 16): back swipe on Practice and Settings shrinks the page; answers and haptics feel right.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` incl. `MotionPolishTest` | Cloud container |
| Android lint/build | `formatCheck complexityCheck lintDebug assembleDebug` | Cloud container / PR CI |
| Managed-device/emulator | `SavedWordsScreenTest`, Settings and Whole transcript UI tests; screenshots | PR CI |
| Physical-device/manual | Preview APK on the owner's OnePlus Ace 5 (Android 16) | Owner |
| Performance | `PageCpuUseTest` job summary vs main | PR CI |

## Risks / edge cases

- Predictive back inside dialog windows depends on the platform's back callback support (Android 14+ with the app's
  target SDK 36); on older versions Back simply closes with the sink-out animation.
- A page closed from outside (state flipped by the caller) closes without the exit animation.
- Settings' Eye peek: the page's own alpha still fades it; the page no longer dims anything behind.

## Release intent

`release:patch` (the APK changes; owner rule: patch releases only).

## Results

Local: formatCheck, complexityCheck, testDebugUnitTest, lintDebug, assembleDebug, assembleDebugAndroidTest pass.
PR CI on 1974411: verify-build and managed-device-tests green. Not yet tried on a phone.
