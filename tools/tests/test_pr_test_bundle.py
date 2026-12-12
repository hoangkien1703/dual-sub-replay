from pathlib import Path
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))

import pr_test_bundle as tb  # noqa: E402
from test_pr_preview_workflow import extract_run_blocks, split_jobs, strip_comments  # noqa: E402

REPO = "owner/app"
APP_FILE = "app/src/main/java/com/kienhoang/dualsubreplay/ui/AppNavigation.kt"


def pr(number=1, *, files=(APP_FILE,), draft=False, head_repo=REPO, head_ref="claude/x", sha="a" * 40, title="A change"):
    item = tb.Pr(number=number, title=title, head_sha=sha, head_ref=head_ref, head_repo=head_repo, draft=draft)
    item.files = list(files)
    return item


class SkipReasonTests(unittest.TestCase):
    def test_ready_own_branch_app_change_goes_in(self):
        self.assertIsNone(tb.skip_reason(pr(), REPO, tb.BRANCH, "passed"))

    def test_left_out_cases(self):
        cases = {
            "test bundle itself": pr(head_ref=tb.BRANCH),
            "fork": pr(head_repo="someone/app"),
            "draft": pr(draft=True),
            "nothing in the app": pr(files=["docs/specs/x.md", "site/index.html"]),
            "workflow": pr(files=[APP_FILE, ".github/workflows/android.yml"]),
        }
        for words, item in cases.items():
            with self.subTest(words):
                self.assertIn(words, tb.skip_reason(item, REPO, tb.BRANCH, "passed"))

    def test_checks_must_all_have_passed(self):
        for state, words in (("failed", "failed"), ("running", "still running"), ("none", "no checks")):
            with self.subTest(state):
                self.assertIn(words, tb.skip_reason(pr(), REPO, tb.BRANCH, state))

    def test_fork_is_left_out_before_its_files_are_read(self):
        self.assertIn("fork", tb.skip_reason(pr(head_repo="x/y", files=[]), REPO, tb.BRANCH, "none"))


class ChecksStateTests(unittest.TestCase):
    def test_states(self):
        done = {"status": "completed", "conclusion": "success"}
        self.assertEqual("none", tb.checks_state([]))
        self.assertEqual("passed", tb.checks_state([done, {"status": "completed", "conclusion": "skipped"}]))
        self.assertEqual("running", tb.checks_state([done, {"status": "in_progress", "conclusion": None}]))
        for bad in ("failure", "cancelled", "timed_out", "action_required", "startup_failure"):
            with self.subTest(bad):
                self.assertEqual("failed", tb.checks_state([{"status": "in_progress"}, {"status": "completed", "conclusion": bad}]))


class BodyTests(unittest.TestCase):
    def test_conflict_names_the_bundled_pr_or_main(self):
        first = pr(5, files=[APP_FILE, "app/src/main/res/values/strings_menu.xml"])
        self.assertIn("#5", tb.conflict_reason([APP_FILE], [first]))
        self.assertIn("`main`", tb.conflict_reason(["app/build.gradle.kts"], [first]))

    def test_fingerprint_round_trips_through_the_body(self):
        bundled = [pr(9, sha="b" * 40), pr(3, sha="c" * 40)]
        body = tb.pr_body(REPO, "d" * 40, bundled, [tb.LeftOut(4, "Draft one", "it is a draft")], "https://x/run")
        self.assertEqual(tb.fingerprint("d" * 40, bundled), tb.marker_of(body))
        self.assertEqual(f"main@{'d' * 40} #3@{'c' * 40} #9@{'b' * 40}", tb.marker_of(body))
        self.assertIn("Do not merge this PR", body)
        self.assertIn("#4 Draft one: it is a draft.", body)
        self.assertIsNone(tb.marker_of("no marker here"))

    def test_pr_text_cannot_break_the_table_or_mention_anyone(self):
        body = tb.pr_body(REPO, "d" * 40, [pr(title="Fix | table <b>@someone</b> `code`\n[link](x)")], [], "u")
        row = next(line for line in body.splitlines() if line.startswith("| #1 "))
        self.assertEqual(4, row.count("|"))
        self.assertNotIn("<", row)
        self.assertNotIn("`", row)
        self.assertNotIn("@someone", row)

    def test_title_says_do_not_merge(self):
        self.assertEqual("[Test bundle] Do not merge: #1, #2 together", tb.pr_title([pr(1), pr(2)]))


