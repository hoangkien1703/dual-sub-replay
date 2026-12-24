# Your own font for the subtitle lines

## Status

Implemented (2026-12-23); waits for the owner's phone test.

## Context & goals

- Problem / trigger: two learners asked by mail to use their own font for the subtitles. Fonts matter for reading: a
  font made for beginners shows Japanese strokes as they are written by hand, others are easier with dyslexia.
- Goals: pick a .ttf or .otf file from the phone; every subtitle line uses it.
- Non-goals: a font shop or bundled fonts (each one makes the app bigger), a font for the whole app, a different font per
  language.

## User-visible behavior & invariants

- Settings → Subtitle text → **Subtitle font**, under Fullscreen text size: the name of the font in use, **Choose a font
  file** and, once a font is picked, **Use the app font**. Nothing changes for anyone who never touches it.
- The font is used for the original, translated and third lines in the panel, the fullscreen overlay, the whole transcript,
  the small floating window and the line over a phone video in Explore. Menus, the word card and Practice keep the app's font.
- The app keeps its own copy, so the picked file can be moved or deleted. A letter the font does not have comes from the
  phone's fonts. A file that is not a font (or is over 40 MB) changes nothing and says so in place.
- "Reset all settings" takes the font off and deletes the copy. The copy stays out of cloud backups (they are limited to
  25 MB in all, so one Japanese font could stop the whole backup); a phone-to-phone transfer keeps it. The font is
  never part of a backup file or a shared setup.
- No new permission: Android's own file picker hands over only the chosen file. TVs have no such picker, so the TV layout
  leaves the setting out.

## Plan

1. `ui/SubtitleFont.kt`: the setting, the copy, the loaded font, and `withSubtitleFont()` for the lines' text style.
2. `DualSubTheme` provides the font, as it does Flat subtitle lines.

## Acceptance criteria

- [x] A picked font draws the lines at once; taking it off brings the app's font back and deletes the copy.
- [x] A broken, missing or too big file never changes or breaks the subtitles.
- [x] The playing line is still bolder than the others.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `SubtitleFontTest`, `BackupRulesTest`, `SettingsTransferTest`, `SettingsSearchTest` | CI |
| CI / device tests | `SubtitleFontUiTest` with screenshots `subtitle-font-*` and `settings-subtitle-font` | CI emulator |
| Manual / live YouTube | Download a font, unzip it, pick the .ttf, play a video, then Use the app font | Owner's phone |

## Release intent

`release:patch`: a new setting in the app.

## Results (fill after implementation)

- Implementation & deviations: none.
- Validation (passed / failed / not run): see the pull request; not tried on a real phone yet.
- Follow-up (2026-12-24): the line over a phone video in Explore (small and full screen) had been left out and kept the
  app's font. Fixed, with `SubtitleFontUiTest.aPickedFontDrawsExploresLineOverTheVideoToo`.
