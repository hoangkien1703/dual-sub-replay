#!/usr/bin/env python3
"""
Write the README's downloads badge as a shields.io endpoint file and optional stats JSON.

Reads the releases API pages that `gh api --paginate --slurp` prints on stdin and writes
{"schemaVersion": 1, "label": "downloads", "message": "17.5k", ...} on stdout. pages.yml
publishes it as downloads.json on the site, and the README badge reads it through
https://img.shields.io/endpoint. When --play-package is set, it also reads the Google Play
listing's install count (with fallback to the previous published download-stats.json on error)
and adds it to the GitHub total.

Only real GitHub downloads count (owner pick 2026-11-11): the APK and the update patches that
replace it for phones that update. Not update-info.json (the app reads it once a day to check for
a new version), not the .sha256 files, and not the `preview` prerelease that holds PR test builds.
site/downloads.js counts GitHub the same way and adds the daily Play count from download-stats.json.
"""

import argparse
import json
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

COUNTED_SUFFIXES = (".apk", ".patch")
PLAY_URL_TEMPLATE = "https://play.google.com/store/apps/details?id={package}&hl=en"
PACKAGE_RE = re.compile(r"^[A-Za-z0-9_.]+$")
DS5_DATA_RE = re.compile(r"AF_initDataCallback\(\{key:\s*'ds:5'[^<]*?data:\s*")
MAX_PLAY_HTML_BYTES = 5 * 1024 * 1024
MAX_STATS_JSON_BYTES = 64 * 1024


def releases_from(text):
    """The releases in `--slurp` output (a list of pages) or in one page (a list of releases)."""
    data = json.loads(text)
    if data and all(isinstance(page, list) for page in data):
        return [release for page in data for release in page]
    return data


def count_downloads(releases):
    return sum(
        asset["download_count"]
        for release in releases
        if not release.get("prerelease") and not release.get("draft")
        for asset in release.get("assets", [])
        if asset["name"].endswith(COUNTED_SUFFIXES)
    )


def parse_play_installs(html):
    """Extract Google Play's exact install count from the ds:5 AF_initDataCallback payload."""
    decoder = json.JSONDecoder()
    for match in DS5_DATA_RE.finditer(html):
        try:
            data, _ = decoder.raw_decode(html, match.end())
        except json.JSONDecodeError:
            continue
        try:
            entry = data[1][2][13]
        except (IndexError, TypeError):
            continue
        if (
            isinstance(entry, list)
            and len(entry) >= 3
            and isinstance(entry[0], str)
            and entry[0].endswith("+")
            and isinstance(entry[1], int)
            and not isinstance(entry[1], bool)
            and entry[1] >= 0
            and isinstance(entry[2], int)
            and not isinstance(entry[2], bool)
            and entry[2] >= entry[1]
        ):
            return entry[2]
    return None


def fetch_text(url, max_bytes, timeout=15):
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https":
        raise ValueError(f"Refusing non-HTTPS URL: {url}")
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        raw = resp.read(max_bytes + 1)
    if len(raw) > max_bytes:
        raise ValueError(f"Response from {url} exceeded {max_bytes} bytes")
    return raw.decode("utf-8", "replace")


def fetch_previous_play_installs(url, fetcher=fetch_text):
    if not url:
        return 0
    try:
        data = json.loads(fetcher(url, MAX_STATS_JSON_BYTES))
    except (OSError, ValueError, urllib.error.URLError):
        return 0
    play = data.get("play") if isinstance(data, dict) else None
    if isinstance(play, int) and not isinstance(play, bool) and play >= 0:
        return play
    return 0


def resolve_play_installs(package, previous_stats_url=None, fetcher=fetch_text, warn=None):
    if not PACKAGE_RE.fullmatch(package):
        raise ValueError(f"Invalid Android package name: {package}")
    previous = fetch_previous_play_installs(previous_stats_url, fetcher=fetcher)
    url = PLAY_URL_TEMPLATE.format(package=package)
    try:
        html = fetcher(url, MAX_PLAY_HTML_BYTES)
    except (OSError, ValueError, urllib.error.URLError) as exc:
        if warn:
            warn(f"Could not fetch Google Play listing ({exc}); using previous count {previous}.")
        return previous
    parsed = parse_play_installs(html)
    if parsed is None:
        if warn:
            warn(f"Could not parse Google Play install count; using previous count {previous}.")
        return previous
    if parsed < previous:
        if warn:
            warn(f"Google Play install count ({parsed}) was below previous ({previous}); keeping {previous}.")
        return previous
    return parsed


def short_number(n):
    """5627 -> "5.6k", like shields.io's own download badges."""
    for size, unit in ((1_000_000, "M"), (1_000, "k")):
        if n >= size:
            text = f"{n / size:.1f}".removesuffix(".0")
            return text + unit
    return str(n)


def badge(total):
    return {
        "schemaVersion": 1,
        "label": "downloads",
        "message": short_number(total),
        "color": "brightgreen",
    }


def stats_payload(github_total, play_total):
    return {
        "github": github_total,
        "play": play_total,
        "total": github_total + play_total,
    }


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--play-package", help="Google Play package name to include in the total.")
    parser.add_argument(
        "--previous-stats-url",
        help="Previously published download-stats.json URL used as fallback if Google Play fetch fails.",
    )
    parser.add_argument("--stats-out", help="Optional path to write {github, play, total} JSON.")
    args = parser.parse_args(argv)

    github_total = count_downloads(releases_from(sys.stdin.read()))
    if github_total <= 0:
        sys.exit("No downloads counted; the releases API reply looks wrong.")

    play_total = 0
    if args.play_package:
        play_total = resolve_play_installs(
            args.play_package,
            previous_stats_url=args.previous_stats_url,
            warn=lambda msg: sys.stderr.write(f"::warning::{msg}\n"),
        )

    total = github_total + play_total
    if args.stats_out:
        Path(args.stats_out).write_text(
            json.dumps(stats_payload(github_total, play_total)) + "\n",
            encoding="utf-8",
        )

    json.dump(badge(total), sys.stdout)
    sys.stdout.write("\n")


if __name__ == "__main__":
    main()
