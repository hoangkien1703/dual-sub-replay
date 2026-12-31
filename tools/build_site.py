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

import hashlib
import html
import json
import re
import sys
import unicodedata
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "site"
I18N_DIR = ROOT / "tools" / "site_i18n"
GUIDES_DIR = ROOT / "tools" / "site_guides"
LANGUAGES_SOURCE = (
    ROOT / "app/src/main/java/com/kienhoang/dualsubreplay/translation/TranslationLanguages.kt"
)
BASE_URL = "https://linamiapp.com/"
REPO_URL = "https://github.com/hoangkien1703/dual-sub-replay"
APK_URL = f"{REPO_URL}/releases/latest/download/DualSub-Replay.apk"
BACKUP_APK_URL = f"{BASE_URL}DualSub-Replay.apk"
RELEASES_URL = f"{REPO_URL}/releases/latest"
PLAY_URL = "https://play.google.com/store/apps/details?id=com.kienhoang.dualsubreplay.play"
PLAY_TRADEMARK = "Google Play and the Google Play logo are trademarks of Google LLC."
HELP_EMAIL = "dualsubreplay.help@gmail.com"
DISCORD_URL = "https://discord.gg/qgcYvwvEw6"  # never expires, no use limit (owner, 2026-12-16)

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

LANG_BAR_HTML = """  <div class="lang-bar" id="lang-bar" hidden>
    <div class="wrap lang-bar-inner">
      <a class="lang-bar-link" href="./"></a>
      <button class="lang-bar-close" type="button" aria-label="Close">✕</button>
    </div>
  </div>"""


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
    "learn-spanish/",
    "learn-german/",
    "learn-japanese/",
    "learn-chinese/",
    "learn-with-songs/",
    "dual-subtitles-youtube-android/",
    "language-reactor-alternative/",
    "best-android-apps-learn-languages-youtube/",
)

# English pages start the try-it demo in Chinese; every other page starts in its own language.
DEMO_DEFAULTS = {"en": "zh-cn"}

GITHUB_SVG = (
    '<svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true" fill="currentColor">'
    '<path d="M12 .5a11.5 11.5 0 0 0-3.64 22.41c.58.1.79-.25.79-.56v-2c-3.2.7-3.88-1.37-3.88-1.37-.52-1.33'
    '-1.28-1.69-1.28-1.69-1.05-.71.08-.7.08-.7 1.16.08 1.77 1.19 1.77 1.19 1.03 1.77 2.71 1.26 3.37.96.1'
    '-.75.4-1.26.73-1.55-2.56-.29-5.25-1.28-5.25-5.68 0-1.26.45-2.28 1.19-3.09-.12-.29-.52-1.46.11-3.05 0 0'
    ' .97-.31 3.17 1.18a11 11 0 0 1 5.77 0c2.2-1.49 3.17-1.18 3.17-1.18.63 1.59.23 2.76.11 3.05.74.81 1.19'
    ' 1.83 1.19 3.09 0 4.41-2.7 5.38-5.27 5.67.41.36.78 1.06.78 2.14v3.17c0 .31.21.67.8.56A11.5 11.5 0 0 0 12 .5z"/></svg>'
)

_ICON = (
    '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" '
    'stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">{}</svg>'
)
CARD_ICONS = tuple(
    _ICON.format(p)
    for p in (
        '<path d="M4 6h16M4 12h10M4 18h13"/>',
        '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
        '<path d="M12 3l2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.4 6.8 19.2l1-5.9L3.5 9.2l5.9-.8z"/>',
        '<path d="M9 18V5l11-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="17" cy="16" r="3"/>',
        '<rect x="5" y="3" width="14" height="18" rx="3"/><path d="M10 17h4"/>',
        '<path d="M4 4h16v12H8l-4 4z"/><path d="M8 9h8M8 12h5"/>',
    )
)

GUIDE_PICKER_START = "<!-- lang-picker:start -->"
GUIDE_PICKER_END = "<!-- lang-picker:end -->"

TARGET_EXPANSION_LANGS = ("pt-br", "id", "es", "ja", "ko", "zh-cn")

PICKER_LABELS = {
    "en": ("Language", "Home page"),
    "vi": ("Ngôn ngữ", "Trang chủ"),
    "pt-br": ("Idioma", "Página inicial"),
    "id": ("Bahasa", "Beranda"),
    "es": ("Idioma", "Página principal"),
    "ja": ("言語", "ホームページ"),
    "ko": ("언어", "홈페이지"),
    "zh-cn": ("语言", "首页"),
    "zh-tw": ("語言", "首頁"),
    "de": ("Sprache", "Startseite"),
    "fr": ("Langue", "Accueil"),
    "ru": ("Язык", "Главная"),
    "az": ("Dil", "Əsas səhifə"),
}


def guide_source_sha256(slug):
    """SHA-256 prefix of the English guide's <main> block (stable across picker/hreflang updates)."""
    html_text = (SITE / slug / "index.html").read_text(encoding="utf-8")
    match = re.search(r"<main>[\s\S]*?</main>", html_text)
    target = match.group(0) if match else html_text
    return hashlib.sha256(target.encode("utf-8")).hexdigest()[:16]


