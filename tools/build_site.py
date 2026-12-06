#!/usr/bin/env python3
"""
Generate the multilingual static landing pages and sitemap in site/ from tools/site_i18n/.

site/ stays plain committed HTML/CSS/JS with no GitHub Pages build step. Run this script
after editing tools/site_i18n/*.json or the shared template, and commit the generated files.
tools/tests/test_site.py checks that the committed files match this generator.

Usage:
  python3 tools/build_site.py          # write site/ home pages, guide pickers, and sitemap.xml
  python3 tools/build_site.py --check  # exit 1 if any generated file is out of date
"""

import html
import json
import re
import sys
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "site"
I18N_DIR = ROOT / "tools" / "site_i18n"
LANGUAGES_SOURCE = (
    ROOT / "app/src/main/java/com/kienhoang/dualsubreplay/translation/TranslationLanguages.kt"
)
BASE_URL = "https://hoangkien1703.github.io/dual-sub-replay/"
REPO_URL = "https://github.com/hoangkien1703/dual-sub-replay"
APK_URL = f"{REPO_URL}/releases/latest/download/DualSub-Replay.apk"
BACKUP_APK_URL = f"{BASE_URL}DualSub-Replay.apk"
RELEASES_URL = f"{REPO_URL}/releases/latest"
TESTERS_URL = f"{REPO_URL}/discussions/259"

KIEN_NOTE = (
    "the last thing AI could replace is the connection between human with human. "
    "therefore I believe that learning languages will be one of the most important "
    "and beautiful things we should do<br>— Kien"
)

GLOBE_SVG = (
    '<svg class="lang-icon" viewBox="0 0 24 24" width="16" height="16" aria-hidden="true" '
    'fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" '
    'stroke-linejoin="round"><circle cx="12" cy="12" r="9"/>'
    '<path d="M3.6 9h16.8M3.6 15h16.8M12 3a13 13 0 0 0 0 18M12 3a13 13 0 0 1 0 18"/></svg>'
)

CHEVRON_SVG = (
    '<svg class="lang-caret" viewBox="0 0 12 12" width="12" height="12" aria-hidden="true" '
    'fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" '
    'stroke-linejoin="round"><path d="M2.5 4.5 6 8l3.5-3.5"/></svg>'
)

AUTO_REDIRECT_SCRIPT = """  <script>
  (function () {
    try {
      if (localStorage.getItem('dualsub-site-lang') || sessionStorage.getItem('dualsub-site-lang')) return;
    } catch (e) {}
    if (navigator.webdriver || /bot|crawl|spider|slurp|mediapartners|facebookexternalhit|bingpreview|lighthouse|headless/i.test(navigator.userAgent || '')) return;
    try {
      var base = new URL('./', location.href).href;
      if (document.referrer && document.referrer.indexOf(base) === 0) return;
    } catch (e) {}
    var langs = navigator.languages && navigator.languages.length ? navigator.languages : [navigator.language || ''];
    var map = { vi: 'vi', ja: 'ja', ko: 'ko', es: 'es', pt: 'pt-br', de: 'de', fr: 'fr', ru: 'ru', id: 'id', 'in': 'id', az: 'az' };
    var target = '';
    for (var i = 0; i < langs.length; i++) {
      var raw = String(langs[i] || '').toLowerCase().replace(/_/g, '-');
      if (!raw) continue;
      var parts = raw.split('-');
      var primary = parts[0];
      if (primary === 'en') return;
      if (primary === 'zh') {
        var trad = parts.indexOf('hant') !== -1 || (parts.indexOf('hans') === -1 && (parts.indexOf('tw') !== -1 || parts.indexOf('hk') !== -1 || parts.indexOf('mo') !== -1));
        target = trad ? 'zh-tw' : 'zh-cn';
        break;
      }
      if (map[primary]) { target = map[primary]; break; }
    }
    if (!target) return;
    try {
      location.replace(new URL(target + '/', location.href).href + location.search + location.hash);
    } catch (e) {}
  })();
  </script>"""


@dataclass(frozen=True)
class SiteLanguage:
    code: str
    path: str          # "" for root English, "vi/", "zh-cn/", ...
    html_lang: str     # BCP-47 tag for <html lang="...">
    hreflang: str      # BCP-47 tag for hreflang
    og_locale: str     # Open Graph locale (e.g. en_US)
    native_name: str   # Full label shown inside the language menu and desktop button
    short_name: str    # Compact label shown on narrow mobile headers


