# YouTube's Open App button in the Play build

## Status

Implemented. Waiting for CI; not tried on a phone.

## Context & goals

- Trigger: since 2026-10-25 a page style hides the "Open App" button of m.youtube.com in every build.
- Goals: the Play build leaves YouTube's page as it is and its button works. The GitHub build stays the same.
- Non-goals: other changes to the page; the Bilibili buttons (Beta, GitHub build only).

## User-visible behavior & invariants

- GitHub build: no change, the button stays hidden.
- Play build: the button shows. A tap opens the video of the page (or YouTube's home page) in the YouTube app, or
  YouTube's page on Google Play when that app is missing.
- Only a tap opens it, never the page by itself.
- The app builds the address and names the YouTube app. It never starts the intent written in the page.

## Plan

1. `hidesOpenAppButton()` in `ui/OpenAppLink.kt` decides, and gates both places that add the page style.
2. `opensYouTubeApp()` picks out a tap on the button's link before the page's other links are checked.

## Acceptance criteria

- [x] Only the GitHub build hides the button.
- [x] A tapped link for the YouTube app opens it in the Play build; other apps' intents stay blocked.
- [x] The target is the open video or YouTube's home page.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `OpenAppLinkTest`, `HideOpenAppScriptTest` | PR CI |
| Manual / live YouTube | Play build: tap Open App on a video, with and without the YouTube app | Phone |

## Release intent

`release:patch`: it reaches the APK, though the GitHub build does not change.

## Results (fill after implementation)

- Validation: unit tests run in PR CI. Not tried on a phone or on live YouTube.