def load_guide_translations():
    """Return {slug: {lang_code: data}} for published JSON guides under tools/site_guides/."""
    result = {}
    if not GUIDES_DIR.is_dir():
        return result
    for slug in GUIDE_SLUGS:
        slug_dir = GUIDES_DIR / slug.strip("/")
        if not slug_dir.is_dir():
            continue
        langs = {}
        for lang_file in sorted(slug_dir.glob("*.json")):
            code = lang_file.stem
            if code not in LANGUAGE_BY_CODE or code in ("en", "vi"):
                continue
            data = json.loads(lang_file.read_text(encoding="utf-8"))
            if data.get("status", "published") == "published":
                langs[code] = data
        if langs:
            result[slug] = langs
    return result


def guide_languages_for(slug, translations=None):
    """Ordered tuple of published language codes for a guide slug."""
    if translations is None:
        translations = load_guide_translations()
    extra = translations.get(slug, {})
    return tuple(
        lang.code
        for lang in HOME_LANGUAGES
        if lang.code in ("en", "vi") or lang.code in extra
    )


def guide_url(lang_code, slug):
    lang = LANGUAGE_BY_CODE[lang_code]
    return BASE_URL + lang.path + slug


def esc(text):
    return html.escape(str(text), quote=False).replace('"', "&quot;")


def play_badge(lang, label, root, height, attrs=""):
    """Google's official badge, one unaltered file per language in site/images/google-play/."""
    width = round(height * 238.96 / 70.87)
    return (
        f'<a class="play-badge" href="{PLAY_URL}"{attrs}><img src="{root}images/google-play/{lang.code}.svg" '
        f'width="{width}" height="{height}" alt="{esc(label)}"></a>'
    )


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


def render_list_items(items, indent="            "):
    return "\n".join(f"{indent}<li>{esc(item)}</li>" for item in items)


def render_install_step(text):
    """First install step: {play} and {apk} become the Google Play and GitHub links."""
    return (
        esc(text)
        .replace("{play}", f'<a href="{PLAY_URL}">Google Play</a>')
        .replace("{apk}", f'<a href="{APK_URL}">DualSub-Replay.apk</a>')
    )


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


def render_guide_picker(guide_lang_code, slug, indent="      ", translations=None):
    """Language switcher for guide pages.

    Languages with a published translation of this guide link straight to that translation;
    remaining languages link to their localized home pages under a separator.
    """
    current = LANGUAGE_BY_CODE[guide_lang_code]
    root = "../" if guide_lang_code == "en" else "../../"
    picker_label, sep_label = PICKER_LABELS.get(guide_lang_code, ("Language", "Home page"))
    available = guide_languages_for(slug, translations)

    lines = [
        f"{indent}{GUIDE_PICKER_START}",
        f'{indent}<details class="lang-picker">',
        f'{indent}  <summary aria-label="{esc(picker_label)}">{GLOBE_SVG}'
        f'<span class="lang-name-full">{esc(current.native_name)}</span>'
        f'<span class="lang-name-short" aria-hidden="true">{esc(current.short_name)}</span>'
        f'{CHEVRON_SVG}</summary>',
        f'{indent}  <ul class="lang-menu">',
    ]
    for code in available:
        opt = LANGUAGE_BY_CODE[code]
        href = "./" if code == guide_lang_code else root + opt.path + slug
        cur = ' aria-current="page"' if code == guide_lang_code else ""
        lines.append(
            f'{indent}    <li><a href="{href}" hreflang="{opt.hreflang}" '
            f'lang="{opt.html_lang}" data-site-lang="{opt.code}"{cur}>'
            f'{esc(opt.native_name)}</a></li>'
        )
    remaining = [opt for opt in HOME_LANGUAGES if opt.code not in available]
    if remaining:
        lines.append(f'{indent}    <li class="lang-sep" role="separator">{esc(sep_label)}</li>')
        for opt in remaining:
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


def load_demo_data():
    """Read window.DEMO_DATA from site/demo-data.js (a plain JS object literal) into Python."""
    src = (SITE / "demo-data.js").read_text(encoding="utf-8")
    body = src[src.index("{"):src.rindex("}") + 1]
    out = []
    i = 0
    while i < len(body):
        ch = body[i]
        if ch == "'":
            j = i + 1
            buf = []
            while body[j] != "'":
                if body[j] == "\\":
                    j += 1
                buf.append(body[j])
                j += 1
            out.append(json.dumps("".join(buf), ensure_ascii=False))
            i = j + 1
        elif body.startswith("//", i):
            i = body.index("\n", i)
        elif ch.isalpha() or ch == "_":
            j = i
            while j < len(body) and (body[j].isalnum() or body[j] in "_-"):
                j += 1
            out.append(json.dumps(body[i:j]))
            i = j
        else:
            out.append(ch)
            i += 1
    text = re.sub(r",(\s*[\]}])", r"\1", "".join(out))
    return json.loads(text)


DEMO_POS_COLORS = {
    "n": "var(--pos-n)", "v": "var(--pos-v)", "a": "var(--pos-a)",
    "p": "var(--pos-p)", "r": "var(--pos-r)", "c": "var(--text)",
}


def render_demo_lines(demo_data, lang_code):
    """The try-it phone's lines, in the same markup motion.js renders, so the phone is never empty at first paint."""
    if lang_code not in demo_data["translations"]:
        lang_code = "zh-cn"
    tag = demo_data["tags"][lang_code]
    items = []
    for i, line in enumerate(demo_data["lines"]):
        words = []
        for part in line.split(" "):
            word, pos = part.split("|")
            key = re.sub(r"[^a-z]", "", word.lower())
            known = ' known" tabindex="0" role="button' if key in demo_data["words"] else ""
            words.append(
                f'<span class="w{known}" data-t="{pos}" style="--k:{DEMO_POS_COLORS[pos]}">{esc(word)}</span>'
            )
        on = " on" if i == 0 else ""
        items.append(
            f'<li class="ln{on}" tabindex="0" data-i="{i}"><span class="pl" aria-hidden="true"></span>'
            f'<span class="tx"><span class="o" lang="en">{" ".join(words)}</span>'
            f'<span class="t" lang="{tag}">{esc(demo_data["translations"][lang_code][i])}</span></span></li>'
        )
    return "".join(items)


