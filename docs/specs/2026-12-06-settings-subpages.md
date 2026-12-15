# Settings sub-pages: drill-down navigation instead of accordion drawers

## Status

Implemented on branch `antigravity/settings-subpages` (owner approved 2026-12-06: convert the 16 top-level settings drawers into Android/Google Settings-style sub-pages, keep the 4 groups and 16 sections, keep AI assistant's 6 inner cards as 1-level expandable cards on its sub-page, and keep both `←` Back and `X` Close on sub-page top bars). Merge and release wait for green PR CI and the owner's OK.

## Context / problem

With 16 sections and 70+ individual settings, opening a section in place via `SettingsExpandableCard` on one scrolling page leaves all surrounding sections above and below, requires heavy scrolling, and forces `AiAssistantSettingsSection` to render 6 nested expandable cards inside an outer expandable card.

This updates the presentation decision in [the 2026-11-11 settings groups spec](archive/2026-11-11-settings-groups-and-current-values.md) ("No page per category") now that the settings surface has grown further.

## Goals

1. **Settings Home**: keeps Search settings, Often changed, the four named groups (**Subtitles**, **Study**, **Video**, **App**), each section's icon and current-value summary, and **Reset all settings to defaults** at the bottom. Each section row shows a `>` chevron instead of an expand/collapse arrow.
2. **Dedicated sub-page per section**: tapping a section slides to a focused page showing only that section's controls, with a `←` Back button and the section's title in the top bar.
3. **One-tap exit & peek everywhere**: sub-pages keep both the Eye (peek) button and the top-right `X` (close Settings straight back to the video). System Back (and `←`) pops from a sub-page back to Settings Home, preserving Home's scroll position; system Back on Home closes Settings.
4. **Clean AI assistant sub-page**: `AiAssistantSettingsSection` renders at top level (`nested = false`) on its sub-page, matching the AI panel's settings page, so its 6 sections (`Keys`, `Model`, `Search`, `Memory`, `History`, `Permissions`) remain 1-level expandable cards without double-nesting.
5. **Preserve existing shortcuts and memory**: 3-minute page memory (`SettingsPageMemory`), gear long-press (`jumpToSection = LAYOUT`), Search settings / Often changed jumps (with highlight flash), held-slider peek (`HeldSliderCard`), and language picker return state all keep working seamlessly.

## Non-goals

- No settings are added, removed, renamed, moved between sections, or given new defaults.
- No stored preference keys or `SETTING_SPECS` change.
- Inner visual re-grouping inside large sub-pages (*Word learning*, *Flashcards & Anki*, etc.) and merging/inlining 1-switch sections (like *YouTube tabs*) are left for a follow-up PR if needed after testing on device.
- No new user-visible strings are introduced (the `←` Back icon reuses `R.string.settings_peek_back` "Back to settings", already translated in all 9 interface languages).

## User-visible behavior

- **Settings Home (`openSection == null`)**: Top bar shows **Settings** on the left and Eye + `X` on the right. Below it are Search settings, Often changed (while focused and empty), the 4 grouped section cards (each row with icon, title, current-value summary, and `>`), and **Reset all settings to defaults**.
- **Section sub-page (`openSection != null`)**: Horizontal slide transition from Home to the section's page. Top bar shows `←` (returns to Settings Home), the section title, Eye (peek), and `X` (closes Settings completely). Non-AI sub-pages present their controls on a full-width rounded `surfaceContainerHigh` card; the AI assistant sub-page renders `AiAssistantSettingsSection(host, nested = false)` directly on `background` with its 6 `surfaceContainerHigh` expandable cards.
- **Navigation & Back**:
  - Tapping `←` or pressing system Back while on a sub-page returns to Settings Home at the scroll offset where the user left it.
  - Tapping `X` from either Home or a sub-page closes Settings immediately.
  - If peek is locked, Back unpeeks first; if search is focused, Back clears focus first; then if on a sub-page, Back returns to Home; otherwise Back closes Settings.
- **Page memory (3 minutes)**: Closing Settings while on a sub-page remembers that sub-page, its scroll offset, and Home's scroll offset; reopening within 3 minutes returns directly to that sub-page and scroll spot, and tapping `←` still restores Home's scroll position.
- **Search & shortcuts**: Tapping a search result or Often changed item navigates straight to the setting's sub-page, scrolls to the setting, and flashes it briefly. Gear long-press opens straight onto the **Screen layout** sub-page. The "Open AI settings" link inside **Captions & translation** switches straight to the **AI assistant** sub-page.

## Technical constraints / invariants

- Keep `settings_section_<key>` test tags on all Home section rows and `settings_group_<group>` on group headings; add `settings_back` on the sub-page `←` Back button.
- Keep `SettingsExpandableCard` intact for `AiAssistantSettingsSection`'s 6 inner cards.
- Hoist `homeScrollState` and `subpageScrolls` above the language picker's early return (`if (pickerOpen) return`) so picking a language on **Languages** or **Subtitle text** keeps both the active sub-page and its scroll offset.
- Use only `MaterialTheme.colorScheme` roles inside `DualSubTheme` (dark and light themes).
- Update `app/src/main/assets/ai/assistant-guide.md` so the assistant accurately describes tapping a section to open its page.

## Proposed approach / plan

1. **`ui/SettingsPageMemory.kt`**:
   - Add `homeScrollOffset: Int = 0` to `SettingsPagePlace` so returning to Home after reopening a remembered sub-page preserves Home's scroll position.
   - Add small testable `internal` helpers `SettingsBackAction` / `settingsBackAction(peekLocked, searchFocused, openSection)` for Back-button priority.
2. **`ui/SubtitleSettingsDialog.kt`**:
   - Replace `SettingsExpandableCard` usage on Settings Home with `SettingsSectionRow` (trailing `KeyboardArrowRight`, no accordion state).
   - Extract `SettingsHomeBody` and `SettingsSubpageBody` inside `AnimatedContent(targetState = openSection, ...)` with a crisp horizontal slide transition.
   - Update `SettingsTopBar` to take `openSection` and `onBack` (showing `←` + section title on sub-pages, `"Settings"` on Home, and Eye + `X` on both).
   - Maintain `homeScrollState` and per-section `subpageScrolls` hoisted above `if (pickerOpen) return`, wire `SettingsJumpEffect` to open the target sub-page and scroll its `ScrollState`, and update `Dialog.onDismissRequest` to use `settingsBackAction`.
   - Render `MoreSettingsSection.AI_ASSISTANT` with `nested = false`.
3. **`assets/ai/assistant-guide.md`**:
   - Update the two lines describing settings navigation from expanding drawers to opening section pages.
4. **Tests**:
   - Unit tests: update `SettingsSectionsTest` (remove obsolete accordion toggle test, test `settingsBackAction`), extend `SettingsPageMemoryTest` for `homeScrollOffset`.
   - Instrumented UI tests: update `LearningPlayerUiTest`, `SettingsSearchUiTest`, `StudyToolsUiTest`, and `TranslationPositionAndThemeUiTest` to press `settings_back` when returning to Home between sections, and add sub-page navigation & Back tests in `SettingsPageMemoryUiTest`.

## Acceptance criteria

- [x] Settings Home lists the 4 groups and 16 sections (14 on Play build, minus AI when unavailable) with current-value summaries and `>` chevrons, without expanding inline (`SettingsSectionsTest`, `SettingsSectionRow`).
- [x] Tapping a section opens a dedicated sub-page with `←`, the section title, Eye (peek), and `X` (close) (`SettingsPageMemoryUiTest.subpageBackReturnsToHomeAndCloseExitsSettings`, `LearningPlayerUiTest`).
- [x] `←` and system Back on a sub-page return to Settings Home at its previous scroll position; `X` closes Settings from any sub-page (`SettingsSectionsTest.backPressUnpeeksThenClearsSearchThenPopsSubpageThenCloses`, `SettingsPageMemoryUiTest`).
- [x] `SettingsPageMemory` restores the active sub-page, its scroll offset, and Home's scroll offset within 3 minutes; gear long-press opens **Screen layout** directly (`SettingsPageMemoryTest`, `SettingsPageMemoryUiTest`).
- [x] Search settings and Often changed jump straight into the setting's sub-page (including AI assistant inner cards), scroll to it, and flash it (`SettingsSearchUiTest`, `AiAssistantPanelUiTest`).
- [x] AI assistant sub-page renders with `nested = false` (1-level expandable cards).
- [ ] Unit tests, lint, formatting, complexity checks, and debug/androidTest builds pass locally; managed-device tests pass in PR CI.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest` (`SettingsSectionsTest`, `SettingsPageMemoryTest`, `SettingsSummariesTest`, `SettingsSearchTest`, `AppLanguageTest`) | Cloud VM |
| Lint / format / build | `./gradlew formatCheck complexityCheck lintDebug assembleDebug assembleDebugAndroidTest` | Cloud VM |
| Managed-device / emulator | `LearningPlayerUiTest`, `SettingsPageMemoryUiTest`, `SettingsSearchUiTest`, `StudyToolsUiTest`, `AiAssistantPanelUiTest`, `TranslationPositionAndThemeUiTest` + dark/light screenshots | PR CI |
| Physical-device / manual | Owner checks sub-page slide animation, `←` / `X` / Back, Eye peek, slider peek, and AI sub-page on preview APK | Owner's phone |
| Live YouTube | Not needed (no player/caption/script changes) | n/a |

## Risks / edge cases

- `SettingsSearchUiTest.searchFindsTheLoopButtonAndJumpsToIt` pauses the Compose clock and advances `1_500ms`, expecting the jumped-to setting to be mid-glow. Keep the sub-page slide (`220ms`) and jump settle (`300ms`) fast so the `1_600ms` glow is active at `1_500ms`.
- `pickerOpen` early return must stay below `openSection`, `homeScrollState`, and `subpageScrolls` so picking a language preserves the sub-page and scroll offset.
- `AiAssistantSettingsSection` reads `LocalSettingsAnchors.current?.aiSectionToOpen` inside a `LaunchedEffect`; ensure `anchors.aiSectionToOpen` is set when jumping to an AI sub-setting so the inner card opens and its anchor registers before scrolling.

## Release intent

`release:patch`: user-facing Settings navigation improvement in the APK; no new features, permissions, or stored preference changes.

## Implementation result

Implemented as planned:
- `SettingsPageMemory.kt`: added `homeScrollOffset`, `initialHomeScrollOffset()`, `initialSubpageScrollOffset()`, `SettingsBackAction`, and `settingsBackAction(...)`.
- `SubtitleSettingsDialog.kt`: replaced top-level accordion cards with `SettingsSectionRow` (`>` chevron), added `AnimatedContent` horizontal slide transitions between `SettingsHomeBody` and `SettingsSubpageBody`, added `←` (`settings_back`) and sub-page titles to `SettingsTopBar` while keeping Eye (`settings_peek`) and `X` (`close_settings`), maintained per-sub-page `ScrollState`s hoisted above the language picker early return, and rendered `AI_ASSISTANT` with `nested = false`.
- Updated `app/src/main/assets/ai/assistant-guide.md`, `AGENTS.md`, unit tests (`SettingsSectionsTest`, `SettingsPageMemoryTest`), and instrumented UI tests (`LearningPlayerUiTest`, `SettingsSearchUiTest`, `SettingsPageMemoryUiTest`, `StudyToolsUiTest`, `TranslationPositionAndThemeUiTest`).

## Validation result

- Passed locally in cloud VM:
  - `./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest --no-parallel --max-workers=2`
  - `./gradlew formatCheck complexityCheck lintDebug --no-parallel --max-workers=2` (`formatCheck` passed, `complexityCheck` 0 code smells, `lintDebug` passed)
- Managed-device / emulator UI tests and screenshots: pending PR CI (`managed-device-tests`).
- Physical-device check: not run locally (waits for the owner on the PR preview APK).
