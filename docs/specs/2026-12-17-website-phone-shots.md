# Bigger feature pictures on phones

## Status

Implemented

## Context & goals

After the Deep Ocean redesign (PR 449) the owner said the feature pictures look a bit small on a phone, sent two new
screenshots (a Chinese word card and the AI assistant panel) and asked for them on the site and in README.

## User-visible behavior & invariants

- On screens up to 860px wide, each feature step shows its picture at up to 330px (78% of the screen width).
- A step with two pictures shows them in a sideways swipe row that snaps to each picture; the second one peeks in.
- Tapping (or pressing Enter on) a feature picture opens it full screen; tapping again or Escape closes it.
- The word card and AI assistant steps use the owner's new screenshots; README shows them in "Look up words and
  grammar" and "Ask the AI assistant".
- Tour pictures are exported at 840×1857 so they stay sharp at the bigger size. File names stay the same.
- Desktop layout is unchanged.

## Plan

1. Export the eight tour pictures from the owner's uploads at 840×1857, unblurred.
2. Update the word card alt in all 13 site languages, and add the two pictures to README.
3. Phone CSS for the bigger swipe row; a small dialog in `site/motion.js` for the full-screen view.

## Acceptance criteria

- `python3 tools/build_site.py --check` passes and all site unit tests pass.
- At 390px wide no page scrolls sideways, pictures are bigger than before, and the full-screen view opens and closes.

## Validation plan

Site tests, and a Chromium check at 390px and 1440px.

## Release intent

`release:skip` — only `site/`, `tools/`, README and docs change; the APK cannot change.

## Results (fill after implementation)

- Implemented as planned.
