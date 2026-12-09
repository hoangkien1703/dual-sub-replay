# Fullscreen text size

## Status

Implemented. Owner pick 2026-12-09 ("Build it + reply") for Discussion #81 (jhonecard). Merge and release stay with the owner.

## Context / problem

jhonecard (Discussion #81, 2026-12-09) makes the subtitles very big in fullscreen to cover a video's burned-in
subtitles. Text size is one setting (`font_scale`) for every mode, so the normal-mode lines then become too big.

## Goals

- A separate size for the fullscreen overlay.
- Nothing changes for anyone who never touches it.

## Non-goals

- Separate sizes per orientation, for Shorts or for the TV layout.
- An assistant tool for it (Text size keeps its `text_size` tool).

## User-visible behavior

Settings → Reading shows a second slider, "Fullscreen text size: N%", right under Text size. Until it is moved it
shows and uses the Text size value. Once moved, the fullscreen overlay uses its own value and Text size only changes
the normal mode. "Reset all settings" makes it follow Text size again. No hint text (owner rule 2026-11-27).

## Technical constraints / invariants

- New setting goes in `SETTING_SPECS` (SHARE, float), `RESETTABLE_SETTING_KEYS` and `SearchableSetting`.
- Strings in all 9 interface languages.

## Proposed approach / plan

1. `ui/FullscreenTextSize.kt`: `FULLSCREEN_FONT_SCALE_PREFERENCE`, `storedFullscreenFontScale` (null while unset),
   `DualSubUiState.fullscreenTextScale()`, and the slider (writes the preference itself, with the Eye peek).
2. `DualSubUiState.fullscreenFontScale`, read in `AppSettingsStore`, refreshed by `AppViewModel`'s preference listener.
3. `LearningPlayerRoot`: the fullscreen overlay and its on-screen bounds use `fullscreenTextScale()`.

## Acceptance criteria

- [x] Unset: fullscreen uses Text size (`FontScaleTest.fullscreenTextSizeFollowsTextSizeUntilItIsSet`).
- [x] Set: fullscreen uses its own value, bigger or smaller than Text size (same test).
- [x] Backup/sharing and settings search cover the new key (`BackupSharingTest`, `SettingsSearchTest`).
- [ ] On a phone: moving the slider changes only the fullscreen overlay; normal mode keeps Text size (owner, preview build).

## Validation

Local: targeted unit tests, format, complexity and lint. Device check on the PR preview build by the owner.
