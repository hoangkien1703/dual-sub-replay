"""Checks for tools/download_badge.py, the README downloads badge."""

import io
import json
import sys
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import download_badge  # noqa: E402

RELEASES = [
    {
        "tag_name": "v1.8.35",
        "prerelease": False,
        "assets": [
            {"name": "DualSub-Replay.apk", "download_count": 22},
            {"name": "DualSub-Replay.apk.sha256", "download_count": 2},
            {"name": "update-from-v1.8.34.patch", "download_count": 3},
            {"name": "update-info.json", "download_count": 40},
        ],
    },
    {
        "tag_name": "preview",
        "prerelease": True,
        "assets": [{"name": "DualSub-Replay-PR216-build700-preview.apk", "download_count": 9}],
    },
    {"tag_name": "v0.9.4", "prerelease": False, "assets": [{"name": "DualSub-Replay.apk", "download_count": 5}]},
]


def play_html_with_installs(install_tuple):
    payload = [None, [None, None, [None] * 13 + [install_tuple]]]
    return (
        "<script class=\"ds:5\">AF_initDataCallback({key: 'ds:5', hash: '11', "
        f"data:{json.dumps(payload)}, sideChannel: {{}}}});</script>"
    )


class DownloadBadgeTest(unittest.TestCase):
    def test_counts_only_apks_and_patches_of_published_releases(self):
        self.assertEqual(30, download_badge.count_downloads(RELEASES))

    def test_reads_slurped_pages_and_a_single_page(self):
        pages = json.dumps([RELEASES[:2], RELEASES[2:]])
        self.assertEqual(RELEASES, download_badge.releases_from(pages))
        self.assertEqual(RELEASES, download_badge.releases_from(json.dumps(RELEASES)))

    def test_short_number_matches_shields(self):
        cases = {7: "7", 999: "999", 1000: "1k", 5627: "5.6k", 7858: "7.9k", 12_345: "12.3k", 2_000_000: "2M"}
        for number, text in cases.items():
            with self.subTest(number=number):
                self.assertEqual(text, download_badge.short_number(number))

    def test_badge_is_a_shields_endpoint(self):
        self.assertEqual(
            {"schemaVersion": 1, "label": "downloads", "message": "5.6k", "color": "brightgreen"},
            download_badge.badge(5627),
        )

    def test_parse_play_installs_extracts_exact_count_from_ds5(self):
        self.assertEqual(96, download_badge.parse_play_installs(play_html_with_installs(["50+", 50, 96, "50+"])))
        self.assertEqual(
            540_119_943,
            download_badge.parse_play_installs(play_html_with_installs(["500,000,000+", 500_000_000, 540_119_943, "500M+"])),
        )

    def test_parse_play_installs_rejects_malformed_or_missing_entries(self):
        self.assertIsNone(download_badge.parse_play_installs("<html>no callback</html>"))
        self.assertIsNone(download_badge.parse_play_installs(play_html_with_installs(["50", 50, 96])))
        self.assertIsNone(download_badge.parse_play_installs(play_html_with_installs(["50+", 50, 40])))
        self.assertIsNone(download_badge.parse_play_installs(play_html_with_installs(["50+", 50, True])))

    def test_resolve_play_installs_falls_back_to_previous_on_fetch_or_parse_error(self):
        warnings = []

        def failing_play(url, _max_bytes):
            if "download-stats.json" in url:
                return json.dumps({"github": 17357, "play": 96, "total": 17453})
            raise OSError("network down")

        self.assertEqual(
            96,
            download_badge.resolve_play_installs(
                "com.kienhoang.dualsubreplay.play",
                previous_stats_url="https://linamiapp.com/download-stats.json",
                fetcher=failing_play,
                warn=warnings.append,
            ),
        )
        self.assertEqual(1, len(warnings))

        warnings.clear()

        def broken_markup(url, _max_bytes):
            if "download-stats.json" in url:
                return json.dumps({"github": 17357, "play": 96, "total": 17453})
            return "<html>changed markup</html>"

        self.assertEqual(
            96,
            download_badge.resolve_play_installs(
                "com.kienhoang.dualsubreplay.play",
                previous_stats_url="https://linamiapp.com/download-stats.json",
                fetcher=broken_markup,
                warn=warnings.append,
            ),
        )
        self.assertEqual(1, len(warnings))

    def test_resolve_play_installs_never_drops_below_previous(self):
        warnings = []

        def stale_play(url, _max_bytes):
            if "download-stats.json" in url:
                return json.dumps({"github": 17357, "play": 120, "total": 17477})
            return play_html_with_installs(["50+", 50, 96, "50+"])

        self.assertEqual(
            120,
            download_badge.resolve_play_installs(
                "com.kienhoang.dualsubreplay.play",
                previous_stats_url="https://linamiapp.com/download-stats.json",
                fetcher=stale_play,
                warn=warnings.append,
            ),
        )
        self.assertEqual(1, len(warnings))

    def test_resolve_play_installs_uses_fresh_higher_count_and_handles_missing_previous(self):
        warnings = []

        def fresh_play(url, _max_bytes):
            if "download-stats.json" in url:
                raise OSError("404 first deploy")
            return play_html_with_installs(["100+", 100, 142, "100+"])

        self.assertEqual(
            142,
            download_badge.resolve_play_installs(
                "com.kienhoang.dualsubreplay.play",
                previous_stats_url="https://linamiapp.com/download-stats.json",
                fetcher=fresh_play,
                warn=warnings.append,
            ),
        )
        self.assertEqual([], warnings)

    def test_main_writes_combined_badge_and_stats_json(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            stats_path = Path(tmpdir) / "download-stats.json"
            stdout = io.StringIO()
            with (
                mock.patch.object(sys, "stdin", io.StringIO(json.dumps(RELEASES))),
                mock.patch.object(download_badge, "resolve_play_installs", return_value=70),
                redirect_stdout(stdout),
            ):
                download_badge.main(
                    [
                        "--play-package",
                        "com.kienhoang.dualsubreplay.play",
                        "--stats-out",
                        str(stats_path),
                    ]
                )
            self.assertEqual(
                {"schemaVersion": 1, "label": "downloads", "message": "100", "color": "brightgreen"},
                json.loads(stdout.getvalue()),
            )
            self.assertEqual(
                {"github": 30, "play": 70, "total": 100},
                json.loads(stats_path.read_text(encoding="utf-8")),
            )

    def test_site_script_counts_the_same_files_and_reads_combined_stats(self):
        root = Path(__file__).resolve().parents[2]
        script = (root / "site/downloads.js").read_text(encoding="utf-8")
        for suffix in download_badge.COUNTED_SUFFIXES:
            self.assertIn(f"'{suffix}'", script)
        self.assertIn("release.prerelease", script)
        self.assertIn("download-stats.json", script)
        workflow = (root / ".github/workflows/pages.yml").read_text(encoding="utf-8")
        self.assertIn("--play-package com.kienhoang.dualsubreplay.play", workflow)
        self.assertIn("--previous-stats-url https://linamiapp.com/download-stats.json", workflow)
        self.assertIn("--stats-out _site/download-stats.json", workflow)


if __name__ == "__main__":
    unittest.main()
