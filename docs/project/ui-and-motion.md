# UI and motion guide

How DualSub Replay should look, move and feel, for people and agents. Read this before any UI change, together with
[UI conventions](../agents/pr-and-testing-guide.md#ui-conventions) (the hard rules: theme, colors, strings, dialogs,
screenshots) and the owner's standing [UI rules](../agents/ui-rules.md) (where cards and effects show, themes). This
page is the *taste* layer on top of those rules: what good motion is here, which tools to use, and
which to leave out.

Owner request 2026-12-15: make the app feel like a top 1 UI/UX and animation app, with motion on buttons and common
interactions, a logo intro on the welcome page, a smooth app-open animation and a slow light sweep while the subtitle
panel loads. Earlier record: [motion and Practice polish spec](../specs/2026-12-07-motion-and-practice-polish.md).

## What "top 1" means for this app

People open DualSub Replay to watch a video and read two lines of subtitles. The best apps in this space feel fast and
calm, not busy. So:

1. **Motion explains, it doesn't decorate.** Every animation answers a question: where did this come from, what did my
   tap do, is something still working? If it answers none, cut it.
2. **Fast.** Most UI motion is 150 to 300 ms. Brand moments (logo intro, app open) stay under about 1 s and never make
   anyone wait: the app is usable the moment its content is ready.
3. **Touch feels physical.** Things you press respond at once (a small squash and a spring back), and meaningful
   actions give a light haptic tick.
4. **The video is the star.** While a video plays, nothing on screen moves unless the person did something or a
   subtitle line changed. No endless animation over or beside a playing video (battery and attention).
5. **Brand moments are rare.** The logo intro plays on the welcome page only; the app-open animation once per cold
   start; the loading sweep only a few passes per load. Rare is what keeps them special.
