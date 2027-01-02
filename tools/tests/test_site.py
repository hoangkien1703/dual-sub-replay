"""Offline checks for the GitHub Pages landing site in site/."""

import json
import re
import struct
import sys
import unittest
import xml.etree.ElementTree as ET
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urljoin, urlparse

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))

import build_site  # noqa: E402

SITE = ROOT / "site"
BASE_URL = build_site.BASE_URL
PLAY_URL = build_site.PLAY_URL
HOME_PATHS = [lang.path for lang in build_site.HOME_LANGUAGES]
GUIDE_TRANSLATIONS = build_site.load_guide_translations()
GUIDE_GROUPS = {
    slug: [
        (code, build_site.LANGUAGE_BY_CODE[code].path + slug)
        for code in build_site.guide_languages_for(slug, GUIDE_TRANSLATIONS)
    ]
    for slug in build_site.GUIDE_SLUGS
}
PAGES = {
    **{path + "index.html": BASE_URL + path for path in HOME_PATHS},
    **{
        rel + "index.html": BASE_URL + rel
        for group in GUIDE_GROUPS.values()
        for _, rel in group
    },
}
LANGUAGES_SOURCE = build_site.LANGUAGES_SOURCE


class PageParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.html_lang = ""
        self.title = ""
        self.meta = {}
        self.links = []
        self.refs = []
        self.json_ld = []
        self.summaries = []
        self.language_items = []
        self.picker_langs = []
        self._capture = None
        self._buffer = ""
        self._in_langs = False
        self._details_stack = []

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "html":
            self.html_lang = attrs.get("lang", "")
        elif tag == "title":
            self._start("title")
        elif tag == "meta":
            key = attrs.get("name") or attrs.get("property")
            if key:
                self.meta[key] = attrs.get("content", "")
        elif tag == "link":
            self.links.append(attrs)
        elif tag == "script" and attrs.get("type") == "application/ld+json":
            self._start("json")
        elif tag == "details":
            classes = set((attrs.get("class") or "").split())
            self._details_stack.append("lang-picker" in classes)
        elif tag == "summary":
            in_picker = bool(self._details_stack and self._details_stack[-1])
            if not in_picker:
                self._start("summary")
        elif tag == "ul" and attrs.get("class") == "langs":
            self._in_langs = True
        elif tag == "li" and self._in_langs:
            self._start("lang")
        if tag == "a" and "data-site-lang" in attrs:
            self.picker_langs.append(attrs["data-site-lang"])
        for key in ("href", "src"):
            if tag != "link" and key in attrs:
                self.refs.append(attrs[key])
        if tag == "link" and attrs.get("rel") in ("icon", "stylesheet"):
            self.refs.append(attrs["href"])

    def handle_endtag(self, tag):
        if tag == "details" and self._details_stack:
            self._details_stack.pop()
        if tag == "ul":
            self._in_langs = False
        if self._capture is None:
            return
        text = self._buffer.strip()
        if tag == "title" and self._capture == "title":
            self.title = text
        elif tag == "script" and self._capture == "json":
            self.json_ld.append(json.loads(text))
        elif tag == "summary" and self._capture == "summary":
            self.summaries.append(text)
        elif tag == "li" and self._capture == "lang":
            self.language_items.append(text)
        else:
            return
        self._capture = None

    def handle_data(self, data):
        if self._capture is not None:
            self._buffer += data

    def _start(self, kind):
        self._capture = kind
        self._buffer = ""


def parse(relative_path):
    parser = PageParser()
    parser.feed((SITE / relative_path).read_text(encoding="utf-8"))
    return parser


def published_images():
    workflow = (ROOT / ".github/workflows/pages.yml").read_text(encoding="utf-8")
    return set(re.findall(r"docs/images/([\w.-]+)", workflow))


def published_release_files():
    """Release assets that pages.yml downloads into the site root."""
    workflow = (ROOT / ".github/workflows/pages.yml").read_text(encoding="utf-8")
    downloads = re.findall(r"gh release download (.*) --dir _site\n", workflow)
    return {name for line in downloads for name in re.findall(r"--pattern '([\w.-]+)'", line)}


