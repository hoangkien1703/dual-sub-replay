# Multilingual website (13 languages), language picker, and auto-switch

## Status

Validated (locally; awaiting PR CI and post-merge GitHub Pages deploy). On 2026-12-06 the
owner requested expanding the website beyond English and Vietnamese with a language
switcher and automatic language detection (English default), and approved all five
recommendations: 13 languages (the app's 9 interface languages plus Traditional Chinese,
German, French, and Russian), home pages + `setup/` localized, zero-JS `<details>`
language picker, pre-paint `<head>` auto-redirect on `/`, and a generator in `tools/`
producing committed static HTML.

Builds on [discoverability landing site](2026-09-26-discoverability-landing-site.md) and
[website guide pages](2026-10-17-website-guide-pages.md).

## Context / problem

The GitHub Pages site (`site/`) currently offers only English (`/`) and Vietnamese (`/vi/`),
linked by a single top-bar anchor. Visitors arriving at `/` from other major learner regions
(China, Taiwan/Hong Kong, Japan, Korea, Latin America, Brazil, Germany, France, Russia,
Indonesia, Azerbaijan) always see English and have no language picker. Editing layout or
shared links across 13 separate hand-maintained HTML files would also drift easily.

## Goals

- Support **13 languages** on the landing home page and `site/setup/index.html`:
  - `en` — English (`/`, `hreflang="en"` + `x-default`)
  - `vi` — Tiếng Việt (`/vi/`, `hreflang="vi"`)
  - `zh-cn` — 简体中文 (`/zh-cn/`, `hreflang="zh-Hans"`)
  - `zh-tw` — 繁體中文 (`/zh-tw/`, `hreflang="zh-Hant"`)
  - `ja` — 日本語 (`/ja/`, `hreflang="ja"`)
  - `ko` — 한국어 (`/ko/`, `hreflang="ko"`)
  - `es` — Español (`/es/`, `hreflang="es"`)
  - `pt-br` — Português (Brasil) (`/pt-br/`, `hreflang="pt-BR"`)
  - `de` — Deutsch (`/de/`, `hreflang="de"`)
  - `fr` — Français (`/fr/`, `hreflang="fr"`)
  - `ru` — Русский (`/ru/`, `hreflang="ru"`)
  - `id` — Bahasa Indonesia (`/id/`, `hreflang="id"`)
  - `az` — Azərbaycan dili (`/az/`, `hreflang="az"`)
- Add a compact, accessible `<details class="lang-picker">` switcher in the header of every
  home page and all 12 English/Vietnamese guide pages.
- Auto-switch first-time visitors landing on `/` based on `navigator.languages` (falling back
  to English when unmatched), before first paint, without affecting crawlers or overriding
  a manual choice saved in `localStorage`.
- Generate the 13 static home pages and `site/sitemap.xml` from one template and per-language
  JSON files in `tools/site_i18n/`, committing the rendered static files to `site/` so
  `.github/workflows/pages.yml` still runs with no build step.
- Localize SEO metadata (`<title>`, `<meta name="description">`, Open Graph, JSON-LD
  `MobileApplication` + `FAQPage`) and update `site/llms.txt` for all 13 languages.

## Non-goals

- Translating the 6 guide/comparison pages beyond English and Vietnamese (their header picker
  switches between `en` and `vi` for that guide and links the other 11 languages to their
  localized home pages).
- Translating `site/privacy/index.html`.
- Any Android app, browser extension, or GitHub Actions workflow change, or any external GeoIP
  request.

## User-visible behavior

- **First visit to `/`:** If the visitor has no saved site language (`localStorage` key
  `dualsub-site-lang`), is not a crawler/bot, and did not arrive from another page on this
  site, an inline `<head>` script matches `navigator.languages` against the 13 languages in
  preference order (e.g. `zh-CN` / `zh-Hans` → `/zh-cn/`, `zh-TW` / `zh-HK` / `zh-MO` /
  `zh-Hant` → `/zh-tw/`, `ja` → `/ja/`, `pt` → `/pt-br/`, legacy `in` → `/id/`). If the
  first match is English or no supported language matches, the page stays on English.
  Redirects use `location.replace(...)` so Back does not trap the user.
