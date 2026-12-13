from pathlib import Path
import re
import shutil
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = ROOT / ".github/workflows/pr-preview-auto.yml"


def strip_comments(text: str) -> str:
    return "\n".join(line for line in text.splitlines() if not line.lstrip().startswith("#"))


def split_jobs(text: str) -> dict[str, str]:
    jobs_section = text.split("\njobs:\n", 1)[1]
    parts = re.split(r"(?m)^  ([A-Za-z0-9_-]+):\s*$", jobs_section)
    return {parts[i]: parts[i + 1] for i in range(1, len(parts), 2)}


def extract_run_blocks(text: str) -> list[str]:
    blocks = []
    lines = text.splitlines()
    i = 0
    while i < len(lines):
        match = re.match(r"^(\s*)run:\s*\|\s*$", lines[i])
        if not match:
            i += 1
            continue
        base_indent = len(match.group(1))
        i += 1
        block = []
        while i < len(lines):
            line = lines[i]
            if line.strip() == "":
                block.append("")
                i += 1
                continue
            indent = len(line) - len(line.lstrip(" "))
            if indent <= base_indent:
                break
            block.append(line[base_indent + 2:])
            i += 1
        blocks.append("\n".join(block))
    return blocks


class PrPreviewWorkflowTests(unittest.TestCase):
    def setUp(self):
        self.raw = WORKFLOW.read_text(encoding="utf-8")
        self.text = strip_comments(self.raw)
        self.header = self.text.split("\njobs:\n", 1)[0]
        self.jobs = split_jobs(self.text)

    def test_triggers_cleanup_on_main_push_schedule_and_dispatch_without_pr_events(self):
        self.assertRegex(self.header, r"(?m)^  workflow_run:\s*$")
        self.assertRegex(self.header, r"(?m)^  push:\s*\n    branches: \[main\]\s*$")
        self.assertRegex(self.header, r"(?m)^  schedule:\s*$")
        self.assertRegex(self.header, r"(?m)^  workflow_dispatch:\s*$")
        self.assertNotRegex(self.header, r"(?m)^  pull_request(_target)?:\s*$")

    def test_cleanup_job_runs_on_push_schedule_and_dispatch_without_preview_environment(self):
        cleanup = self.jobs["cleanup-pr-preview"]
        self.assertIn("github.event_name == 'push'", cleanup)
        self.assertIn("github.event_name == 'schedule'", cleanup)
        self.assertIn("github.event_name == 'workflow_dispatch'", cleanup)
        self.assertNotIn("environment:", cleanup)
        self.assertNotIn("secrets.", cleanup)
        self.assertNotIn("actions/checkout", cleanup)

    def test_preview_environment_stays_exclusive_to_publish_job(self):
        publish = self.jobs["publish-pr-preview"]
        self.assertIn("github.event_name == 'workflow_run'", publish)
        self.assertEqual(1, len(re.findall(r"(?m)^\s*environment:\s*preview\s*$", self.text)))
        self.assertIn("environment: preview", publish)

    def test_concurrency_serializes_cleanup_runs(self):
        self.assertIn("group: pr-preview-${{ github.event.workflow_run.id || inputs.ci_run || 'cleanup' }}", self.header)
        self.assertIn("cancel-in-progress: false", self.header)

    def test_publish_rechecks_pr_open_state_before_uploading(self):
        publish = self.jobs["publish-pr-preview"]
        upload_step = publish.split("Upload newest PR preview to rolling preview release", 1)[1]
        self.assertIn('state="$(gh api "repos/${GH_REPO}/pulls/${PR_NUMBER}" --jq \'.state\')"', upload_step)
        self.assertIn('if [[ "$state" != "open" ]]; then', upload_step)

    def test_actions_are_pinned_by_commit(self):
        for action in re.findall(r"uses: (\S+)", self.text):
            with self.subTest(action=action):
                self.assertRegex(action, r"@[0-9a-f]{40}$")

    def test_cleanup_regex_matches_preview_apks_and_patches_only(self):
        cleanup = self.jobs["cleanup-pr-preview"]
        match = re.search(r'\[\[ "\$asset" =~ (\^.+?\$) \]\]', cleanup)
        self.assertIsNotNone(match, "Expected cleanup asset regex in cleanup-pr-preview")
        pattern = re.compile(match.group(1))

        for name, expected_pr in [
            ("DualSub-Replay-PR321-build1027-preview.apk", "321"),
            ("DualSub-Replay-PR321-build1027-from-build1025.patch", "321"),
            ("DualSub-Replay-PR322-preview.apk", "322"),
        ]:
            with self.subTest(match=name):
                found = pattern.match(name)
                self.assertIsNotNone(found)
                self.assertEqual(expected_pr, found.group(1))

        for name in [
            "DualSub-Replay.apk",
            "DualSub-Replay.apk.sha256",
            "update-info.json",
            "DualSub-Replay-PR321-build1027-preview.apk.sha256",
            "DualSub-Replay-PRabc-build1-preview.apk",
        ]:
            with self.subTest(no_match=name):
                self.assertIsNone(pattern.match(name))

    def test_publish_skips_cleanly_when_preview_artifact_is_absent(self):
        publish = self.jobs["publish-pr-preview"]
        self.assertIn('artifacts?name=DualSub-Replay-preview', publish)
        self.assertIn('if [[ "$artifact_count" == "0" ]]; then', publish)

    def test_fork_prs_auto_publish_without_label_but_keep_forkpreview_isolation(self):
        publish = self.jobs["publish-pr-preview"]
        self.assertNotIn("publish-preview", publish)
        self.assertIn('echo "fork=true" >> "$GITHUB_OUTPUT"', publish)

        sign_step = publish.split("Check the package and sign own-branch previews", 1)[1]
        sign_step = sign_step.split("Check out the patch tool from main", 1)[0]
        self.assertIn("expected=com.kienhoang.dualsubreplay.forkpreview", sign_step)
        fork_exit = sign_step.find('if [[ "$FORK" == "true" ]]; then')
        apksigner = sign_step.find("apksigner")
        self.assertGreater(fork_exit, -1)
        self.assertGreater(apksigner, fork_exit)

        package_step = publish.split("Package the versioned PR preview APK", 1)[1]
        package_step = package_step.split("Upload newest PR preview to rolling preview release", 1)[0]
        self.assertIn("FORK: ${{ steps.pr.outputs.fork }}", package_step)
        fork_guard = package_step.find('if [[ "$FORK" == "true" ]]; then')
        self.assertGreater(fork_guard, -1)
        self.assertLess(fork_guard, package_step.find("apk_patch.py"))

    def test_all_run_scripts_pass_bash_syntax_check_without_inline_expressions(self):
        bash = shutil.which("bash")
        self.assertIsNotNone(bash)
        for workflow in (WORKFLOW, ROOT / ".github/workflows/android.yml"):
            blocks = extract_run_blocks(workflow.read_text(encoding="utf-8"))
            self.assertGreaterEqual(len(blocks), 6)
            for index, script in enumerate(blocks):
                with self.subTest(workflow=workflow.name, block=index):
                    self.assertNotIn("${{", script)
                    result = subprocess.run([bash, "-n"], input=script, text=True, capture_output=True)
                    self.assertEqual(0, result.returncode, result.stderr)

    def test_only_checks_and_preview_jobs_write_gradle_cache(self):
        android = strip_comments((ROOT / ".github/workflows/android.yml").read_text(encoding="utf-8"))
        jobs = split_jobs(android)
        for name in ("lint", "build-play-bundle"):
            with self.subTest(read_only_job=name):
                self.assertIn("cache-read-only: true", jobs[name])
        # Shard 1 on main keeps the androidTest dependencies cached; every other shard and PR run only reads.
        self.assertIn("cache-read-only: ${{ github.ref != 'refs/heads/main' || matrix.shard != 1 }}", jobs["device-tests"])
        for name in ("checks-and-tests", "build-preview-release"):
            with self.subTest(writer_job=name):
                self.assertNotIn("cache-read-only: true", jobs[name])


if __name__ == "__main__":
    unittest.main()