def split_letters(text, start, accent=False, accent_total=1):
    """Wrap each letter in a span for the CSS letter-by-letter entrance; words stay unbreakable."""
    html_words = []
    index = start
    for word in text.split(" "):
        if not word:
            html_words.append("")
            continue
        letters = []
        for ch in word:
            if letters and unicodedata.combining(ch):
                letters[-1][1] += ch
                continue
            letters.append([index, ch])
            index += 1
        spans = []
        for k, ch in letters:
            style = f"--i:{k}"
            if accent:
                # Each letter carries the line's gradient at its own place, so the colours match the whole line.
                style += f";--p:{(k - start) / max(accent_total - 1, 1) * 100:.1f}%"
            spans.append(f'<span class="char" style="{style}">{esc(ch)}</span>')
        html_words.append(f'<span class="word">{"".join(spans)}</span>')
    return " ".join(html_words), index


def render_headline(lang, before, accent):
    """The home headline. Spaced scripts come in letter by letter with CSS from the first paint (no script, so no
    flash); Chinese and Japanese fade in as a whole line."""
    if lang.html_lang.lower().startswith(("zh", "ja")):
        return f'<h1>{esc(before)}<span class="grad">{esc(accent)}</span></h1>'
    first, index = split_letters(before, 0)
    accent_letters = sum(1 for ch in accent if ch != " " and not unicodedata.combining(ch))
    second, _ = split_letters(accent, index, accent=True, accent_total=accent_letters)
    label = esc(before + accent)
    return (
        f'<h1 class="split" aria-label="{label}"><span aria-hidden="true">{first}'
        f'<span class="grad" style="--n:{accent_letters}">{second}</span></span></h1>'
    )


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
        "name": "Linami",
        "alternateName": "DualSub Replay",
        "description": data["app_description"],
        "url": url,
        "applicationCategory": "EducationalApplication",
        "operatingSystem": data["operating_system"],
        "downloadUrl": APK_URL,
        "installUrl": PLAY_URL,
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
    versions = data["versions"]
    features = data["features"]
    how = data["how"]
    tv = data["android_tv"]
    faq = data["faq"]
    dl = data["download"]
    footer = data["footer"]
    demo = data["demo"]
    # Each page's try-it demo starts in its own language; English starts with Chinese (owner, 2026-12-17).
    demo_default = DEMO_DEFAULTS.get(lang.code, lang.code)
    demo_lines = render_demo_lines(load_demo_data(), demo_default)
    headline = render_headline(lang, hero['h1_before'], hero['h1_accent'])

    # The travel lesson has English controls. Other locales keep their translated demo.
    lesson = ""
    if lang.code == "en":
        lesson = """
      <div class="sample" id="lesson">
        <iframe title="Try Linami with a coastal travel clip" src="sample/index.html" allow="autoplay"></iframe>
        <button id="listen" type="button">Try a listening challenge</button>
      </div>"""

    # Feature story: text steps on the left, one sticky phone on the right whose picture follows the step.
    story_steps = []
    story_shots = []
    for i, row in enumerate(features["tour"]):
        ticks = "\n".join(f"              <li>{esc(t)}</li>" for t in row["ticks"])
        inline = [
            f'<img src="{root}images/{row["image"]}" width="560" height="1238" loading="lazy" alt="{esc(row["alt"])}">'
        ]
        if row.get("second_image"):
            inline.append(
                f'<img src="{root}images/{row["second_image"]}" width="560" height="1238" loading="lazy" alt="{esc(row["second_alt"])}">'
            )
        story_steps.append(
            f"""          <article class="story-step" data-step="{i}">
            <p class="num">{i + 1:02d}</p>
            <h3>{esc(row['title'])}</h3>
            <p>{esc(row['body'])}</p>
            <ul class="ticks">
{ticks}
            </ul>
            <div class="step-shots">{''.join(inline)}</div>
          </article>"""
        )
        on = ' class="on"' if i == 0 else ""
        story_shots.append(
            f'              <img{on} data-step="{i}" src="{root}images/{row["image"]}" width="560" height="1238" loading="lazy" alt="" aria-hidden="true">'
        )
        # A step with two pictures takes turns between them in the sticky phone.
        if row.get("second_image"):
            story_shots.append(
                f'              <img data-step="{i}" src="{root}images/{row["second_image"]}" width="560" height="1238" loading="lazy" alt="" aria-hidden="true">'
            )
    story_dots = "".join('<i class="on"></i>' if i == 0 else "<i></i>" for i in range(len(story_steps)))

    cards_html = []
    for i, card in enumerate(features["cards"]):
        wide = " wide" if i in (0, 5) else ""
        icon = CARD_ICONS[i % len(CARD_ICONS)]
        cards_html.append(
            f"""          <div class="card2 glow reveal{wide}">
            <span class="ico" aria-hidden="true">{icon}</span>
            <h3>{esc(card['title'])}</h3>
            <p>{esc(card['body'])}</p>
          </div>"""
        )
    tv_card = f"""          <div class="card2 glow tv reveal" id="android-tv">
            <img src="{root}images/dualsub-replay-android-tv.webp" width="1193" height="663" loading="lazy" alt="{esc(tv['shot_alt'])}">
            <div>
              <h3>{esc(tv['title'])}</h3>
              <p>{esc(tv['body'])}</p>
            </div>
          </div>"""
    cards_html.insert(2, tv_card)

    steps_lines = [
        f'          <li class="reveal">{render_install_step(how["step_install"])}</li>'
    ]
    for step in how["steps_rest"]:
        steps_lines.append(f'          <li class="reveal">{esc(step)}</li>')

    landscape_block = ""
    if how.get("shot_alt"):
        landscape_block = (
            f'\n        <img class="shot2 reveal" src="{root}images/dualsub-replay-landscape.webp" '
            f'width="1600" height="727" loading="lazy" alt="{esc(how["shot_alt"])}">'
        )

    languages_section = ""
    if data.get("languages_section"):
        lang_sec = data["languages_section"]
        lang_items = "\n".join(f"            <li>{esc(name)}</li>" for name in translation_languages)
        languages_section = f"""
    <section id="languages" class="marquee">
      <div class="wrap2">
        <h2 class="sec reveal">{esc(lang_sec['title'])}</h2>
        <p class="sec-sub reveal">{esc(lang_sec['intro']).replace('{count}', str(len(translation_languages)))}</p>
      </div>
      <div class="track-row">
        <div class="track">
          <ul class="langs">
{lang_items}
          </ul>
        </div>
      </div>
    </section>
"""

    # What the app does and what Google sign-in is for, in plain words near the top: Google's check
    # of the sign-in page reads it here.
    purpose_block = ""
    if purpose := data.get("purpose"):
        purpose_cards = "\n".join(
            f'        <div class="card2"><h3>{esc(item["title"])}</h3><p>{esc(item["body"])}'
            + (f' <a href="{root}privacy/">{esc(item["link"])}</a>' if item.get("link") else "")
            + "</p></div>"
            for item in purpose["items"]
        )
        purpose_block = f"""    <div class="wrap2 purpose">
      <h2>{esc(purpose['title'])}</h2>
      <div class="purpose-cards">
{purpose_cards}
      </div>
    </div>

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
        release_notes_btn = f'\n          <a class="btn line" href="{RELEASES_URL}"><span>{esc(dl["cta_release_notes"])}</span></a>'

    guide_prefix = footer.get("guides_prefix", "")
    guides_links = " · ".join(
        f'<a href="{guide_prefix}{g["slug"]}">{esc(g["label"])}</a>'
        for g in footer["guides"]
    )

    pos = demo["pos"]
    kien_lang_attr = "" if lang.code == "en" else ' lang="en"'
    lang_bar_block = f"\n{LANG_BAR_HTML}" if lang.code == "en" else ""
    picker_html = render_home_picker(lang, data["lang_picker_label"], indent="        ")

    return f"""<!doctype html>
