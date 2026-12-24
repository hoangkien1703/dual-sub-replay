# Short panel title, tighter menu

## Status

Implemented

## Context & goals

- Problem / trigger: two small UI ideas the owner picked on 2026-12-24 after seeing a before-and-after clip of each. The
  panel's title is cut on a phone ("English (auto-generated) → Vietna…"). The side menu scrolls once a few tabs are open.
- Goals: a title that fits, a menu that fits.
- Non-goals: the menu's order or wording, and how the playing line moves. A sliding highlight was tried in the same PR and
  taken out: the owner tried it on their phone and did not like it.

## User-visible behavior & invariants

- **Panel title:** "English → Vietnamese", in the interface language. The language picker still names each track with its
  country or "auto-generated". My transcript, AI subtitles, lyrics and "Finding captions" are unchanged.
- **Menu:** rows are 48 dp instead of 56, open tabs 56 instead of 64, and the space around the divider is smaller. Above a
  text size of 1.5 rows keep Material's height.
- Invariants: touch targets stay at least 48 dp; no new setting and no new text.

## Plan

1. `panelSourceName` in `ui/DualSubApp.kt`; remove `captionTrackLabel` and its string.
2. `menuRowHeight()` in `ui/AppNavigation.kt`, used by the tab list's header too.

## Acceptance criteria

- [x] The title is "English → Vietnamese" for an auto-generated English track.
- [x] With two tabs open the whole menu shows on a 731 dp high screen; with ten tabs the link bar stays in view.
- [x] Dark and Light look right in the CI screenshots.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `PanelTitleTest` | CI |
| CI / device tests | `PanelTitleUiTest`, `DrawerLinkBarUiTest`, all existing suites | CI emulators |
| Manual / live YouTube | Watch a captioned video, open the menu with four tabs | Owner's phone |

## Release intent

`release:patch` (reaches APK, no label): visible UI polish.

## Results (fill after implementation)

- Implementation & deviations: the sliding highlight was built, tried and removed.
- Validation (passed / failed / not run): see the PR's checks.
