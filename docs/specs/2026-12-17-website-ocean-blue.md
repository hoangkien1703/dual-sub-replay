# Website: ocean blue instead of teal

## Status

Implemented

## Context & goals

- Problem / trigger: the owner said (2026-12-17) the website "still have a bit green" and asked for "a blue like ocean". On a phone the hero background, the "Coming to Google Play" pill and the Download button read teal.
- Goals: every page of the site reads ocean blue.
- Non-goals: the app's own colors (its default accent is still cyan `#13C6D7`), the logo, screenshots, and the part-of-speech word colors, which match the app.

## User-visible behavior & invariants

- Accent `#13c6d7` (teal, hue 185) becomes `#2ea8f5` (ocean blue, hue 203), with every glow and border that used it.
- Translation text on the site `#7fe0c4` (mint) becomes `#a3d4f7` (light blue).
- The water shader's deep, mid and glow colors move from hue about 200 to about 210, and its cyan glow becomes blue.
- Light cyan text tints, the raised panel and the lower page glow move to blue too.
- No layout, text or motion change. No APK change.
- Rule added to `docs/agents/ui-rules.md`.

## Plan

1. Change the color values in `site/styles.css`, `site/home.css` and `site/motion.js`.
2. Check at phone size (390×844) and update the preview.

## Acceptance criteria

- [x] No `#13c6d7`, `rgb(19 198 215 …)` or `#7fe0c4` left in the site's CSS or JS.
- [x] At 390×844 the hero background samples at hue about 207 to 216 (before: 198 to 208).
- [x] `python3 tools/build_site.py --check` and the tool tests pass.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passes | Cloud |
| CI / device tests | PR checks green | GitHub |
| Manual | Phone-size screenshots before and after, compared by eye and by sampled colors | Cloud browser |

## Release intent

`release:skip`: website only, cannot change the APK.
