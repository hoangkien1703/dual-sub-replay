from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from device_tests_needed import device_tests_needed


class DeviceTestsNeededTests(unittest.TestCase):
    def test_docs_site_extension_and_other_workflows_skip_the_device_tests(self):
        self.assertFalse(device_tests_needed([
            "README.md", "docs/specs/2026-12-08-faster-pr-checks.md", "site/vi/index.html",
            "browser-extension/src/content.js", ".github/workflows/pages.yml", ".github/ISSUE_TEMPLATE/bug_report.yml",
            "tools/site_i18n/vi.json", "tools/build_site.py", "CONTRIBUTORS.md\t", ".all-contributorsrc", ".github/CODEOWNERS",
        ]))

    def test_app_test_build_and_device_job_files_run_them(self):
        for path in ("app/src/main/java/com/kienhoang/dualsubreplay/MainActivity.kt",
                     "app/src/androidTest/java/com/kienhoang/dualsubreplay/ui/PageCpuUseTest.kt",
                     "app/src/main/assets/ai/assistant-guide.md", "app/build.gradle.kts", "gradle/wrapper/gradle-wrapper.properties",
                     "build.gradle.kts", "settings.gradle.kts", "gradle.properties", "benchmark/build.gradle.kts",
                     ".github/workflows/android.yml", "tools/retry_device_tests.py", "tools/device_test_shards.py",
                     "tools/device_test_times.json", "tools/device_tests_needed.py", "remote-config/switches.json",
                     "tools/kanji/build.py", "docs/../app/src/main/AndroidManifest.xml", "a-new-folder/file.txt"):
            with self.subTest(path=path):
                self.assertTrue(device_tests_needed(["README.md", path]))

    def test_a_file_moved_out_of_the_app_still_runs_them(self):
        self.assertTrue(device_tests_needed(["docs/old-notes.md\tapp/src/main/assets/notes.md"]))

    def test_no_list_runs_them(self):
        self.assertTrue(device_tests_needed([]))
        self.assertTrue(device_tests_needed(["", "  "]))


if __name__ == "__main__":
    unittest.main()
