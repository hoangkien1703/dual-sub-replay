# Explore browser: three-dot menu, calm subtitle panel and a list of lines

## Status

Implemented; waiting for the owner's look at the pictures and a phone test

## Context & goals

- Problem / trigger: owner report 2026-12-30. While a web video plays, the subtitle panel and the floating subtitle
  button swap on and off all the time. Each gap between two lines hid the panel and showed the button.
- Goals: one three-dot menu in the browser bar; no floating button; a panel that stays through pauses; a list of
  lines to scroll and tap, like the YouTube player's panel.
- Non-goals: the YouTube player, local videos' layout, subtitles saved between visits.

## User-visible behavior & invariants

- Before: a translate icon in the bar, a floating subtitle button whenever no line plays, a Study layout.
- After:
  - The bar ends with three dots: Subtitles, Translate page, Bookmark. Translating a page takes one more tap.
  - No floating button. A small dot sits on the three dots when a video has had no subtitles for 5 s.
  - A finished line stays up to the next one when that starts within 10 s, else for 5 s.
  - The List layout replaces Study: scroll, tap a line to hear it again, drag to resize, X back to Floating.
- Lists by source: a whole track or a file is complete at once. A track that arrives in parts grows as the player
  loads it. A page that draws its own subtitles, and live captions, fill the list as the video plays; live captions'
  start times are approximate.
- Invariants: AI only on an explicit request; nothing heard is saved; `docs/agents/ui-rules.md` Explore section.

## Plan

1. `WebHeardLines`, `heldLineIndex` and `joinTrackParts`.
2. `WebPageMenu`, `WebLineList`, and the browser screen around them.
3. Tests, docs.

## Acceptance criteria

- [x] The panel stays between two lines and hides in a long silence.
- [x] The menu has the three actions; no button floats over the video.
- [x] A tap on a line in the list plays from that line's start.
- [x] Existing invariant/regression covered by tests.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `WebBrowserSessionTest`; the page hook is unchanged, so `tools/test_explore_web_subtitles.cjs` is not needed | CI |
| CI / device tests | `WebVideoSettingsUiTest` | CI emulator |
| Manual | Real streaming sites: no blinking, tap to hear again | Owner's phone |

## Release intent

`release:patch` (reaches APK, no label).

## Results (fill after implementation)

- Implementation & deviations: the list also follows again after a tap in local videos, which share it.
- Validation (passed / failed / not run): see the PR; not tried on a real phone or a live site yet.