<html lang="{lang.html_lang}">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>{esc(data['title'])}</title>
  <meta name="description" content="{esc(data['description'])}">
  <link rel="canonical" href="{url}">
{chr(10).join(hreflangs)}
  <link rel="icon" href="{root}favicon.ico" sizes="16x16 32x32 48x48">
  <link rel="icon" href="{root}favicon-192.png" type="image/png" sizes="192x192">
  <link rel="icon" href="{root}favicon-tiny.svg" type="image/svg+xml">
  <link rel="preload" href="{root}fonts/plus-jakarta-sans-latin-800-normal.woff2" as="font" type="font/woff2" crossorigin>
  <link rel="stylesheet" href="{root}styles.css">
  <link rel="stylesheet" href="{root}home.css">
  <link rel="stylesheet" href="{root}discovery.css">
  <script>document.documentElement.classList.add('js')</script>
  <meta name="theme-color" content="#030a11">
  <meta property="og:type" content="website">
  <meta property="og:site_name" content="Linami">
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
<body class="home">{lang_bar_block}
  <canvas id="ocean" class="ocean-bg" aria-hidden="true"></canvas>
  <div class="read-progress" aria-hidden="true"></div>
  <header class="nav2 topbar" id="nav">
    <a class="brand" href="./"><img src="{root}favicon.svg" alt="" width="32" height="32">Linami</a>
    <nav aria-label="{esc(data['nav_label'])}">
      <a class="optional" href="#{features_id}">{esc(data['nav_features'])}</a>
      <a class="optional" href="#{faq_id}">{esc(data['nav_faq'])}</a>
{picker_html}
      <a class="optional" href="{DISCORD_URL}">Discord</a>
      <a class="gh" href="{REPO_URL}" aria-label="GitHub">{GITHUB_SVG}<span data-stars hidden></span></a>
    </nav>
  </header>

  <main>
    <div class="surface" aria-hidden="true"></div>
    <div class="wrap2 hero2">
      <div class="hero-copy">
        <a class="eyebrow" href="{PLAY_URL}"><span class="dot" aria-hidden="true"></span>{esc(hero['pill'])}</a>
        {headline}
        <p class="lead">{esc(hero['lead_before'])}<mark class="hl">{esc(hero['lead_hl'])}</mark>{esc(hero['lead_after'])}</p>
        <div class="cta2">
          {play_badge(lang, hero['cta_play'], root, 60)}
          <a class="btn line magnet" href="{APK_URL}"><span>{esc(hero['cta_download'])}</span></a>
        </div>
        <p class="fineprint" data-download-backup hidden>{esc(hero['backup_before'])}<a href="{BACKUP_APK_URL}">{esc(hero['backup_link'])}</a>{esc(hero['backup_after'])}</p>
        <p class="fineprint stats"><strong data-download-count data-suffix="{esc(hero['download_suffix'])}" hidden></strong>{esc(hero['fineprint'])}</p>
      </div>{lesson}
      <div class="demo" id="demo" data-default="{demo_default}" data-pos-n="{esc(pos['n'])}" data-pos-v="{esc(pos['v'])}" data-pos-a="{esc(pos['a'])}" data-pos-r="{esc(pos['r'])}" data-pos-p="{esc(pos['p'])}">
        <div class="phone2" id="phone">
          <div class="screen2">
            <img class="video" src="{root}images/demo-video.webp" width="640" height="521" alt="">
            <div class="vbar" aria-hidden="true"><i id="vprog"></i></div>
            <div class="panel2">
              <div class="ph"><span class="cc">CC</span><span id="pair">English</span></div>
              <ol class="lines2" id="lines" aria-live="off">{demo_lines}</ol>
              <div class="toast2" id="toast" role="status">{esc(demo['toast'])}</div>
            </div>
            <img class="nojs-shot" src="{root}images/tour-translate.webp" width="560" height="1238" alt="{esc(features['tour'][1]['alt'])}">
          </div>
        </div>
        <div class="wcard" id="wcard" role="dialog" aria-labelledby="wword" hidden>
          <div class="wtop"><b id="wword"></b><button class="hear" type="button">{esc(demo['hear'])}</button></div>
          <p class="pos" id="wpos"></p>
          <p class="mean" id="wmean"></p>
          <button type="button" class="save-word" data-save="{esc(demo['save'])}" data-remove="{esc(demo['remove'])}">{esc(demo['save'])}</button>
        </div>
        <div class="demo-langs" id="demo-langs"></div>
        <p class="hint">{esc(demo['hint'])}</p>
      </div>
    </div>

