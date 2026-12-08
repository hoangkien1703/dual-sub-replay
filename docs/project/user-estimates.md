# How many people use the app (without tracking anyone)

The app has no analytics, no account and no project server, and README, `PRIVACY.md` and the site
promise "no tracking". So we never count people directly. We estimate from numbers GitHub already
counts for every public release. Read this page before answering "how many users do we have?", and
add a line to [Numbers so far](#numbers-so-far) when you work out new numbers.

Owner decision (2026-12-08): estimate only, no tracking in the app. After the public Google Play
launch, Play Console's own statistics (installs, active devices, uninstalls, countries) cover the
Play build; it needs no code from us. Rejected: an analytics SDK (breaks the promise, adds a Play
data-safety entry) and an opt-in "count me" ping (needs a server and a prompt, and few people say
yes, so the number would still be a guess).

## The signals

| GitHub counts | What it means | Robot downloads to take out |
| --- | --- | --- |
| `update-info.json` of the newest release | The GitHub build fetches it **at most once a day per phone, when the app opens** (since v1.8.10, 2026-10-30; update reminders are on by default). So per day it is close to "phones that opened the app that day". | Each *Release app* run downloads it from the 15 releases before (to build patches): up to 15 per release. |
| `DualSub-Replay.apk` | New installs (site, README, releases page) plus updates from phones that are too far behind for a patch or have no patch. | The same 15 per release run; `pages.yml` also downloads the newest APK on every run (about 1 to 3 a day). |
| `update-from-vX.patch` | Updates from one of the last 15 versions (about 3 MB instead of the whole APK). | About 1 per patch file (a scraper). |
| `.apk.sha256` | Nothing useful. | |

`tools/usage_estimate.py` applies these corrections. The `preview` prerelease (PR test builds) and
the extension prerelease are left out.

## How to get the numbers

Exact daily numbers come from the saved snapshots. *Save download counts* (`usage-snapshot.yml`)
runs every day at 16:41 UTC and adds one row of running totals to `usage/snapshots.csv` on the
`usage-stats` branch (GitHub only shows today's totals, so the history has to be saved).

```sh
git fetch origin usage-stats
git show origin/usage-stats:usage/snapshots.csv > snapshots.csv
python3 tools/usage_estimate.py daily snapshots.csv      # per day: update_checks, downloads, new_releases
```

For any period, including before the snapshots began, estimate from the releases alone: each
release's counts are spread over the time it was the newest release. This is less exact on days
with many releases.

```sh
gh api --paginate --slurp "repos/hoangkien1703/dual-sub-replay/releases?per_page=100" > releases.json
python3 tools/usage_estimate.py estimate < releases.json  # per week: update_checks_per_day, downloads_per_day
```

From the numbers to people:

- **Open the app on a given day:** about `update_checks` a day, a little more in reality (see limits).
- **Use it in a month:** not measurable. Learning apps usually see 15 to 30% of monthly users on a
  given day, so monthly ≈ daily × 3.5 to 7. Say it is a guess.
- **New installs:** downloads minus updates. While there were several releases a day, nearly every
  check found an update, so the split was rough. Now that releases happen about weekly
  ([release-when-we-decide](../specs/2026-12-08-release-when-we-decide.md)), downloads in the days
  right after a release are mostly updates, and the steady level later in the week is mostly new installs.

## Limits

- Under-counts daily users: a phone checks at most once per 24 hours, so someone who opens the app
  at 20:00 and then at 19:00 the next day is counted once in two days. Phones with both update
  reminders and automatic updates turned off never check.
- The Play build never checks GitHub, so Play users are not in these numbers (use Play Console).
- One person on two phones counts twice; uninstalls are invisible; APK copies shared outside GitHub
  (for example a mirror site) are invisible.
- A forgotten robot (a new workflow that downloads release assets) inflates the counts. Add it to
  the table above and to `tools/usage_estimate.py` when you add one.

## Numbers so far

Weekly averages per day from `estimate` (2026-12-08). Update checks began on 2026-10-30.

| Week starting | Update checks / day | Downloads / day (APK + patch) |
| --- | --- | --- |
| 2026-08-10 | | 5 |
| 2026-08-31 | | 24 |
| 2026-09-28 | | 39 |
| 2026-10-12 | | 71 |
| 2026-10-26 | 115 (from 10-30) | 161 |
| 2026-11-02 | 157 | 143 |
| 2026-11-09 | 229 | 157 |
| 2026-11-16 | 236 | 144 |
| 2026-11-23 | 230 | 137 |
| 2026-11-30 | 278 | 161 |

Estimates given to the owner:

- **2026-12-08:** about 250 to 350 phones open the app on a given day (294 checks a day on
  2026-12-01..07); about 1,000 to 2,500 people in a month (guess); about 3,000 have ever installed
  it (2,500 to 4,500, low confidence). Real downloads so far: about 9,600 (APK 9,065 + patches 537,
  robots taken out), mostly updates. Also: 91 stars, 24 forks, 9 Play closed-test testers.
