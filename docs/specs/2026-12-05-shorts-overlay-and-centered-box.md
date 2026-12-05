# Overlay on Shorts by default, centered box on the video

## Status

Implemented. Owner request in the project thread, 2026-12-05 (with two screenshots of a Short under the transcript
panel and under the box). Unit tests pass locally; UI tests and screenshots come from PR CI; phone check is open.

## Context / problem

1. On a YouTube Short the tall video fills the screen, and the transcript panel covers its lower part (channel name,
   title, progress bar). The Scroll-friendly overlay suits Shorts better, but people have to pick it in Settings and
   then lose the panel on normal videos too.
2. Outside fullscreen the box on the video always took 90% of the screen width with the words on the left, so a short
   line left a wide empty space on one side. Fullscreen's box already fits its text and centers the words (2026-10-26).

## Goals

- Settings → Overlay → **Use overlay on Shorts**, ON by default, beside Use overlay in fullscreen / when rotated
  sideways (the heading becomes "Fullscreen, landscape & Shorts"). While a `youtube.com/shorts/ID` page is open and
  Screen layout is the transcript panel, the box shows instead; leaving Shorts brings the panel back. Not on the TV
  layout (a remote cannot reach the box), like the other automatic overlays.
- The box's X, on Shorts and on every other video, only hides it, like fullscreen's X: the bubble shows, the box stays
  closed on the next videos until the bubble is tapped (the 2026-11-15 "subtitles stay closed" rule), and nothing
  switches to the panel or changes a setting (owner, 2026-12-05: people pressing X just want it out of the way for
  now). Before, the X outside fullscreen switched Screen layout to the transcript panel (and turned off the landscape
  switch); people pick the panel in Settings → Screen layout.
- The box on the video, fullscreen or not, is only as wide as its line (up to its old 90% outside fullscreen) and its
  lines are centered.
- The AI assistant can read and change the switch (`overlay_on_shorts`).

## Non-goals

- A separate saved box position for Shorts: the default spot already sits just above the Short's channel row.
- Moving the box away from the Short's like/comment buttons: it is centered like YouTube's captions and can be dragged.
- No hint text in the UI (owner rule 2026-11-27); the switch has the usual one-line description like its neighbors.

## User-visible behavior

Before: Shorts open under the transcript panel; the box outside fullscreen is a wide left-aligned bar.
After: Shorts open with the box; the box is a centered caption-like box everywhere.

## Technical constraints / invariants

- One WebView; Shorts are detected from the page URL the app already tracks (`state.browserUrl`), no new script.
- New setting in `SETTING_SPECS` (SHARE) and `SearchableSetting` (AGENTS.md Settings rule); strings in all 9
  interface languages.

## Proposed approach / plan

- `LearningPlayerRoot.kt`: `AUTO_OVERLAY_SHORTS_PREFERENCE`, `isShortsPageUrl`, `shouldUseAutomaticShortsOverlay`;
  the Shorts overlay joins `automaticPresentationOverlay`, which already hides the panel and restores it afterwards.
  The box's X outside fullscreen calls `closeSubtitles()`, as fullscreen's does. `LearningSubtitleOverlay` drops the fixed 90% width
  and left alignment for the fullscreen rules, with `OVERLAY_MAX_WIDTH_FRACTION` = 0.90 and room for ↻/▶.
- `SubtitleSettingsDialog.kt` switch, `SettingsSearch.kt`, `SettingsTransfer.kt`, reset list in `SubtitleColors.kt`,
  `AiSetting.OVERLAY_ON_SHORTS`.

## Acceptance criteria

- [x] `isShortsPageUrl` is true only for `youtube.com` / `*.youtube.com` `/shorts/…` pages (`ShortsOverlayTest`).
- [x] The automatic Shorts overlay applies only with the panel chosen and the switch on (`ShortsOverlayTest`).
- [x] Outside fullscreen a short line makes a narrow centered box and a long one stays within 90%
  (`ShortsOverlayUiTest`, screenshots `overlay-short-line-centered`, `overlay-long-line-centered`).
- [x] The switch is on by default and turns off (`ShortsOverlayUiTest`, screenshot `settings-overlay-on-shorts`).
- [x] A Short shows the box instead of the panel; X leaves the bubble with the panel closed and the switch on; the
  bubble brings the box back (`SubtitlesStayClosedTest.aShortShowsTheBoxAndItsXOnlyHidesIt`, screenshots
  `shorts-box-instead-of-panel`, `shorts-box-closed-bubble`).
- [ ] On a phone: a Short opens with the box; back to a normal video brings the panel back; X on a Short hides the box and shows the bubble.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `ShortsOverlayTest`, `OverlayDragRegressionTest`, `SettingsSearchTest`, settings transfer and AI action tests pass | Cloud container, passed |
| Android lint/build | `formatCheck complexityCheck compileDebugAndroidTestKotlin` pass; full set in PR CI | Cloud container + PR CI |
| Managed-device/emulator | `ShortsOverlayUiTest` and existing overlay tests | PR CI |
| Physical-device/manual | Open a Short, swipe to the next, go back to a normal video, tap X on a Short then the bubble | Owner's phone, open |

## Risks / edge cases

- The box width now changes with each line outside fullscreen too (as in fullscreen already).
- A Short opened in fullscreen or landscape is still covered by those switches; all three just ask for the box.