HOME_LANGUAGES = (
    SiteLanguage("en", "", "en", "en", "en_US", "English", "English"),
    SiteLanguage("vi", "vi/", "vi", "vi", "vi_VN", "Tiếng Việt", "Tiếng Việt"),
    SiteLanguage("zh-cn", "zh-cn/", "zh-CN", "zh-Hans", "zh_CN", "简体中文", "简体中文"),
    SiteLanguage("zh-tw", "zh-tw/", "zh-TW", "zh-Hant", "zh_TW", "繁體中文", "繁體中文"),
    SiteLanguage("ja", "ja/", "ja", "ja", "ja_JP", "日本語", "日本語"),
    SiteLanguage("ko", "ko/", "ko", "ko", "ko_KR", "한국어", "한국어"),
    SiteLanguage("es", "es/", "es", "es", "es_ES", "Español", "Español"),
    SiteLanguage("pt-br", "pt-br/", "pt-BR", "pt-BR", "pt_BR", "Português (Brasil)", "Português"),
    SiteLanguage("de", "de/", "de", "de", "de_DE", "Deutsch", "Deutsch"),
    SiteLanguage("fr", "fr/", "fr", "fr", "fr_FR", "Français", "Français"),
    SiteLanguage("ru", "ru/", "ru", "ru", "ru_RU", "Русский", "Русский"),
    SiteLanguage("id", "id/", "id", "id", "id_ID", "Bahasa Indonesia", "Indonesia"),
    SiteLanguage("az", "az/", "az", "az", "az_AZ", "Azərbaycan dili", "Azərbaycan"),
)

LANGUAGE_BY_CODE = {lang.code: lang for lang in HOME_LANGUAGES}

GUIDE_SLUGS = (
    "learn-english/",
    "learn-german/",
    "learn-japanese/",
    "dual-subtitles-youtube-android/",
    "language-reactor-alternative/",
    "best-android-apps-learn-languages-youtube/",
)

GUIDE_PICKER_START = "<!-- lang-picker:start -->"
GUIDE_PICKER_END = "<!-- lang-picker:end -->"


def esc(text):
    return html.escape(str(text), quote=False).replace('"', "&quot;")


def app_translation_languages():
    source = LANGUAGES_SOURCE.read_text(encoding="utf-8")
    return re.findall(r'TranslationLanguageOption\("[^"]+", "([^"]+)"', source)


def home_href(from_lang, to_lang):
    if from_lang.code == to_lang.code:
        return "./"
    if not from_lang.path:
        return to_lang.path
    if not to_lang.path:
        return "../"
    return "../" + to_lang.path


def render_home_picker(current, picker_label, indent="      "):
    lines = [
        f'{indent}<details class="lang-picker">',
        f'{indent}  <summary aria-label="{esc(picker_label)}">{GLOBE_SVG}'
        f'<span class="lang-name-full">{esc(current.native_name)}</span>'
        f'<span class="lang-name-short" aria-hidden="true">{esc(current.short_name)}</span>'
        f'{CHEVRON_SVG}</summary>',
        f'{indent}  <ul class="lang-menu">',
    ]
    for option in HOME_LANGUAGES:
        href = home_href(current, option)
        cur = ' aria-current="page"' if option.code == current.code else ""
        lines.append(
            f'{indent}    <li><a href="{href}" hreflang="{option.hreflang}" '
            f'lang="{option.html_lang}" data-site-lang="{option.code}"{cur}>'
            f'{esc(option.native_name)}</a></li>'
        )
    lines.append(f"{indent}  </ul>")
    lines.append(f"{indent}</details>")
    return "\n".join(lines)


