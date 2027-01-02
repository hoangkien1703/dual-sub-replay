# Reorder YouTube tabs by holding and dragging

## Status

Implemented (owner request 2026-12-06; owner confirmed recommended hold-and-drag design). Managed-device UI tests and preview/phone validation remain before merge.

## Context / problem

YouTube tabs live under **Tabs (N)** in the side menu ([2026-10-27 spec](archive/2026-10-27-youtube-tabs.md)). New tabs are always appended to the end, and there is no way to rearrange open tabs (for example, keeping favorite courses or active study videos grouped at the top).

## Goals

- Hold (long-press) any tab row in the menu (outside its `X` close button) and drag it vertically to reorder the tab list.
- Support variable-height tab rows (1-line home tabs, 2-line video titles, and taller rows with an Account label) without swap oscillation.
- Give clear tactile and visual feedback while dragging: haptic pickup and slot-change ticks, lifted card styling using `MaterialTheme.colorScheme` roles (Light and Dark themes), and smooth sliding of neighboring rows.
- Pause drawer swipe-to-close while dragging a tab, and auto-scroll the drawer gently when dragging near its top or bottom edge.
- Persist the new tab order once dropped without switching the active tab or reloading/interrupting the playing video.
- Expose TalkBack accessibility actions (*Move up* / *Move down*) on each tab row, and mention hold-and-drag reordering in Settings → YouTube tabs (`tabs_settings_note`, all 9 interface languages).

## Non-goals

- No permanent drag-handle icon on tab rows (keeps the narrow drawer layout uncluttered; owner confirmed recommendation).
- No drag-to-close or horizontal swipe actions on tab rows.
- No changes to new-tab insertion order (new tabs still append at the end) or tab account isolation.

## User-visible behavior

- **Before:** Tabs stay in the order they were opened.
- **After:**
  - When 2 or more tabs are open in the drawer, holding a tab row lifts it slightly with elevation, container tint, and haptic feedback.
  - Dragging up or down smoothly slides neighboring tabs into place with a light haptic tick on each slot change; dragging near the top or bottom of a tall drawer scrolls the drawer within the tab list.
  - Dropping the tab saves the new order to `browser_tabs` preferences so it survives app restarts.
  - Canceling a drag (or holding without moving) leaves the tab order unchanged and does not switch to or open the dragged tab.
  - Moving the active tab or an inactive tab never reloads the WebView or interrupts playback.
  - TalkBack users can reorder tabs via *Move up* / *Move down* custom actions on each row.
  - Settings → YouTube tabs notes that holding and dragging a tab reorders the list.

## Technical constraints / invariants

- [Player and YouTube page](../project/areas/player.md): keep the single `SingleYouTubePage` WebView; reordering only updates `BrowserTabs` in `BrowserTabStore` (`changeTabs`), never `showActiveTab()`.
- [Interface languages](../project/areas/interface-languages.md): all user-visible strings (`tabs_move_up`, `tabs_move_down`, updated `tabs_settings_note`) live in `res/values*/strings_tabs.xml` across all 9 locales.
- UI conventions (`AGENTS.md`): use `MaterialTheme.colorScheme` roles (`secondaryContainer` / `surfaceContainerHighest`) with no hardcoded hex colors; keep both Light and Dark themes readable.
- Drawer layout: `DrawerTabsSection` sits inside `Column(Modifier.verticalScroll(...))` in `AppNavigation.kt`; keep a regular `Column` (no nested `LazyColumn` and no new third-party dependency).

## Proposed approach / plan

1. **State & persistence (`ui/BrowserTabs.kt`, `ui/AppViewModel.kt`):**
   - Add `BrowserTabs.moved(fromIndex: Int, toIndex: Int): BrowserTabs` preserving `activeId` and ignoring out-of-range or no-op moves.
   - Add `AppViewModel.moveTab(fromIndex: Int, toIndex: Int)` calling `changeTabs { it.moved(fromIndex, toIndex) }`.
   - Add `move: (Int, Int) -> Unit` to `BrowserTabActions`, `browserTabActions`, and `rememberPageTabActions`.