{purpose_block}    <div class="wrap2 versions" id="versions">
      <h2 class="reveal">{esc(versions['title'])}</h2>
      <div class="versions-grid">
        <div class="version-card reveal">
          <h3>Google Play</h3>
          <ul>
{render_list_items(versions['play_items'])}
          </ul>
        </div>
        <div class="version-card reveal">
          <h3>GitHub</h3>
          <ul>
{render_list_items(versions['github_items'])}
          </ul>
        </div>
      </div>
      <p class="versions-move reveal">{esc(versions['move'])}</p>
    </div>
{languages_section}
    <section id="{features_id}">
      <div class="wrap2">
        <h2 class="sec reveal">{esc(features['title'])}</h2>
        <p class="sec-sub reveal">{esc(features['intro'])}</p>
        <div class="story">
          <div class="story-text">
{chr(10).join(story_steps)}
          </div>
          <div class="story-sticky" aria-hidden="true">
            <div class="phone2 small">
              <div class="screen2 story-shots">
{chr(10).join(story_shots)}
              </div>
            </div>
            <div class="story-dots">{story_dots}</div>
          </div>
        </div>

        <h2 class="sec more-title reveal">{esc(features['more_title'])}</h2>
        <div class="bento">
{chr(10).join(cards_html)}
        </div>
        <img class="shot2 reveal" src="{root}images/dualsub-replay-full-hd.jpg" width="1920" height="1080" loading="lazy" alt="{esc(features['shot_alt'])}">
      </div>
    </section>

    <section id="{how_id}" class="howto">
      <div class="wrap2">
        <h2 class="sec reveal">{esc(how['title'])}</h2>
        <svg class="path" viewBox="0 0 1200 110" preserveAspectRatio="none" aria-hidden="true"><path id="pathline" d="M40 70 C 300 -10, 450 110, 600 55 S 900 -10, 1160 60"/></svg>
        <ol class="three">
{chr(10).join(steps_lines)}
        </ol>{landscape_block}
      </div>
    </section>

    <section id="{faq_id}">
      <div class="wrap2 faq2">
        <h2 class="sec">{esc(faq['title'])}</h2>{faq_intro_block}
{faq_items_html}
      </div>
    </section>

    <section id="{download_id}" class="final">
      <div class="wrap2">
        <img class="discovery-logo" src="{root}favicon.svg" width="60" height="60" alt="">
        <h2>{esc(dl['title'])}</h2>
        <div id="collection" hidden>
          <strong>{esc(demo['saved'])} (<span id="word-total"></span>)</strong>
          <ul lang="en"></ul>
        </div>
        <p>{esc(dl['body'])}</p>
        <div class="cta2">
          {play_badge(lang, hero['cta_play'], root, 60)}
          <a class="btn line magnet" href="{APK_URL}"><span>{esc(hero['cta_download'])}</span></a>
          <a class="btn line magnet" href="{REPO_URL}"><span>{esc(hero['cta_star'])}</span></a>{release_notes_btn}
        </div>
        <p class="fineprint" data-download-backup hidden>{esc(hero['backup_before'])}<a href="{BACKUP_APK_URL}">{esc(hero['backup_link'])}</a>{esc(hero['backup_after'])}</p>
      </div>
    </section>
  </main>

  <footer>
    <div class="wrap">
      <p>{esc(footer['guides_label'])}{guides_links}</p>
      <p>{esc(footer['license_before'])}<a href="{REPO_URL}#license-reuse-and-the-name">{esc(footer['license_link'])}</a>{esc(footer['license_after'])}<a href="{REPO_URL}/blob/main/PRIVACY.md">{esc(footer['privacy_label'])}</a> · <a href="{root}privacy/">{esc(footer['privacy_label'])} (Google Play)</a> · <a href="{REPO_URL}/issues">{esc(footer['report_label'])}</a> · <a href="{DISCORD_URL}">Discord</a> · <a href="mailto:{HELP_EMAIL}">{HELP_EMAIL}</a></p>
      <p>{esc(footer['disclaimer'])}</p>
      <p lang="en">{PLAY_TRADEMARK}</p>
      <p class="kien-note"{kien_lang_attr}>{KIEN_NOTE}</p>
    </div>
  </footer>
  <div class="dl-bar" id="dl-bar" aria-hidden="true">
    <img src="{root}favicon.svg" width="30" height="30" alt="">
    <b>Linami</b>
    {play_badge(lang, hero['cta_play'], root, 46, ' tabindex="-1"')}
  </div>
  <script src="{root}downloads.js" defer></script>
  <script src="{root}site.js" defer></script>
  <script src="{root}demo-data.js" defer></script>
  <script src="{root}vendor/gsap.min.js" defer></script>
  <script src="{root}vendor/ScrollTrigger.min.js" defer></script>
  <script src="{root}discovery.js" defer></script>
  <script src="{root}motion.js" defer></script>
