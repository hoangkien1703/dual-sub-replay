"""Checks for tools/usage_estimate.py, the no-tracking user estimate (docs/project/user-estimates.md)."""

import datetime as dt
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import usage_estimate  # noqa: E402

UTC = dt.timezone.utc


def release(tag, published, checks=0, apk=0, patches=()):
    assets = [{"name": "DualSub-Replay.apk", "download_count": apk}, {"name": "DualSub-Replay.apk.sha256", "download_count": 4}]
    if checks is not None:
        assets.append({"name": "update-info.json", "download_count": checks})
    assets += [{"name": f"update-from-v{i}.patch", "download_count": n} for i, n in enumerate(patches)]
    return {"tag_name": tag, "published_at": published, "prerelease": False, "draft": False, "assets": assets}


RELEASES = [
    release("v1.0.1", "2026-12-07T00:00:00Z", checks=110, apk=60, patches=(3, 1)),
    release("v1.0.0", "2026-12-01T00:00:00Z", checks=None, apk=40),
    {"tag_name": "preview", "published_at": "2026-12-02T00:00:00Z", "prerelease": True, "assets": [{"name": "x.apk", "download_count": 99}]},
    {"tag_name": "untagged-1", "published_at": None, "draft": True, "assets": []},
]


class SnapshotTest(unittest.TestCase):
    def test_totals_skip_previews_drafts_and_checksums(self):
        row = usage_estimate.snapshot_row(RELEASES, dt.datetime(2026, 12, 8, 16, 41, tzinfo=UTC))
        self.assertEqual(
            row,
            {
                "taken_at": "2026-12-08T16:41:00Z",
                "releases": 2,
                "newest_tag": "v1.0.1",
                "update_checks_total": 110,
                "apk_total": 100,
                "patch_total": 4,
                "patch_files": 2,
            },
        )

    def test_same_day_replaces_and_file_round_trips(self):
        first = usage_estimate.snapshot_row(RELEASES, dt.datetime(2026, 12, 8, 1, 0, tzinfo=UTC))
        again = usage_estimate.snapshot_row(RELEASES, dt.datetime(2026, 12, 8, 16, 0, tzinfo=UTC))
        rows = usage_estimate.add_snapshot(usage_estimate.add_snapshot([], first), again)
        self.assertEqual([r["taken_at"] for r in rows], ["2026-12-08T16:00:00Z"])
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "snapshots.csv"
            usage_estimate.write_rows(path, rows)
            self.assertEqual(usage_estimate.read_rows(path)[0]["newest_tag"], "v1.0.1")
            self.assertEqual(usage_estimate.read_rows(Path(folder) / "missing.csv"), [])


class DailyTest(unittest.TestCase):
    def row(self, taken_at, releases, checks, apk, patch, patch_files):
        return {
            "taken_at": taken_at,
            "releases": str(releases),
            "newest_tag": "v",
            "update_checks_total": str(checks),
            "apk_total": str(apk),
            "patch_total": str(patch),
            "patch_files": str(patch_files),
        }

    def test_day_without_release(self):
        rows = [self.row("2026-12-08T16:41:00Z", 178, 9000, 10000, 1600, 1065), self.row("2026-12-09T16:41:00Z", 178, 9300, 10040, 1610, 1065)]
        self.assertEqual(
            usage_estimate.daily_numbers(rows),
            [{"day": "2026-12-09", "hours": 24.0, "new_releases": 0, "update_checks": 300, "downloads": 50}],
        )

    def test_release_day_takes_out_robot_downloads_and_scales_to_a_day(self):
        rows = [self.row("2026-12-08T16:41:00Z", 178, 9000, 10000, 1600, 1065), self.row("2026-12-09T04:41:00Z", 179, 9165, 10075, 1630, 1080)]
        # One release run: 15 APK + 15 update-info.json robot downloads, 15 new patch files.
        self.assertEqual(
            usage_estimate.daily_numbers(rows),
            [{"day": "2026-12-09", "hours": 12.0, "new_releases": 1, "update_checks": 300, "downloads": 150}],
        )

    def test_robot_downloads_cap_at_fifteen_sources(self):
        self.assertEqual(usage_estimate.robot_downloads(3, 2), 7)
        self.assertEqual(usage_estimate.robot_downloads(100, 2), 30)


class EstimateTest(unittest.TestCase):
    def test_counts_spread_over_the_days_a_release_was_newest(self):
        weeks = usage_estimate.weekly_estimate(RELEASES, dt.datetime(2026, 12, 9, 0, 0, tzinfo=UTC))
        self.assertEqual([w["week"] for w in weeks], ["2026-11-30", "2026-12-07"])
        # v1.0.0: 40 APK over 6 days, minus 1 robot download (v1.0.1 built patches): 6.5 a day.
        self.assertEqual(weeks[0]["downloads_per_day"], 6)
        self.assertEqual(weeks[0]["update_checks_per_day"], "")
        # v1.0.1: 60 APK + (4 - 2) patch downloads, 110 checks, over 2 days.
        self.assertEqual(weeks[1]["downloads_per_day"], 31)
        self.assertEqual(weeks[1]["update_checks_per_day"], 55)


if __name__ == "__main__":
    unittest.main()