class WorkflowTests(unittest.TestCase):
    def setUp(self):
        self.raw = (ROOT / ".github/workflows/test-bundle.yml").read_text(encoding="utf-8")
        self.text = strip_comments(self.raw)

    def test_runs_from_main_on_a_button_and_a_daily_schedule_only(self):
        header = self.text.split("\njobs:\n", 1)[0]
        self.assertRegex(header, r"(?m)^  workflow_dispatch:\s*$")
        self.assertRegex(header, r"(?m)^  schedule:\s*$")
        self.assertNotRegex(header, r"(?m)^  (pull_request|pull_request_target|push|workflow_run):")
        self.assertIn("if: github.ref == 'refs/heads/main'", self.text)
        self.assertIn("ref: main", self.text)

    def test_least_privilege_and_no_secrets_or_environment(self):
        self.assertIn("permissions: {}", self.text)
        job = split_jobs(self.text)["bundle"]
        perms = re.search(r"(?ms)^    permissions:\n(.*?)\n\n", job + "\n\n").group(1)
        granted = dict(line.strip().split(": ") for line in perms.splitlines() if line.strip())
        self.assertEqual({"contents": "write", "pull-requests": "write", "actions": "write", "checks": "read"}, granted)
        self.assertNotIn("secrets.", self.text)
        self.assertNotIn("environment:", self.text)

    def test_runs_mains_script_isolated_and_no_inline_expressions(self):
        blocks = extract_run_blocks(self.raw)
        self.assertEqual(1, len(blocks))
        self.assertNotIn("${{", blocks[0])
        self.assertIn("python3 -I tools/pr_test_bundle.py", blocks[0])
        for action in re.findall(r"uses: (\S+)", self.text):
            self.assertRegex(action, r"@[0-9a-f]{40}$")

    def test_android_ci_versions_a_dispatched_bundle_build_like_a_pr_preview(self):
        android = (ROOT / ".github/workflows/android.yml").read_text(encoding="utf-8")
        self.assertRegex(android, r"(?m)^      preview_pr:\s*$")
        self.assertIn("PREVIEW_PR: ${{ inputs.preview_pr }}", android)
        self.assertIn('[[ "$PREVIEW_PR" =~ ^[0-9]{1,7}$ ]]', android)

    def test_preview_publisher_takes_only_a_test_bundle_android_run_by_number(self):
        preview = strip_comments((ROOT / ".github/workflows/pr-preview-auto.yml").read_text(encoding="utf-8"))
        publish = split_jobs(preview)["publish-pr-preview"]
        self.assertIn("(github.event_name == 'workflow_dispatch' && inputs.ci_run != '')", publish)
        find = publish.split("- name: Find the CI run", 1)[1].split("- name:", 1)[0]
        for check in ('"$path" != ".github/workflows/android.yml"', '"$event" != "workflow_dispatch"',
                      '"$branch" != "test-bundle"', '"$head_repo" != "$GH_REPO"', '^[0-9]{1,15}$'):
            with self.subTest(check):
                self.assertIn(check, find)
        self.assertNotIn("github.event.workflow_run", publish.split("- name: Find the CI run", 1)[1].split("- name: Wait", 1)[1])
        self.assertIn("inputs.ci_run == ''", split_jobs(preview)["cleanup-pr-preview"])
        self.assertEqual(tb.BRANCH, "test-bundle")


FAKE_GH = """#!/usr/bin/env bash
# Stand-in for gh in the refresh workflow's tests: answers the open test PR's body, logs every call.
printf '%s\\n' "$*" >> "$GH_LOG"
if [[ "$1" == api && "$2" != -X ]]; then
  cat "$GH_BODY"
fi
"""