def render_guide_picker(guide_lang_code, slug, indent="      "):
    """Language switcher for English/Vietnamese guide pages.

    English and Vietnamese link to the matching translation of this guide; the other
    languages link to their localized home pages under a short separator.
    """
    current = LANGUAGE_BY_CODE[guide_lang_code]
    root = "../../" if guide_lang_code == "vi" else "../"
    picker_label = "Ngôn ngữ" if guide_lang_code == "vi" else "Language"
    sep_label = "Trang chủ" if guide_lang_code == "vi" else "Home page"
    en_href = "./" if guide_lang_code == "en" else root + slug
    vi_href = "./" if guide_lang_code == "vi" else root + "vi/" + slug

    lines = [
        f"{indent}{GUIDE_PICKER_START}",
        f'{indent}<details class="lang-picker">',
        f'{indent}  <summary aria-label="{esc(picker_label)}">{GLOBE_SVG}'
        f'<span class="lang-name-full">{esc(current.native_name)}</span>'
        f'<span class="lang-name-short" aria-hidden="true">{esc(current.short_name)}</span>'
        f'{CHEVRON_SVG}</summary>',
        f'{indent}  <ul class="lang-menu">',
    ]
    for code, href in (("en", en_href), ("vi", vi_href)):
        opt = LANGUAGE_BY_CODE[code]
        cur = ' aria-current="page"' if code == guide_lang_code else ""
        lines.append(
            f'{indent}    <li><a href="{href}" hreflang="{opt.hreflang}" '
            f'lang="{opt.html_lang}" data-site-lang="{opt.code}"{cur}>'
            f'{esc(opt.native_name)}</a></li>'
        )
    lines.append(f'{indent}    <li class="lang-sep" role="separator">{esc(sep_label)}</li>')
    for opt in HOME_LANGUAGES:
        if opt.code in ("en", "vi"):
            continue
        lines.append(
            f'{indent}    <li><a href="{root}{opt.path}" hreflang="{opt.hreflang}" '
            f'lang="{opt.html_lang}" data-site-lang="{opt.code}">'
            f'{esc(opt.native_name)}</a></li>'
        )
    lines.append(f"{indent}  </ul>")
    lines.append(f"{indent}</details>")
    lines.append(f"{indent}{GUIDE_PICKER_END}")
    return "\n".join(lines)


def json_ld_block(obj):
    raw = json.dumps(obj, ensure_ascii=False, indent=2)
    indented = "\n".join("  " + line for line in raw.splitlines())
    return f'  <script type="application/ld+json">\n{indented}\n  </script>'


