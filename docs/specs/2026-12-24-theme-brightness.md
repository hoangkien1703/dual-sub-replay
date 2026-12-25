# Theme brightness slider

## Status

Implemented, waiting for the owner's look at the pictures

## Context & goals

- Problem / trigger: the owner asked on 2026-12-24 for a slider "that people can use to adjust how dark the themes are".
- Goals: one slider that makes any dark theme darker or brighter; nothing changes for anyone who doesn't touch it; text
  stays readable at both ends.
- Non-goals: the Black and Light themes, a brightness for each theme, the subtitle box over the video (it has its own
  Opacity slider), theme mods.

## User-visible behavior & invariants

- Before: each dark theme has one fixed background brightness.
- After: Settings > Colors & theme shows "Theme brightness" under the theme cards, from Darker to Brighter, with five
  steps each way. The app and the theme cards follow while the slider moves. The middle is the theme's own look. Black
  and Light have no slider. The level is kept when the theme changes, goes into the settings backup, and goes back to
  the middle with "Reset colors to default" (with its Undo) and with Reset all settings.
- Invariants: body text at least 7:1; other text, links and buttons at least 4.5:1; field outlines at least 3:1. Deep
  teal in the middle stays exactly the look from before Ocean.

## Plan

1. `ui/ThemeBrightness.kt`: the setting, how far it moves the colors, and the slider.
2. `ui/theme/Theme.kt`: add the same lightness to every dark background. Adding keeps the step between page and card;
   multiplying (as `lift` does) cost much more contrast at the bright end and melted the cards into the page at the
   dark end.
3. Reset, settings backup, settings search, strings in all nine languages.

## Acceptance criteria

- [x] In the middle every theme's page and card colors are the ones from v1.13.1.
- [x] Contrast holds for six themes, every accent and all eleven levels.
- [x] Black and Light ignore a stored level.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `ThemeBrightnessTest`: middle unchanged, contrast at every level, cards visible at the dark end | CI |
| CI / device tests | `ThemeBrightnessUiTest`: the slider changes the app, the middle gives the theme back; pictures `theme-brightness-*` | CI emulator |
| Manual / live YouTube | Owner looks at the pictures | Phone |

## Release intent

`release:patch` (reaches the APK, no label): a new look setting.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation (passed / failed / not run): see the pull request. Not tried on a real phone.
