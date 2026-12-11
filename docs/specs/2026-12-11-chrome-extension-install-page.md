# Chrome extension install page on the website

## Status

Implemented. Owner pick 2026-12-11: one install page on the existing website instead of a new site, linked from the
README's "Also try: Chrome extension" link (added in #381). No Chrome Web Store promise.

## Context / problem

The README's Chrome extension link jumped to a three-line paragraph. Loading an unpacked extension (Developer mode,
Load unpacked, picking the right folder) confuses most people, and the README can't show pictures per step in every
site language.

## Goals

- `site/chrome-extension/` (live at `https://hoangkien1703.github.io/dual-sub-replay/chrome-extension/`): one big
  download button for the rolling `extension-preview` zip, 4 short steps with a drawing of Chrome's screen for each,
  an honest preview status line, how to update, and a pointer to the Android app for phone visitors.
- The same 13 languages and language picker as the site's other single page (`site/setup/`), remembering the choice
  in `dualsub-site-lang`.
- README links: the top "Chrome extension" link and the "On a computer (preview)" section open the page.

## Non-goals

- A separate website, or saying a Chrome Web Store version is coming (the owner hasn't decided to submit it).
- Translated home pages linking to it (the home pages are generated from `tools/site_i18n/`; a later change can add it).
- Adding it to `sitemap.xml` (the sitemap holds the home and guide pages, which have hreflang pairs; this page has one
  address for all languages).

## Technical constraints / invariants

- Plain HTML, the site's `styles.css` and a small inline script, like `site/setup/`; no new dependency. `pages.yml`
  already publishes everything under `site/`.
- The pictures are HTML drawings of Chrome's English screens, not screenshots: this environment has no Chrome to take
  them. Chrome names its buttons in its own language, so each step gives that name with the English one after it
  (Azerbaijani gives only the English names). The extension's own screens are English only, so the backup tip names
  them in English in every language.
- `chrome://` addresses can't be opened from a web page, so step 2 has a Copy button instead of a link.

## Acceptance criteria

- [x] `tools/tests/test_site.py`: every site language is in the picker and has every string the page uses; the
      canonical address and zip link are right; local links resolve; the README links to the page.
- [x] All `tools/tests` pass locally.
- [ ] After merge, the page loads at the address above and looks right in English and one other language.

## Release intent

`release:skip`: site, README, tests and docs only.