2. **Reorder logic & gesture state (`ui/BrowserTabReorder.kt`):**
   - Keep pure, unit-testable math functions: `targetTabIndex(heights, startIndex, draggedTop)`, `nonDraggedRowDisplacement(index, startIndex, targetIndex, draggedHeight)`, `clampTabDragOffset(...)`, and `tabDragAutoScrollStep(...)`.
   - Hold transient drag state (`BrowserTabReorderState`) measuring per-row vertical bounds and close-button horizontal bounds (LTR/RTL safe), handling pickup/drag/cancel/drop, pending-order handoff (prevents 1-frame snap flash), and edge auto-scroll.
3. **Drawer integration (`ui/YouTubeTabsUi.kt`, `ui/AppNavigation.kt`):**
   - Attach `detectDragGesturesAfterLongPress` to the stationary tab list `Column` (not the translating child rows) to avoid coordinate-space jitter, ignore drags starting on the `X` close button or with fewer than 2 tabs, and suppress row click while dragging.
   - Apply lifted `graphicsLayer` (translation, subtle scale, shadow, `zIndex`) and theme-aware container background to the dragged row, and animated `translationY` to siblings during drag.
   - Add TalkBack `customActions` (*Move up* / *Move down*) on each `BrowserTabRow`.
   - Disable `ModalNavigationDrawer` swipe gestures while a tab drag is active (`gesturesEnabled = drawer.isOpen && !draggingTab`) and pass the drawer `ScrollState` + viewport bounds for edge auto-scroll.
4. **Strings (`res/values*/strings_tabs.xml`):**
   - Add `tabs_move_up` and `tabs_move_down`, and append the reorder sentence to `tabs_settings_note` in all 9 locale files.
5. **Tests & docs:**
   - Unit tests in `BrowserTabsTest.kt` for `BrowserTabs.moved`, persistence round-trip, and pure drag math (`targetTabIndex` with variable heights, oscillation resistance, displacement, clamping, auto-scroll).
   - Instrumented UI tests in `YouTubeTabsUiTest.kt` for hold-and-drag reordering (including variable-height rows, active tab preservation, close-button exclusion, and TalkBack move actions), plus Light and Dark theme UI evidence screenshots.
   - Update `docs/project/areas/player.md` if needed for tab reordering.

## Acceptance criteria

