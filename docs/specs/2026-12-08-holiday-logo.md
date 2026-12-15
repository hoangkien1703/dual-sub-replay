# Holiday logo (Dec 15 to Jan 1)

## Status

Dates and the website effect superseded by [2026-12-15-new-year-and-tet-logos](2026-12-15-new-year-and-tet-logos.md):
the hat now ends Dec 31, `isHolidayLogoDay` became `holidayLogoLookOn`, and the website snow is short and once a day.

Implemented. The owner picked option D (Santa hat + snow) from four prototypes on 2026-12-08 and the dates
Dec 15 to Jan 1. Merge and release stay with the owner.

## Context / problem

The owner asked about a Christmas logo. Changing the home-screen launcher icon was ruled out: it needs a release and
Play review each time, and switching icons with activity aliases can drop people's home-screen shortcuts. The app has
no splash screen of its own (Android's start screen always shows the launcher icon), so the holiday look goes only
where the app and the website draw the logo themselves.

## Goals

- From Dec 15 to Jan 1, by the device's own date, the logo in the menu header and on the floating subtitles button
  wears a Santa hat and snow. It comes back every year with no update.
- The website header logo does the same by the visitor's date, with a light snowfall behind the page.

## Non-goals

- The launcher icon, Android's start screen, notification icons and the README logo (static file; a separate small
  PR can swap it on Dec 15 and back on Jan 2 if the owner wants).
- The Play Store feature graphic: the owner swaps it in Play Console
  (prototype: `feature-1024x500-holiday.png` in the project files).
- No setting to turn it off: it is decoration only, a few days a year, and adds no work while a video plays.
  (Superseded 2026-12-14: the dates moved into the yearly holiday calendar, and Settings → Updates & messages →
  Holiday effects or the remote switch `holiday_effects` hides it; see
  [2026-12-14-yearly-holiday-effects](2026-12-14-yearly-holiday-effects.md).)

## User-visible behavior

- Dec 15 to Jan 1: menu header logo has a hat over its top-left corner, snowflakes on the square and snow on the
  dark player plate; the subtitles bubble has the hat and the snow on the plate (no loose flakes, they would sit
  outside the circle). On the Light theme the plate is white, so the snow on it is left out; the hat and flakes stay.
- Website (every page that loads `site.js`): header logo becomes `site/holiday-logo.svg`; a canvas snowfall drifts
  behind the content. No snowfall with "reduce motion" on. `?holiday=1` shows the look on any day.
- Every other day: nothing changes.

## Technical constraints / invariants

- Colors: the hat and snow are brand artwork in vector drawables (like `ic_app_logo_mark`), not UI color roles.
- No per-frame work in the app: the layers are static vectors drawn once with the logo (UI conventions: no looping
  animation while a video plays).
- Website stays plain static files; `tools/build_site.py --check` must still pass.

## Proposed approach / plan

1. `ui/HolidayLogo.kt`: `isHolidayLogoDay(LocalDate)`, `LocalHolidayLogoDate` (tests force a date),
   `rememberHolidayLogoLayers(withSnowflakes)` and `Modifier.holidayLogo(layers, markSize)`, which draws the layers
   after the logo, sized from the logo mark (48 logo units = mark size) so they line up at any size.
2. Vector drawables `ic_holiday_snowflakes`, `ic_holiday_snow_cap`, `ic_holiday_hat`, all on the same 4..94 logo-unit
   canvas.
3. Use it in `AppNavigation.DrawerHeader` (mark 26 dp) and `MovableSubtitleFab` (mark 24 dp).
4. `site/site.js` + `site/styles.css` + `site/holiday-logo.svg` for the website.

## Acceptance criteria

- [x] `isHolidayLogoDay` is true on Dec 15, Dec 24, Dec 31 and Jan 1, false on Dec 14, Jan 2 and other months.
- [ ] Menu header and subtitles bubble show the hat and snow lined up with the logo when the date is in range,
      on the default dark theme and on Light (device-test screenshots).
- [x] Website shows the holiday logo and snowfall with `?holiday=1`, no snowfall with reduced motion, and nothing
      outside the dates.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `HolidayLogoTest` | PR CI |
| Android lint/build | `formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug` | PR CI |
| Managed-device/emulator | `HolidayLogoUiTest` saves `holiday-logo-menu-dark`, `holiday-logo-menu-light`, `holiday-logo-subtitles-button` | PR CI device tests |
| Physical-device/manual | Preview APK only shows the look on Dec 15 to Jan 1 (or with the phone date changed) | Owner's phone, optional |
| Website | Live site with this branch's `site.js`/`styles.css` swapped in (Playwright): `?holiday=1` on EN and VI, reduced motion, and a June date | Cloud Chromium |
| Site generator | `python3 tools/build_site.py --check`, `python3 -m unittest tools.tests.test_site` | Cloud |

## Risks / edge cases

- The bubble's dim blur clips to its bounds while it animates, so the hat's tip can be cut for that moment.
- The app checks the date when the logo is first shown; an app left open across midnight on Dec 14 picks up the
  look the next time the menu or bubble is drawn fresh.

## Release intent

`release:patch` (no label): it changes the APK. Ships in the next release the owner decides on, which must be out
before Dec 15 for people to see it this year.

## Implementation result

As planned. The drawables were generated from the same shapes as the approved prototype SVG
(`site/holiday-logo.svg`) and checked by drawing them back over the logo.

## Validation result

- Site generator check and `test_site`: passed (cloud).
- Website screenshots: holiday logo + snow on EN desktop/phone and VI phone; reduced motion: logo only, no canvas;
  June date: original logo, no canvas.
- Unit, lint, build and device-test screenshots: PR CI.
