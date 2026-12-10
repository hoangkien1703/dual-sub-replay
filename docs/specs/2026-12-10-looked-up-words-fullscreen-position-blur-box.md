# Looked-up words, fullscreen subtitle position and a movable Blur box

## Status

Implemented. Owner pick 2026-12-10 ("Lean set, one PR") from three Discussion #81 requests. Merge,
phone test and release stay with the owner.

## Context / problem

- **lion737** (#81, comments 20281033 and 20281288, 2026-12-10) asked for "Viewed Words": a word
  whose translation he checks in the word popup (the tap bar) turns yellow in the subtitles, the popup
  shows an eye counter (1, 2, 3…), and a separate Viewed Words list with search.
- **jhonecard** (#81, comment 20281674, 2026-12-10): the Blur box "can't move or resize"; and with
  Movable subtitle controls on, the subtitle box should keep separate places in portrait and in
  fullscreen (today one place, `overlay_vertical_position` / `overlay_side_position`, serves both).
- Blur box cause: the box is appended inside `#movie_player`, which m.youtube.com gives
  `position:absolute; z-index:0` (its own stacking context). The player's controls layer
  (`#player-control-container` → `ytm-custom-control`) is a later sibling drawn over the whole player,
  so it received every touch. Checked in a cloud Chromium against live m.youtube.com's DOM (the video
  itself won't play there) and reproduced with an offline page of the same structure: the old script's
  box did not move, the new one moves and resizes.

## Goals

- Mark looked-up words: a yellow mark for words looked up in the tap bar, and a 👁 count in the bar.
- Fullscreen keeps its own subtitle box place once moved there.
- The Blur box moves and resizes on m.youtube.com, inline and in fullscreen.

## Non-goals

- A separate Viewed Words list (owner pick: Practice already lists saved words with search; Save to
  Practice, or L1 on a controller, adds a looked-up word there).
- Counting looks in the word card, the translation line or the third line.
- Moving the app's own subtitle box out of the way of the Blur box (a native view over the page
  still takes touches first).

## User-visible behavior

- Settings → Word learning → **Mark looked-up words** (off by default). While on, a single word of
  the original line that stays picked in the tap bar for 0.5 s counts one look; the bar shows
  👁 N beside its X; the word gets a lighter tertiary (yellow) mark in subtitles in every video,
  in place of the new-word tint. Saved words keep their own mark; known or ignored words get none.
  Counts are kept per language and survive restarts, Reset all settings and Clear known words.
- With Movable subtitle controls on, dragging the subtitle box in fullscreen keeps its own place
  (both axes pinned on the first drag); until then fullscreen follows the normal place as before
  (fullscreen landscape still starts near the top). Reset subtitle positions and turning off
  Remember dragged position forget it.
- The Blur box can be dragged (and resized from its corner) on m.youtube.com; taps on it no longer
  reach YouTube's controls; taps elsewhere still do.

## Technical constraints / invariants

- Page scripts keep the https + `*.youtube.com` check; the blur box is the only study script that
  calls `preventDefault`, and only on touchmove while its own drag runs (`StudyWebScriptsTest`).
- New settings are in `SETTING_SPECS`, `SearchableSetting`, `RESETTABLE_SETTING_KEYS`, the AI
  assistant's settings and all 9 interface languages.
- No AI or network use; the counts are local files.

## Proposed approach / plan

1. `data/LookedUpWords.kt`: `LookedUpWordsRepository` (`files/looked-up-words/<language>.tsv`,
   `word<TAB>count`), parse/write helpers.
2. `StudyTools`: `lookedUp`, `marksLookedUpWords`, `isLookedUp`, `countLookup`;
   `rememberStudyTools` reads the counts while the setting is on.
3. `SubtitleWordHighlight`: looked-up ranges (`lookedUpWordTint`), removed from new-word ranges.
4. `ui/LookedUpCount.kt`: `lookUpOf` + `LookedUpCount` in `PhraseActionBar`.
5. `ui/FullscreenOverlayPosition.kt`: `FullscreenOverlayPlace`; `LearningPlayerRoot` uses it for the
   fullscreen overlay's position and drag callbacks.
6. `webBlurBoxScript`: window capture-phase touch/mouse listeners (`BLUR_BOX_DRAG_LISTENERS`).

## Acceptance criteria

- [x] Each look counts once, per language, and the counts survive a new repository (`LookedUpWordsTest`).
- [x] Only a single original-line word counts (`LookedUpCountTest`).
- [ ] The bar shows 👁 1 then 👁 2 after two looks, and nothing is counted while the setting is off
      (`LookedUpWordsUiTest`, PR CI device tests).
- [x] Fullscreen follows the normal place until dragged there, then keeps both axes (`LookedUpCountTest`).
- [x] The Blur box script listens in the capture phase and prevents default only inside its own drag
      (`StudyWebScriptsTest`).
- [x] In an offline page with m.youtube.com's stacking (`#movie_player` z-index 0, a full-size
      controls layer above), the old script's box did not move; the new one moved 100 px, resized,
      saved its place, the page did not scroll, and the controls layer saw no touch from the drag
      but still got a tap elsewhere (Playwright, cloud).
- [ ] On a phone: drag and resize the Blur box inline and in fullscreen; move the subtitle box in
      fullscreen and check portrait keeps its place; look up a word twice and see 👁 2 and the mark.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `LookedUpWordsTest`, `LookedUpCountTest`, `StudyWebScriptsTest`, `SubtitleHighlightTest`, `SettingsSearchTest`, AI settings tests, `PlaybackArchitectureTest` | Cloud container: passed |
| Static checks | `formatCheck` ratchet, `complexityCheck`, `compileDebugAndroidTestKotlin` | Cloud container: passed |
| Device tests | `LookedUpWordsUiTest` (screenshots `looked_up_count_first`, `looked_up_word_marked`) | PR CI |
| Physical device | The three phone checks above | Owner, preview APK |
