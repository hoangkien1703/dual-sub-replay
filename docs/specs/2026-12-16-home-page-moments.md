# Celebrations and banners only on the YouTube home page

## Status

Implemented

## Context & goals

- Problem / trigger: the owner saw a milestone card close at once because the app opened straight into a playing
  video (2026-12-16). Owner rule: celebrations, special effects, banners and notifications show only on the YouTube
  home page; one that comes up elsewhere waits for it; once shown it stays until tapped or a few seconds pass; errors
  and important notices still show where they happen ("Build it that way").
- Goals: nothing celebratory is lost or flashes away; the rule is written down for every agent
  ([ui-rules.md](../agents/ui-rules.md)).
- Non-goals: changing the cards themselves, the security dialog, the crash card or remote notices.

## User-visible behavior & invariants

- Before: the star and milestone cards waited for no video page or an ended video and closed when a video played;
  the Ocean card, the update banner and the Play restart card hid while a video played; a big holiday effect waited
  for the video page to be left and a simple one was skipped there.
- After: the holiday effects and greeting, star and milestone cards, Ocean card, update banner and Play restart card
  wait for the YouTube home page (the TV home on a TV), then stay for 10 s (`HOME_CARD_SHOW_MS`) or until tapped,
  whatever page opens next. A star card left alone asks again later; a milestone card left alone counts as seen; the
  Ocean card comes back after the next app open. The security dialog, crash card and remote notices are unchanged.

## Plan

1. `ui/HomePageMoments.kt`: home-page check, `YouTubeHomePage` state, `rememberHomeCardShows`.
2. Publish it from `DualSubApp`; use it in `AppNotices`, `OceanThemeOffer`, `HolidayEffects`; drop `starPromptCalm`.
3. Tests and docs.

## Acceptance criteria

- [x] A due card does not show off the home page, shows on it, and stays when another page opens.
- [x] A card left alone goes after `HOME_CARD_SHOW_MS`; a star card then asks again later.
- [x] A big or simple holiday effect due off the home page shows when the home page is reached.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `HomePageMomentsTest` | CI |
| CI / device tests | `AppNoticesUiTest`, `StarPromptUiTest`, `OceanThemeOfferUiTest`, `HolidayEffectsUiTest` | CI emulator |
| Manual / live YouTube | Open the app on a video with a card due: nothing; go to the home page: it shows and stays | Owner's phone |

## Release intent

`release:patch` (reaches APK).