class SiteTest(unittest.TestCase):
    def test_generated_files_are_up_to_date(self):
        for path, expected in build_site.expected_outputs().items():
            with self.subTest(path=str(path.relative_to(ROOT))):
                self.assertTrue(path.is_file(), f"Missing generated file: {path}")
                self.assertEqual(
                    expected,
                    path.read_text(encoding="utf-8"),
                    f"{path.relative_to(ROOT)} is out of date; run `python3 tools/build_site.py`",
                )

    def test_pages_have_search_metadata(self):
        for path, url in PAGES.items():
            with self.subTest(path=path):
                page = parse(path)
                self.assertTrue(10 <= len(page.title) <= 65, f"{len(page.title)}: {page.title}")
                description = page.meta.get("description", "")
                self.assertTrue(70 <= len(description) <= 160, f"{len(description)}: {description}")
                canonical = [link["href"] for link in page.links if link.get("rel") == "canonical"]
                self.assertEqual([url], canonical)
                self.assertEqual(url, page.meta.get("og:url"))
                self.assertTrue(page.meta.get("og:image", "").startswith(BASE_URL + "images/"))

    def test_every_page_offers_a_search_result_icon(self):
        """Google Search reads PNG and ICO site icons, not SVG, and wants a square larger than 48x48.

        The 48 and 192 sizes are drawn from favicon.svg, the real logo with the wave. Only 16 and 32
        come from the simpler favicon-tiny.svg, because the wave blurs there. Redraw: tools/search_icons.py.
        """
        png = (SITE / "favicon-192.png").read_bytes()
        self.assertEqual(b"\x89PNG\r\n\x1a\n", png[:8])
        self.assertEqual((192, 192), struct.unpack(">II", png[16:24]))
        ico = (SITE / "favicon.ico").read_bytes()
        self.assertEqual((0, 1, 3), struct.unpack("<HHH", ico[:6]))
        self.assertEqual([16, 32, 48], sorted(ico[6 + 16 * i] for i in range(3)))
        checked = 0
        for path in sorted(SITE.rglob("*.html")):
            page = parse(path.relative_to(SITE))
            icons = [link["href"] for link in page.links if link.get("rel") == "icon"]
            if not icons:
                continue  # The embedded demo and Google's ownership file have no icon.
            with self.subTest(path=str(path.relative_to(SITE))):
                files = [(path.parent / href).resolve() for href in icons]
                self.assertIn((SITE / "favicon-192.png").resolve(), files)
                self.assertIn((SITE / "favicon.ico").resolve(), files)
                checked += 1
        self.assertGreaterEqual(checked, len(PAGES))

    def test_home_hreflang_alternates_are_reciprocal(self):
        expected = {
            (lang.hreflang, BASE_URL + lang.path) for lang in build_site.HOME_LANGUAGES
        } | {("x-default", BASE_URL)}
        for lang in build_site.HOME_LANGUAGES:
            path = lang.path + "index.html"
            with self.subTest(path=path):
                page = parse(path)
                self.assertEqual(lang.html_lang, page.html_lang)
                alternates = {
                    (link["hreflang"], link["href"])
                    for link in page.links
                    if link.get("rel") == "alternate" and "hreflang" in link
                }
                self.assertEqual(expected, alternates)

    def test_guide_hreflang_alternates_are_reciprocal(self):
        for slug, group in GUIDE_GROUPS.items():
            expected = {
                (build_site.LANGUAGE_BY_CODE[code].hreflang, BASE_URL + rel)
                for code, rel in group
            } | {("x-default", BASE_URL + slug)}
            for code, rel in group:
                path = rel + "index.html"
                with self.subTest(path=path):
                    page = parse(path)
                    self.assertEqual(build_site.LANGUAGE_BY_CODE[code].html_lang, page.html_lang)
                    alternates = {
                        (link["hreflang"], link["href"])
                        for link in page.links
                        if link.get("rel") == "alternate" and "hreflang" in link
                    }
                    self.assertEqual(expected, alternates)

    def test_every_page_has_all_language_picker_links(self):
        expected_codes = {lang.code for lang in build_site.HOME_LANGUAGES}
        for path in PAGES:
            with self.subTest(path=path):
                page = parse(path)
                self.assertEqual(expected_codes, set(page.picker_langs))
                self.assertEqual(len(expected_codes), len(page.picker_langs))

    def test_structured_data_matches_visible_faq(self):
        for path in PAGES:
            with self.subTest(path=path):
                page = parse(path)
                types = {item["@type"] for item in page.json_ld}
                self.assertTrue({"MobileApplication", "FAQPage"}.issubset(types), f"{path}: {types}")
                self.assertTrue(
                    types.issubset({"MobileApplication", "FAQPage", "Article", "BreadcrumbList"}),
                    f"{path}: {types}",
                )
                app = next(item for item in page.json_ld if item["@type"] == "MobileApplication")
                self.assertEqual("0", app["offers"]["price"])
                self.assertNotIn("aggregateRating", app)
                faq = next(item for item in page.json_ld if item["@type"] == "FAQPage")
                questions = [entry["name"] for entry in faq["mainEntity"]]
                self.assertEqual(page.summaries, questions)
                html = (SITE / path).read_text(encoding="utf-8")
                for entry in faq["mainEntity"]:
                    self.assertIn("<p>" + entry["acceptedAnswer"]["text"].replace("&", "&amp;") + "</p>", html)

    def test_local_links_resolve_in_published_site(self):
        images = published_images()
        release_files = published_release_files()
        checked_pages = {
            **PAGES,
            "setup/index.html": BASE_URL + "setup/",
            "chrome-extension/index.html": BASE_URL + "chrome-extension/",
            "mods/index.html": BASE_URL + "mods/",
        }
        for path, url in checked_pages.items():
            with self.subTest(path=path):
                for ref in parse(path).refs:
                    target = urlparse(urljoin(url, ref))
                    if target.netloc != urlparse(BASE_URL).netloc or ref.startswith("#"):
                        continue
                    relative = target.path.removeprefix(urlparse(BASE_URL).path)
                    if relative.startswith("images/") and (SITE / relative).is_file():
                        continue  # site/images/ is published as-is by `cp -R site _site`.
                    if relative.startswith("images/"):
                        name = relative.removeprefix("images/")
                        self.assertIn(name, images, ref)
                        self.assertTrue((ROOT / "docs/images" / name).is_file(), ref)
                    elif relative in release_files:
                        continue
                    else:
                        file = SITE / (relative or "index.html")
                        if relative.endswith("/") or not relative:
                            file = SITE / relative / "index.html"
                        self.assertTrue(file.is_file(), ref)

    def test_sitemap_lists_every_page_and_alternates(self):
        ns = {
            "s": "http://www.sitemaps.org/schemas/sitemap/0.9",
            "x": "http://www.w3.org/1999/xhtml",
        }
        root = ET.parse(SITE / "sitemap.xml").getroot()
        urls = root.findall("s:url", ns)
        locations = {node.find("s:loc", ns).text for node in urls}
        self.assertEqual(set(PAGES.values()), locations)
        home_urls = {BASE_URL + lang.path for lang in build_site.HOME_LANGUAGES}
        expected_home_alts = {
            (lang.hreflang, BASE_URL + lang.path) for lang in build_site.HOME_LANGUAGES
        } | {("x-default", BASE_URL)}
        for node in urls:
            loc = node.find("s:loc", ns).text
            alts = {
                (link.attrib["hreflang"], link.attrib["href"])
                for link in node.findall("x:link", ns)
            }
            if loc in home_urls:
                self.assertEqual(expected_home_alts, alts, loc)
            else:
                matched_slug = next(
                    (s for s in build_site.GUIDE_SLUGS if loc.endswith(s)),
                    None,
                )
                self.assertIsNotNone(matched_slug, loc)
                expected_guide_alts = {
                    (build_site.LANGUAGE_BY_CODE[c].hreflang, BASE_URL + rel)
                    for c, rel in GUIDE_GROUPS[matched_slug]
                } | {("x-default", BASE_URL + matched_slug)}
                self.assertEqual(expected_guide_alts, alts, loc)

    def test_llms_txt_lists_every_home_language(self):
        llms = (SITE / "llms.txt").read_text(encoding="utf-8")
        for lang in build_site.HOME_LANGUAGES:
            self.assertIn(BASE_URL + lang.path, llms)

    def test_root_uses_suggestion_bar_without_auto_redirect(self):
        index_html = (SITE / "index.html").read_text(encoding="utf-8")
        # pages.yml inserts GOOGLE_SITE_VERIFICATION right before <meta name="theme-color".
        self.assertIn('<meta name="theme-color"', index_html)
        self.assertNotIn("location.replace", index_html)
        self.assertIn('id="lang-bar" hidden', index_html)
        for lang in build_site.HOME_LANGUAGES:
            if lang.code == "en":
                continue
            html = (SITE / lang.path / "index.html").read_text(encoding="utf-8")
            self.assertNotIn('id="lang-bar"', html)
            self.assertNotIn("location.replace", html)
        site_js = (SITE / "site.js").read_text(encoding="utf-8")
        self.assertIn("dualsub-site-lang", site_js)
        self.assertIn("navigator.languages", site_js)
        self.assertNotIn("location.replace", site_js)

    def test_setup_page_stays_noindex_and_covers_all_languages(self):
        setup_html = (SITE / "setup/index.html").read_text(encoding="utf-8")
        page = parse("setup/index.html")
        # Installed versions accept a pasted setup link only at this address.
        self.assertIn('"https://hoangkien1703.github.io/dual-sub-replay/setup/" + location.search + "#" + code', setup_html)
        self.assertEqual("noindex", page.meta.get("robots"))
        for lang in build_site.HOME_LANGUAGES:
            self.assertIn(f'value="{lang.code}"', setup_html)

    def test_discord_redirect_page_stays_noindex_and_forwards_to_invite(self):
        discord_html = (SITE / "discord/index.html").read_text(encoding="utf-8")
        page = parse("discord/index.html")
        self.assertEqual("noindex", page.meta.get("robots"))
        self.assertIn(f'content="0; url={build_site.DISCORD_URL}"', discord_html)
        self.assertIn(build_site.DISCORD_URL, page.refs)
        self.assertNotIn("<script", discord_html.lower())
        self.assertNotIn(BASE_URL + "discord/", (SITE / "sitemap.xml").read_text(encoding="utf-8"))

    def test_chrome_extension_page_covers_all_languages(self):
        html = (SITE / "chrome-extension/index.html").read_text(encoding="utf-8")
        page = parse("chrome-extension/index.html")
        self.assertEqual(BASE_URL + "chrome-extension/", next(
            link["href"] for link in page.links if link.get("rel") == "canonical"
        ))
        self.assertIn(
            "https://github.com/hoangkien1703/dual-sub-replay/releases/download/"
            "extension-preview/DualSub-Chrome-extension.zip",
            html,
        )
        script = html.split("var STRINGS = ", 1)[1].split("\n      };", 1)[0]
        blocks = re.split(r'\n        "?([a-z-]+)"?: \{', script)[1:]
        strings = dict(zip(blocks[0::2], blocks[1::2]))
        keys = lambda block: set(re.findall(r"^\s+(\w+): \"", block, re.M))
        used = set(re.findall(r'data-i18n="(\w+)"', html))
        self.assertEqual(len(build_site.HOME_LANGUAGES), len(strings))
        for lang in build_site.HOME_LANGUAGES:
            with self.subTest(lang=lang.code):
                self.assertIn(f'value="{lang.code}"', html)
                self.assertIn(lang.code, strings)
                self.assertEqual(keys(strings["en"]), keys(strings[lang.code]))
                self.assertLessEqual(used, keys(strings[lang.code]))

    def test_mods_guide_covers_all_languages_and_uses_the_apps_names(self):
        html = (SITE / "mods/index.html").read_text(encoding="utf-8")
        page = parse("mods/index.html")
        self.assertEqual(BASE_URL + "mods/", next(
            link["href"] for link in page.links if link.get("rel") == "canonical"
        ))

        def blocks(name):
            script = html.split(f"var {name} = ", 1)[1].split("\n      };", 1)[0]
            parts = re.split(r'\n        "?([a-z-]+)"?: \{', script)[1:]
            return {
                code: {key: json.loads(text) for key, text in re.findall(r'^\s+(\w+): (".*"),?$', body, re.M)}
                for code, body in zip(parts[0::2], parts[1::2])
            }

        strings, labels = blocks("STRINGS"), blocks("LABELS")
        used = set(re.findall(r'data-i18n="(\w+)"', html))
        names = lambda text: set(re.findall(r"\{(\w+)\}", text)) - {"url"}
        self.assertEqual({lang.code for lang in build_site.HOME_LANGUAGES}, set(strings))
        for code, texts in strings.items():
            with self.subTest(lang=code):
                self.assertIn(f'value="{code}"', html)
                self.assertEqual(set(strings["en"]), set(texts))
                self.assertLessEqual(used, set(texts))
                for key, text in texts.items():
                    self.assertEqual(names(strings["en"][key]), names(text), key)
                    self.assertLessEqual(names(text), set(labels["en"]), key)

        # A renamed button in the app must be renamed in the guide too.
        res = ROOT / "app/src/main/res"
        folders = {"en": "values", "zh-cn": "values-zh-rCN", "pt-br": "values-pt-rBR", "id": "values-in"}
        app_names = {
            "settings": "navigation_settings", "levels": "mods_tier_title", "off": "mods_tier_off",
            "mods": "mods_title", "themes": "mods_tier_themes", "widgets": "mods_tier_widgets",
            "scripts": "mods_tier_scripts", "open": "mods_open", "import": "mods_import",
            "line": "ai_chip_explain_line", "screen": "ai_line_on_screen", "explain": "ai_line_explain",
            "grammar": "ai_line_grammar", "badge": "mods_chip_badge", "quiz": "mods_widget_chip",
            "remove": "my_transcript_remove", "reset": "mods_reset_look", "offall": "mods_turn_off_all",
        }
        self.assertEqual({path.name for path in res.glob("values*") if (path / "strings_mods.xml").is_file()},
                         {folders.get(code, f"values-{code}") for code in labels})
        for code, shown in labels.items():
            app = {
                node.get("name"): "".join(node.itertext()).replace("\\'", "'")
                for file in (res / folders.get(code, f"values-{code}")).glob("strings*.xml")
                for node in ET.parse(file).getroot().iter("string")
            }
            with self.subTest(app_language=code):
                for label, name in app_names.items():
                    self.assertEqual(app[name].replace("%1$s", "Line flash quiz"), shown[label], label)
                self.assertEqual((app["explore_title"] + app["explore_beta"]).replace(" ", ""), shown["explore"].replace(" ", ""))

    def test_readme_logo_and_community_order(self):
        readme = (ROOT / "README.md").read_text(encoding="utf-8")
        logo = readme.index('src="site/favicon.svg"')
        self.assertLess(readme.index('<h1 align="center">Linami</h1>'), logo)
        self.assertIn('width="180" height="180"', readme[logo:readme.index(">", logo)])
        self.assertLess(logo, readme.index("## See it in action"))
        self.assertLess(readme.index("dualsub-replay-android-tv.webp"), readme.index("## Join the community"))

    def test_readme_links_to_chrome_extension_page(self):
        readme = (ROOT / "README.md").read_text(encoding="utf-8")
        self.assertIn('href="' + BASE_URL + 'chrome-extension/">Chrome extension</a>', readme)

    def test_language_list_matches_app(self):
        source = LANGUAGES_SOURCE.read_text(encoding="utf-8")
        app_languages = re.findall(r'TranslationLanguageOption\("[^"]+", "([^"]+)"', source)
        page = parse("index.html")
        self.assertEqual(app_languages, page.language_items)
        self.assertIn(
            f"these {len(app_languages)} languages",
            (SITE / "index.html").read_text(encoding="utf-8"),
        )

    def test_holiday_tet_days_match_app(self):
        kotlin = (ROOT / "app/src/main/java/com/kienhoang/dualsubreplay/ui/LunarNewYear.kt").read_text(encoding="utf-8")
        script = (SITE / "site.js").read_text(encoding="utf-8")
        pattern = r'(\d{4}) to mapOf\("vi" to "([\d-]+)", "zh" to "([\d-]+)", "ko" to "([\d-]+)"\)'
        app_days = re.findall(pattern, kotlin)
        site_days = re.findall(r"(\d{4}): \{ vi: '([\d-]+)', zh: '([\d-]+)', ko: '([\d-]+)' \}", script)
        self.assertTrue(app_days)
        self.assertEqual(app_days, site_days)

    def test_holiday_logos_exist(self):
        script = (SITE / "site.js").read_text(encoding="utf-8")
        for name in re.findall(r"'([a-z-]+-logo\.svg)'", script):
            self.assertTrue((SITE / name).is_file(), name)

    def test_home_headline_is_split_in_html(self):
        # The headline animates letter by letter from the first paint, so the
        # letters must be in the HTML, with the full line kept for screen readers.
        for path in HOME_PATHS:
            html = (SITE / path / "index.html").read_text(encoding="utf-8")
            h1 = re.search(r"<h1[^>]*>.*?</h1>", html, re.S).group(0)
            if path.startswith(("zh", "ja")):
                self.assertNotIn('class="char"', h1, path)
                continue
            label = re.search(r'aria-label="([^"]+)"', h1).group(1)
            letters = "".join(re.findall(r'<span class="char"[^>]*>([^<]*)</span>', h1))
            self.assertEqual(label.replace(" ", ""), letters, path)

    def test_hero_releases_finished_animations(self):
        # Keeping a filled transform on each letter can leave gaps on mobile scroll-back.
        css = (SITE / "home.css").read_text(encoding="utf-8")
        for selector in (".hero2 h1.split .char", ".hero2 .stats", ".hero2 .demo"):
            block = re.search(re.escape(selector) + r"\s*\{([^}]*)}", css).group(1)
            self.assertRegex(block, r"animation:\s*(?:hero|demo)-in [^;]* backwards;")

    def test_ocean_lesson_and_empty_collection(self):
        for path in HOME_PATHS:
            html = (SITE / path / "index.html").read_text(encoding="utf-8")
            hero = html.split('class="hero-copy"', 1)[1].split('class="demo"', 1)[0]
            self.assertNotIn('class="eyebrow"', hero, path)
            self.assertEqual(hero.count('class="btn '), 1, path)
            play, apk = hero.find(f'class="play-badge" href="{PLAY_URL}"'), hero.find("DualSub-Replay.apk")
            self.assertTrue(0 < play < apk, f"{path}: Google Play comes first, GitHub second")
            self.assertIn('id="versions"', html, path)
            note = html.split('id="versions"', 1)[1].split('class="versions-move', 1)[0]
            self.assertIn("200", note, f"{path}: the sync limit belongs beside the sign-in promise")
            self.assertNotIn("discussions/259", html, path)
            self.assertIn("data-download-count", hero, path)
            self.assertEqual('id="lesson"' in hero, not bool(path), path)
            self.assertIn('class="save-word"', html, path)
            self.assertIn('id="collection" hidden', html, path)
            self.assertIn('id="word-total"', html, path)
        for name in ("images/ocean-light.webp", "images/ocean-floor.webp", "sample/lesson.mp4"):
            self.assertTrue((SITE / name).is_file(), name)

    def test_google_play_badge_matches_the_page_language(self):
        for page in SITE.rglob("index.html"):
            html = page.read_text(encoding="utf-8")
            badges = re.findall(r'class="play-badge" href="([^"]+)"[^>]*><img src="([^"]+)"[^>]* alt="([^"]+)"', html)
            if not badges:
                continue
            first = page.relative_to(SITE).parts[0]
            code = first if (SITE / "images/google-play" / f"{first}.svg").is_file() else "en"
            for href, src, alt in badges:
                self.assertEqual(PLAY_URL, href, page)
                self.assertEqual(SITE / f"images/google-play/{code}.svg", (page.parent / src).resolve(), page)
                self.assertTrue(alt, page)
            self.assertIn(build_site.PLAY_TRADEMARK, html, page)

    def test_home_demo_lines_are_prefilled(self):
        demo = build_site.load_demo_data()
        self.assertTrue(demo)
        for path in HOME_PATHS:
            html = (SITE / path / "index.html").read_text(encoding="utf-8")
            lines = re.search(r'<ol class="lines2" id="lines"[^>]*>(.*?)</ol>', html, re.S).group(1)
            self.assertIn('class="ln on"', lines, path)

    def test_github_star_pill_and_post_download_toast(self):
        css = (SITE / "home.css").read_text(encoding="utf-8")
        self.assertNotIn(".nav2 .gh span {\n    display: none;", css)
        self.assertIn('.nav2 .gh span[data-stars]:not([hidden])::before', css)
        self.assertIn(".star-toast", css)
        js = (SITE / "downloads.js").read_text(encoding="utf-8")
        self.assertIn("star-toast", js)
        for lang in build_site.HOME_LANGUAGES:
            self.assertIn(f"'{lang.code}':", js, lang.code)


if __name__ == "__main__":
    unittest.main()
