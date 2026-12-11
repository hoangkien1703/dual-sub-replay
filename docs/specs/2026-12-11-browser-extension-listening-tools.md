# Browser extension: listening tools and quick settings

## Status

Implemented, waiting for the owner's test in Chrome. The owner asked on 2026-12-11 to make the extension's UI, UX and
animation better and then said to do all six recommended ideas. This supersedes the "no keyboard shortcuts" non-goal
of the [subtitle size spec](2026-12-11-browser-extension-subtitle-size.md) for the keys below; they are a setting that
can be turned off, in keeping with "options in Settings, not extra buttons".

## Context / problem

A review of the extension on YouTube in the owner's Chrome found: the transcript list pulls you back to the playing
line while you scroll to look back; settings open a separate tab; the panel's buttons are text glyphs (⚙ ▶ ☆) that
render unevenly; there is no way to practice listening without seeing the translation; subtitles can cover the
part of the video you need; replaying the previous or next sentence takes a mouse trip.

## Goals

- Scrolling the list to look back is not interrupted, with one click back to the playing line.
- Quick settings inside the panel, without leaving the video.
- Even, crisp icons in the panel and word card.
- A listening mode: translations blurred until pointed at.
- Keys for the previous sentence, the same sentence again and the next sentence.
- Subtitles that can be moved up out of the way and put back.
- A header that says which captions and which translation are shown.

## Non-goals

- New buttons on YouTube's own player bar.
- Changing the Android app.
- Resizing the panel or the word card.

## User-visible behavior

- Wheel, touch or scrollbar on the list stops it following; a **Back to the playing line** pill appears and brings it
  back. Clicking a row also follows again.
- The sliders button in the panel header opens a sheet: Translate into, Translate with (and **Set up an AI key** when
  AI is picked), Subtitle size, Fullscreen subtitle size, Blur translations, Keys, **Saved words & practice** and
  **All settings**. Escape and the same button close it.
- Blur on: translations over the video and in the list are blurred until the pointer is over them.
- Keys on (default): A previous, S again, D next sentence; not while typing in a field, with Ctrl/Alt/Meta, or while
  composing text. In a gap, the line just heard counts as the current one.
- A handle above the subtitles appears on hover; dragging it moves them up or down (2%..90% of the player height),
  saved when let go. Double-click it, or **Reset position** in the toolbar menu, to put them back.
- The header reads "English → Vietnamese", or "English captions" when no translation is needed.

## Technical constraints / invariants

- Page text never via `innerHTML` (YouTube Trusted Types); SVG icons are built with `createElementNS`.
- Settings in `chrome.storage.sync`: `blurTranslations`, `shortcuts`, `overlayLift` (absent until set); sliders save on
  `change` only (write limits). No change to the AI key's place in `chrome.storage.local`.
- `data/*.js` stay DOM-free: `stepLine` in `data/captions.js`, `normalizeOverlayLift` in `data/text-size.js`.
- No name declared twice in a script group (`test/scopes.test.js`).
- `prefers-reduced-motion` turns the new animations off.

## Proposed approach / plan

1. `data/captions.js` `stepLine`, `data/text-size.js` `normalizeOverlayLift`, with tests.
2. `ui/content.js`/`content.css`: icons, header, follow/back pill, settings sheet, blur, keys, drag handle.
3. `ui/popup.*`: blur and keys checkboxes, Reset position.
4. Guide, README and `docs/project/browser-extension.md`.

## Acceptance criteria

- [x] `stepLine` moves to the previous, same and next line, clamps at the ends, and treats a gap as the line just heard
      (`test/captions.test.js`).
- [x] `normalizeOverlayLift` keeps 2%..90% and reads broken values as unset (`test/text-size.test.js`).
- [x] No duplicate names in script groups (`test/scopes.test.js`).
- [x] In Chrome, with the content script on a test page and a fake caption track: the sheet opens and shows the
      current values; blur hides translations until pointed at; D and A move a sentence forward and back; scrolling
      shows the pill and clicking it returns to the playing line; dragging the handle moves the subtitles.
- [ ] On YouTube with the extension reloaded: the same checks, and the moved subtitles and options survive a reload.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `cd browser-extension && node --test` passes | Node |
| Physical-device/manual | Checks above in the owner's Chrome | Chrome |
| Live YouTube | Last criterion, after reloading the unpacked extension | Owner's Chrome |
| Android lint/build | Not applicable: extension only | |

## Risks / edge cases

- A, S and D could clash with another extension's keys; the setting turns them off.
- Blur makes translations unreadable for people who did not turn it on knowingly; it is off by default.

## Release intent

`release:skip`: extension only, cannot change the APK.

## Implementation result

As planned; the toolbar menu also got the two options and Reset position so every option stays in Settings.

## Validation result

- `node --test` passed locally (2026-12-11).
- The Chrome checks ran on a test page in the owner's Chrome with the content script loaded from the branch and a
  fake 20-line caption track; all passed. Live YouTube with the reloaded extension is not run: the owner reloads it.
