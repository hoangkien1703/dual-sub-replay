from pathlib import Path
import re
import sys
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


if __name__ == "__main__":
    unittest.main()
