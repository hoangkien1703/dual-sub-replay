# Star the project card

## Status

Implemented. Owner request 2026-11-29: after "wow, you have been using DualSub Replay for more than 2 hours", suggest a star on GitHub, nice-looking and encouraging people to keep learning; people who update show it after 1 more hour with their real total time; say that it helps more people find the app. The owner picked the recommended design (count watched time only, calm moment only, Share with a friend, Maybe later once). Merge and release need the owner's OK.

## Context / problem

More GitHub stars make new people trust the project and try the app, so a star from someone who already uses it a lot is worth asking for, once, at a good moment. Most learners have no GitHub account, so sharing the app with a friend is offered beside it.

The app already counts watched time for the Progress screen (`data/ImmersionStats.kt`, `immersion.db`, since 2026-11-10): only time a video is really playing, never time the app sits open. That is the total the card uses.

## Goals

- A card at the bottom of the screen (where the update banner sits, `AppNoticesHost`), shown once the watched total reaches:
  - 2 hours for a new install;
  - the total at the first start of this version plus 1 hour for someone who updated from an older version (Android's `lastUpdateTime > firstInstallTime`), or who already has watched time stored.
- It shows the real watched total large ("2 h 15 min"), "Wow, great work!", and one warm line: keep going, and each star on GitHub helps other learners find and trust the app.
- Watched time is only counted since 2026-11-10, so people who installed before that day also see "Learning with us since October 2026" (their install month). Anyone who installed later has a complete total and gets no such line (owner question 2026-11-29).
- **Star on GitHub** opens the repository (in a browser tab, like Report a problem, so a Chrome GitHub sign-in is there). **Share with a friend** opens the Android share sheet with one line and the website link (`PROJECT_SITE_URL`). Either one ends the card for good.
- **Maybe later** asks once more after 5 more watched hours; a second Maybe later ends it for good.
- Calm moments only: no video page open (home, search, settings), or a video that has ended. A playing or merely paused video never gets it (people pause to read a line or look up a word). If the next video starts, the card goes away and comes back at the next calm moment, because nothing was answered.
- It never shows on the TV layout, nor together with the update banner, the security dialog or a remote notice.
- Text in all 9 interface languages.

## Non-goals

- No setting for it, and no hint text.
- No GitHub sign-in or star check from the app (it can't know whether someone starred).
- Not in the browser extension.

## Technical constraints / invariants

- Reads watched time only from `ImmersionRepository`; adds no new tracking.
- Its three preferences (`star_prompt_due_ms`, `star_prompt_asks`, `star_prompt_done`) are this phone's one-time state: `never` in `SETTING_SPECS`.
- Opens only the project's GitHub page and shares only the project's website; nothing is sent by the app.

## Plan

1. `data/StarPrompt.kt`: thresholds, `firstStarPromptDue`, `starPromptDue`, `starPromptLater`, `starPromptCalm`, `starPromptLearningSince`.
2. `ui/StarPrompt.kt`: `StarPromptController` (preferences), `rememberStarPrompt`, `StarPromptCard`, `shareTheApp`.
3. `ui/AppNotices.kt`: show it in `AppNoticesHost` when nothing else is shown.
4. Strings in `strings_notices.xml` for all languages.

## Acceptance criteria

- [x] New install: due at 2 h; updated install: due at its total + 1 h (`StarPromptTest`).
- [x] Maybe later moves it 5 watched hours on, the second one ends it (`StarPromptTest`, `StarPromptUiTest`).
- [x] Not shown over a playing or paused video; shown when the video ended (`StarPromptTest`, `StarPromptUiTest`).
- [x] Dark and light screenshots (`star-prompt-dark`, `star-prompt-light`).
- [ ] Owner's phone test of the preview: the card appears after an hour more of watching, Star opens GitHub, Share opens the share sheet.

## Validation

- Unit: `StarPromptTest`.
- Device: `StarPromptUiTest` (screenshots, the calm-moment rule and Maybe later on the real host).
- Not verified here: a real phone with an hour of real watching.
