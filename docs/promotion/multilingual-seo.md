# Multilingual SEO Architecture & Operations

Guide for maintaining and expanding DualSub Replay's multilingual landing pages and SEO guides on GitHub Pages (`https://hoangkien1703.github.io/dual-sub-replay/`).

## Architecture

- **Homepages (13 languages):** `tools/site_i18n/<lang>.json` → rendered by `tools/build_site.py` to `site/<lang>/index.html` (English at `site/index.html`).
- **Existing English & Vietnamese guides (9 slugs):** Kept in `site/<slug>/index.html` and `site/vi/<slug>/index.html`. `tools/build_site.py` updates only their `<!-- lang-picker -->` switcher, reciprocal `<link rel="alternate" hreflang="...">` cluster, and `og:locale:alternate` tags—never altering visible EN/VI prose.
- **Scalable localized guides (up to 9 × 6 = 54 expansion pages):** Stored as JSON in `tools/site_guides/<slug>/<lang>.json` (`status`: `"published"` or `"draft"`). `tools/build_site.py` renders full static HTML with:
  - Self-referencing canonical URLs (trailing slash enforced).
  - Complete reciprocal `hreflang` clusters + `x-default`.
  - Localized `title`, `meta description`, `html lang`, Open Graph, Twitter Card, and `og:locale:alternate`.
  - Structured data JSON-LD: `MobileApplication` (no fabricated ratings/reviews), `Article`, `BreadcrumbList`, and `FAQPage` (matching visible FAQ text verbatim). Note that Google restricts `FAQPage` rich results to government/health sites; it is included for semantic consistency, not rich-result promises.
  - Localized header language switcher that preserves the current article across translated languages and falls back to localized homepages otherwise.
  - Internal links in footers pointing to localized guides where available and labeled `(EN)` otherwise.