</body>
</html>
"""




def render_guide_page(lang, data, translations):
    """Render a full localized guide HTML page from tools/site_guides/<slug>/<lang>.json."""
    slug = data["slug"]
    url = guide_url(lang.code, slug)
    home_url = BASE_URL + lang.path
    root = "../" if lang.code == "en" else "../../"
    available = guide_languages_for(slug, translations)

    hreflangs = [
        f'  <link rel="alternate" hreflang="{LANGUAGE_BY_CODE[c].hreflang}" href="{guide_url(c, slug)}">'
        for c in available
    ]
    hreflangs.append(f'  <link rel="alternate" hreflang="x-default" href="{guide_url("en", slug)}">')

    og_alternates = [
        f'  <meta property="og:locale:alternate" content="{LANGUAGE_BY_CODE[c].og_locale}">'
        for c in available
        if c != lang.code
    ]

    app_ld = {
        "@context": "https://schema.org",
        "@type": "MobileApplication",
        "name": "Linami",
        "description": data["app_description"],
        "url": home_url,
        "applicationCategory": "EducationalApplication",
        "operatingSystem": data["operating_system"],
        "downloadUrl": APK_URL,
        "installUrl": PLAY_URL,
        "image": f"{BASE_URL}images/dualsub-replay-social-preview.png",
        "isAccessibleForFree": True,
        "offers": {
            "@type": "Offer",
            "price": "0",
            "priceCurrency": data["price_currency"],
        },
        "license": f"{REPO_URL}/blob/main/LICENSE",
        "codeRepository": REPO_URL,
        "inLanguage": lang.hreflang,
        "author": {"@type": "Person", "name": "Kien Hoang", "url": "https://github.com/hoangkien1703"},
    }

    article_ld = {
        "@context": "https://schema.org",
        "@type": "Article",
        "headline": data["title"],
        "description": data["description"],
        "inLanguage": lang.hreflang,
        "mainEntityOfPage": {"@type": "WebPage", "@id": url},
        "dateModified": data["date_modified"],
        "author": {"@type": "Person", "name": "Kien Hoang", "url": "https://github.com/hoangkien1703"},
        "publisher": {"@type": "Person", "name": "Kien Hoang", "url": "https://github.com/hoangkien1703"},
        "image": f"{BASE_URL}images/dualsub-replay-social-preview.png",
    }

    breadcrumb_ld = {
        "@context": "https://schema.org",
        "@type": "BreadcrumbList",
        "itemListElement": [
            {
                "@type": "ListItem",
                "position": 1,
                "name": data["breadcrumb_home"],
                "item": home_url,
            },
            {
                "@type": "ListItem",
                "position": 2,
                "name": data["breadcrumb_current"],
                "item": url,
            },
        ],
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
    phones_html = "\n".join(
        f'        <img class="phone" src="{root}images/{ph["src"]}" width="{ph["width"]}" height="{ph["height"]}" alt="{esc(ph["alt"])}">'
        for ph in data["phones"]
    )

    sections_html = []
    for sec in data["sections"]:
        stype = sec["type"]
        parts = [f'    <section>\n      <div class="wrap">\n        <h2>{esc(sec["heading"])}</h2>']
        for para in sec.get("paragraphs_html", []):
            parts.append(f"        <p>{para}</p>")
        if stype == "cards":
            cards = "\n".join(
                f'          <div class="card">\n            <h3>{esc(c["title"])}</h3>\n            <p>{esc(c["body"])}</p>\n          </div>'
                for c in sec["cards"]
            )
            parts.append(f'        <div class="grid">\n{cards}\n        </div>')
        elif stype == "table":
            ths = "".join(f'<th scope="col">{esc(h)}</th>' for h in sec["headers"])
            rows = []
            for row in sec["rows"]:
                cells = [f'<th scope="row">{esc(row[0])}</th>'] + [f"<td>{esc(val)}</td>" for val in row[1:]]
                rows.append(f'              <tr>{"".join(cells)}</tr>')
            parts.append(
                '        <div class="table-scroll">\n          <table class="compare">\n'
                f'            <thead><tr>{ths}</tr></thead>\n'
                f'            <tbody>\n{chr(10).join(rows)}\n            </tbody>\n'
                "          </table>\n        </div>"
            )
            if sec.get("sources_html"):
                parts.append(f'        <p>{sec["sources_html"]}</p>')
        elif stype == "steps":
            steps = "\n".join(f"          <li>{s}</li>" for s in sec["steps_html"])
            parts.append(f'        <ol class="steps">\n{steps}\n        </ol>')
            if sec.get("image"):
                im = sec["image"]
                parts.append(
                    f'        <img class="shot" src="{root}images/{im["src"]}" width="{im["width"]}" '
                    f'height="{im["height"]}" loading="lazy" alt="{esc(im["alt"])}">'
                )
        parts.append("      </div>\n    </section>")
        sections_html.append("\n".join(parts))

    faq_items = "\n".join(
        f'        <details>\n          <summary>{esc(item["q"])}</summary>\n          <p>{esc(item["a"])}</p>\n        </details>'
        for item in data["faq"]["items"]
    )

    closing = data["closing"]
    footer = data["footer"]
    # Build footer guide links from this language's home i18n JSON so links stay consistent and localized.
    home_i18n = json.loads((I18N_DIR / f"{lang.code}.json").read_text(encoding="utf-8"))
    home_hero = home_i18n["hero"]
    guide_links = []
    for g in home_i18n["footer"]["guides"]:
        g_slug = g["slug"].removeprefix("../")
        g_avail = guide_languages_for(g_slug, translations)
        if lang.code in g_avail:
            g_href = "./" if g_slug == slug else f"../{g_slug}"
        else:
            g_href = f"{root}{g_slug}"
        guide_links.append(f'<a href="{g_href}">{esc(g["label"])}</a>')
    guides_line = " · ".join(guide_links)
    picker_html = render_guide_picker(lang.code, slug, indent="      ", translations=translations)

    return f"""<!doctype html>
