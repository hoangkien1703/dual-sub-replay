#!/usr/bin/env python3
"""
Estimate how many people use the app from GitHub's release download counts, without tracking.

The app has no analytics (README, PRIVACY.md and the site promise it). What GitHub counts anyway:

- `update-info.json`: the GitHub build fetches it from the newest release at most once a day per
  phone, when the app opens (update reminders are on by default). Its count is close to "phones
  that opened the app that day".
- `DualSub-Replay.apk` and `update-from-*.patch`: real downloads, new installs and updates mixed.

Our own robots download assets too, so each figure takes them out:

- Every *Release app* run downloads the APK and update-info.json of the 15 releases before it
  (to build update patches): minus up to 15 of each per new release.
- Each patch file gets about one download from a scraper: minus one per patch file.

Commands (all read `gh api --paginate --slurp "repos/OWNER/REPO/releases?per_page=100"` output):

  snapshot CSV    add (or replace) today's row of running totals in CSV; usage-snapshot.yml runs
                  it once a day and keeps the file on the `usage-stats` branch.
  daily CSV       per-day numbers from the saved snapshots (exact, no releases needed on stdin).
  estimate        per-week numbers from the releases alone (each release's counts spread over the
                  time it was the newest): works for any past period, less exact.

docs/project/user-estimates.md explains the method, its limits and the numbers so far.
"""

import argparse
import collections
import csv
import datetime as dt
import json
import sys
from pathlib import Path

# Release app downloads this many earlier releases to build update patches (release-on-main.yml).
PATCH_SOURCES = 15
FIELDS = [
    "taken_at",
    "releases",
    "newest_tag",
    "update_checks_total",
    "apk_total",
    "patch_total",
    "patch_files",
]


def releases_from(text):
    """The releases in `--slurp` output (a list of pages) or in one page (a list of releases)."""
    data = json.loads(text)
    if data and all(isinstance(page, list) for page in data):
        return [release for page in data for release in page]
    return data


def official(releases):
    """Published app releases, oldest first (no drafts, no `preview`, no extension prereleases)."""
    kept = [
        r
        for r in releases
        if r.get("published_at") and not r.get("draft") and not r.get("prerelease") and r.get("tag_name", "").startswith("v")
    ]
    return sorted(kept, key=lambda r: r["published_at"])


def asset_counts(release):
    counts = collections.Counter()
    for asset in release.get("assets", []):
        name, n = asset["name"], asset["download_count"]
        if name == "update-info.json":
            counts["checks"] += n
        elif name.endswith(".apk"):
            counts["apk"] += n
        elif name.endswith(".patch"):
            counts["patch"] += n
            counts["patch_files"] += 1
    return counts


def parse_time(text):
    return dt.datetime.fromisoformat(text.replace("Z", "+00:00"))


def snapshot_row(releases, now):
    kept = official(releases)
    totals = collections.Counter()
    for release in kept:
        totals.update(asset_counts(release))
    return {
        "taken_at": now.strftime("%Y-%m-%dT%H:%M:%SZ"),
        "releases": len(kept),
        "newest_tag": kept[-1]["tag_name"] if kept else "",
        "update_checks_total": totals["checks"],
        "apk_total": totals["apk"],
        "patch_total": totals["patch"],
        "patch_files": totals["patch_files"],
    }


def read_rows(path):
    if not path.exists() or path.stat().st_size == 0:
        return []
    with path.open(newline="") as handle:
        return list(csv.DictReader(handle))


def write_rows(path, rows):
    with path.open("w", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=FIELDS, lineterminator="\n")
        writer.writeheader()
        writer.writerows(rows)


def add_snapshot(rows, row):
    """Rows plus `row`; a second run on the same UTC day replaces that day's row."""
    day = row["taken_at"][:10]
    return [r for r in rows if r["taken_at"][:10] != day] + [row]


def robot_downloads(releases_before, new_releases):
    """APK (and update-info.json) downloads the Release app runs made for `new_releases` releases."""
    return sum(min(PATCH_SOURCES, releases_before + i) for i in range(new_releases))