- **Language button:** Every landing and guide page shows a compact globe + current language
  button in the header (`<details class="lang-picker">`). Opening it lists all 13 languages
  in their own native names with real `<a href="..." hreflang="...">` links (works with JS
  off). With JS on, `site.js` closes the menu on outside click or `Escape` and records the
  chosen language in `localStorage` so manual choices (including switching back to English)
  stick across visits.
- **Shared setup page (`site/setup/index.html`):** Displays in the visitor's saved site
  language or browser language across all 13 languages, defaulting to English, with a compact
  language picker.

## Technical constraints / invariants

- `site/` remains plain committed static HTML/CSS/JS with no build step in
  `.github/workflows/pages.yml`.
- Preserve `site/googlea6eec9334d18b877.html`, `site/39fe23bc9d21e76045b16197ed851bdd.txt`,
  `site/privacy/index.html`, and `site/setup/index.html` (`noindex`, excluded from sitemap).
- Keep all checks in `tools/tests/test_site.py` and `tools/tests/test_indexnow.py` passing
  and extended to cover all 13 home pages, generator up-to-date verification, reciprocal
  `hreflang` sets, `sitemap.xml` parity, structured data matching visible FAQ, and the 102
  translation languages list matching `TranslationLanguages.kt`.
- Keep claims accurate (Google Translate online default, 102 translation languages / 59
  offline via ML Kit, SHA-256 signing fingerprint, closed test on Google Play, no ratings
  or download counts in JSON-LD).

## Proposed approach / plan

1. Add `tools/site_i18n/<lang>.json` for all 13 languages and `tools/build_site.py` (with a
   `--check` mode for CI/tests) that renders all 13 home pages (`site/index.html` and
   `site/<lang>/index.html`) and `site/sitemap.xml` from one clean template.
2. Add the inline pre-paint auto-redirect script to the generated English `site/index.html`
   and extract/test its language-matching logic.
3. Style `.lang-picker` in `site/styles.css` (desktop + mobile) and add outside-click,
   Escape-key, and `localStorage` persistence in `site/site.js`.
4. Update the 12 existing English/Vietnamese guide HTML pages to use the same
   `<details class="lang-picker">` header switcher and include `site.js`.
5. Localize `site/setup/index.html` for all 13 languages.
6. Update `site/llms.txt`, `docs/project/tech-stack.md`, and
   `docs/promotion/discoverability.md`.
7. Expand `tools/tests/test_site.py` (and `test_indexnow.py` if helpful) to verify all 25
   indexed pages (13 home + 12 guide), `--check` generator freshness, language switcher links,
   and auto-redirect behavior; visually inspect rendered pages in a headless browser at
   390 px and 1280 px.

## Acceptance criteria

- [x] All 13 home pages (`site/index.html` and `site/{vi,zh-cn,zh-tw,ja,ko,es,pt-br,de,fr,ru,id,az}/index.html`) exist with localized titles (10–65 chars), descriptions (70–160 chars), canonical URLs, `og:locale`, reciprocal `hreflang` links for all 13 languages + `x-default`, `MobileApplication` + `FAQPage` JSON-LD matching visible FAQs, and working local links.
- [x] `site/sitemap.xml` lists all 25 indexed URLs (13 home pages + 12 en/vi guide pages) with matching `xhtml:link` alternates, and `tools/indexnow.py --all` outputs all 25 URLs plus `llms.txt`.
- [x] Every home page and all 12 guide pages include `<details class="lang-picker">` with links to all 13 languages, and clicking a choice saves `dualsub-site-lang` in `localStorage`.
- [x] Visiting `/` with no saved preference auto-redirects to the matching language (e.g. `zh-CN` → `/zh-cn/`, `zh-TW` → `/zh-tw/`, `ja` → `/ja/`, `ru` → `/ru/`), stays on `/` for English or unsupported languages, never redirects crawlers or after the user manually chooses English, and works on `site/setup/index.html` across all 13 languages.
- [x] `python3 tools/build_site.py --check` and `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` pass.
- [x] Rendered pages checked in headless browser at 390 px and 1280 px have no horizontal overflow and a clean, readable language picker.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes (including generator freshness, all 25 pages, `hreflang`, sitemap, JSON-LD, links, IndexNow) | Local and PR CI |
| Browser / rendering | Serve assembled `_site` locally under `/dual-sub-replay/`; verify 390 px and 1280 px layout, `.lang-picker` open/close, `localStorage` persistence, and auto-redirect with `zh-CN`, `zh-TW`, `en-US`, and unsupported (`sw`) locales | Local (headless Chrome via Playwright) |
| Android lint/build & device tests | App unchanged; existing PR CI still runs on PR | PR CI |
| Physical-device / live YouTube | Not applicable — static website and tools only | N/A |
| Live GitHub Pages deploy & IndexNow | Runs automatically after owner merges to `main` | Post-merge |