class RefreshWorkflowTests(unittest.TestCase):
    """test-bundle-refresh.yml: rebuild or close the bundle as soon as a PR in it is merged or closed."""

    def setUp(self):
        self.raw = (ROOT / ".github/workflows/test-bundle-refresh.yml").read_text(encoding="utf-8")
        self.text = strip_comments(self.raw)
        self.header = self.text.split("\njobs:\n", 1)[0]
        self.job = split_jobs(self.text)["refresh"]

    def test_runs_only_when_a_pr_into_main_closes(self):
        self.assertRegex(self.header, r"(?m)^  pull_request:\n    types: \[closed\]\n    branches: \[main\]$")
        self.assertNotRegex(self.header, r"(?m)^  (pull_request_target|push|schedule|workflow_run|workflow_dispatch):")

    def test_skips_the_bundle_itself_forks_and_dependabot(self):
        for condition in ("github.event.pull_request.head.repo.full_name == github.repository",
                          "github.event.pull_request.head.ref != 'test-bundle'",
                          "github.actor != 'dependabot[bot]'"):
            with self.subTest(condition):
                self.assertIn(condition, self.job)
        self.assertEqual(tb.BRANCH, "test-bundle")

    def test_least_privilege_and_nothing_from_the_pr(self):
        self.assertIn("permissions: {}", self.header)
        perms = re.search(r"(?ms)^    permissions:\n(.*?)\n\n", self.job + "\n\n").group(1)
        granted = dict(line.strip().split(": ") for line in perms.splitlines() if line.strip())
        self.assertEqual({"actions": "write", "pull-requests": "read"}, granted)
        for banned in ("secrets.", "environment:", "uses:", "checkout", "pull_request.title", "pull_request.body",
                       "head.sha"):
            with self.subTest(banned):
                self.assertNotIn(banned, self.text)
        blocks = extract_run_blocks(self.raw)
        self.assertEqual(1, len(blocks))
        self.assertNotIn("${{", blocks[0])

    def run_refresh(self, number: str, body: str) -> tuple[subprocess.CompletedProcess, list[str]]:
        bash = shutil.which("bash")
        self.assertIsNotNone(bash)
        script = extract_run_blocks(self.raw)[0]
        with tempfile.TemporaryDirectory() as tmp:
            tmpdir = Path(tmp)
            (tmpdir / "bin").mkdir()
            gh = tmpdir / "bin" / "gh"
            gh.write_text(FAKE_GH, encoding="utf-8")
            gh.chmod(0o755)
            (tmpdir / "body").write_text(body, encoding="utf-8")
            env = dict(os.environ, PATH=f"{tmpdir / 'bin'}{os.pathsep}{os.environ.get('PATH', '')}",
                       GH_LOG=str(tmpdir / "log"), GH_BODY=str(tmpdir / "body"), GH_REPO=REPO,
                       PR_NUMBER=number, GITHUB_STEP_SUMMARY=str(tmpdir / "summary"))
            result = subprocess.run([bash, "-c", script], env=env, text=True, capture_output=True)
            log = (tmpdir / "log").read_text(encoding="utf-8").splitlines() if (tmpdir / "log").exists() else []
        return result, log

    def bundle_body(self, *numbers: int) -> str:
        return tb.pr_body(REPO, "d" * 40, [pr(n, sha=f"{n:x}" * 40) for n in numbers], [], "https://x/run")

    def dispatched(self, log: list[str]) -> bool:
        return any("actions/workflows/test-bundle.yml/dispatches" in line for line in log)

    def test_a_bundled_pr_closing_starts_the_bundle_on_main(self):
        result, log = self.run_refresh("12", self.bundle_body(3, 12))
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("head=owner:test-bundle", log[0])
        self.assertTrue(self.dispatched(log))
        self.assertIn("-f ref=main", log[-1])

    def test_other_prs_and_no_bundle_do_nothing(self):
        cases = {
            "not in the bundle": ("4", self.bundle_body(3, 12)),
            "number only a prefix of a bundled one": ("1", self.bundle_body(3, 12)),
            "a commit sha is not a PR": ("12", "<!-- test-bundle: main@12 #3@abc -->"),
            "no open test PR": ("12", ""),
            "PR text outside the marker": ("12", "| #12 | x |\n" + self.bundle_body(3, 5)),
        }
        for name, (number, body) in cases.items():
            with self.subTest(name):
                result, log = self.run_refresh(number, body)
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertFalse(self.dispatched(log))

    def test_a_bad_pr_number_stops(self):
        result, log = self.run_refresh("12; rm -rf /", self.bundle_body(3, 12))
        self.assertNotEqual(0, result.returncode)
        self.assertEqual([], log)


if __name__ == "__main__":
    unittest.main()