def render_home(lang, data, translation_languages):
    url = BASE_URL + lang.path
    root = "" if not lang.path else "../"
    ids = data.get("section_ids") or {}
    features_id = ids.get("features", "features")
    how_id = ids.get("how", "how")
    faq_id = ids.get("faq", "faq")
    download_id = ids.get("download", "download")

    hreflangs = [
        f'  <link rel="alternate" hreflang="{opt.hreflang}" href="{BASE_URL}{opt.path}">'
        for opt in HOME_LANGUAGES
    ]
    hreflangs.append(f'  <link rel="alternate" hreflang="x-default" href="{BASE_URL}">')

    og_alternates = [
        f'  <meta property="og:locale:alternate" content="{opt.og_locale}">'
        for opt in HOME_LANGUAGES
        if opt.code != lang.code
    ]

    app_ld = {
        "@context": "https://schema.org",
        "@type": "MobileApplication",
        "name": "DualSub Replay",
        "alternateName": "Dual Sub Replay",
        "description": data["app_description"],
        "url": url,
        "applicationCategory": "EducationalApplication",
        "operatingSystem": data["operating_system"],
        "downloadUrl": APK_URL,
        "installUrl": RELEASES_URL,
        "screenshot": f"{BASE_URL}images/dualsub-replay-full-hd.jpg",
        "image": f"{BASE_URL}images/dualsub-replay-social-preview.png",
        "isAccessibleForFree": True,
        "offers": {
            "@type": "Offer",
            "price": "0",
            "priceCurrency": data["price_currency"],
        },
        "license": f"{REPO_URL}/blob/main/LICENSE",
        "codeRepository": REPO_URL,
        "inLanguage": [opt.hreflang for opt in HOME_LANGUAGES] if lang.code == "en" else lang.hreflang,
        "author": {"@type": "Person", "name": "Kien Hoang", "url": "https://github.com/hoangkien1703"},
        "sameAs": [REPO_URL],
    }

    faq_ld = {
        "@context": "https://schema.org",
        "@type": "FAQPage",
        "mainEntity": [
            {
                "@type": "Question",
                "name": item["q"],
                "acceptedAnswer": {"@type": "Answer", "text": item["a"]},
            }
            for item in data["faq"]["items"]
        ],
    }

    hero = data["hero"]
    tester = data["tester"]
    features = data["features"]
    how = data["how"]
    tv = data["android_tv"]
    faq = data["faq"]
    dl = data["download"]
    footer = data["footer"]

    tour_html = []
    for row in features["tour"]:
        ticks = "\n".join(f"                <li>{esc(t)}</li>" for t in row["ticks"])
        tour_html.append(
            f"""          <article class="tour-row reveal">
            <img class="tour-shot" src="{root}images/{row['image']}" width="560" height="1238" loading="lazy" alt="{esc(row['alt'])}">
            <div>
              <h3>{esc(row['title'])}</h3>
              <p>{esc(row['body'])}</p>
              <ul class="ticks">
{ticks}
              </ul>
            </div>
          </article>"""
        )

    cards_html = []
    for card in features["cards"]:
        cards_html.append(
            f"""          <div class="card reveal">
            <h3>{esc(card['title'])}</h3>
            <p>{esc(card['body'])}</p>
          </div>"""
        )

    steps_lines = [
        f'          <li>{esc(how["steps_first_before"])}<a href="{APK_URL}">DualSub-Replay.apk</a>{esc(how["steps_first_after"])}</li>'
    ]
    for step in how["steps_rest"]:
        steps_lines.append(f"          <li>{esc(step)}</li>")

    landscape_block = ""
    if how.get("shot_alt"):
        landscape_block = (
            f'\n        <img class="shot reveal" src="{root}images/dualsub-replay-landscape.webp" '
            f'width="1054" height="502" loading="lazy" alt="{esc(how["shot_alt"])}">'
        )

    languages_section = ""
    if data.get("languages_section"):
        lang_sec = data["languages_section"]
        lang_items = "\n".join(f"          <li>{esc(name)}</li>" for name in translation_languages)
        languages_section = f"""
    <section id="languages">
      <div class="wrap">
        <h2>{esc(lang_sec['title'])}</h2>
        <p>{esc(lang_sec['intro']).replace('{count}', str(len(translation_languages)))}</p>
        <ul class="langs">
{lang_items}
        </ul>
      </div>
    </section>
"""

    faq_intro_block = ""
    if faq.get("intro_html"):
        faq_intro_block = f"\n        <p>{faq['intro_html']}</p>"

    faq_items_html = "\n".join(
        f"""        <details>
          <summary>{esc(item['q'])}</summary>
          <p>{esc(item['a'])}</p>
        </details>"""
        for item in faq["items"]
    )

    release_notes_btn = ""
    if dl.get("cta_release_notes"):
        release_notes_btn = f'\n          <a class="button" href="{RELEASES_URL}">{esc(dl["cta_release_notes"])}</a>'

    guide_prefix = footer.get("guides_prefix", "")
    guides_links = " · ".join(
        f'<a href="{guide_prefix}{g["slug"]}">{esc(g["label"])}</a>'
        for g in footer["guides"]
    )

    kien_lang_attr = "" if lang.code == "en" else ' lang="en"'
    redirect_block = f"\n{AUTO_REDIRECT_SCRIPT}" if lang.code == "en" else ""
    picker_html = render_home_picker(lang, data["lang_picker_label"])

    return f"""<!doctype html>
<html lang="{lang.html_lang}">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>{esc(data['title'])}</title>
  <meta name="description" content="{esc(data['description'])}">
  <link rel="canonical" href="{url}">
{chr(10).join(hreflangs)}
  <link rel="icon" href="{root}favicon.svg" type="image/svg+xml">
  <link rel="stylesheet" href="{root}styles.css">
  <script>document.documentElement.classList.add('js')</script>{redirect_block}
  <meta name="theme-color" content="#0b1c20">
  <meta property="og:type" content="website">
  <meta property="og:site_name" content="DualSub Replay">
  <meta property="og:title" content="{esc(data['og_title'])}">
  <meta property="og:description" content="{esc(data['og_description'])}">
  <meta property="og:url" content="{url}">
  <meta property="og:image" content="{BASE_URL}images/dualsub-replay-social-preview.png">
  <meta property="og:image:width" content="1280">
  <meta property="og:image:height" content="640">
  <meta property="og:image:alt" content="{esc(data['og_image_alt'])}">
  <meta property="og:locale" content="{lang.og_locale}">
{chr(10).join(og_alternates)}
  <meta name="twitter:card" content="summary_large_image">
{json_ld_block(app_ld)}
{json_ld_block(faq_ld)}
</head>
<body>
  <header class="wrap topbar">
    <a class="brand" href="./"><img src="{root}favicon.svg" alt="" width="32" height="32">DualSub Replay</a>
    <nav aria-label="{esc(data['nav_label'])}">
      <a class="optional" href="#{features_id}">{esc(data['nav_features'])}</a>
      <a class="optional" href="#{faq_id}">{esc(data['nav_faq'])}</a>
{picker_html}
      <a href="{REPO_URL}">GitHub</a>
    </nav>
  </header>

  <main>
    <div class="wrap hero">
      <div class="hero-text">
        <a class="pill" href="{TESTERS_URL}"><span class="pill-dot" aria-hidden="true"></span>{esc(hero['pill'])}</a>
        <h1>{esc(hero['h1_before'])}<span>{esc(hero['h1_accent'])}</span></h1>
        <p class="lead">{esc(hero['lead_before'])}<mark class="hl">{esc(hero['lead_hl'])}</mark>{esc(hero['lead_after'])}</p>
        <div class="cta">
          <a class="button primary" href="{APK_URL}">{esc(hero['cta_download'])}</a>
          <a class="button" href="{REPO_URL}">{esc(hero['cta_star'])}</a>
        </div>
        <p class="fineprint" data-download-backup hidden>{esc(hero['backup_before'])}<a href="{BACKUP_APK_URL}">{esc(hero['backup_link'])}</a>{esc(hero['backup_after'])}</p>
        <p class="fineprint"><strong data-download-count data-suffix="{esc(hero['download_suffix'])}" hidden></strong>{esc(hero['fineprint'])}</p>
      </div>
      <div class="phones">
        <img class="phone" src="{root}images/dualsub-replay-japanese-english.webp" width="560" height="1196" alt="{esc(hero['phone_alts'][0])}">
        <img class="phone" src="{root}images/dualsub-replay-english-vietnamese.webp" width="560" height="1196" alt="{esc(hero['phone_alts'][1])}">
      </div>
    </div>

    <div class="wrap">
      <aside class="tester reveal" aria-labelledby="tester-title">
        <div>
          <h2 id="tester-title">{esc(tester['title'])}</h2>
          <p>{esc(tester['body'])}</p>
          <div class="tester-meter" data-testers data-testers-src="{root}testers.json" data-label="{esc(tester['label'])}" hidden>
            <div class="bar" role="presentation"><span></span></div>
            <p class="fineprint"></p>
          </div>
        </div>
        <a class="button primary" href="{TESTERS_URL}">{esc(tester['cta'])}</a>
      </aside>
    </div>

    <section id="{features_id}">
      <div class="wrap">
        <h2 class="reveal">{esc(features['title'])}</h2>
        <p class="reveal">{esc(features['intro'])}</p>

        <div class="tour">
{chr(10).join(tour_html)}
        </div>

        <h3 class="more-title reveal">{esc(features['more_title'])}</h3>
        <div class="grid">
{chr(10).join(cards_html)}
        </div>
        <img class="shot reveal" src="{root}images/dualsub-replay-full-hd.jpg" width="1920" height="1080" loading="lazy" alt="{esc(features['shot_alt'])}">
      </div>
    </section>

    <section id="{how_id}">
      <div class="wrap">
        <h2>{esc(how['title'])}</h2>
        <ol class="steps">
{chr(10).join(steps_lines)}
        </ol>{landscape_block}
      </div>
    </section>

    <section id="android-tv">
      <div class="wrap">
        <h2>{esc(tv['title'])}</h2>
        <p>{esc(tv['body'])}</p>
        <img class="shot reveal" src="{root}images/dualsub-replay-android-tv.webp" width="1193" height="663" loading="lazy" alt="{esc(tv['shot_alt'])}">
      </div>
    </section>
{languages_section}
    <section id="{faq_id}">
      <div class="wrap">
        <h2>{esc(faq['title'])}</h2>{faq_intro_block}
{faq_items_html}
      </div>
    </section>

    <section id="{download_id}">
      <div class="wrap">
        <h2>{esc(dl['title'])}</h2>
        <p>{esc(dl['body'])}</p>
        <div class="cta">
          <a class="button primary" href="{APK_URL}">{esc(hero['cta_download'])}</a>
          <a class="button" href="{REPO_URL}">{esc(hero['cta_star'])}</a>{release_notes_btn}
        </div>
        <p class="fineprint" data-download-backup hidden>{esc(hero['backup_before'])}<a href="{BACKUP_APK_URL}">{esc(hero['backup_link'])}</a>{esc(hero['backup_after'])}</p>
      </div>
    </section>
  </main>

  <footer>
    <div class="wrap">
      <p>{esc(footer['guides_label'])}{guides_links}</p>
      <p>{esc(footer['license_before'])}<a href="{REPO_URL}#license-reuse-and-the-name">{esc(footer['license_link'])}</a>{esc(footer['license_after'])}<a href="{REPO_URL}/blob/main/PRIVACY.md">{esc(footer['privacy_label'])}</a> · <a href="{REPO_URL}/issues">{esc(footer['report_label'])}</a></p>
      <p>{esc(footer['disclaimer'])}</p>
      <p class="kien-note"{kien_lang_attr}>{KIEN_NOTE}</p>
    </div>
  </footer>
  <script src="{root}downloads.js" defer></script>
  <script src="{root}site.js" defer></script>
</body>
</html>
"""


