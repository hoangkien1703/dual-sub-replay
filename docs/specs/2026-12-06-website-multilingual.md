# Multilingual website (13 languages), language picker, and language suggestion bar

## Status

Validated (locally; PR #321 CI verification pending on latest commit). On 2026-12-06 the
owner requested expanding the website beyond English and Vietnamese with a language
switcher and browser-language detection (English default), approved all 13 languages
(the app's 9 interface languages plus Traditional Chinese, German, French, and Russian),
and during PR #321 review approved replacing the initial auto-redirect with a compact
dismissible suggestion bar on `/` per Google's multilingual guidelines.

Builds on [discoverability landing site](archive/2026-09-26-discoverability-landing-site.md) and
[website guide pages](archive/2026-10-17-website-guide-pages.md).

## Context / problem

The GitHub Pages site (`site/`) previously offered only English (`/`) and Vietnamese
(`/vi/`), linked by a single top-bar anchor. Visitors arriving at `/` from other major
learner regions (China, Taiwan/Hong Kong, Japan, Korea, Latin America, Brazil, Germany,
France, Russia, Indonesia, Azerbaijan) had no language picker or localized landing page.
Editing layout or shared links across 13 separate hand-maintained HTML files would also
drift easily.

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
- Detect `navigator.languages` on `/` (with no automatic redirect and no bot UA sniffing)
  to show a compact dismissible suggestion bar (`#lang-bar`) at the top of `/` when a
  visitor has a matching non-English browser language and no saved preference.
- Generate the 13 static home pages, guide language pickers, and `site/sitemap.xml` from
  one template and per-language JSON files in `tools/site_i18n/`, committing the rendered
  static files to `site/` so `.github/workflows/pages.yml` still runs with no build step.
- Localize SEO metadata (`<title>`, `<meta name="description">`, Open Graph, JSON-LD
  `MobileApplication` + `FAQPage`) and update `site/llms.txt` for all 13 languages.

## Non-goals

- Translating the 6 guide/comparison pages beyond English and Vietnamese (their header picker
  switches between `en` and `vi` for that guide and links the other 11 languages to their
  localized home pages).
- Translating `site/privacy/index.html`.
- Automatic URL redirects or external GeoIP requests.
- Any Android app, browser extension, or GitHub Actions workflow change.

## User-visible behavior

- **First visit to `/`:** Never redirects automatically (search engines route visitors
  directly via `hreflang` + `sitemap.xml`). If the visitor has no saved site language
  (`dualsub-site-lang` in `localStorage`/`sessionStorage`) and `navigator.languages` matches
  one of the 12 non-English languages (e.g. `zh-CN` / `zh-Hans` → `zh-cn/`, `zh-TW` /
  `zh-HK` / `zh-MO` / `zh-Hant` → `zh-tw/`, `ja` → `ja/`, `pt` → `pt-br/`, legacy `in` →
  `id/`), a compact bar appears above the header with a native-language link (e.g.
  `查看简体中文版 →`, `日本語で見る →`) and a close button (`✕`). Clicking the link saves the
  chosen language; clicking `✕` saves `en` so the bar does not return. English visitors and
  no-JS environments see no bar and no layout shift.
- **Language button:** Every landing and guide page shows a compact globe + current language
  button in the header (`<details class="lang-picker">`). Opening it lists all 13 languages
  in their own native names with real `<a href="..." hreflang="...">` links (works with JS
  off). With JS on, `site.js` closes the menu on outside click or `Escape` and records the
  chosen language in storage.
- **Shared setup page (`site/setup/index.html`):** Displays in the visitor's saved site
  language or browser language across all 13 languages, defaulting to English, with a compact
  language selector.

## Technical constraints / invariants

- `site/` remains plain committed static HTML/CSS/JS with no build step in
  `.github/workflows/pages.yml`.
- Preserve `site/googlea6eec9334d18b877.html`, `site/39fe23bc9d21e76045b16197ed851bdd.txt`,
  `site/privacy/index.html`, and `site/setup/index.html` (`noindex`, excluded from sitemap).
- No `location.replace` auto-redirects on any indexed page, keeping behavior identical for
  visitors and crawlers per Google's multilingual site guidance.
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
   `site/<lang>/index.html`), updates the 12 guide pickers, and generates `site/sitemap.xml`.
2. Render `#lang-bar` (`hidden` by default) on `site/index.html` and populate/dismiss it
   via `site/site.js` using static literal entries for each language.
3. Style `.lang-bar` and `details.lang-picker` in `site/styles.css` (desktop + mobile) and
   handle outside-click, Escape-key, and `localStorage` persistence in `site/site.js`.
4. Localize `site/setup/index.html` for all 13 languages using static literal `href` values.
5. Update `site/llms.txt`, `docs/project/tech-stack.md`, and
   `docs/promotion/discoverability.md`.
6. Expand `tools/tests/test_site.py` to verify all 25 indexed pages (13 home + 12 guide),
   `--check` generator freshness, language switcher links, no `location.replace`, and
   `#lang-bar` presence; visually inspect rendered pages in headless Chrome at 390 px and
   1280 px.

## Acceptance criteria

- [x] All 13 home pages (`site/index.html` and `site/{vi,zh-cn,zh-tw,ja,ko,es,pt-br,de,fr,ru,id,az}/index.html`) exist with localized titles (10–65 chars), descriptions (70–160 chars), canonical URLs, `og:locale`, reciprocal `hreflang` links for all 13 languages + `x-default`, `MobileApplication` + `FAQPage` JSON-LD matching visible FAQs, and working local links.
- [x] `site/sitemap.xml` lists all 25 indexed URLs (13 home pages + 12 en/vi guide pages) with matching `xhtml:link` alternates, and `tools/indexnow.py --all` outputs all 25 URLs plus `llms.txt`.
- [x] Every home page and all 12 guide pages include `<details class="lang-picker">` with links to all 13 languages, and clicking a choice saves `dualsub-site-lang` in storage.
- [x] `site/index.html` has no `location.replace` redirect and includes `#lang-bar` (`hidden` by default); visiting `/` with a matching non-English browser language (e.g. `zh-CN`, `zh-TW`, `ja`, `ru`) reveals the native-language link + `✕`, stays hidden for English or unsupported languages, saves the choice on link click or `✕`, and `site/setup/index.html` localizes across all 13 languages.
- [x] `python3 tools/build_site.py --check` and `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` pass.
- [x] Rendered pages (including the visible suggestion bar and open language picker) checked in headless Chrome at 390 px and 1280 px have no horizontal overflow.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passes (including generator freshness, all 25 pages, `hreflang`, sitemap, JSON-LD, links, no auto-redirect, IndexNow) | Local and PR CI |
| Browser / rendering | Serve assembled `_site` locally under `/dual-sub-replay/`; verify 390 px and 1280 px layout, `.lang-picker` open/close, `#lang-bar` visibility/click/dismiss persistence across locales, and `setup/` localization | Local (headless Chrome via Playwright) |
| Android lint/build & device tests | App unchanged; existing PR CI still runs on PR | PR CI |
| Physical-device / live YouTube | Not applicable — static website and tools only | N/A |
| Live GitHub Pages deploy & IndexNow | Runs automatically after merge to `main` | Post-merge |

## Risks / edge cases

- **CJK title/description length:** All CJK titles and descriptions were crafted naturally within 10–65 and 70–160 characters respectively, so one consistent metadata check applies to every language.
- **SEO / crawler parity:** Using a dismissible `#lang-bar` hidden by default instead of a UA-sniffed `location.replace` redirect ensures bots and people see the same page on `/`, while `hreflang` and `sitemap.xml` route search traffic directly to each language URL.
- **Maintenance drift:** Prevented by generating all 13 home pages, guide language pickers, and `sitemap.xml` via `tools/build_site.py` and asserting freshness in `tools/tests/test_site.py`.

## Release intent

`release:skip` — standing owner decision (2026-10-28): no shipped APK file changes (only
`site/`, `tools/`, and `docs/`). No Android release will be published on merge.

## Implementation result

Implemented and revised after PR #321 review:

- Added `tools/site_i18n/{en,vi,zh-cn,zh-tw,ja,ko,es,pt-br,de,fr,ru,id,az}.json` and
  `tools/build_site.py` (`--check` supported), generating all 13 home pages, updating the
  12 `en`/`vi` guide pages with the shared `<details class="lang-picker">` + `site.js`,
  and generating `site/sitemap.xml` (25 indexed URLs with `xhtml:link` alternates).
- Replaced the initial `<head>` auto-redirect script with a hidden dismissible `#lang-bar`
  at the top of `site/index.html` populated by `site/site.js` using static literal entries
  (owner-approved revision following Claude's review on PR #321).
- Styled `.lang-bar` and `details.lang-picker` (with inline SVG globe/chevron icons, compact
  narrow-phone labels at `<= 520px`, and full 13-language dropdown height) in
  `site/styles.css` and added outside-click, `Escape`, and storage persistence in
  `site/site.js`.
- Localized `site/setup/index.html` for all 13 languages with auto-detection, a live
  language selector, and static `homeHrefFor()` literals (clearing CodeQL DOM-taint check).
- Updated `site/llms.txt`, `docs/project/tech-stack.md`,
  `docs/promotion/discoverability.md`, and `tools/tests/test_site.py`.

## Validation result

- `python3 tools/build_site.py --check`: **Passed** (0 stale files across 26 generated outputs).
- `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v`: **Passed** (116 tests OK,
  including all 12 `test_site.py` checks across 25 indexed pages + `setup/`, plus asserting
  no `location.replace` and hidden `#lang-bar` on `/`).
- `python3 tools/indexnow.py --all`: **Passed** (prints all 25 sitemap URLs + `llms.txt`).
- Headless Chrome / Playwright against locally assembled `_site` under `/dual-sub-replay/`:
  - **Passed**: All 13 home pages + 2 guide pages at 390 px and 1280 px have 0 px horizontal
    overflow, single-row header (`<= 80px`), 13 picker links, and working open/Escape/outside-click.
  - **Passed**: All 17 `#lang-bar` checks (`zh-CN`, `zh-Hans-SG`, `zh-TW`, `zh-HK`,
    `zh-Hant-US`, `ja-JP`, `ko-KR`, `vi-VN`, `es-MX`, `pt-PT`, `de-AT`, `fr-CA`, `ru-RU`,
    `in-ID`, `az-AZ`, English priority `['en-US', 'zh-CN']`, and unsupported `['sw-KE']`) with
    zero redirects and 0 px horizontal overflow.
  - **Passed**: Clicking `✕` saves `dualsub-site-lang=en` and keeps `#lang-bar` hidden on
    reload; clicking the suggestion link navigates to `/zh-cn/` and saves `zh-cn`.
  - **Passed**: `setup/#1.abcdefgh1234` localizes across `zh-CN`, `ja-JP`, `sw-KE` (English
    fallback), and switches live via `#lang-select`.
  - Visual screenshots at 1280 px and 390 px (both picker and `#lang-bar`) inspected by eye.
- Live GitHub Pages deploy and IndexNow submission: **Pending** (runs on `main` after PR #321
  merge).
