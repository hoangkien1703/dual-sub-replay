# Website: no flash on load, calmer motion

## Status

Implemented

## Context & goals

- Problem / trigger: owner report 2026-12-18. On opening the home page, the whole page shows for a moment, then
  disappears and animates back in. The animations also feel a bit fast.
- Cause: `site/motion.js` is a deferred script, so it runs only after the browser has already painted the page. Its
  hero entrance used `gsap.from()` (headline letters, eyebrow, lead, buttons, try-it phone), which first set those
  elements to invisible and then faded them back in. Everything below the hero was already hidden by CSS
  (`.js .reveal:not(.in)`), so only the hero flashed.
- Goals: no flash; slower, smoother reveals; keep "reduce motion" and no-JavaScript pages fully readable.
- Non-goals: new sections, new effects, layout changes.

## User-visible behavior & invariants

- Before: hero visible, then blank, then animated in; reveals 0.7 s with 28 px of movement; tour pictures tilt.
- After: the hero fades and rises in with plain CSS from the first paint (1.2 s, staggered; phone 1.6 s), with no
  dependency on scripts. Scroll reveals take 1.1 to 1.3 s with a soft ease-out and 16 px of movement; tour
  pictures slide 16 px without tilting; bento cards and story pictures arrive more gently. The word card no longer
  bounces, the phone floats more slowly, and mouse smooth scrolling is a little softer.
- SplitText is no longer used, so `site/vendor/SplitText.min.js` is removed (one less script to load).
- Invariants (docs/agents/ui-rules.md, Website): "reduce motion" or no JavaScript still shows every section; text
  moves at most about 16 px with no rotate or skew; site stays plain generated HTML.

## Plan

1. Move the hero entrance from `motion.js` to CSS keyframes in `site/home.css`.
2. Slow and soften the reveal transitions in `site/styles.css` and the story/bento motion in `home.css`.
3. Calm the small GSAP touches in `motion.js` (word card, phone float, final heading scale, Lenis).
4. Drop SplitText from `tools/build_site.py`, regenerate, update THIRD_PARTY_NOTICES.md.
5. Record the two new website rules in docs/agents/ui-rules.md.

## Acceptance criteria

- [x] No `gsap.from()` (or other script-driven hide) on content above the fold.
- [x] Hero still shows with JavaScript off and with "reduce motion" on (existing `.home *` animation reset).
- [x] `python3 tools/build_site.py --check` and the site tool tests pass.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passes | CI / local |
| Manual | Open the home page on a phone, hard reload: no flash, calm entrance | Owner's Android phone |

## Release intent

`release:skip`: website only, the APK cannot change.

## Results (fill after implementation)

- Generator check and site tool tests pass locally. Phone check by the owner on the preview.
