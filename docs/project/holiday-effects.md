# Yearly holiday effects

Every seasonal look in the app, in one place, for people and agents. They all turn on and off by themselves each
year by the **phone's own date** (each time zone gets its own day), so no release is needed to start or stop them.
The logo follows that date while the app stays open: at midnight, on return to the app, and when the time or time zone
changes, with no restart (`rememberPhoneDate`; owner report 2027-01-01). Read today there, never in a `remember`.
Code: `ui/HolidayCalendar.kt` (dates and rules), `ui/HolidayEffects.kt` (overlay, banner, setting),
`ui/HolidayFireworks.kt` (fireworks),
`ui/PhoneDate.kt` (today's date for the logo),
`ui/LunarNewYear.kt` (Lunar New Year days), `ui/HolidayLogo.kt` (the logo looks; art from
`tools/holiday_logo_art.py`), `site/site.js` (website). Specs:
[2026-12-14-yearly-holiday-effects](../specs/2026-12-14-yearly-holiday-effects.md),
[2026-12-15-new-year-and-tet-logos](../specs/2026-12-15-new-year-and-tet-logos.md).

## The effects

| Holiday | Days | Who sees it | First open within the big-effect days (once a year) | Every other open on those days |
| --- | --- | --- | --- | --- |
| Christmas logo | Dec 15 to 31 | Everyone | Santa hat and snow on the logo in the menu header and on the subtitles bubble ([spec](../specs/2026-12-08-holiday-logo.md)) | Same |
| New Year logo | Jan 1 to 3 | Everyone | Fireworks over the logo's top corners and sparkles on its square (bubble: fireworks only) ([spec](../specs/2026-12-15-new-year-and-tet-logos.md)) | Same |
| Lunar New Year logo | The 3 Lunar New Year days | Same people as Lunar New Year below | Apricot and peach blossoms over the logo's corner and petals on its square (bubble: blossoms only); wins over the New Year logo | Same |
| Christmas | Dec 24 to 26; big effect on Dec 25 or 26 | Everyone | A fuller snowfall (70 flakes, 6 s) and the greeting "Merry Christmas!" in the top bar | Light, sparse snow (24 flakes, 3 s, fading out); Dec 24 always gets only this |
| New Year | Jan 1 to 3 | Everyone | Big fireworks (12 rockets, about 5.7 s, ending with three at once) and the greeting "Happy New Year 2027!" (the year it is) scrolling across the top bar | Simple fireworks (3 rockets, about 2.5 s) |
| Lunar New Year | The first 3 days of the lunar new year, each culture's own days | Only people whose native or learning language, or else the phone's language, is Vietnamese, Chinese or Korean (in that order) | Red and gold fireworks with falling blossom petals (6 s) and the greeting in that culture's language (Chúc mừng năm mới!, 新年快乐！, 새해 복 많이 받으세요!) plus a wish in the interface language that names the day as that culture does: Tết, Spring Festival or Seollal, never "Lunar New Year" (owner, 2026-12-14) | Simple red and gold fireworks |

The big effect waits for the first open within its days, not only the holiday itself, because many people don't open
a learning app on the day (owner OK 2026-12-14). It still shows only once a year per holiday.

## Rules every effect follows

- **Big effect once a year:** the big effect and the banner show only on the first open within that holiday's big-effect days each year. The app
  remembers it in its own preferences file (`holiday_effects_shown`, keys like `new-year-2027`), which "Reset all
  settings" does not clear; keys older than last year are dropped.
- **An open** is the app coming to the front. Later opens show the simple effect only when at least 30 minutes passed
  since the last effect, so turning the phone or a quick app switch stays quiet and the simple effect shows at most
  twice an hour (owner, 2026-12-14). The time is saved (`last_shown_at`), so it holds when Android closes the app.
- **Short (owner rule 2026-12-14):** every simple effect (light snow, simple fireworks, simple Lunar New Year) ends
  within 3 s, fade included, and a tap anywhere skips them. Only the once-a-year big effects run longer, 5 to 6 s,
  and a tap doesn't end them, so a stray tap can't lose them (owner ask 2026-12-14); opening a video still ends them
  once it plays. Taps always reach the app. Keep any new effect within these limits (`SIMPLE_EFFECT_MAX_MS`).
- **Never over playing subtitles:** effects last a few seconds, take no touches, and end the moment a video's
  subtitles move; the banner then stops scrolling. Nothing animates while a video plays.
- **Effects wait for the YouTube home page:** effects show only on the YouTube home page (owner rule 2026-12-16, see
  [ui-rules.md](../agents/ui-rules.md)). If the app opens anywhere else (a video, a search, a channel, or a tab that
  reopens on a video), the effect that is due, big or simple, is kept back and shows when the person reaches the home
  page during this open; it counts as shown, and toward the twice-an-hour limit, only then.
- **After the app-open animation (owner ask 2026-12-15):** on a cold start the effect and the greeting wait until the
  app-open animation has finished, then 0.5 s more (`HOLIDAY_AFTER_APP_OPEN_MS`, `HolidayEffects.afterAppOpen`), so they
  never play under the opening cover. When the app only comes back to the front they start at once. A tap during the
  wait doesn't skip a simple effect.
- **"Remove animations"** (Android accessibility): no effect over the app, and the greeting stays still in the top bar.
- **Fireworks** (owner ask 2026-12-14, "launch to the sky and bloom"): each one is a rocket that climbs from the
  bottom with a glowing streak and flickering sparks, slows down, flashes and blooms. Four shapes: peony (a full ball
  in two colors), chrysanthemum (long streaks that glitter at the end), ring, and gold willow (drooping streaks; the
  big show ends with one in the middle and two peonies beside it). The same show plays every time (fixed seeds).
- **Banner** (owner asks 2026-12-14): always one line. It runs across the whole top bar, under the two buttons: it
  comes out from behind the right button and goes in behind the left one (fading next to each), twice, at 50 dp a
  second so it can be read, then goes away. It starts 3 s after the big effect, so the effect is seen first
  (owner, 2026-12-14). Every word passes the camera hole in the middle of the top. A still
  banner (Remove animations, or a video playing) sits between the buttons, gets smaller to fit one line and shows
  for 15 s.
- **Keep them a surprise (owner, 2026-12-14):** nothing people see says what the effects are or when they come. The
  switch's description is only "Small surprises on special days.", the in-app assistant's guide doesn't describe them,
  and release notes, PR titles, README, website and Messages don't either. This file and the specs can keep the details.
- **Greetings** are in all 9 interface languages (`res/values*/strings_holidays.xml`).
- **Colors** come from the theme's color roles, so every app theme works.

## Trying the effects

Debug builds and PR preview APKs (version name `-pr<number>-build<run>`) add **Holiday test date** under
Settings → Updates & messages → Holiday effects (`BuildConfig.HOLIDAY_TEST_DATES`, code in `ui/HolidayTestDate.kt`).
Release APKs and the Play build never have it. It offers Dec 24, Dec 25, Jan 1, Jan 2 and the coming Lunar New Year
(the person's culture, or Vietnamese when their languages pick none). Picking a date makes the app treat it as today,
forgets which effects were shown and when. Leave the app and open it again: the first open shows the big effect
(Dec 24 has none, so it shows light snow). Later opens keep the 30-minute gap, as on a real holiday, so the simple
effect shows at most twice an hour (owner report 2026-12-15: it used to replay on every return to the app).
Off goes back to the real date. The logo looks follow the test date too.

## Website

`site/site.js` gives the website header logo the same looks by the visitor's date: Christmas Dec 15 to 31, New Year
Jan 1 to 3, and Tết only on the Vietnamese, Chinese and Korean pages (the page's `lang`) on that culture's days. Gentle
(owner, 2026-12-15): snow falls behind the page for about 8 s and fades; New Year and Tết get three small rockets that
climb and bloom in about 3 s (red and gold for Tết). Each plays at most once a day per visitor (`localStorage`
`dualsub-holiday-shown`), never with reduced motion, and the canvas is removed when it ends. Try it with
`?holiday=christmas`, `?holiday=new-year` or `?holiday=tet` (always plays). Its Tết table is a copy of
`ui/LunarNewYear.kt`; `tools/tests/test_site.py` checks they match.

## Turning them off

- **Settings → Updates & messages → Holiday effects** (`holiday_effects`, on by default; both builds). Off hides every
  effect above, the logo looks included. The AI assistant can change it too.
- **Remote switch:** `"holiday_effects": "off"` in [`remote-config/switches.json`](../../remote-config/README.md)
  turns them all off for everyone (saved copy applied at the next start); `"default"` gives it back to each person's
  setting. It's a normal PR with `release:skip`; no workflow change.

## Adding a new holiday

1. Add an entry to `HolidayDay` in `ui/HolidayCalendar.kt` with its `id`, its `HolidayLook` (or a new look drawn in
   `HolidayEffects.kt`) and whether later opens get the simple effect, and its date in `isOn`.
2. Add its greeting to `holidayGreeting` and to `strings_holidays.xml` in all 9 locales.
3. Add tests in `HolidayCalendarTest` and a screenshot in `HolidayEffectsUiTest`, and a row to the table above.
4. Keep it short, touch-through and off the video, like the others.

## Lunar New Year table

The day is the first day of the first lunar month (the second new moon after the month that holds the winter
solstice, or the third when a leap month falls between), counted in each country's time zone (Vietnam UTC+7, China
UTC+8, Korea UTC+9), so it sometimes differs (2027: Feb 6 in Vietnam and China, Feb 7 in Korea). The
table in `ui/LunarNewYear.kt` covers 2027 to 2060 and is generated: `python3 tools/lunar_new_year.py print` prints it,
`python3 tools/lunar_new_year.py check` (and `tools/tests/test_lunar_new_year.py`) checks the committed copy. To
extend it, raise `LAST_YEAR` in the script and paste the new table; never hand-edit it. Copy the new years into
`site/site.js` too.