def render_sitemap():
    lines = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">',
    ]
    home_links = [
        f'    <xhtml:link rel="alternate" hreflang="{opt.hreflang}" href="{BASE_URL}{opt.path}"/>'
        for opt in HOME_LANGUAGES
    ] + [f'    <xhtml:link rel="alternate" hreflang="x-default" href="{BASE_URL}"/>']
    for lang in HOME_LANGUAGES:
        lines.append("  <url>")
        lines.append(f"    <loc>{BASE_URL}{lang.path}</loc>")
        lines.extend(home_links)
        lines.append("  </url>")

    for slug in GUIDE_SLUGS:
        en_url = BASE_URL + slug
        vi_url = BASE_URL + "vi/" + slug
        guide_links = [
            f'    <xhtml:link rel="alternate" hreflang="en" href="{en_url}"/>',
            f'    <xhtml:link rel="alternate" hreflang="vi" href="{vi_url}"/>',
            f'    <xhtml:link rel="alternate" hreflang="x-default" href="{en_url}"/>',
        ]
        for loc in (en_url, vi_url):
            lines.append("  <url>")
            lines.append(f"    <loc>{loc}</loc>")
            lines.extend(guide_links)
            lines.append("  </url>")

    lines.append("</urlset>")
    return "\n".join(lines) + "\n"


