# UI rules the owner agreed

Standing rules for how the app looks and behaves, one line each with the owner's date. Every agent changing the UI
reads this file first. The longer reasoning lives in [ui-and-motion.md](../project/ui-and-motion.md) and
[holiday-effects.md](../project/holiday-effects.md).

**Keep this file current.** When the owner agrees a new UI rule, or changes one, add or edit it here in the same PR
as the work (owner request 2026-12-16: "remember to automatically write to .md when we have new rule").

## Where things show

- **Celebrations, effects, banners and notifications show only on the YouTube home page** (owner rule 2026-12-16,
  after a milestone card closed at once because the app opened straight into a playing video). This covers the
  holiday effects and greeting, the star and milestone cards, the Ocean theme card, the update banner and the Play
  build's restart card. On a TV it is the app's own TV home.
  - If one comes up anywhere else (a video, search, a channel, or an app open that reopens a video tab), it waits and
    shows the next time the person reaches the home page. Nothing is skipped.
  - Once shown it stays, whatever page opens next, until it is tapped or `HOME_CARD_SHOW_MS` (10 s) passes. A star
    card left alone asks again later, like Maybe later; a milestone card left alone counts as seen; the Ocean card
    comes back after the app opens again. A holiday effect still ends once a video plays.
  - **Errors and important notices are not covered:** the security update dialog, the crash card, a remote notice and
    errors such as a video that won't load show where they happen.
  - Code: `ui/HomePageMoments.kt` (`rememberHomeCardShows`, `YouTubeHomePage`); tests in `HomePageMomentsTest`,
    `AppNoticesUiTest`, `StarPromptUiTest`, `OceanThemeOfferUiTest` and `HolidayEffectsUiTest`.
- **Holiday effects wait 0.5 s after the app-open animation** on a cold start (owner ask 2026-12-15).

## Side menu

- **The menu's bottom bar is pinned** outside the scrolling part, so it stays in view however many tabs are open
  (owner pick 2026-12-16). It holds Discord, GitHub and Report a problem as small round icons (owner pick "A, icon
  row"), each named for TalkBack and in a long-press tooltip. The planned slim Pro button goes in this bar. Keep the
  bar short: only Check for updates scrolls with the menu. App language lives in Settings > App, near the end, with
  the language in use on its line (owner pick 2026-12-16: rarely changed, but easy to find there, not the first row),
  and Privacy policy and Open-source licenses live in Settings > About. Code: `DrawerLinkBar` in `ui/DrawerFooter.kt`; test `DrawerLinkBarUiTest`.

## Holiday effects are a surprise

- Never describe them in settings text, release notes, README or the website (owner rule 2026-12-14). Internal docs
  like this one are fine.

## Colours and themes

- **Ocean (Deep Ocean) is the default theme for new installs** (owner picks 2026-12-15), with the darkest gradient on
  the top bar.
- **Existing users keep their theme** and get a one-time card: "There's a new Ocean theme" with Not now and Try it,
  then Undo for a few seconds (owner request 2026-12-15).
- **Everything follows the theme**, including the panels over the video in fullscreen, and each such surface has a
  test that checks it (owner request 2026-12-15).
- **Rainbow words are kept** in the transcript panel (owner, 2026-12-15).
- **"Brighter playing line" is on by default** (owner pick 2026-12-16); the dimmer soft fill stays as the switch's
  off setting.

## README

- **The download button is the Deep Ocean badge with a green Android robot** (owner pick "B1", 2026-12-16):
  `docs/images/download-for-android.svg`, shown at 300×72, two lines "FREE DOWNLOAD FOR / Android". Keep "Free" on
  it and keep its link to `releases/latest/download/DualSub-Replay.apk`.

## Text

- **No explanatory hint text in the UI** (owner, 2026-11-27; details in [owner-preferences.md](owner-preferences.md)).