<html lang="{lang.html_lang}">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>{esc(data['title'])}</title>
  <meta name="description" content="{esc(data['description'])}">
  <link rel="canonical" href="{url}">
{chr(10).join(hreflangs)}
  <link rel="icon" href="{root}favicon.ico" sizes="16x16 32x32 48x48">
  <link rel="icon" href="{root}favicon-192.png" type="image/png" sizes="192x192">
  <link rel="icon" href="{root}favicon-tiny.svg" type="image/svg+xml">
  <link rel="stylesheet" href="{root}styles.css">
  <meta name="theme-color" content="#0b1c20">
  <meta property="og:type" content="article">
  <meta property="og:site_name" content="Linami">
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
{json_ld_block(article_ld)}
{json_ld_block(breadcrumb_ld)}
{json_ld_block(faq_ld)}
</head>
<body>
  <header class="wrap topbar">
    <a class="brand" href="../"><img src="{root}favicon.svg" alt="" width="32" height="32">Linami</a>
    <nav aria-label="{esc(data['nav_label'])}">
      <a class="optional" href="#faq">{esc(data['nav_faq'])}</a>
{picker_html}
      <a href="{REPO_URL}">GitHub</a>
      <a class="optional" href="{DISCORD_URL}">Discord</a>
    </nav>
  </header>

  <main>
    <nav class="wrap" aria-label="Breadcrumb" style="padding-top:16px;font-size:0.9rem;opacity:0.8">
      <a href="../">{esc(data['breadcrumb_home'])}</a> › <span aria-current="page">{esc(data['breadcrumb_current'])}</span>
    </nav>
    <div class="wrap hero">
      <div>
        <h1>{esc(hero['h1_before'])}<span>{esc(hero['h1_accent'])}</span></h1>
        <p class="lead">{esc(hero['lead'])}</p>
        <div class="cta">
          {play_badge(lang, home_hero['cta_play'], root, 52)}
          <a class="button" href="{APK_URL}">{esc(hero['cta_download'])}</a>
          <a class="button" href="{REPO_URL}">{esc(hero['cta_star'])}</a>
        </div>
        <p class="fineprint" data-download-backup hidden>{esc(hero['backup_before'])}<a href="{BACKUP_APK_URL}">{esc(hero['backup_link'])}</a>{esc(hero['backup_after'])}</p>
        <p class="fineprint">{esc(hero['versions_note'])} <a href="../#versions">{esc(hero['versions_link'])}</a>.</p>
        <p class="fineprint">{esc(hero['fineprint'])}</p>
      </div>
      <div class="phones">
{phones_html}
      </div>
    </div>

{chr(10).join(sections_html)}

    <section id="faq">
      <div class="wrap">
        <h2>{esc(data['faq']['heading'])}</h2>
{faq_items}
      </div>
    </section>

    <section>
      <div class="wrap">
        <h2>{esc(closing['heading'])}</h2>
        <p>{esc(closing['body'])}</p>
        <div class="cta">
          {play_badge(lang, home_hero['cta_play'], root, 52)}
          <a class="button" href="{APK_URL}">{esc(closing['cta_download'])}</a>
          <a class="button" href="{REPO_URL}">{esc(closing['cta_star'])}</a>
          <a class="button" href="../">{esc(closing['cta_home'])}</a>
        </div>
        <p class="fineprint" data-download-backup hidden>{esc(hero['backup_before'])}<a href="{BACKUP_APK_URL}">{esc(hero['backup_link'])}</a>{esc(hero['backup_after'])}</p>
      </div>
    </section>
  </main>

  <footer>
    <div class="wrap">
      <p>{esc(footer['guides_label'])}{guides_line}</p>
      <p>{esc(footer['license_before'])}<a href="{REPO_URL}#license-reuse-and-the-name">{esc(footer['license_link'])}</a>{esc(footer['license_after'])}<a href="{REPO_URL}/blob/main/PRIVACY.md">{esc(footer['privacy_label'])}</a> · <a href="{REPO_URL}/issues">{esc(footer['report_label'])}</a> · <a href="{DISCORD_URL}">Discord</a> · <a href="mailto:{HELP_EMAIL}">{HELP_EMAIL}</a></p>
      <p>{esc(footer['disclaimer'])}</p>
      <p lang="en">{PLAY_TRADEMARK}</p>
    </div>
  </footer>
  <script src="{root}downloads.js" defer></script>
  <script src="{root}site.js" defer></script>