- [x] `BrowserTabs.moved(fromIndex, toIndex)` reorders tabs, preserves `activeId`, ignores invalid/no-op moves, and survives JSON save/restore (`BrowserTabsTest`).
- [x] Variable-height target-slot and displacement math handles mixed row heights without oscillation and keeps drag offsets clamped within the list (`BrowserTabsTest`).
- [ ] Holding and dragging a tab row in the menu reorders tabs without switching the active tab or closing the drawer; holding `X` does not drag; TalkBack move-up/move-down custom actions reorder tabs (`YouTubeTabsUiTest` — compiled locally; awaiting PR CI managed-device run).
- [ ] Dragged row appearance is legible and uses `MaterialTheme.colorScheme` roles in both Dark and Light themes (`YouTubeTabsUiTest` screenshots — awaiting PR CI managed-device run).
- [x] All 9 interface languages define `tabs_move_up`, `tabs_move_down`, and updated `tabs_settings_note` (`AppLanguageTest`, `lintDebug`).
- [ ] CI parity checks (`formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleDebugAndroidTest`) and managed-device tests pass (all local checks except `GermanPerformanceTest` VM load-time budget and managed-device run passed; awaiting PR CI).

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest --tests "com.kienhoang.dualsubreplay.ui.BrowserTabsTest"` and full `testDebugUnitTest` (incl. `AppLanguageTest`) | Local VM + PR CI |
| Android lint/build | `./gradlew formatCheck complexityCheck lintDebug assembleDebug assembleDebugAndroidTest` | Local VM + PR CI |
| Managed-device/emulator | `YouTubeTabsUiTest` (drag reorder, TalkBack move actions, Light/Dark screenshots) via `pixel2Api36DebugAndroidTest` | PR CI managed device (and local if SDK/emulator available) |
| Physical-device/manual | Hold and drag tabs of mixed heights (home, 2-line video, Account 2), verify haptics, drawer scroll with 8–10 tabs, and uninterrupted playback | Owner, preview build |

## Risks / edge cases

- **Gesture conflicts with `ModalNavigationDrawer` and `verticalScroll`:** mitigated by using long-press-to-drag on the stationary tab `Column` and setting `gesturesEnabled = drawer.isOpen && !draggingTab`.
- **Stationary long-press triggering click:** mitigated by disabling row `clickable` while `isDragging` and guarding `onOpen`.
- **Variable row height swap jitter:** mitigated by exact variable-height threshold math (`targetTabIndex`) where up and down swap thresholds coincide identically.
- **Tab list mutated externally mid-drag:** mitigated by resetting drag state whenever the tab ID set changes.

## Release intent

- Intent: `release:patch` (default for APK changes; no explicit minor/major requested).
- Reason: User-facing UI enhancement in `app/src/main/**` (shipped APK changes).
- Expected version: estimated `v1.9.49` based on latest stable release `v1.9.48` (draft `v1.9.21` is older; Gradle baseline `1.0.4` / code 35; final number determined when reserved by release automation).

## Implementation result

- Added `BrowserTabs.moved(fromIndex, toIndex)` in `app/src/main/java/com/kienhoang/dualsubreplay/ui/BrowserTabs.kt` and `AppViewModel.moveTab(fromIndex, toIndex)` in `app/src/main/java/com/kienhoang/dualsubreplay/ui/AppViewModel.kt`.
- Added `app/src/main/java/com/kienhoang/dualsubreplay/ui/BrowserTabReorder.kt` with pure variable-height drag math (`targetTabIndex`, `nonDraggedRowDisplacement`, `clampTabDragOffset`, `tabDragAutoScrollStep`, `hitTestTabRow`) and `BrowserTabReorderState`.
- Wired `BrowserTabList`, `TabDragEffects`, lifted drag styling (`MaterialTheme.colorScheme.secondaryContainer` / `surfaceContainerHighest`, scale, shadow, `zIndex`), edge auto-scroll, and TalkBack `customActions` in `app/src/main/java/com/kienhoang/dualsubreplay/ui/YouTubeTabsUi.kt`.
- Disabled `ModalNavigationDrawer` swipe gestures during tab drags and passed drawer scroll/viewport state in `app/src/main/java/com/kienhoang/dualsubreplay/ui/AppNavigation.kt`.
- Added `tabs_move_up`, `tabs_move_down`, and updated `tabs_settings_note` in all 9 `app/src/main/res/values*/strings_tabs.xml` files.
- Added unit tests in `BrowserTabsTest.kt`, instrumented UI tests + Dark/Light screenshots in `YouTubeTabsUiTest.kt`, and updated `docs/project/areas/player.md`.
- No deviations from plan.

## Validation result

- **Passed locally (Linux VM):**
  - `./gradlew testDebugUnitTest --tests "com.kienhoang.dualsubreplay.ui.BrowserTabsTest"` — passed.
  - `./gradlew formatCheck complexityCheck` — passed (0 code smells).
  - `./gradlew lintDebug` — passed (including all 9 locale string checks).
  - `./gradlew assembleDebug assembleDebugAndroidTest` — passed.
  - `./gradlew testDebugUnitTest` — 1,684 of 1,685 passed (including `BrowserTabsTest` and `AppLanguageTest`).
- **Failed locally (unrelated VM speed):**
  - `GermanPerformanceTest.lexiconLoadHeapAndLatencyStayInTheBudget` — cold-JIT load took 456 ms vs 300 ms budget on this VM; verified on PR CI.
- **Not run locally (deferred to PR CI / owner phone test):**
  - `pixel2Api36DebugAndroidTest` (`YouTubeTabsUiTest` and Dark/Light mid-drag screenshots) — awaiting PR CI `managed-device-tests`.
  - Physical-device haptics, tall-list scrolling, and uninterrupted live-YouTube playback — awaiting owner preview test.

## 2027-01-02 — Drawer jumps during a long drag

With nine tabs, holding the last row and pulling past the first can send the whole
menu back to the bottom before release. The reverse jump also happens at the last row.

- Plan: suspend the menu's manual vertical scrolling alongside swipe-to-close while
  reordering. Keep the same scroll state for the tab list's controlled edge scrolling.
- Acceptance: holding past either end keeps the row at that end. Releasing commits
  once, cancellation leaves the order alone and normal menu scrolling returns.
- Validation: check the scroll action during and after a drag in the Compose test.
  On a phone, repeat both directions with nine tabs and check edge scrolling.
  Android checks and phone confirmation are pending.
- Release intent: patch in the next release.
