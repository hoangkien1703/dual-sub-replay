from pathlib import Path
import shutil
import subprocess
import unittest

from test_pr_preview_workflow import extract_run_blocks, split_jobs, strip_comments

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = ROOT / ".github/workflows/ui-screenshots.yml"


class UiScreenshotsWorkflowTests(unittest.TestCase):
    def setUp(self):
        self.raw = WORKFLOW.read_text(encoding="utf-8")
        self.text = strip_comments(self.raw)
        self.header = self.text.split("\njobs:\n", 1)[0]
        self.jobs = split_jobs(self.text)

    def test_runs_only_after_android_ci_never_on_pr_events(self):
        self.assertRegex(self.header, r"(?m)^  workflow_run:\s*$")
        self.assertIn('workflows: ["Android build and releases"]', self.header)
        self.assertIn("types: [completed]", self.header)
        self.assertNotRegex(self.header, r"(?m)^  pull_request(_target)?:\s*$")
        self.assertNotRegex(self.header, r"(?m)^  push:\s*$")

    def test_only_own_repository_pr_runs_post_and_cancelled_runs_do_not(self):
        job = self.jobs["post-ui-screenshots"]
        self.assertIn("github.repository == 'hoangkien1703/dual-sub-replay'", job)
        self.assertIn("github.event.workflow_run.event == 'pull_request'", job)
        self.assertIn("github.event.workflow_run.conclusion != 'cancelled'", job)
        self.assertIn('.head.repo.full_name', job)

    def test_has_no_secrets_environment_or_checkout_credentials(self):
        self.assertNotIn("secrets.", self.text)
        self.assertNotIn("environment:", self.text)
        self.assertIn("persist-credentials: false", self.text)
        self.assertIn("sparse-checkout: tools", self.text)
        self.assertRegex(self.header, r"(?m)^permissions:\n  contents: read$")

    def test_never_runs_anything_from_the_downloaded_artifacts(self):
        for script in extract_run_blocks(self.raw):
            for line in script.splitlines():
                with self.subTest(line=line):
                    self.assertNotRegex(line, r'(bash|sh|python3|source|\.)\s+"?\$RUNNER_TEMP/(pr|main-)')
                    self.assertNotIn("chmod", line)

    def test_branch_updates_cannot_overwrite_another_run(self):
        job = self.jobs["post-ui-screenshots"]
        self.assertIn("--force-with-lease=", job)
        self.assertNotRegex(job, r"push[^\n]*--force(\s|$)")
        self.assertIn("cancel-in-progress: false", self.header)

    def test_comment_is_updated_in_place_by_its_marker(self):
        job = self.jobs["post-ui-screenshots"]
        self.assertIn('startswith("<!-- ui-screenshots -->")', job)
        self.assertIn("-X PATCH", job)

    def test_gifs_are_made_only_from_the_checked_copies(self):
        job = self.jobs["post-ui-screenshots"]
        self.assertIn("select(.pictured)", job)
        self.assertIn('-i "$dir/frame-%03d.webp"', job)
        self.assertIn('dir="$RUNNER_TEMP/shots/motion/$side/$name"', job)
        self.assertIn("ffmpeg -nostdin", job)
        self.assertNotRegex(job, r'ffmpeg[^\n]*\$RUNNER_TEMP/(pr|main-)')

    def test_all_run_scripts_pass_bash_syntax_check_without_inline_expressions(self):
        bash = shutil.which("bash")
        self.assertIsNotNone(bash)
        blocks = extract_run_blocks(self.raw)
        self.assertGreaterEqual(len(blocks), 5)
        for index, script in enumerate(blocks):
            with self.subTest(block=index):
                self.assertNotIn("${{", script)
                result = subprocess.run([bash, "-n"], input=script, text=True, capture_output=True)
                self.assertEqual(0, result.returncode, result.stderr)


if __name__ == "__main__":
    unittest.main()
