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
- Follow-up asks the same day (owner): keep the letter-by-letter headline, keep full animations on phones, add a
  download bar on phones, and fill the try-it phone's first lines in the HTML so it never shows empty.
- Non-goals: new sections, new effects, turning effects off on phones.

## User-visible behavior & invariants

- Before: hero visible, then blank, then animated in; reveals 0.7 s with 28 px of movement; tour pictures tilt.
- After: the hero fades and rises in with plain CSS from the first paint (1.5 s, staggered; phone 2 s), with no
  dependency on scripts. The headline still comes in letter by letter: `build_site.py` writes each letter as its own
  span and CSS staggers them (14 px rise, no rotate); Chinese and Japanese headlines fade in as one line. Scroll reveals take 1.3 to 1.5 s with a soft ease-out and 16 px of movement; tour
  pictures slide 16 px without tilting; bento cards and story pictures arrive more gently. The word card no longer
  bounces, the phone floats more slowly, and mouse smooth scrolling is a little softer.
- SplitText is no longer used, so `site/vendor/SplitText.min.js` is removed (one less script to load).
- Phones (up to 760 px) get a small download bar that slides up after the hero and hides near the final call to
  action and the footer.
- On phones the floating top bar slides away while scrolling down and comes back on a small scroll up, so the top
  and bottom bars don't take up the screen together (owner ask after seeing both on his phone).
- The try-it phone shows its first subtitle lines from the first paint (written into the HTML from
  `site/demo-data.js`), so it is never empty while scripts load.
- Invariants (docs/agents/ui-rules.md, Website): "reduce motion" or no JavaScript still shows every section; text
  moves at most about 16 px with no rotate or skew; site stays plain generated HTML.

## Plan

1. Move the hero entrance from `motion.js` to CSS keyframes in `site/home.css`.
2. Slow and soften the reveal transitions in `site/styles.css` and the story/bento motion in `home.css`.
3. Calm the small GSAP touches in `motion.js` (word card, phone float, final heading scale, Lenis).
4. Drop SplitText from `tools/build_site.py`, split the headline in the generator instead, regenerate, update
   THIRD_PARTY_NOTICES.md.
5. Add the phone download bar (`.dl-bar`), the hide-on-scroll top bar on phones, and the prefilled demo lines.
6. Record the new website rules in docs/agents/ui-rules.md.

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

- Generator check and tool tests pass locally. Headless Chromium at 412 x 915 with scripts delayed 1.5 s (English,
  Vietnamese, Japanese): opacity only ever rises, letters finish by about 1.7 s, the demo shows 5 lines from the
  first sample, and the bar shows after the hero and hides at the page end. Phone check by the owner on the preview.