def daily_numbers(rows):
    """Per-day figures between consecutive snapshots, scaled to 24 hours."""
    out = []
    for before, after in zip(rows, rows[1:]):
        hours = (parse_time(after["taken_at"]) - parse_time(before["taken_at"])).total_seconds() / 3600
        if hours <= 0:
            continue
        new_releases = int(after["releases"]) - int(before["releases"])
        robots = robot_downloads(int(before["releases"]), max(new_releases, 0))
        new_patch_files = max(int(after["patch_files"]) - int(before["patch_files"]), 0)
        checks = int(after["update_checks_total"]) - int(before["update_checks_total"]) - robots
        downloads = (
            int(after["apk_total"]) - int(before["apk_total"]) - robots
            + int(after["patch_total"]) - int(before["patch_total"]) - new_patch_files
        )
        scale = 24 / hours
        out.append(
            {
                "day": after["taken_at"][:10],
                "hours": round(hours, 1),
                "new_releases": new_releases,
                "update_checks": round(max(checks, 0) * scale),
                "downloads": round(max(downloads, 0) * scale),
            }
        )
    return out


def weekly_estimate(releases, now):
    """Average per day for each week (Monday start, UTC), from the releases alone."""
    kept = official(releases)
    per_day = collections.defaultdict(collections.Counter)
    for i, release in enumerate(kept):
        start = parse_time(release["published_at"])
        end = parse_time(kept[i + 1]["published_at"]) if i + 1 < len(kept) else now
        span = (end - start).total_seconds()
        if span <= 0:
            continue
        counts = asset_counts(release)
        # Only runs that built patches (from 2026-11-08) downloaded earlier releases.
        robots = sum(1 for later in kept[i + 1 : i + 1 + PATCH_SOURCES] if asset_counts(later)["patch_files"])
        net = {
            "downloads": max(counts["apk"] - robots, 0) + max(counts["patch"] - counts["patch_files"], 0),
            "update_checks": max(counts["checks"] - robots, 0),
        }
        has_checks = any(a["name"] == "update-info.json" for a in release.get("assets", []))
        moment = start
        while moment < end:
            midnight = dt.datetime.combine(moment.date() + dt.timedelta(days=1), dt.time(), tzinfo=dt.timezone.utc)
            step_end = min(end, midnight)
            share = (step_end - moment).total_seconds() / span
            per_day[moment.date()]["downloads"] += net["downloads"] * share
            if has_checks:
                per_day[moment.date()]["update_checks"] += net["update_checks"] * share
                per_day[moment.date()]["check_days"] += (step_end - moment).total_seconds() / 86400
            per_day[moment.date()]["days"] += (step_end - moment).total_seconds() / 86400
            moment = step_end
    weeks = collections.defaultdict(collections.Counter)
    for day, counts in per_day.items():
        weeks[day - dt.timedelta(days=day.weekday())].update(counts)
    out = []
    for week in sorted(weeks):
        counts = weeks[week]
        out.append(
            {
                "week": week.isoformat(),
                "days": round(counts["days"], 1),
                "update_checks_per_day": round(counts["update_checks"] / counts["check_days"]) if counts["check_days"] >= 1 else "",
                "downloads_per_day": round(counts["downloads"] / counts["days"]),
            }
        )
    return out


def print_table(rows):
    if not rows:
        print("Not enough data yet.")
        return
    writer = csv.DictWriter(sys.stdout, fieldnames=list(rows[0]), lineterminator="\n")
    writer.writeheader()
    writer.writerows(rows)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    snap = commands.add_parser("snapshot", help="add today's totals to CSV (releases JSON on stdin)")
    snap.add_argument("csv", type=Path)
    daily = commands.add_parser("daily", help="per-day numbers from the saved snapshots")
    daily.add_argument("csv", type=Path)
    commands.add_parser("estimate", help="per-week numbers from the releases (releases JSON on stdin)")
    args = parser.parse_args(argv)
    now = dt.datetime.now(dt.timezone.utc)

    if args.command == "snapshot":
        row = snapshot_row(releases_from(sys.stdin.read()), now)
        if row["releases"] == 0 or row["apk_total"] <= 0:
            sys.exit("No releases counted; the releases API reply looks wrong.")
        write_rows(args.csv, add_snapshot(read_rows(args.csv), row))
        print(", ".join(f"{k}={v}" for k, v in row.items()))
    elif args.command == "daily":
        print_table(daily_numbers(read_rows(args.csv)))
    else:
        print_table(weekly_estimate(releases_from(sys.stdin.read()), now))


if __name__ == "__main__":
    main()
