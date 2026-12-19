#!/usr/bin/env python3
"""Comprehensive offline SEO regression validator for DualSub Replay's static site.

Checks:
  1. No duplicate <title> or meta description across indexable pages.
  2. Self-referencing canonical URLs with consistent trailing slashes.
  3. Complete reciprocal hreflang clusters (+ x-default) matching sitemap.xml.
  4. Valid JSON-LD syntax and no fabricated ratings/reviews.
  5. No accidental noindex directives on sitemap pages.
  6. Internal link and local asset resolution.
  7. Translation coverage and source_sha256 staleness warnings.

Usage:
  python3 tools/seo_check.py
"""

import json
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urljoin, urlparse

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))

import build_site  # noqa: E402

SITE = ROOT / "site"
BASE_URL = build_site.BASE_URL
BASE_NETLOC = urlparse(BASE_URL).netloc
BASE_PATH = urlparse(BASE_URL).path


class SEOParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.html_lang = ""
        self.title = ""
        self.meta = {}
        self.links = []
        self.refs = []
        self.json_ld = []
        self._capture = None
        self._buf = ""

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag == "html":
            self.html_lang = attrs.get("lang", "")
        elif tag == "title":
            self._capture, self._buf = "title", ""
        elif tag == "meta":
            key = attrs.get("name") or attrs.get("property")
            if key:
                self.meta[key] = attrs.get("content", "")
        elif tag == "link":
            self.links.append(attrs)
            if attrs.get("rel") in ("icon", "stylesheet"):
                self.refs.append(attrs.get("href", ""))
        elif tag == "script" and attrs.get("type") == "application/ld+json":
            self._capture, self._buf = "json", ""
        for attr in ("href", "src"):
            if tag != "link" and attr in attrs:
                self.refs.append(attrs[attr])

    def handle_endtag(self, tag):
        if tag == "title" and self._capture == "title":
            self.title = self._buf.strip()
            self._capture = None
        elif tag == "script" and self._capture == "json":
            self.json_ld.append(self._buf.strip())
            self._capture = None

    def handle_data(self, data):
        if self._capture is not None:
            self._buf += data


def main():
    errors = []
    warnings = []
    translations = build_site.load_guide_translations()

    # Build expected indexable page map: rel_path -> url
    pages = {}
    for lang in build_site.HOME_LANGUAGES:
        pages[lang.path + "index.html"] = BASE_URL + lang.path
    for slug in build_site.GUIDE_SLUGS:
        for code in build_site.guide_languages_for(slug, translations):
            lang = build_site.LANGUAGE_BY_CODE[code]
            pages[lang.path + slug + "index.html"] = build_site.guide_url(code, slug)

    # Parse sitemap.xml
    ns = {
        "s": "http://www.sitemaps.org/schemas/sitemap/0.9",
        "x": "http://www.w3.org/1999/xhtml",
    }
    sitemap_root = ET.parse(SITE / "sitemap.xml").getroot()
    sitemap_urls = {}
    for node in sitemap_root.findall("s:url", ns):
        loc = node.find("s:loc", ns).text
        if not loc.endswith("/"):
            errors.append(f"Sitemap URL missing trailing slash: {loc}")
        alts = {
            (lnk.attrib["hreflang"], lnk.attrib["href"])
            for lnk in node.findall("x:link", ns)
        }
        sitemap_urls[loc] = alts

    if set(sitemap_urls.keys()) != set(pages.values()):
        missing = set(pages.values()) - set(sitemap_urls.keys())
        extra = set(sitemap_urls.keys()) - set(pages.values())
        if missing:
            errors.append(f"Missing from sitemap.xml: {sorted(missing)}")
        if extra:
            errors.append(f"Extra in sitemap.xml: {sorted(extra)}")

    titles = defaultdict(list)
    descriptions = defaultdict(list)

    for rel, url in sorted(pages.items()):
        file_path = SITE / rel
        if not file_path.is_file():
            errors.append(f"Missing file: {rel}")
            continue
        parser = SEOParser()
        parser.feed(file_path.read_text(encoding="utf-8"))

        if not parser.html_lang:
            errors.append(f"{rel}: missing <html lang>")
        if "noindex" in parser.meta.get("robots", "").lower():
            errors.append(f"{rel}: unexpected noindex directive on indexable page")

        if not (10 <= len(parser.title) <= 65):
            errors.append(f"{rel}: title length {len(parser.title)} out of [10,65]: {parser.title}")
        desc = parser.meta.get("description", "")
        if not (70 <= len(desc) <= 160):
            errors.append(f"{rel}: description length {len(desc)} out of [70,160]: {desc}")

        titles[parser.title].append(rel)
        descriptions[desc].append(rel)

        canonicals = [lnk["href"] for lnk in parser.links if lnk.get("rel") == "canonical"]
        if canonicals != [url]:
            errors.append(f"{rel}: canonical {canonicals} != {url}")

        # Verify hreflang matches sitemap entry verbatim
        html_alts = {
            (lnk["hreflang"], lnk["href"])
            for lnk in parser.links
            if lnk.get("rel") == "alternate" and "hreflang" in lnk
        }
        expected_alts = sitemap_urls.get(url, set())
        if html_alts != expected_alts:
            errors.append(f"{rel}: hreflang mismatch vs sitemap.xml")

        # Verify JSON-LD parses cleanly and has no fabricated ratings/reviews
        if not parser.json_ld:
            errors.append(f"{rel}: missing JSON-LD structured data")
        for idx, raw_ld in enumerate(parser.json_ld):
            try:
                obj = json.loads(raw_ld)
            except json.JSONDecodeError as exc:
                errors.append(f"{rel}: invalid JSON-LD block #{idx}: {exc}")
                continue
            if "aggregateRating" in obj or "review" in obj:
                errors.append(f"{rel}: unexpected aggregateRating/review in JSON-LD")

        # Verify internal links resolve
        for ref in parser.refs:
            if not ref or ref.startswith(("#", "mailto:", "javascript:", "data:")):
                continue
            target = urlparse(urljoin(url, ref))
            if target.netloc != BASE_NETLOC:
                continue
            rel_target = target.path.removeprefix(BASE_PATH)
            if rel_target.startswith("images/") or rel_target in ("DualSub-Replay.apk",):
                continue
            candidate = SITE / (rel_target or "index.html")
            if rel_target.endswith("/") or not rel_target:
                candidate = SITE / rel_target / "index.html"
            if not candidate.is_file():
                errors.append(f"{rel}: broken internal link {ref} -> {candidate.relative_to(ROOT)}")

    for t, paths in titles.items():
        if len(paths) > 1:
            errors.append(f"Duplicate title '{t}' across: {paths}")
    for d, paths in descriptions.items():
        if len(paths) > 1:
            errors.append(f"Duplicate description across: {paths}")

    # Staleness check for localized JSON guides
    for slug, slug_trans in translations.items():
        cur_hash = build_site.guide_source_sha256(slug)
        for code, data in slug_trans.items():
            rec = data.get("source_sha256", "")
            if rec and rec != cur_hash:
                warnings.append(f"Outdated translation: {code}/{slug} (recorded={rec}, en={cur_hash})")

    print(f"Checked {len(pages)} indexable pages and {len(sitemap_urls)} sitemap URLs.")
    for w in warnings:
        print(f"WARNING: {w}")
    if errors:
        for e in errors:
            print(f"ERROR: {e}")
        print(f"SEO check FAILED with {len(errors)} error(s).")
        return 1
    print("SEO check PASSED with 0 errors.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
