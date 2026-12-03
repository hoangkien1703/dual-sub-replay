# Flat subtitle lines, with boxes as a setting

## Status

Implemented. Owner pick 2026-12-03: prototype "B Flat list" becomes the default, and people can switch back to the
old boxes in Settings. Unit tests and offline checks pass locally; device screenshots come from PR CI. Phone check
by the owner still open.

## Context / problem

A Reddit commenter on the Google Play closed-test post (r/vibecoding, 2026-12-03) said the second Play screenshot
("Translate into 100+ languages") looks AI-made because every subtitle line sits in an outlined box, and that it
would look better without them. The boxes are the real app, not the screenshot's frame: `CompactSubtitleCard`
(`ui/SubtitleCard.kt`) drew every line as an `OutlinedCard` with a 1 dp `outlineVariant` border, and the playing
line with the 2 dp logo-gradient outline ([gradient logo spec](2026-11-21-gradient-logo.md)). Play screenshots must
show the real app, so the change belongs in the app. Prototypes A (soft cards), B (flat list) and C (lyrics style)
were compared in the project files (`play-store/redesign/`); the owner picked B.

## Goals

- By default the transcript's lines have no outline and no filled box; the playing line keeps a soft
  `surfaceContainerHigh` background and its gradient play button, so it still stands out.
- Settings → Colors & theme → **Boxes around subtitle lines** (off by default) brings back the old look exactly.
- The setting is searchable, backed up and shared like other look settings, reset by "Reset all settings", and the AI
  assistant can read and change it.

## Non-goals

- The overlay on the video, word cards, dialogs and other cards keep their look.
- No new colors: only existing `MaterialTheme.colorScheme` roles.
- Retaking the Play screenshot is the owner's step after release.

## User-visible behavior

- Default (flat): no line under the panel header, lines sit on the panel, other lines' play icons show without a
  filled circle (in `onSurfaceVariant`), the playing line has a soft background and the gradient play circle.
- Boxes on: today's look, including the header line, outlined rows, filled play circles and the gradient outline on
  the playing line. Applies at once, wherever the transcript is open (phone, TV layout, live captions).

## Technical constraints / invariants

- Settings rules ([AGENTS.md](../../AGENTS.md#architecture-rules)): the key `boxed_subtitle_lines` is in
  `SETTING_SPECS` (shared boolean), `SearchableSetting` (`BOXED_SUBTITLE_LINES`, Colors & theme) and
  `RESETTABLE_SETTING_KEYS`.
- Theme rules: colors come from `MaterialTheme.colorScheme` roles; checked on Light too.
- AI: `AiSetting.BOXED_SUBTITLE_LINES` runs at once with Undo (no reload), like the other look settings.

## Plan

1. `ui/BoxedSubtitleLines.kt`: preference key, `LocalBoxedSubtitleLines`, a remembered value that follows preference
   changes, and the settings switch.
2. `DualSubTheme` provides `LocalBoxedSubtitleLines`, so every `CompactSubtitleCard` and the two panel headers follow it
   without new parameters.
3. `CompactSubtitleCard` uses `Card` with no border and a transparent container when flat; `ReplayCircle` drops its
   filled circle on other lines when flat.
4. Settings page, search, transfer, reset list, AI setting, strings in all 9 interface languages.

## Acceptance criteria

- [x] New install: lines are flat (`BoxedSubtitleLinesUiTest.linesAreFlatByDefault`).
- [x] Boxes on: outlines come back, also while the transcript is on screen
  (`theSettingBringsBackTheBoxes`, `theLightThemeShowsBothStyles`).
- [x] The Colors & theme switch writes the setting (`theColorsSectionTurnsTheBoxesOn`).
- [x] The gradient outline test still passes with boxes on (`BrandGradientUiTest`).
- [x] Settings search, transfer, reset and AI tests pass (`testDebugUnitTest`).
- [ ] Owner: looks right on the phone, dark and light.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest` passes | cloud container |
| Format / complexity | `./gradlew formatCheck complexityCheck` pass | cloud container |
| Device UI tests | `BoxedSubtitleLinesUiTest`, `BrandGradientUiTest` pass; evidence screenshots `subtitle-lines-*` | PR CI emulator |
| Physical device | Owner opens a video with the preview APK, dark and light, and toggles the setting | owner's phone |

## Risks / edge cases

- On the Light theme the playing line's soft background is subtler than on dark; the gradient play circle still marks
  it. Checked in the CI screenshots.
- TV layout keeps its focus ring (`tvFocusRing`), which does not depend on the outline.

## Release intent

`release:patch`: changes the APK (owner rule: patch releases only).

## Implementation result

As planned. No deviations.

## Validation result

See the PR for the local results and the final-head CI run.