6. **Everyone can turn it off.** Android's "Remove animations" makes every motion instant (see
   [Reduced motion](#reduced-motion)).

## Tools: what to use, what to leave out

Researched 2026-12-15. "Size" is what it adds to the APK.

| Tool | Verdict | Why |
| --- | --- | --- |
| Compose animation APIs (`animate*AsState`, `Animatable`, `updateTransition`, `AnimatedContent`, `AnimatedVisibility`, `Modifier.animateItem`, `SharedTransitionLayout`) | **Use: the default for everything** | Already in the app, follow the system animation scale, cost nothing in size, and run on the same frame clock as the rest of the UI. |
| Springs (`spring(dampingRatio, stiffness)`) | **Use for touch and position** | They keep velocity when interrupted, so a quick second tap never jumps. Use tweens only for fades and timed brand moments. |
| [`androidx.core:core-splashscreen`](https://developer.android.com/develop/ui/views/launch/splash-screen) | **Not needed** | Google's splash library wraps the platform splash API. The app uses Android 12's own `SplashScreen.setOnExitAnimationListener` directly (`ui/AppOpenSplash.kt`) and draws the logo itself before Android 12, so no new library. |
| Animated vector drawables (AVD) and `rememberAnimatedVectorPainter` | **Use for icon morphs** (play/pause, bookmark fill) and the splash icon | Built into Android, drawn by the render thread, made from our own vector paths. |
| `LocalHapticFeedback` (`Confirm`, `Reject`, `SegmentTick`, `ToggleOn/Off`, `LongPress`) | **Use for meaningful actions** | Already used in Practice and Save to Practice. Not on every tap: haptics on everything feel cheap. |
| AGSL `RuntimeShader` (Android 13+) | **Maybe, with a fallback** | Good for a soft moving light or grain on brand moments. Needs a plain gradient fallback below Android 13. Only if a brush gradient can't get the look. |
| [airbnb/lottie-android](https://github.com/airbnb/lottie-android) (`lottie-compose`) | **Not now** | Great when a designer hands over After Effects animations. We have no designer files, our logo is simple vector paths that Compose can animate directly, and Lottie adds a few hundred KB plus its own JSON parsing and render loop. Revisit only for a designer-made illustration (for example a mascot) that can't be built from vectors. |
| [Rive](https://rive.app/docs/runtimes/runtime-sizes) | **Avoid** | About 2.4 MB download per CPU type of native code for effects Compose already does. |
| [compose-shimmer](https://github.com/valentinilk/compose-shimmer) | **Avoid** | A gradient that moves across a shape is about 30 lines of our own code, and we need a pass limit the library doesn't give us. |
| [Haze](https://chrisbanes.github.io/haze/) (frosted-glass blur) | **Later, carefully** | Lovely for sheets and the drawer over Compose content, but it can't blur the YouTube WebView under it, so a glass panel over the video would look wrong. Try it only on surfaces that sit over our own Compose UI, and check older phones. |
| Konfetti and other effect libraries | **Avoid** | We already draw confetti, snow and fireworks ourselves (`HolidayEffects.kt`, `HolidayFireworks.kt`). |

Adding any library needs a line in the PR saying what it adds in size and why Compose can't do it.

## Motion tokens

Use these instead of picking numbers per screen, so the whole app moves the same way. They live in
`ui/theme/Motion.kt`.

| Token | Value | For |
| --- | --- | --- |
| `Press` | spring, damping 0.6, stiffness 800; pressed scale 0.95 | Buttons, chips, list rows, icons you tap |
| `Pop` | spring, damping 0.5, stiffness 400 | Something that just appeared or got saved (bookmark, check, badge) |
| `Move` | spring, damping 0.85, stiffness 380 (Material "medium low" feel) | Panels, sheets, items moving to a new place |
| `FadeQuick` | 120 ms | Exits, small content swaps |
| `Fade` | 220 ms | Content changes inside a screen (`AnimatedContent`) |
| `PageIn` / `PageOut` | 260 ms / 160 ms | Full-screen pages (`FullScreenPage`) |
| `Brand` | 600 to 1000 ms, emphasized ease (`CubicBezierEasing(0.2f, 0f, 0f, 1f)`) | Logo intro, app open |

Exits are faster than enters. Things leaving get out of the way.

## Patterns

- **Press feedback:** pressable things scale to 0.95 on press with the `Press` spring and come back on release. Read the
  scale in `graphicsLayer { }` so the content doesn't recompose each frame. Ripple stays. Import `Button`,
  `FilledTonalButton`, `OutlinedButton`, `TextButton`, `IconButton` and `FilterChip` from `ui/theme/MotionButtons.kt`
  (same parameters as Material's), never from `androidx.compose.material3`; for anything else pressable use
  `rememberPressScale` and `Modifier.pressScaled` from `ui/theme/Motion.kt`. Filled buttons click and chips tick
  (haptics); text and icon buttons stay quiet.
- **Toggles and switches:** the thumb moves with `Move`; a `ToggleOn`/`ToggleOff` haptic only on settings that change
  what the person sees.
- **Saving and success:** the icon pops (`Pop`) and morphs (outline to filled) with one `Confirm` haptic.
- **Errors:** a short horizontal shake (3 swings, 250 ms) and a `Reject` haptic. Never a dialog for a recoverable error.
- **Content changes:** `AnimatedContent` with fade plus a small slide (a quarter of the width or 16 dp) in the direction
  the person moved. Numbers that count up change digit by digit.
- **Lists:** `Modifier.animateItem()` for insert, remove and reorder. Never animate every row on first show.
- **Panels and sheets:** rise in with `Move` from the edge they belong to; leave faster with `FadeQuick`.
- **Loading:** show what's coming (placeholder rows in the shape of the real content) instead of a bare spinner. A light
  sweep may cross them a few times, then they stay still (see [Brand moments](#brand-moments)).
- **AI assistant chat:** see `ui/AiAssistantMotion.kt` and its [spec](../specs/2026-12-18-ai-panel-motion.md). The
  typing dots run only while an answer is on its way, in place of a spinner that ran then anyway, so they add no
  motion over a playing video; the word-by-word reveal is capped at 1.4 s.
- **Subtitle lines:** the playing row's highlight eases over 200 ms and is read in `drawBehind` only
  (`SubtitleLineSurface.kt`). Don't add more motion to subtitle rows: people are reading them.

## Brand moments

Each has a cap so it stays special and cheap. Owner picks 2026-12-15 (prototype videos with all options:
`/mnt/project-files/ui-motion/` in the project's shared files; details:
[motion redesign spec](../specs/2026-12-15-motion-redesign.md)).

| Moment | Where | Cap |
| --- | --- | --- |
| Logo intro, "Two subtitle lines" (1C) | Top of the first welcome page (`ui/WelcomeLogoIntro.kt`): the logo drops in, a greeting writes itself as two subtitle lines, then the title, its line, each language field and the buttons come down into place one by one, top to bottom | Once per visit to the page, about 2.9 s, after the app-open animation; nothing shows before the pieces above it, but the fields can be tapped at once |
| App open, Duolingo-style (F weekly, D otherwise; replaced 5B/5A on 2026-12-15) | Android 12+: the system splash view itself (`ui/AppOpenSplash.kt`), its background the brand cyan (`windowSplashScreenBackground`); older phones: a Compose overlay (`ui/AppOpenMotion.kt`) | From the app's first frame the logo's sapphire grows out of the bottom-left corner over the cyan in 0.5 s while the first page loads (the logo's two corners, big; owner pick "use both colours"), so it seldom adds to the wait. The logo holds still until the first page has drawn (2.5 s at most) and the sapphire has filled in, then "Slide down" (D) on every cold start: the app comes down over the two-colour cover behind a soft curved edge in 0.62 s while the logo fades. On the first open of each week (never the first open after install) the logo first hops once under a light pass (F). The splash colour is set in the theme, so it is the same on every open; only the motion can change by week. Never animate while the app is still starting |
| Loading sweep, "Light over placeholder rows" (3A) | Subtitle panel while captions load (`ui/CaptionsLoadingSweep.kt`) | 2 slow passes per load, then still. Replaced the endless spinner, so it costs less battery than before |
| Springy buttons with haptics (4B) | Every button, icon button and filter chip (`ui/theme/MotionButtons.kt`) | Only while pressed |
| Holiday effects | See [holiday-effects.md](holiday-effects.md) | Its own rules; after a cold start they wait until 0.5 s after the app open |

The sweep is the one moving effect allowed while a video may be playing. It is allowed because it is bounded (two passes,
then nothing draws) and because it replaces a spinner that drew every frame for the whole wait.

## One moment at a time

Brand moments never play over each other; each waits for the one before it:

1. **App open** (cold start only): the sapphire bloom, the weekly hop, then the slide down.
2. **Then** the welcome logo intro (before setup is done), or **0.5 s after the app open has finished** the holiday
   effect and its banner (`HOLIDAY_AFTER_APP_OPEN_MS`, owner ask 2026-12-15). When the app only comes back to the
   front, with no app-open animation, they start at once.
3. The loading sweep belongs to the subtitle panel and can follow any of them.

Celebrations, effects, banners and notifications also wait for the YouTube home page, then stay until tapped or for
10 s (owner rule 2026-12-16, [ui-rules.md](../agents/ui-rules.md#where-things-show)).

Anything new that wants to play when the app opens waits for `AppOpenMotion.finished` the same way.

## Lessons from the 2026-12-15 redesign

What the owner's tests on a real phone taught us. Follow these before proposing anything new.

**How to work with the owner**

- Make short prototype videos of 3 to 5 options side by side, labelled with letters, and let the owner pick by letter
  ("D, with F weekly"). Combinations are normal: one style for every time, a richer one once a week.
- Record from the real app on an emulator, not a mock-up: the owner judges timing, and only the real app has the real
  timing. Keep the videos in the project's shared files under `ui-motion/`.
- Test builds are judged on the owner's own phone, from the launcher, often right after a fresh install. Say exactly
  what to try (cold start, first open of the week, fresh install, a video loading).
- Recommend one option and say why, but build what the owner picks.

**What felt wrong, and the rule it gave**

- *A shape or size jump between the phone's splash and the app* (a rounded square became a circle): keep the system's
  own splash view on Android 12+ and move it, never redraw the logo in another shape.
- *Animating while the app is still starting* (2 frames in 0.7 s): hold still until the first page has drawn
  (`AppOpenMotion.markPageReady()`, 2.5 s at most), then move. Work that can run during the wait (the sapphire bloom)
  runs during the wait, so it adds nothing.
- *A blank or grey flash between the splash and the page*: the cover leaves only after the page has drawn.
- *Too quick*: brand moments here are slower and softer than Material's defaults. Welcome pieces take 0.65 s each,
  0.2 s apart, on a long soft ease-out; the slide takes 0.62 s.
- *Out of order* ("Your native language" showed before the logo above it): things come in top to bottom, and nothing
  shows before the piece above it.
- *Two effects at once* (a holiday effect starting under the app-open cover): see [One moment at a time](#one-moment-at-a-time).
- *Colours that don't match the logo*: the logo is cyan at the top right and sapphire at the bottom left; the open and
  the default Ocean theme use both. Too dark or purple was rejected; bright blue was picked.

**What the owner liked**

- Duolingo-style open: a full-screen brand colour with the logo, then the app comes down over it behind a soft curved
  edge.
- A weekly surprise (the hop and light pass) on top of an everyday animation, never on the first open after install.
- Springy buttons with light haptics on filled buttons and chips.
- Settings that are easy to undo: named theme cards with a Default tag, Undo after a change, and "Reset colors to
  default".
- Gestures that match the direction things came from (swipe right to left to close the Messages box).

**Speed is part of the experience**

- The first YouTube page after setup used to start everything cold (the web engine, the connection, YouTube's files),
  so it loaded slower than any later open. `YouTubeWarmUp.kt` starts the engine while the setup pages show, and on
  Wi-Fi opens YouTube once in a hidden web view so the connection and cache are ready. Any new first-run screen that
  sits in front of the YouTube page keeps this warm-up running under it.
- Never let an animation add to a wait: start it during the wait, or skip it.

**Testing traps**

- In a Compose v1 test the app's `delay` runs on the test clock, which moves only while the test waits on Compose. A
  test that changes the page from outside (JavaScript) must wait on Compose until the app has seen the change, or the
  app acts on old state (`PageCpuUseTest`, see the [motion redesign spec](../specs/2026-12-15-motion-redesign.md)).
- The screenshot comment on a PR shows only about the first 24 images. Look at the rest yourself in the run's files.
- The system splash only shows when the app is opened from the launcher, so the owner checks it on the phone; tests
  cover the Compose path and the timing rules.

## Reduced motion

- Compose animations follow Android's animator duration scale, so "Remove animations" makes them instant. Don't build
  motion on raw `withFrameNanos` loops or `ValueAnimator` without checking the scale.
- With animations off: the logo shows in its final state, the splash leaves at once, the sweep doesn't run (the
  placeholder stays still), presses still change color through the ripple, haptics stay.
- Never hide information inside an animation: the final frame must say everything.

## Battery and performance

- No endless (`infiniteRepeatable`) animation anywhere a video can be playing. A bounded repeat with a pass count is
  fine.
- Read animated values in `graphicsLayer`, `drawBehind` or `drawWithContent` lambdas, not in composition, so a moving
  value redraws without recomposing.
- Anything that can run during playback is checked with `PageCpuUseTest` against main.
- Brand moments draw from vector paths or brushes: no bitmaps, videos or GIFs in the APK.

## Colour themes

- **Ocean is the default** (owner pick 2026-12-15, "E, bright ocean", then "A Deep Ocean" the same day). It is the
  dark teal palette moved to hue 205, saturation x1.1, with dark backgrounds brightened only x1.1 (`lift` in
  `AppColorThemeOption`), so it reads as a deep blue that matches the logo rather than navy or purple. The first
  x1.6 version looked too bright to the owner; don't brighten it again without asking.
- **Ocean's top bar is the darkest part of the screen** (owner request 2026-12-15, "the top bar should have the
  darkest gradient"). `topBarBrush` in `ui/AppColorTheme.kt` runs from halfway between black and
  `surfaceContainerLowest` at the top down to the page `background`, so the bar melts into the panel below. Other
  themes keep a flat `surface` bar. Keep the gradient vertical and quiet: no bright edge or glow on the bar.
- In Ocean with the default accent the app uses the logo's own colours: the accent is the logo cyan `#00C5E5`
  (`LOGO_CYAN`), filled buttons and selected rows get the sapphire corner from the bottom-left, and small accent
  labels are lifted sapphire `#8FB4F2` (`LocalLogoTouches`, `selectedRowBrush`, `accentLabelColor` in
  `ui/theme/BrandGradient.kt`). Other themes keep flat fills.
- **Deep teal** is the look before Ocean and stays exactly as it was (accent `#13C6D7`) in Settings > Colors.
- New selected states and small accent labels use `selectedRowBrush` and `accentLabelColor`, so Ocean stays
  consistent. Small text stays at least 4.5:1 against what it sits on.
- Settings > Colors & theme (owner picks 2026-12-15): the app theme is first, as preview cards (background, card,
  filled button) with each theme's name and a "Default" tag on Ocean, two per row; the accent dots show the colour
  the theme really uses. A theme change shows Undo for 6 s. "Reset colors to default" is last: subtitle colours,
  subtitle box, theme and accent go back (switches stay), with its own Undo. `ui/AppearanceCustomizationSettings.kt`.
- **Theme brightness** is a slider under the theme cards (owner idea 2026-12-24, `ui/ThemeBrightness.kt`, stored as
  `theme_brightness` from -100 to 100). It adds the same small amount of lightness, from -0.045 to +0.035, to every
  dark background of the chosen theme, so cards stay as far from the page as before; text, accents, button labels and
  outlines keep their colour. 0, the middle, changes nothing. The ends are where text would get too close to 4.5:1, or
  cards would melt into the page. Black and Light have no slider, and a theme mod (Mods (beta)) ignores it.
- **New defaults are for new installs** (owner request 2026-12-15). Changing a default colour never changes what an
  existing user sees. `keepColorsForEarlierInstall` (`ui/OceanThemeOffer.kt`, run once in `DualSubApplication`)
  stores deep teal for the theme and the subtitle box on an install that finished setup before Ocean, wherever
  nothing was picked. Those users get one card over the main screen, "There's a new Ocean theme", with Not now and
  Try it; Try it switches to Ocean (and the matching box, unless they picked one) and shows Undo for 6 s. The card
  never shows again once answered, or once a theme is picked in settings. A future default change follows the same
  pattern: keep the old value for earlier installs, offer the new one once, always with Undo.
- **The playing line's background can be dim** (owner pick 2026-12-15, "the soft background behind the playing line
  is less brighter, everything else still keep"). On dark themes it is `playingLineFill` in `ui/SubtitleLineSurface.kt`,
  55% of the way from the panel background to `surfaceContainerHigh`; Light keeps `surfaceContainerHigh`. Keep it a
  quiet step above the panel, never a bright block. Settings > Colors & theme > "Brighter playing line" (owner request
  2026-12-15, `ui/BrightPlayingLine.kt`, pref `bright_playing_line`) switches between the two. It is **on by default**
  (owner pick 2026-12-16, after Deep Ocean made the brighter line comfortable), so everyone gets the
  `surfaceContainerHigh` fill unless they turn it off for the dim one.
- **The subtitle box over the video follows the theme** (owner question 2026-12-15, "did the panel in Fullscreen
  mode follow the theme?"). The box background's default is "Match app theme" (`app_theme`): each theme has its own
  see-through box shade (`themeSubtitleBoxColor` in `ui/SubtitleColors.kt`; Ocean `#E00A2133`, Light keeps the dark
  deep teal box for white text). Picking another box dot pins that colour in every theme. The settings/close pill
  above the box takes the box's own shade, nearly solid (`overlayToolsColor` in `ui/OverlayTools.kt`). Anything that
  colours itself from the theme outside Material's colour scheme reads `LocalAppColorTheme`.
- **No fixed surface colours in screen code.** A `Surface` colour, a `containerColor` or a `.background(...)` takes
  its colour from `MaterialTheme.colorScheme`, `LocalAppColorTheme` or a colour setting, never a `Color(0x...)`
  literal. `ThemedPanelColorsTest.noScreenHardCodesASurfaceColor` fails the build on one; only the palette files
  and brand art (logo, holiday effects, app-open animation) may hold fixed colours. `FullscreenPanelThemeUiTest`
  checks the fullscreen box and pill in every theme and saves a screenshot of each for the PR comment.

## Checklist for a UI or motion PR

- Ocean (the default), Deep teal, Light, and one custom accent color (the brand gradient only shows on the default cyan).
- Anything shown over the video (subtitle box, its pill, bubbles) in Ocean, a coloured theme and Light: it follows the theme.
- "Remove animations" on: still correct and complete.
- A `saveUiMotion` clip for each new motion so the PR comment shows it as a GIF.
- Haptics only where the patterns above say.
- Strings in `strings_<area>.xml` with every translation; no new hint text (owner rule).
- `PageCpuUseTest` for anything that can draw while a video plays.