- **Automated validation:** `tools/seo_check.py` verifies duplicate titles/descriptions, trailing-slash canonicals, reciprocal `hreflang` matching `sitemap.xml`, JSON-LD validity, zero accidental `noindex`, internal links, and `source_sha256` staleness. Not in CI yet (a `seo-check.yml` workflow is the owner's call); run it by hand. `tools/tests/test_site.py`, including the generated-files check, already runs in Android CI's `checks-and-tests` job.

## Common Workflows

### Regenerate and validate
```bash
python3 tools/build_site.py          # Generate homepages, localized guides, pickers, sitemap.xml
python3 tools/build_site.py --check  # Fail if committed HTML/sitemap is out of date
python3 tools/build_site.py --status # Report translation coverage (X/54) & outdated hashes
python3 tools/seo_check.py           # Run full SEO regression validator
python3 -m unittest discover -s tools/tests -p 'test_site.py' -v
python3 -m unittest discover -s tools/tests -p 'test_indexnow.py' -v
```

### Add a new localized guide (from the 45 remaining slots)
1. Copy an existing JSON file from `tools/site_guides/<slug>/es.json` to `tools/site_guides/<slug>/<lang>.json`.
2. Set `"lang"`, `"status": "draft"` while reviewing, and record `"source_sha256"` (the 16-char SHA-256 prefix of `<main>...</main>` in `site/<slug>/index.html`).
3. Localize natively (keywords, examples, headings, FAQs, buttons, image `alt` text, and footer labels) instead of literal translation. Keep `title` 10–65 chars and `description` 70–160 chars.
   Facts stay the English page's facts: don't add prices, competitor claims or a newer "last checked" date that the English page doesn't have, unless a person checked the source. Keep the English page's check date.
4. Once reviewed, change `"status": "published"`.
5. Update `tools/site_i18n/<lang>.json` footer guide entry to remove `../` and `(EN)` for that slug.
6. Add the URL to `site/llms.txt` (optional, experimental).
7. Run `python3 tools/build_site.py && python3 tools/seo_check.py` and the unit tests.

### Update outdated translations
When English `<main>...</main>` content changes in `site/<slug>/index.html`, `python3 tools/build_site.py --status` and `tools/seo_check.py` flag affected translations. Update the JSON copy to match, update `source_sha256` and `date_modified`, and regenerate.

### Add a brand-new language or article
- **New language:** Add a `SiteLanguage` entry to `HOME_LANGUAGES` in `tools/build_site.py`, add `tools/site_i18n/<lang>.json`, add labels to `PICKER_LABELS`, and add it to `site/llms.txt` and `TARGET_EXPANSION_LANGS` if expanding guides.
- **New article:** Create `site/<new-slug>/index.html` and `site/vi/<new-slug>/index.html`, add `<new-slug>/` to `GUIDE_SLUGS` in `tools/build_site.py`, link it in `tools/site_i18n/*.json` footers, and optionally add translations in `tools/site_guides/<new-slug>/`.

## Search Console, Bing Webmaster Tools & GitHub Pages Notes

- **Google Search Console (URL-prefix property):** Already verified via HTML file `site/googlea6eec9334d18b877.html` (and `.github/workflows/pages.yml` supports `GOOGLE_SITE_VERIFICATION` meta tag as well). Do **not** delete `googlea6eec9334d18b877.html`. Submit `https://hoangkien1703.github.io/dual-sub-replay/sitemap.xml`. Monitor the Performance report by country, query, CTR, and Search AI features reporting (launched Dec 2026).
- **Bing Webmaster Tools (feeds Bing & Copilot):** Sign in at `https://www.bing.com/webmasters` → **Import from Google Search Console** (optionally add a backup `msvalidate.01` meta tag). IndexNow is already automated via `tools/indexnow.py` and `.github/workflows/pages.yml` using `site/39fe23bc9d21e76045b16197ed851bdd.txt`.
- **GitHub Pages `robots.txt` limitation:** Under RFC 9309, crawlers only read `robots.txt` from the host root (`https://hoangkien1703.github.io/robots.txt`). A file at `/dual-sub-replay/robots.txt` is ignored. To serve a valid `robots.txt`, place it in the user-site repository (`hoangkien1703.github.io`).
- **`llms.txt` status:** Kept updated in `site/llms.txt`, but treated as experimental. Google officially confirmed in May 2026 that Search and AI Overviews do not use `llms.txt`; prioritize crawlable HTML, accurate comparisons, clean structured data, and authoritative backlinks.

## Expansion Priority Roadmap (Remaining 45/54 Pages)

Current status: **9/54 published** (`language-reactor-alternative`, `dual-subtitles-youtube-android`, and `best-android-apps-learn-languages-youtube` in `pt-BR`, `id`, and `es`).

Recommended next waves based on November 2026 StatCounter mobile OS shares and market fit:
1. **Wave 2 — Remaining 6 guides in `pt-BR`, `id`, `es` (18 pages):** `learn-english`, `learn-japanese`, `learn-spanish`, `learn-chinese`, `learn-german`, `learn-with-songs`.
2. **Wave 3 — Korean (`ko`, 9 pages):** 55.44% Android share (Nov 2026), open YouTube access, strong mobile English/Japanese study culture (`유튜브 이중자막 안드로이드 앱`, `Language Reactor 대안 안드로이드 무료`, `유튜브 쉐도잉 앱 무료`).
3. **Wave 4 — Japanese (`ja`, 9 pages):** 39.72% Android share (Nov 2026), strong paid shadowing culture (`YouTube 二重字幕 Android`, `Language Reactor 代わり Android 無料`, `YouTube シャドーイング アプリ 無料`).
4. **Wave 5 — Simplified Chinese (`zh-CN`, 9 pages):** 70.06% Android share (Nov 2026), focused on overseas/diaspora Mandarin learners (`YouTube 双语字幕 安卓 App`, `Language Reactor 替代 安卓 免费`).