def update_guide_picker_html(existing_html, guide_lang_code, slug):
    picker = render_guide_picker(guide_lang_code, slug)
    marker_re = re.compile(
        r"[ \t]*" + re.escape(GUIDE_PICKER_START) + r"[\s\S]*?" + re.escape(GUIDE_PICKER_END)
    )
    if marker_re.search(existing_html):
        updated = marker_re.sub(picker, existing_html, count=1)
    else:
        # First-time migration from the single <a href="..." hreflang="vi|en" lang="..."> link.
        single_link_re = re.compile(
            r'[ \t]*<a href="[^"]+" hreflang="(?:en|vi)" lang="(?:en|vi)">[^<]+</a>'
        )
        updated, count = single_link_re.subn(picker, existing_html, count=1)
        if count != 1:
            raise ValueError(f"Could not locate language switcher slot in guide {guide_lang_code}/{slug}")
    root = "../../" if guide_lang_code == "vi" else "../"
    site_script = f'  <script src="{root}site.js" defer></script>'
    if site_script not in updated:
        dl_script = f'  <script src="{root}downloads.js" defer></script>'
        if dl_script not in updated:
            raise ValueError(f"Could not locate downloads.js in guide {guide_lang_code}/{slug}")
        updated = updated.replace(dl_script, dl_script + "\n" + site_script, 1)
    return updated


def expected_outputs():
    """Map of target Path -> expected UTF-8 text content."""
    outputs = {}
    translation_languages = app_translation_languages()
    for lang in HOME_LANGUAGES:
        data_file = I18N_DIR / f"{lang.code}.json"
        data = json.loads(data_file.read_text(encoding="utf-8"))
        target = SITE / lang.path / "index.html"
        outputs[target] = render_home(lang, data, translation_languages)
    outputs[SITE / "sitemap.xml"] = render_sitemap()
    for slug in GUIDE_SLUGS:
        for code, rel in (("en", slug + "index.html"), ("vi", "vi/" + slug + "index.html")):
            target = SITE / rel
            existing = target.read_text(encoding="utf-8")
            outputs[target] = update_guide_picker_html(existing, code, slug)
    return outputs


def main(argv):
    check = "--check" in argv
    outputs = expected_outputs()
    stale = []
    for path, content in outputs.items():
        current = path.read_text(encoding="utf-8") if path.is_file() else None
        if current != content:
            stale.append(path)
            if not check:
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content, encoding="utf-8")
    if check and stale:
        print("Generated site files are out of date. Run: python3 tools/build_site.py")
        for path in stale:
            print(f"  - {path.relative_to(ROOT)}")
        return 1
    if not check:
        print(f"Updated {len(stale)} of {len(outputs)} generated site files.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
