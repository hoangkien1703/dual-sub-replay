# Website redesign in Deep Ocean

## Status

Implemented

## Context & goals

- Problem / trigger: the app moved to the Deep Ocean theme in v1.11.0, but the website still used the old teal look
  and a static hero. The owner asked (2026-12-17) for a full redesign with modern motion that makes people want the app
  at once, on every language page.
- Goals:
  - Same Deep Ocean colours, fonts and feel as the app.
  - A hero phone visitors can try: tap a line to replay it, tap a word to see its meaning, switch the translation
    language. The English page starts with English → Chinese (owner, 2026-12-17); other pages start in their own
    language.
  - A scroll story for the six main features, a card grid for the rest, a language marquee, a big closing call.
  - Keep all 13 home languages, the guides, the FAQ rich results, the tester meter, the download counter and the
    holiday looks.
- Non-goals: new app screenshots (the owner sends them later), README pictures, any Pages workflow change, Astro or any
  build step (owner picked "Keep the generator", 2026-12-17).

## User-visible behavior & invariants

- Before: teal theme, static two-phone hero, plain sections.
- After: Deep Ocean background with a soft moving WebGL ocean, glass header with live GitHub star count, try-it phone
  demo, sticky phone feature story, bento cards with a cursor glow, drawn path in "how to start", animated FAQ, large
  closing section. Guide pages take the new colours and fonts from `styles.css`.
- Invariants kept: `tools/tests/test_site.py` (FAQ `<details>` equal the JSON-LD, one `ul.langs` with every app
  translation language, lang bar only on the English page, picker links on every page, local refs resolve), holiday
  code in `site.js` untouched, KIEN_NOTE verbatim, no analytics, no invented numbers.
- Without JavaScript or with "reduce motion": everything shows without movement; the demo shows a screenshot instead.

## Plan

1. Self-host Inter and Plus Jakarta Sans (OFL) in `site/fonts/`, GSAP 3.13 and Lenis 1.3.4 in `site/vendor/`.
2. `site/demo-data.js`: five English cooking lines with part-of-speech tags, translations in 12 languages and a small
   dictionary.
3. `site/motion.js`: ocean shader, smooth scroll, demo, marquee, live stars, card glow, feature story, GSAP effects;
   each part works alone and stops under reduced motion.
4. `site/home.css` for the home pages; Deep Ocean tokens and `@font-face` rules in `styles.css`.
5. New `render_home` in `tools/build_site.py`; `demo` strings in every `tools/site_i18n/*.json`.
6. Notices, UI rules.

## Acceptance criteria

- [x] `python3 tools/build_site.py --check` passes and all `tools/tests` pass.
- [x] English page demo opens on 简体中文; vi, ja, zh-cn pages open on their own language (jsdom smoke test).
- [x] No external requests except the GitHub API for stars and downloads.
- [x] Third-party notices list GSAP, Lenis and both fonts.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py'` passes | local |
| Generator | `python3 tools/build_site.py --check` reports nothing stale | local |
| Demo logic | jsdom run of each home page: 5 lines, word card opens, language switch works | local |
| Look | screenshots at 1440 px and 390 px in a cloud Chromium | cloud browser |

## Release intent

`release:skip` — only `site/`, `tools/` and docs change; the APK cannot change.

## Results (fill after implementation)

- Review fixes (Dec 17, after the Antigravity review): a step with two screenshots takes turns between them in the
  sticky phone on wide screens; without JS or with reduce motion on, each step shows its own pictures in place; known
  words in the demo open the word card from the keyboard; an unused generator variable was removed.
- Implementation & deviations: GitHub stars are read live in the visitor's browser (cached for an hour) instead of at
  build time, so the Pages workflow stays as it is. The owner's Deep Ocean screenshots (Dec 17) replace the two-lines,
  translate, songs and live-captions pictures, the README Japanese → English shot and the full-HD shot; a Chinese →
  Portuguese shot is added to the translate step. The owner chose to show them unblurred (Dec 17). File names stay the same where `pages.yml` copies them from
  `docs/images/`; the live-stream pictures are renamed `tour-live-captions*.webp`. The owner's landscape shot (English → Italian) replaces the home page and README landscape picture;
  the Japanese guide keeps the older Japanese landscape shot. The word card, AI help,
  Android TV (no TV on hand), social preview, poster and README GIF still use the earlier pictures.
- Validation (passed / failed / not run): tool tests and generator check passed; jsdom demo checks passed; visual check
  see the PR.
