# Flat subtitle lines as a setting

## Status

Implemented. Owner picks 2026-12-03: first prototype "B Flat list" as the default with boxes as a setting; after
trying the preview, the owner kept the boxes as the default and made the flat look the option. Unit tests and
offline checks pass locally; device screenshots come from PR CI. Phone check by the owner still open.

Update 2026-12-15: the owner said the app looks too bright and picked "just soft fill" (prototype A without its
accent bar, `prototypes/calmer-transcript-panel/` in the project files). Flat lines are now the default for new
installs. An install that finished setup before this keeps its boxes (`keepBoxedLinesForEarlierInstall`, run once in
`DualSubApplication`), following the "new defaults are for new installs" rule in
[ui-and-motion.md](../project/ui-and-motion.md). Reset colors goes to flat lines. Tests: `FlatLinesDefaultTest`,
`FlatSubtitleLinesUiTest.linesAreFlatByDefault`.

## Context / problem

A Reddit commenter on the Google Play closed-test post (r/vibecoding, 2026-12-03) said the second Play screenshot
("Translate into 100+ languages") looks AI-made because every subtitle line sits in an outlined box. The boxes are the
real app: `CompactSubtitleCard` (`ui/SubtitleCard.kt`) draws every line as a card with a 1 dp `outlineVariant` border,
and the playing line with the 2 dp logo-gradient outline ([gradient logo spec](archive/2026-11-21-gradient-logo.md)).
Prototypes A (soft cards), B (flat list) and C (lyrics style) are in the project files (`play-store/redesign/`). The
owner likes the boxes, so they stay the default, and B becomes a choice for people who prefer it.

## Goals

- Default unchanged: outlined lines, gradient outline on the playing line, line under the panel header.
- Settings → Colors & theme → **Flat subtitle lines** (off by default): no outline, no fill and no header line; the
  playing line keeps a soft `surfaceContainerHigh` background and its gradient play circle; other lines show a plain
  play icon in `onSurfaceVariant`.
- The setting is searchable, backed up and shared like other look settings, reset by "Reset all settings", and the AI
  assistant can read and change it.

## Non-goals

- The overlay on the video, word cards, dialogs and other cards keep their look.
- No new colors: only existing `MaterialTheme.colorScheme` roles.

## Technical constraints / invariants

- Settings rules ([AGENTS.md](../../AGENTS.md#architecture-invariants)): the key `flat_subtitle_lines` is in
  `SETTING_SPECS` (shared boolean), `SearchableSetting` (`FLAT_SUBTITLE_LINES`, Colors & theme) and
  `RESETTABLE_SETTING_KEYS`.
- Theme rules: colors come from `MaterialTheme.colorScheme` roles; checked on Light too.
- AI: `AiSetting.FLAT_SUBTITLE_LINES` runs at once with Undo (no reload), like the other look settings.

## Plan

1. `ui/FlatSubtitleLines.kt`: preference key, `LocalFlatSubtitleLines`, a remembered value that follows preference
   changes, and the settings switch.
2. `DualSubTheme` provides `LocalFlatSubtitleLines`, so every `CompactSubtitleCard` and the two panel headers follow it
   without new parameters.
3. `CompactSubtitleCard` uses `Card` with no border and a transparent container when flat; `ReplayCircle` drops its
   filled circle on other lines when flat.
4. Settings page, search, transfer, reset list, AI setting, strings in all 9 interface languages.

## Acceptance criteria

- [x] New install: lines are boxed as before (`FlatSubtitleLinesUiTest.linesAreBoxedByDefault`, `BrandGradientUiTest`
  unchanged).
- [x] Flat on: no outlines, also while the transcript is on screen (`theSettingMakesTheLinesFlat`,
  `theLightThemeShowsBothStyles`).
- [x] The Colors & theme switch writes the setting (`theColorsSectionMakesTheLinesFlat`).
- [x] Settings search, transfer, reset and AI tests pass (`testDebugUnitTest`).
- [ ] Owner: both looks right on the phone, dark and light.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest` passes | cloud container |
| Format / complexity | `./gradlew formatCheck complexityCheck` pass | cloud container |
| Device UI tests | `FlatSubtitleLinesUiTest`, `BrandGradientUiTest` pass; evidence screenshots `subtitle-lines-*` | PR CI emulator |
| Physical device | Owner opens a video with the preview APK, dark and light, and toggles the setting | owner's phone |

## Risks / edge cases

- On the Light theme the flat playing line's soft background is subtler than on dark; the gradient play circle still
  marks it.
- TV layout keeps its focus ring (`tvFocusRing`), which does not depend on the outline.

## Release intent

`release:patch`: changes the APK (owner rule: patch releases only).

## Implementation result

As planned, after the owner's second pick flipped the default back to boxes.

## Validation result

See the PR for the local results and the final-head CI run.