## Risks / edge cases

- **CJK title/description length:** All CJK titles and descriptions were crafted naturally within 10–65 and 70–160 characters respectively, so one consistent metadata check applies to every language.
- **Auto-redirect loop or crawler interference:** Guarded by `localStorage`, `sessionStorage`, same-site `document.referrer` check, `navigator.webdriver` / crawler UA check, and `location.replace()`.
- **Maintenance drift:** Prevented by generating all 13 home pages, guide language pickers, and `sitemap.xml` via `tools/build_site.py` and asserting freshness in `tools/tests/test_site.py`.

## Release intent

`release:skip` — standing owner decision (2026-10-28): no shipped APK file changes (only
`site/`, `tools/`, and `docs/`). No Android release will be published on merge.

## Implementation result

Implemented as planned:

- Added `tools/site_i18n/{en,vi,zh-cn,zh-tw,ja,ko,es,pt-br,de,fr,ru,id,az}.json` and
  `tools/build_site.py` (`--check` supported), generating all 13 home pages, updating the
  12 `en`/`vi` guide pages with the shared `<details class="lang-picker">` + `site.js`,
  and generating `site/sitemap.xml` (25 indexed URLs with `xhtml:link` alternates).
- Added the pre-paint `<head>` auto-redirect script to `site/index.html` using
  `navigator.languages`, preserving English default, skipping crawlers and same-site
  referrers, and respecting saved `dualsub-site-lang` choices.
- Styled `details.lang-picker` (with inline SVG globe/chevron icons, compact narrow-phone
  labels at `<= 520px`, and full 13-language dropdown height) in `site/styles.css` and
  added outside-click, `Escape`, and storage persistence in `site/site.js`.
- Localized `site/setup/index.html` for all 13 languages with auto-detection and a live
  language selector.
- Updated `site/llms.txt`, `docs/project/tech-stack.md`,
  `docs/promotion/discoverability.md`, and `tools/tests/test_site.py`.

## Validation result

- `python3 tools/build_site.py --check`: **Passed** (0 stale files across 26 generated outputs).
- `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v`: **Passed** (116 tests OK,
  including all 12 `test_site.py` checks across 25 indexed pages + `setup/`).
- `python3 tools/indexnow.py --all`: **Passed** (prints all 25 sitemap URLs + `llms.txt`).
- Headless Chrome / Playwright against locally assembled `_site` under `/dual-sub-replay/`:
  - **Passed**: All 13 home pages + 2 guide pages at 390 px and 1280 px have 0 px horizontal
    overflow, single-row header (`<= 80px`), 13 picker links, and working open/Escape/outside-click.
  - **Passed**: All 18 auto-redirect checks (`zh-CN`, `zh-Hans-SG`, `zh-TW`, `zh-HK`,
    `zh-Hant-US`, `ja-JP`, `ko-KR`, `es-MX`, `pt-PT`, `de-AT`, `fr-CA`, `ru-RU`, `in-ID`,
    `az-AZ`, English priority `['en-US', 'zh-CN']`, unsupported `['sw-KE']`, saved `'en'`
    override, and `Googlebot` UA).
  - **Passed**: Manual switch from `/zh-cn/` back to English persists in `localStorage` and
    stays on `/` across reloads.
  - **Passed**: `setup/#1.abcdefgh1234` localizes across `zh-CN`, `ja-JP`, `sw-KE` (English
    fallback), and switches live via `#lang-select`.
  - Visual screenshots at 1280 px and 390 px inspected by eye.
- Live GitHub Pages deploy and IndexNow submission: **Not run** (runs on `main` after owner
  merge).

