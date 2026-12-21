import copy
import datetime
import json
from pathlib import Path
import re
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import automatic_release as release


SOURCE = 'plugins {}\nval appVersionCode = 35\nval appVersionName = "1.0.4"\n// app code\n'
TARGET = "merge72"
OWNER = "hoangkien1703"


def make_pr(number, labels=(), body="", merged_by=OWNER):
    return {"number": number, "title": f"Change {number}", "merged": True, "merged_at": "2026-12-08T00:00:00Z",
            "merge_commit_sha": f"merge{number}", "merged_by": {"login": merged_by}, "head": {"sha": f"head{number}"},
            "base": {"ref": "main", "repo": {"full_name": "hoangkien1703/dual-sub-replay"}},
            "labels": [{"name": name} for name in labels], "body": body}


PR = make_pr(72)


class FakeGitHub:
    repository = "hoangkien1703/dual-sub-replay"

    def __init__(self):
        self.releases = [{"id": 1, "tag_name": "v1.0.4", "target_commitish": "main", "published_at": "2026-12-01T10:00:00Z",
                          "draft": False, "prerelease": False, "body": "Legacy notes"}]
        self.prs = {72: copy.deepcopy(PR)}
        # First-parent commits on main since the last release, oldest first.
        self.commits = ["merge72"]
        self.runs = {72: [{"id": 20, "head_sha": "head72", "pull_requests": [],
                           "status": "completed", "conclusion": "success"}]}
        self.jobs = [{"name": name, "conclusion": "success"} for name in release.REQUIRED_JOBS]
        self.assets = [{"name": name, "size": 100} for name in
                       ("DualSub-Replay.apk", "DualSub-Replay.apk.sha256", "update-info.json")]
        self.writes = []
        self.deleted = []

    def add_pr(self, pr):
        self.prs[pr["number"]] = pr
        self.commits.append(pr["merge_commit_sha"])
        self.runs[pr["number"]] = [{"id": 20 + pr["number"], "head_sha": pr["head"]["sha"], "pull_requests": [],
                                    "status": "completed", "conclusion": "success"}]

    def pages(self, path, key=None):
        if path == "releases":
            return copy.deepcopy(self.releases)
        if path.startswith("actions/workflows/"):
            head = re.search(r"head_sha=head([0-9]+)", path)
            return self.runs.get(int(head[1]), []) if head else []
        if path.endswith("/jobs?filter=latest"):
            return self.jobs
        if path.endswith("/assets"):
            return self.assets
        if path.startswith("commits/"):
            sha = path.split("/")[1]
            return [copy.deepcopy(pr) for pr in self.prs.values() if pr["merge_commit_sha"] == sha]
        raise AssertionError(path)

    def delete(self, path):
        self.deleted.append(path)
        self.releases = [item for item in self.releases if item["id"] != int(path.split("/")[1])]

    def api(self, path, data=None, method=None):
        if data is not None:
            self.writes.append((path, copy.deepcopy(data), method))
        if path.startswith("git/commits/"):
            return {"tree": {"sha": "base-tree"}}
        if path == "git/trees":
            return {"sha": "release-tree"}
        if path == "git/commits":
            return {"sha": "release" + str(len(self.releases))}
        if path == "releases/generate-notes":
            return {"body": "## What's changed\n* A merged PR"}
        if path == "releases":
            result = dict(data, id=max(item["id"] for item in self.releases) + 1)
            self.releases.append(result)
            return copy.deepcopy(result)
        if path.startswith("releases/"):
            item = next(item for item in self.releases if item["id"] == int(path.split("/")[1]))
            if data:
                item.update(data)
            return copy.deepcopy(item)
        if path.startswith("pulls/"):
            return copy.deepcopy(self.prs[int(path.split("/")[1])])
        raise AssertionError(path)


