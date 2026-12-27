# Close YouTube's "Watch in YouTube app" pop-up

## Status

Implemented. Checked on the live page in a desktop-hosted browser. The owner chose to merge it on 2026-12-27 before
trying it on a phone, so check it on a phone before the next release.

## Context & goals

- Trigger: owner, 2026-12-25: "can we automatically hide this?", with a screenshot of the pop-up over a video.
- What it is: m.youtube.com sends it with some watch pages, at random. It pauses the video, dims the page and
  locks scrolling. A tap on the dimmed page does not close it; only its X does.
- Goals: the GitHub build closes it before it is seen, in every language, and the video keeps playing.
- Non-goals: ads, YouTube's other dialogs, and the Play build, which leaves YouTube's page as it is
  (`docs/specs/2026-12-24-open-app-button-in-play-build.md`).

## User-visible behavior & invariants

- GitHub build: the pop-up does not show; the video plays and the page scrolls as on any other video.
- Play build: no change.
- Only a box whose every button, apart from the X, opens the YouTube app is closed. YouTube shows its ad-blocker
  message in the same kind of box, so that one and any box with another choice stay. So do sign-in, share and menus.
- If the X does not work, it is pressed three times at most and the pop-up stays for the person.
- If YouTube renames the box, the pop-up simply shows again; nothing else changes.

## Plan

1. `WEB_CLOSE_APP_POPUP_SCRIPT` watches for YouTube's dialog container and presses the pop-up's own X. Hiding it
   with CSS was ruled out: the video would stay paused and the page locked.
2. `hidesOpenAppButton()` gates it in both places that add the "Open App" button's page style.

## Acceptance criteria

- [x] The pop-up closes, its dim layer goes, the page scrolls and the video plays on.
- [x] Every other box stays.
- [x] Works without reading any words.
- [x] Never added in the Play build.
- [ ] Works on the owner's phone.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `CloseAppPopupScriptTest`, `OpenAppLinkTest` | PR CI |
| Device tests | `CloseAppPopupWebViewTest`: offline page with made-up boxes | PR CI |
| Live YouTube | The real pop-up put into fresh watch pages, with and without the script | Cloud browser |
| Manual | Open several videos over a day or two: no pop-up, videos start | Phone |

## Release intent

`release:patch`: it changes the GitHub APK.

## Results (fill after implementation)

- The real pop-up showed on 1 of 24 fresh signed-out visits, the same as in the owner's picture.
- Put back into fresh live pages (English and Vietnamese): without the script the video stops at 0.2 s and the page
  is locked; with it the box is never drawn, the video plays on and the page scrolls.
- Like and Subscribe sign-in boxes and the "More actions" menu still opened.
- Not tested: the app on a phone, full screen, moving to the next video, consent and age-check pages.
