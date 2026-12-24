# Gliding playing line, short panel title, tighter menu

## Status

Implemented

## Context & goals

- Problem / trigger: three small UI ideas the owner picked together on 2026-12-24 after seeing a before-and-after clip
  of each. The highlight fades from row to row, so the eye has to find the new line. The panel's title is cut on a phone
  ("English (auto-generated) → Vietna…"). The side menu scrolls once a few tabs are open.
- Goals: a highlight the eye can follow, a title that fits, a menu that fits.
- Non-goals: page turning, the text over the video in fullscreen, the menu's order or wording.

## User-visible behavior & invariants

- **Playing line:** when the next line starts, the highlight slides down to it in 260 ms and takes its height on the way.
  It slides only one line down with both lines on screen. A jump, a line back, the last line on the page and the centred
  follow mode keep the 200 ms fade. A gap under 150 ms between two lines still counts as one step.
- **Panel title:** "English → Vietnamese", in the interface language. The language picker still names each track with its
  country or "auto-generated". My transcript, AI subtitles, lyrics and "Finding captions" are unchanged.
- **Menu:** rows are 48 dp instead of 56, open tabs 56 instead of 64, and the space around the divider is smaller. Above a
  text size of 1.5 rows keep Material's height.
- Invariants: no recomposition for the motion and nothing running between lines (`PageCpuUseTest`); "Remove animations"
  makes it instant; touch targets stay at least 48 dp; no new setting and no new text.

## Plan

1. `ui/PlayingLineGlide.kt`: the box's place as a line number, worked out from the rows' live positions; each row draws its
   part through `subtitleLineSurface`.
2. `panelSourceName` in `ui/DualSubApp.kt`; remove `captionTrackLabel` and its string.
3. `menuRowHeight()` in `ui/AppNavigation.kt`, used by the tab list's header too.

## Acceptance criteria

- [ ] Halfway through a step the box lies over the gap between the two rows, and a jump never touches the gap.
- [ ] The title is "English → Vietnamese" for an auto-generated English track.
- [ ] With two tabs open the whole menu shows on a 731 dp high screen; with ten tabs the link bar stays in view.
- [ ] Dark and Light look right in the CI screenshots and clips.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `PlayingLineGlideTest` | CI |
| CI / device tests | `PlayingLineGlideUiTest`, `DrawerLinkBarUiTest`, all existing suites | CI emulators |
| Manual / live YouTube | Watch a captioned video, open the menu with four tabs | Owner's phone |

## Release intent

`release:patch` (reaches APK, no label): visible UI polish.

## Results (fill after implementation)

- Implementation & deviations: as planned.
- Validation (passed / failed / not run): see the PR's checks; not tried on a physical phone or live YouTube yet.