def git(api):
    def command(*args, **kwargs):
        if args[:3] == ("git", "tag", "--list"):
            return "v1.0.4\npreview\nv1.1.0-preview\nv0.9.2$previewVersionNameSuffix\nnext-release\n"
        if args[:2] == ("git", "rev-list"):
            return "\n".join(api.commits) + "\n"
        if args[:2] == ("git", "show"):
            return SOURCE
        if args[:3] == ("git", "rev-parse", "HEAD"):
            return "release1\n"
        if args[:2] == ("git", "rev-parse"):
            return "legacy-release\n"
        if args[:2] == ("git", "fetch") or args[:2] == ("git", "merge-base"):
            return ""
        raise AssertionError(args)
    return command


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        self.api = FakeGitHub()
        self.use(self.api)

    def use(self, api):
        patcher = patch.object(release, "command", side_effect=git(api))
        patcher.start()
        self.addCleanup(patcher.stop)

    def prepare(self, api=None, target=None, request="", actor=OWNER):
        api = api or self.api
        return release.prepare(api, target or api.commits[-1], request, actor)

    def test_default_patch_reserves_draft_and_changes_only_version_constants(self):
        plan = self.prepare()
        self.assertEqual((plan["version"], plan["version_code"], plan["prs"]), ("1.0.5", 36, [72]))
        self.assertTrue(self.api.releases[-1]["draft"])
        tree = next(data for path, data, _ in self.api.writes if path == "git/trees")
        self.assertEqual(len(tree["tree"]), 1)
        self.assertEqual(tree["tree"][0]["content"], SOURCE.replace("35", "36").replace("1.0.4", "1.0.5"))
        commit = next(data for path, data, _ in self.api.writes if path == "git/commits")
        self.assertEqual(commit["parents"], ["merge72"])

    def test_release_notes_open_with_a_big_link_to_this_releases_apk(self):
        self.prepare()
        first_line = self.api.releases[-1]["body"].splitlines()[0]
        self.assertEqual(first_line, "# [⬇️ Download DualSub Replay v1.0.5 for Android](https://github.com/"
                         f"{self.api.repository}/releases/download/v1.0.5/DualSub-Replay.apk)")

    def test_one_release_ships_every_pr_merged_since_the_last_one(self):
        self.api.add_pr(make_pr(73, labels=["release:skip"], body="Thanks: @lion737"))
        self.api.add_pr(make_pr(74, body="Thanks: @25kiuo"))
        plan = self.prepare()
        self.assertEqual((plan["version"], plan["prs"], plan["merge_sha"]), ("1.0.5", [72, 73, 74], "merge74"))
        body = self.api.releases[-1]["body"]
        self.assertIn("Built from `main` at `merge74`: 3 merged PRs since v1.0.4.", body)
        self.assertIn("🙏 Thanks to @lion737 and @25kiuo for helping shape this release.", body)

    def test_only_the_owner_can_start_a_release(self):
        with self.assertRaisesRegex(ValueError, "Only hoangkien1703"):
            self.prepare(actor="someone-else")
        self.assertEqual(self.api.writes, [])

    def test_version_choices_and_patch_rollover(self):
        for mode, expected in [("patch", "1.0.10"), ("minor", "1.1.0"),
                               ("major", "2.0.0"), ("3.4.5", "3.4.5")]:
            with self.subTest(mode=mode):
                self.assertEqual(release.next_version("1.0.9", mode), expected)

    def test_requested_version_when_starting_the_release(self):
        for request, expected in [("", "1.0.5"), ("patch", "1.0.5"), ("minor", "1.1.0"),
                                  ("major", "2.0.0"), (" 2.0.0 ", "2.0.0")]:
            with self.subTest(request=request):
                api = FakeGitHub()
                self.use(api)
                self.assertEqual(self.prepare(api, request=request)["version"], expected)

    def test_invalid_or_backward_versions_fail_without_writes(self):
        for request in ["1.0.4", "1.0.3", "01.2.3", "1.2.3-preview", "$(echo bad)", "skip"]:
            with self.subTest(request=request):
                with self.assertRaises(ValueError):
                    self.prepare(request=request)
                self.assertEqual(self.api.writes, [])

    def test_thanks_line_ignores_comments_the_owner_and_non_logins(self):
        for text in ["", "<!--\nThanks: @lion737\n-->", "Thanks: @hoangkien1703", "Thanks: lion737",
                     "Thanks: me@example.com", "Thanks: @-bad @bad-", "Thanks to @lion737",
                     "Thanks: $(echo @)"]:
            with self.subTest(text=text):
                self.assertEqual(release.thanks_note({"body": text}), "")
        self.assertEqual(release.thanks_note({"body": "Thanks: @a @b @c"}),
                         "🙏 Thanks to @a, @b and @c for helping shape this release.\n\n")
        self.assertEqual(release.thanks_note([{"body": "Thanks: @a"}, {"body": "Thanks: @b @A"}]),
                         "🙏 Thanks to @a and @b for helping shape this release.\n\n")
        many = " ".join(f"@user{i}" for i in range(30))
        self.assertEqual(release.thanks_note({"body": "Thanks: " + many}).count("@"), release.MAX_THANKED)

    def test_nothing_new_or_only_skip_prs_publish_nothing(self):
        self.api.commits = []
        with self.assertRaisesRegex(ValueError, "Nothing was merged"):
            self.prepare(target="merge71")
        self.api.prs[72]["labels"] = [{"name": "release:skip"}]
        self.api.commits = ["merge72"]
        with self.assertRaisesRegex(ValueError, "the app has not changed"):
            self.prepare()
        self.assertEqual(self.api.writes, [])

    def test_direct_push_or_other_merger_blocks_the_release(self):
        self.api.commits.append("direct")
        with self.assertRaisesRegex(ValueError, "no merged PR brought in"):
            self.prepare(target="direct")
        api = FakeGitHub()
        self.use(api)
        api.add_pr(make_pr(73, merged_by="someone-else"))
        with self.assertRaisesRegex(ValueError, "PR #73 was not merged"):
            self.prepare(api)
        self.assertEqual(self.api.writes + api.writes, [])

    def test_failed_build_retry_reuses_original_draft(self):
        first = self.prepare()
        before = len(self.api.writes)
        self.assertEqual(self.prepare(request="9.0.0"), first)
        self.assertEqual(len(self.api.writes), before)

    def test_a_later_release_gets_a_new_version_even_if_an_older_draft_failed(self):
        first = self.prepare()
        self.api.add_pr(make_pr(73))
        second = self.prepare()
        self.assertEqual((first["version"], second["version"]), ("1.0.5", "1.0.6"))
        self.assertEqual((first["version_code"], second["version_code"]), (36, 37))

    def test_published_retry_is_noop(self):
        self.prepare()
        self.api.releases[-1]["draft"] = False
        before = len(self.api.writes)
        self.assertFalse(self.prepare()["eligible"])
        self.assertEqual(len(self.api.writes), before)

    def test_latest_ci_failure_of_any_included_pr_blocks_old_success(self):
        self.api.add_pr(make_pr(73))
        self.api.runs[73].append(dict(self.api.runs[73][0], id=99, conclusion="failure"))
        with self.assertRaisesRegex(ValueError, "PR #73: The latest Android"):
            self.prepare()
        self.assertEqual(self.api.writes, [])

    def test_missing_stale_pending_or_skipped_ci_blocks_release(self):
        for change in ("missing", "stale", "pending", "skipped", "missing_job", "other_pr"):
            with self.subTest(change=change):
                api = FakeGitHub()
                self.use(api)
                run = api.runs[72][0]
                if change == "missing":
                    api.runs[72] = []
                elif change == "stale":
                    run["head_sha"] = "old-head"
                elif change == "pending":
                    run["status"] = "in_progress"
                elif change == "skipped":
                    api.jobs[0]["conclusion"] = "skipped"
                elif change == "missing_job":
                    api.jobs.pop()
                else:
                    run["pull_requests"] = [{"number": 99}]
                with self.assertRaises(ValueError):
                    self.prepare(api)
                self.assertEqual(api.writes, [])

    def test_every_android_ci_job_is_required(self):
        workflow = (Path(__file__).resolve().parents[2] / ".github/workflows/android.yml").read_text()
        jobs = workflow.split("\njobs:\n", 1)[1]
        self.assertEqual(release.REQUIRED_JOBS | release.SUB_JOBS | release.SKIPPABLE_JOBS,
                         set(re.findall(r"^  ([A-Za-z0-9_-]+):\s*$", jobs, re.MULTILINE)))
        self.assertFalse(release.REQUIRED_JOBS & release.SUB_JOBS)
        self.assertFalse(release.REQUIRED_JOBS & release.SKIPPABLE_JOBS)
        self.assertFalse(release.SUB_JOBS & release.SKIPPABLE_JOBS)

    def test_failed_pending_skipped_or_missing_required_job_blocks_release(self):
        for name in sorted(release.REQUIRED_JOBS):
            for conclusion in ("failure", None, "skipped", "missing"):
                with self.subTest(job=name, conclusion=conclusion):
                    api = FakeGitHub()
                    self.use(api)
                    if conclusion == "missing":
                        api.jobs = [job for job in api.jobs if job["name"] != name]
                    else:
                        next(job for job in api.jobs if job["name"] == name)["conclusion"] = conclusion
                    with self.assertRaisesRegex(ValueError, "All required Android jobs"):
                        self.prepare(api)
                    self.assertEqual(api.writes, [])

    def test_sub_jobs_cannot_fail_or_skip_when_present(self):
        for name in sorted(release.SUB_JOBS):
            for conclusion in ("failure", "skipped", "cancelled"):
                with self.subTest(job=name, conclusion=conclusion):
                    api = FakeGitHub()
                    self.use(api)
                    api.jobs.append({"name": name, "conclusion": conclusion})
                    with self.assertRaisesRegex(ValueError, "All required Android jobs"):
                        self.prepare(api)
                    self.assertEqual(api.writes, [])

    def test_skipped_android_jobs_for_a_docs_only_pr_still_release(self):
        # GitHub names a skipped matrix job without expanding its matrix values.
        self.api.jobs += [
            {"name": "checks-and-tests", "conclusion": "success"},
            {"name": "lint", "conclusion": "skipped"},
            {"name": "build-preview-release", "conclusion": "skipped"},
            {"name": "build-play-bundle", "conclusion": "skipped"},
            {"name": "device-tests (${{ matrix.shard }} of ${{ strategy.job-total }})", "conclusion": "skipped"},
        ]
        self.assertEqual(self.prepare()["version"], "1.0.5")

    def test_passed_shards_release_and_a_failed_or_cancelled_shard_blocks_it(self):
        for conclusion in ("success", "failure", "cancelled"):
            with self.subTest(conclusion=conclusion):
                api = FakeGitHub()
                self.use(api)
                api.jobs += [
                    {"name": "checks-and-tests", "conclusion": "success"},
                    {"name": "lint", "conclusion": "success"},
                    {"name": "build-preview-release", "conclusion": "success"},
                    {"name": "build-play-bundle", "conclusion": "success"},
                ]
                api.jobs += [{"name": f"device-tests ({shard} of 6)", "conclusion": "success"} for shard in range(1, 6)]
                api.jobs.append({"name": "device-tests (6 of 6)", "conclusion": conclusion})
                if conclusion == "success":
                    self.assertEqual(self.prepare(api)["version"], "1.0.5")
                else:
                    with self.assertRaisesRegex(ValueError, "All required Android jobs"):
                        self.prepare(api)

    def test_a_skipped_job_outside_the_skippable_set_blocks_release(self):
        self.api.jobs.append({"name": "something-new", "conclusion": "skipped"})
        with self.assertRaisesRegex(ValueError, "All required Android jobs"):
            self.prepare()

    def test_legacy_tagged_commit_does_not_release_again(self):
        def already_tagged(*args, **kwargs):
            if args[:2] == ("git", "rev-parse"):
                return "merge72\n"
            return git(self.api)(*args, **kwargs)
        with patch.object(release, "command", side_effect=already_tagged):
            self.assertFalse(self.prepare()["eligible"])
        self.assertEqual(self.api.writes, [])

    def test_older_source_cannot_be_released_as_a_new_version(self):
        def newer_already_released(*args, **kwargs):
            if args[:2] == ("git", "merge-base") and args[2] != "--is-ancestor":
                return "merge72\n"
            return git(self.api)(*args, **kwargs)
        with patch.object(release, "command", side_effect=newer_already_released):
            with self.assertRaisesRegex(ValueError, "source rollback"):
                self.prepare()
        self.assertEqual(self.api.writes, [])

    def test_publish_requires_all_assets_and_the_reserved_source(self):
        plan = self.prepare()
        self.api.assets.pop()
        with self.assertRaisesRegex(ValueError, "update-info.json must be uploaded"):
            release.publish(self.api, plan["release_id"])
        self.assertTrue(self.api.releases[-1]["draft"])
        self.api.assets = FakeGitHub().assets
        with patch.object(release, "command", return_value="wrong-commit"):
            with self.assertRaisesRegex(ValueError, "checked-out source"):
                release.publish(self.api, plan["release_id"])

    def test_publish_then_retry_does_not_mutate_public_release(self):
        plan = self.prepare()
        release.publish(self.api, plan["release_id"])
        self.assertFalse(self.api.releases[-1]["draft"])
        self.assertEqual(self.api.releases[-1]["make_latest"], "true")
        before = len(self.api.writes)
        release.publish(self.api, plan["release_id"])
        self.assertEqual(len(self.api.writes), before)

    def test_old_draft_retry_cannot_replace_a_newer_latest_release(self):
        plan = self.prepare()
        self.api.releases.append(dict(self.api.releases[0], id=3, tag_name="v1.0.6"))
        release.publish(self.api, plan["release_id"])
        self.assertEqual(self.api.releases[1]["make_latest"], "false")

    def test_publish_requires_update_info(self):
        plan = self.prepare()
        self.api.assets = [asset for asset in self.api.assets if asset["name"] != "update-info.json"]
        with self.assertRaisesRegex(ValueError, "update-info.json"):
            release.publish(self.api, plan["release_id"])
        self.assertTrue(self.api.releases[-1]["draft"])

    def test_security_label_on_any_included_pr_sets_the_minimum_safe_version(self):
        plan = self.prepare()
        self.assertFalse(plan["security"])
        self.assertEqual(plan["minimum_safe_version_code"], 0)
        self.api.releases[-1]["draft"] = False
        self.api.commits = []
        self.api.add_pr(make_pr(73, labels=["security:critical"]))
        self.api.add_pr(make_pr(74))
        security = self.prepare()
        self.assertTrue(security["security"])
        self.assertEqual(security["minimum_safe_version_code"], 37)
        self.assertIn('"security": true', self.api.releases[-1]["body"])
        self.assertTrue(self.api.releases[-1]["body"].startswith(
            release.download_note(self.api.repository, "1.0.6") + release.SECURITY_NOTE))
        self.assertNotIn("security problem", self.api.releases[-2]["body"])
        # A later ordinary release keeps telling older apps about the security fix.
        self.api.releases[-1]["draft"] = False
        self.api.commits = []
        self.api.add_pr(make_pr(75))
        later = self.prepare()
        self.assertEqual((later["version_code"], later["minimum_safe_version_code"]), (38, 37))

    def test_unpublished_security_draft_does_not_raise_the_minimum(self):
        meta = {"pr": 1, "merge_sha": "m", "release_sha": "r", "version": "1.0.5", "version_code": 40, "security": True}
        draft = {"draft": True, "body": "<!-- automatic-release-v1 " + json.dumps(meta) + " -->"}
        old = dict(meta, version_code=30)
        published = {"draft": False, "body": "<!-- automatic-release-v1 " + json.dumps(old) + " -->"}
        legacy = {"draft": False, "body": "Legacy notes"}
        self.assertEqual(release.minimum_safe_version_code([draft, published, legacy], {"version_code": 41}), 30)
        self.assertEqual(release.minimum_safe_version_code([], {"version_code": 41, "security": True}), 41)

    def test_update_info_describes_the_apk(self):
        import tempfile
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "DualSub-Replay.apk"
            apk.write_bytes(b"apk bytes")
            info = release.update_info("1.0.5", 36, 30, apk)
        self.assertEqual(info, {"schema": 1, "version": "1.0.5", "version_code": 36,
                                "minimum_safe_version_code": 30, "apk": "DualSub-Replay.apk",
                                "sha256": release.hashlib.sha256(b"apk bytes").hexdigest(),
                                "size": 9})

    def test_tampered_reservation_is_rejected(self):
        self.prepare()
        self.api.releases[-1]["target_commitish"] = "wrong"
        with self.assertRaisesRegex(ValueError, "reserved draft"):
            self.prepare()

    def test_historical_version_codes_and_android_limit(self):
        self.assertEqual(release.historical_version_code("        versionCode = 10\n"), 10)
        with self.assertRaises(ValueError):
            release.versioned_source(SOURCE, "1.0.5", 2100000001)

    def test_pagination_does_not_silently_drop_history(self):
        api = release.GitHub(FakeGitHub.repository)
        with patch.object(api, "api", side_effect=[list(range(100)), [100]]) as mock:
            self.assertEqual(len(api.pages("releases")), 101)
            self.assertEqual(mock.call_args.args[0], "releases?per_page=100&page=2")


