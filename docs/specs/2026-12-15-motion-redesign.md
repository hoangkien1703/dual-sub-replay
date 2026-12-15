# Motion redesign: logo intro, app open, loading light and springy buttons

## Status

Implemented (owner picks 2026-12-15; the PR's test APK is for the owner to try before merging).

## Context / problem

Owner request 2026-12-15: make DualSub Replay feel like a top 1 UI/UX and animation app, with a logo intro on the
welcome page, a smooth app-open animation with the logo, a slow light or gradient while the subtitle panel loads (only
a few times, so it doesn't distract) and animation on buttons wherever possible. Research and rules:
[UI and motion guide](../project/ui-and-motion.md). Prototype videos with three options each were made, and the owner
picked: **1C, 2C on the first open of each week (not the first open after install) and 2A otherwise, 3A, 4B.**

## Goals

- Welcome page (1C "Two subtitle lines"): the logo pops in, then "Hello, nice to meet you" writes itself as two
  subtitle lines (language being learned on top, own language below), then the welcome title rises in.
- App open: 2C "Reveal from the logo" on the first open of each week (Monday to Sunday), 2A "Play pop, zoom through"
  on every other cold start. The very first open after install never gets 2C.
- Caption loading (3A "Light over placeholder rows"): grey rows shaped like subtitle lines, with a soft light crossing
  them twice, then still. Replaces the endless spinner.
- Buttons (4B "Springy + haptics"): buttons, icon buttons and filter chips squash while pressed and spring back; filled
  buttons give a light haptic click and chips a toggle tick.

## Non-goals

- No new libraries (no Lottie, Rive or core-splashscreen): Compose, plus Android 12's own splash API for app open.
- The live-stream loading row (GitHub build) keeps its small spinner beside the live-captions offer.
- No motion on subtitle rows during playback.

## User-visible behavior

- **App open** (`ui/AppOpenMotion.kt`): the window background is the splash color (#061416), so Android 12+'s system
  splash and the first app frame match; the app then draws the same icon in the same place (160 dp circle) and plays:
  - 2A: the play triangle pops (140 ms up, spring back) while the icon zooms up and fades and the background fades
    (420 ms), about 0.56 s.
  - 2C: the same pop, then a round hole grows from the logo with a fading cyan edge until the app shows (800 ms),
    about 0.94 s.
  - The app is composed under it from the first frame and the overlay takes no touches. Not after a rotation.
    The week of each cold start is kept in `app_open_week` (never backed up).
- **Welcome** (`ui/WelcomeLogoIntro.kt`): waits for the app-open animation, then about 1.3 s; plays once per visit to
  the page. The language fields and buttons work from the first frame. Greetings for 17 languages, English otherwise;
  scripts without spaces write character by character. One line only when both greetings are the same.
- **Loading** (`ui/CaptionsLoadingSweep.kt`): "Loading captions…" (or the current status) above the rows; two passes
  of 1.9 s with 0.35 s between; a new video starts them again.
- **Buttons** (`ui/theme/MotionButtons.kt`): `Button`, `FilledTonalButton`, `OutlinedButton`, `TextButton`,
  `IconButton` and `FilterChip` with Material's own parameters; the app imports these instead of Material's. Scale
  0.95 with the `Press` spring, read in `graphicsLayer`. Haptics only on filled buttons and chips; they follow the
  phone's touch-feedback setting.
- "Remove animations" on: no app-open overlay, the welcome page shows in its final state, the rows stay still,
  presses don't scale (Compose's own scale), haptics stay.

## Technical constraints / invariants

- `AppThemeRootTest`: the one `setContent` still starts with `DualSubTheme {`.
- `SettingsTransferTest`: `app_open_week` is listed as never leaving the phone.
- Battery rule (AGENTS.md "UI conventions"): the sweep is bounded (2 passes) and read in the draw phase only.
- The icon in `ui/BrandIcon.kt` copies the paths of `ic_launcher_background.xml` and `ic_launcher_foreground.xml`;
  change them together.

## Acceptance criteria

- [x] `BrandMotionRulesTest`: weeks run Monday to Sunday; 2C only on the first cold start of a week after setup; a
      fresh install gets 2A; greetings fall back to English.
- [x] `BrandMotionTest` saves clips (welcome-logo-intro, app-open-zoom-through, app-open-logo-reveal,
      captions-loading-sweep, button-press, button-release) and checks each final frame shows everything.
- [ ] Owner checks the test APK on the phone: app open (both styles), welcome page after a fresh install, a video
      loading, and buttons.

## Swipe to close the Messages box (owner request 2026-12-15)

- `FullScreenPage(swipeToClose = true)`: a right-to-left swipe on the page drags it with the finger (it fades a
  little as it goes) and closes it when let go past 35 % of the width or flicked left; otherwise it springs back
  with `Motion.move()`. Left-to-right does nothing.
- Only while Back would close the whole page, so the message reader and Trash keep their own Back step.
- A message row's own swipe to delete wins: the row takes the drag first, so the page doesn't move. Android's
  edge back gesture already closes the box with its predictive back.
- Used by the Messages box only for now. Tests: `SwipeToCloseTest`, `MailboxUiTest.swipingTheBoxRightToLeftClosesIt`.

## App open, second round (owner test 2026-12-15)

The owner tested build 1366 and found the app-open animation not good. Stills from their screen recording showed:

- **Shape jump:** their phone's splash shows the logo as a rounded square; the overlay swapped it for a 160 dp circle.
- **Stutter:** the overlay animated while the app was starting the YouTube page: 2 frames in about 0.7 s.
- **Blank gap:** the overlay left before the page was ready: black, a grey placeholder flash, then YouTube.

New prototypes (`ui-motion/5-app-open-v2.mp4`): 5A "Hold, then lift", 5B "Light sweep, then reveal", 5C "Simple fade".
Owner picked **5A on every cold start, 5B on the first open of each week** (same week rule as before).

- The logo holds still until the first page draws (`onPageCommitVisible` or `onPageFinished` in the YouTube page calls
  `AppOpenMotion.markPageReady()`), 2.5 s at most. Before setup the welcome page is ready at once.
- Android 12+: `playAppOpenOnSplash` keeps the system's own `SplashScreenView` on top (its exit listener hands it over
  at the app's first frame) and animates that view, so the logo keeps the phone's shape and size. If the system never
  hands one over, the welcome intro still starts after the longest wait.
- Older phones: the Compose overlay draws the logo as a 112 dp rounded tile over the splash color.
- 5A: the logo grows 12 % while the splash fades (340 ms, brand ease); the app settles from 95 % to full size.
- 5B: one light band crosses the logo (700 ms, slow in-out), then the app shows through a hole that grows from the
  logo's rounded square past every corner (480 ms); the logo is gone in the first 40 %; the app settles from 104 %.
- Tests: `BrandMotionRulesTest` (wait cap, content scale, hole, light band), `BrandMotionTest` clips
  `app-open-lift` and `app-open-sweep-reveal` (the Compose path; the system splash only shows from the launcher, so
  the owner checks that on the phone).

## Welcome page, second round (owner test 2026-12-15)

Owner test of build 1366: the welcome intro felt quick, and "Your native language" showed before the logo and the
greeting it sits under. Owner ask: "slower smoother a bit, and all the elements come gradually from top down".

- Every piece of the first welcome page now comes in top to bottom, each fading in while it comes down 18 dp, in this
  order (`WelcomeStep` in `ui/WelcomeLogoIntro.kt`): logo, the two greeting lines (written word by word), welcome
  title, its line, native language field, learning language field, Continue and Skip.
- Slower and softer: each piece takes 0.65 s (the logo 0.7 s, each greeting line 1 s) on a long, soft ease-out, and
  the next piece starts 0.2 s after the one above it; the whole page is in after about 2.9 s.
- Nothing on the page shows before the app-open animation hands over, so no field is visible while the logo is still
  on screen. The fields and buttons can still be tapped at once, and with "Remove animations" on the page shows in
  its final state.
- Tests: `BrandMotionRulesTest.theWelcomePageComesInTopToBottomAndSlowly` checks the order, the pace and the 3 s
  limit; the `welcome-logo-intro` clip is now 3 s long.

## App open, third round: Duolingo-style (owner pick 2026-12-15)

The owner sent a Duolingo launch as reference (a full-screen brand colour with the mascot, then the dark page comes
down over it from the top behind a soft curved edge) and asked for prototypes. From
`ui-motion/6-app-open-colour.mp4` the owner picked **"D, with F weekly"**:

- Android 12+ splash background is the brand cyan `@color/launcher_background` (#00C5E5), set as
  `windowSplashScreenBackground`. Android draws it before the app runs, so it is the same on every open; the window
  background stays dark so nothing else in the app turns cyan.
- **D "Slide down"** (every cold start): once the first page has drawn (2.5 s at most), the splash's cyan is swapped
  for a drawn cover of the same colour whose top edge is curved (middle lowest, 15 % of the screen height) and soft
  (9 %, drawn as 6 see-through bands). It slides from above the screen to below it in 620 ms on a soft ease-out
  (0.3, 0, 0.1, 1), while the logo fades and shrinks 10 % over the first 45 % and the app comes down 36 dp into place.
- **F "Hop, then slide down"** (first open of each week, never the first open after install): before the slide the
  logo grows 8 % and back over 550 ms while one light passes over it (700 ms).
- Older phones draw the same cover and the logo tile in a Compose overlay; "Remove animations" skips it.
- Replaces 5A and 5B (the dark hold-then-lift and sweep-then-reveal). Tests: `BrandMotionRulesTest` covers the cover's
  start and end, the app's drop, the logo fade and the hop; `BrandMotionTest` saves `app-open-slide-down` and
  `app-open-hop-and-slide-down` clips.

### Both logo colours (owner pick 2026-12-15)

The owner asked whether the open could use the logo's two corner colours (cyan top right, sapphire bottom left). From
`ui-motion/8-app-open-two-colours.mp4` the owner picked **"Use both colours"** (G), and asked whether it slows the open:

- As soon as the app hands over its first frame, the logo's sapphire grows out of the bottom-left corner over the cyan
  in 500 ms (ease 0.4, 0, 0.2, 1): a circle around that corner, solid to a soft edge of 18 % of the screen diagonal,
  reaching 1.25 diagonals, so at its end the whole screen shows the logo's ramp (sapphire at the bottom left, 55 % of
  the way to cyan at 45 % of its reach, cyan from 1.2 screen widths and heights out, towards the top right).
- It runs **while the first page loads**, not after it, so it only adds to an open that is ready in under half a
  second (the welcome page after install, or a fast phone). The hop (F) and the slide (D) then run over the ramp as
  before; the Android 12+ system splash still starts plain cyan, because Android draws one flat colour first.
- `AppOpenCoverPainter` draws it for both the system splash and the older-phone overlay. Tests:
  `theSapphireGrowsFromTheBottomLeftUntilItFillsTheScreen`; the saved clips are 500 ms longer.

### Colour theme: Ocean (owner pick 2026-12-15)

The owner asked whether the app's teal matched the logo, liked a navy and sapphire version but found it too dark and
purple, and picked "E, bright ocean" from five lighter blues. Ocean is the new default; Deep teal stays in Settings as
the old look. See [UI and motion, Colour themes](../project/ui-and-motion.md#colour-themes). The owner asked what to
call it; it is "Ocean" so it sits with the other plain colour names.

Then (owner's ask, with my two changes they took: "ok do all what you recommend"): the theme moved to the top of
Colors & theme as named preview cards with a Default tag on Ocean, a theme change and the new "Reset colors to
default" each show Undo, and the cyan accent dot shows the logo cyan in Ocean.

### PageCpuUseTest and the test clock (2026-12-15)

The off-screen CPU budget failed on this branch (about 2.5 ms a second against 1.5; main 0.3). Logging
which threads worked showed the cause: the app's last look at the page was 1.7 s into playback, so after the
test paused the video the app still thought it played, and off screen it kept the page shown for background
play. The app looks on a timer that, in a Compose test, moves only while the test waits on Compose, and the
motion changes shifted when that happened. The test now waits until the app has seen the pause (as a phone does
a moment later); off screen then measures 0.4, like main. The budget is unchanged.

### Holiday effects after the open, and a faster first YouTube page (owner test 2026-12-15)

The owner tested build 1383, said to merge, and asked for two more things:

- "The special effect should happen after 0.5s of animation open app": on a cold start the holiday effect and its
  greeting now wait until the app-open animation has finished, then 0.5 s more. Before, they started with the app and
  played under the opening cover. See [holiday-effects.md](../project/holiday-effects.md) and
  [One moment at a time](../project/ui-and-motion.md#one-moment-at-a-time). Test: `HolidayAfterAppOpenTest`.
- "The first time user open the app after fresh install and done the welcome pages, YouTube page load a bit longer":
  the setup pages show no web page, so the web engine, the connection to YouTube and YouTube's files all started cold
  when setup ended. `YouTubeWarmUp.kt` now starts the web engine 2.5 s after the app open while the setup pages show,
  and on Wi-Fi opens YouTube's home page once in a hidden web view (same settings as the real page, never shown,
  closed once loaded plus 2 s, after 20 s at most, or when setup ends). Not on mobile data, where it would download the
  page twice. Not measured on a phone yet: the owner checks it on the next fresh install.

The owner also asked for everything learned about UI, UX and motion to be written down for later:
[UI and motion guide, Lessons from the 2026-12-15 redesign](../project/ui-and-motion.md#lessons-from-the-2026-12-15-redesign).
