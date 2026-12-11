# Browser extension: subtitle size

## Status

Implemented, waiting for the owner's test in Chrome. A user request: rf4fasten asked in Discussions
[#263](https://github.com/hoangkien1703/dual-sub-replay/discussions/263) and
[#81](https://github.com/hoangkien1703/dual-sub-replay/discussions/81) (2026-12-11) for a way to make the extension's
subtitles bigger or smaller. The owner asked for it as a task the same day.

## Context / problem

The overlay on the video has one fixed size (24 px original, 20 px translation). It is small in fullscreen on a large
screen and can be too big on a small window. The Android app has **Text size** and **Fullscreen text size**
(Settings → Reading), 80% to 200%.

## Goals

- Let the learner make the subtitles on the video bigger or smaller, remembered between sessions.
- Port the app's two settings and range rather than invent new ones.

## Non-goals

- Keyboard shortcuts or buttons on the player (owner preference: options in Settings, not extra buttons).
- Resizing the transcript panel beside the video or the word card.
- Subtitles for videos that have none (also asked in #263): a separate, much larger question (speech recognition).

## User-visible behavior

- The toolbar menu has **Subtitle size: 100%** and **Fullscreen subtitle size: 100%** sliders, 80% to 200% in 5% steps.
- Moving a slider shows the new percentage; letting go applies it to every open YouTube tab at once.
- Fullscreen follows Subtitle size until the learner moves the fullscreen slider, as in the app.
- Entering or leaving fullscreen switches the overlay to the matching size.

## Technical constraints / invariants

- New data module `data/text-size.js` (no DOM; Node tests it), loaded by the content scripts and the popup.
- Settings in `chrome.storage.sync` as `textScale` and `fullscreenTextScale` (absent until set). A missing or broken
  value reads as 100%, and values are kept inside 80%..200%.
- Saved on the slider's `change` event, not on every `input`, to stay under `storage.sync` write limits.
- The overlay's font sizes are `calc(base * var(--ds-text-scale, 1))`, so nothing changes until a size is set.

## Proposed approach / plan

1. `data/text-size.js`: range, `normalizeTextScale`, `storedFullscreenTextScale`, `overlayTextScale`, `textScaleLabel`.
2. `ui/popup.*`: two range sliders under the translation settings.
3. `ui/content.js`: read the sizes, set `--ds-text-scale` on the overlay when it mounts, on storage changes and on
   `fullscreenchange`. `ui/content.css`: scale the two overlay font sizes.
4. `test/text-size.test.js`, docs in `docs/project/browser-extension.md`.

## Acceptance criteria

- [x] Sizes are kept inside 80%..200%; absent or broken values are 100% (`test/text-size.test.js`).
- [x] Fullscreen uses its own size once set, otherwise the normal size (`test/text-size.test.js`).
- [x] No name is declared twice in the content-script or popup groups (`test/scopes.test.js`).
- [ ] In Chrome: moving Subtitle size changes the overlay in an open YouTube tab after the slider is let go.
- [ ] In Chrome: the size survives closing and reopening the browser.
- [ ] In Chrome: fullscreen uses Fullscreen subtitle size once it was moved.

## Validation

- `node --test` and `node --check` on every file: passed locally (2026-12-11).
- The three Chrome checks above are not run: the agent's cloud machine has no Chrome. The owner tests them.