class NextReleaseNotesTests(unittest.TestCase):
    TODAY = datetime.date(2026, 12, 8)

    def setUp(self):
        self.api = FakeGitHub()
        patcher = patch.object(release, "command", side_effect=git(self.api))
        patcher.start()
        self.addCleanup(patcher.stop)

    def notes(self):
        return release.next_notes(self.api, self.api.commits[-1] if self.api.commits else "merge71", self.TODAY)

    def test_a_merge_creates_one_never_published_draft_listing_what_waits(self):
        self.api.add_pr(make_pr(73, labels=["release:skip"], body="Thanks: @lion737"))
        draft = self.notes()
        self.assertEqual((draft["tag_name"], draft["name"], draft["draft"]),
                         ("next-release", "Next release v1.0.5 (not published)", True))
        body = draft["body"]
        self.assertTrue(body.startswith("**Not published.** 1 app change and 1 other change merged into `main` "
                                        "since v1.0.4 (released 2026-12-01, 7 days ago)."))
        self.assertIn("### App changes\n- Change 72 (#72)\n", body)
        self.assertIn("### Website, docs and tools (not in the app)\n- Change 73 (#73)\n", body)
        self.assertIn("🙏 Thanks to @lion737 for helping shape this release.", body)
        self.assertTrue(body.endswith(release.NEXT_MARKER + "\n"))
        self.assertIsNone(release.metadata(draft))

    def test_later_merges_update_the_same_draft(self):
        first = self.notes()
        self.api.add_pr(make_pr(73, labels=["security:critical"]))
        second = self.notes()
        self.assertEqual(first["id"], second["id"])
        self.assertEqual(sum(release.NEXT_MARKER in (item.get("body") or "") for item in self.api.releases), 1)
        self.assertIn("2 app changes", second["body"])
        self.assertIn("🔒 Includes a security fix (#73)", second["body"])
        self.assertEqual(second["target_commitish"], "merge73")

    def test_after_a_release_the_draft_is_removed(self):
        draft = self.notes()
        self.api.commits = []
        self.assertIsNone(self.notes())
        self.assertEqual(self.api.deleted, [f"releases/{draft['id']}"])

    def test_direct_pushes_are_flagged(self):
        self.api.commits.append("direct123456789")
        self.assertIn("`direct123456`", self.notes()["body"])

    def test_the_draft_never_counts_as_a_release_or_reservation(self):
        self.notes()
        self.assertFalse(release.stable_tag("next-release"))
        self.assertEqual(release.prepare(self.api, "merge72", "", OWNER)["version"], "1.0.5")


class GitHubApiTest(unittest.TestCase):
    def test_a_read_that_fails_once_is_tried_again(self):
        error = release.subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 502")
        with patch.object(release, "command", side_effect=[error, '{"number": 363}']) as command, \
                patch.object(release.time, "sleep"):
            self.assertEqual(release.GitHub("o/r").api("pulls/363"), {"number": 363})
        self.assertEqual(command.call_count, 2)

    def test_a_read_that_fails_twice_still_fails(self):
        error = release.subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 404")
        with patch.object(release, "command", side_effect=[error, error]), patch.object(release.time, "sleep"):
            with self.assertRaises(release.subprocess.CalledProcessError):
                release.GitHub("o/r").api("pulls/363")

    def test_a_write_is_never_repeated(self):
        error = release.subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 502")
        with patch.object(release, "command", side_effect=[error, "{}"]) as command, patch.object(release.time, "sleep"):
            with self.assertRaises(release.subprocess.CalledProcessError):
                release.GitHub("o/r").api("releases", {"draft": True})
        self.assertEqual(command.call_count, 1)


if __name__ == "__main__":
    unittest.main()