</body>
</html>
"""


def render_sitemap(translations=None):
    if translations is None:
        translations = load_guide_translations()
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
        available = guide_languages_for(slug, translations)
        guide_links = [
            f'    <xhtml:link rel="alternate" hreflang="{LANGUAGE_BY_CODE[c].hreflang}" href="{guide_url(c, slug)}"/>'
            for c in available
        ] + [f'    <xhtml:link rel="alternate" hreflang="x-default" href="{guide_url("en", slug)}"/>']
        extra = translations.get(slug, {})
        for code in available:
            lines.append("  <url>")
            lines.append(f"    <loc>{guide_url(code, slug)}</loc>")
            if code in extra and extra[code].get("date_modified"):
                lines.append(f"    <lastmod>{extra[code]['date_modified']}</lastmod>")
            lines.extend(guide_links)
            lines.append("  </url>")

    lines.append("</urlset>")
    return "\n".join(lines) + "\n"


def update_guide_picker_html(existing_html, guide_lang_code, slug, translations=None):
    picker = render_guide_picker(guide_lang_code, slug, translations=translations)
    marker_re = re.compile(
        r"[ \t]*" + re.escape(GUIDE_PICKER_START) + r"[\s\S]*?" + re.escape(GUIDE_PICKER_END)
    )
    if marker_re.search(existing_html):
        updated = marker_re.sub(picker, existing_html, count=1)
    else:
        single_link_re = re.compile(
            r'[ \t]*<a href="[^"]+" hreflang="(?:en|vi)" lang="(?:en|vi)">[^<]+</a>'
        )
        updated, count = single_link_re.subn(picker, existing_html, count=1)
        if count != 1:
            raise ValueError(f"Could not locate language switcher slot in guide {guide_lang_code}/{slug}")

    # Keep hreflang and og:locale:alternate tags strictly reciprocal across all published translations.
    available = guide_languages_for(slug, translations)
    hreflang_block = "\n".join(
        [
            f'  <link rel="alternate" hreflang="{LANGUAGE_BY_CODE[c].hreflang}" href="{guide_url(c, slug)}">'
            for c in available
        ]
        + [f'  <link rel="alternate" hreflang="x-default" href="{guide_url("en", slug)}">']
    )
    hreflang_re = re.compile(
        r'(?:  <link rel="alternate" hreflang="[^"]+" href="[^"]+">\n?)+'
    )
    if hreflang_re.search(updated):
        updated = hreflang_re.sub(hreflang_block + "\n", updated, count=1)

    og_alt_block = "\n".join(
        f'  <meta property="og:locale:alternate" content="{LANGUAGE_BY_CODE[c].og_locale}">'
        for c in available
        if c != guide_lang_code
    )
    og_alt_re = re.compile(
        r'(?:  <meta property="og:locale:alternate" content="[^"]+">\n?)+'
    )
    if og_alt_block and og_alt_re.search(updated):
        updated = og_alt_re.sub(og_alt_block + "\n", updated, count=1)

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
    translations = load_guide_translations()
    for lang in HOME_LANGUAGES:
        data_file = I18N_DIR / f"{lang.code}.json"
        data = json.loads(data_file.read_text(encoding="utf-8"))
        target = SITE / lang.path / "index.html"
        outputs[target] = render_home(lang, data, translation_languages)
    outputs[SITE / "sitemap.xml"] = render_sitemap(translations)
    for slug in GUIDE_SLUGS:
        for code, rel in (("en", slug + "index.html"), ("vi", "vi/" + slug + "index.html")):
            target = SITE / rel
            existing = target.read_text(encoding="utf-8")
            outputs[target] = update_guide_picker_html(existing, code, slug, translations)
        for code, data in translations.get(slug, {}).items():
            lang = LANGUAGE_BY_CODE[code]
            target = SITE / lang.path / slug / "index.html"
            outputs[target] = render_guide_page(lang, data, translations)
    return outputs


def print_translation_status():
    translations = load_guide_translations()
    total_slots = len(GUIDE_SLUGS) * len(TARGET_EXPANSION_LANGS)
    published = 0
    outdated = []
    missing = []
    for slug in GUIDE_SLUGS:
        current_hash = guide_source_sha256(slug)
        slug_trans = translations.get(slug, {})
        for code in TARGET_EXPANSION_LANGS:
            if code in slug_trans:
                published += 1
                recorded = slug_trans[code].get("source_sha256", "")
                if recorded and recorded != current_hash:
                    outdated.append((slug, code, recorded, current_hash))
            else:
                missing.append((slug, code))
    print(f"Published expansion guides: {published}/{total_slots}")
    if outdated:
        print(f"Outdated translations ({len(outdated)}):")
        for slug, code, old, cur in outdated:
            print(f"  - {code}/{slug} (recorded={old}, current_en={cur})")
    else:
        print("Outdated translations: 0")
    print(f"Remaining missing slots: {len(missing)}")
    return 0


def main(argv):
    if "--status" in argv:
        return print_translation_status()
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
