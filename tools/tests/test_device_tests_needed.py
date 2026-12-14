from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from device_tests_needed import device_tests_needed, ui_screenshots_needed


class DeviceTestsNeededTests(unittest.TestCase):
    def test_docs_site_extension_and_other_workflows_skip_the_device_tests(self):
        self.assertFalse(device_tests_needed([
            "README.md", "docs/specs/2026-12-08-faster-pr-checks.md", "site/vi/index.html",
            "browser-extension/src/content.js", ".github/workflows/pages.yml", ".github/ISSUE_TEMPLATE/bug_report.yml",
            "tools/site_i18n/vi.json", "tools/build_site.py", "CONTRIBUTORS.md\t", ".all-contributorsrc",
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



class UiScreenshotsNeededTests(unittest.TestCase):
    def test_screen_code_resources_and_build_files_take_the_pictures(self):
        for path in ("app/src/main/java/com/kienhoang/dualsubreplay/ui/SubtitleSettingsDialog.kt",
                     "app/src/github/java/com/kienhoang/dualsubreplay/ui/AdSkipSettingsUi.kt",
                     "app/src/androidTest/java/com/kienhoang/dualsubreplay/ui/UiEvidence.kt",
                     "app/src/main/java/com/kienhoang/dualsubreplay/MainActivity.kt",
                     "app/src/main/res/values-vi/strings.xml", "app/src/debug/res/values/strings.xml",
                     "app/src/main/res/drawable/ic_logo.xml", "app/src/main/assets/ai/assistant-guide.md",
                     "app/src/main/AndroidManifest.xml", "app/build.gradle.kts", "gradle/libs.versions.toml",
                     "build.gradle.kts", "gradle.properties", ".github/workflows/android.yml",
                     "docs/../app/src/main/java/com/kienhoang/dualsubreplay/data/Store.kt"):
            with self.subTest(path=path):
                self.assertTrue(ui_screenshots_needed(["README.md", "app/src/main/java/com/kienhoang/dualsubreplay/data/Words.kt", path]))

    def test_logic_only_changes_run_the_device_tests_without_pictures(self):
        lines = ["app/src/main/java/com/kienhoang/dualsubreplay/data/TranscriptWindow.kt",
                 "app/src/main/java/com/kienhoang/dualsubreplay/assistant/AiKeyPacer.kt",
                 "app/src/github/java/com/kienhoang/dualsubreplay/data/SponsorSegments.kt",
                 "app/src/test/java/com/kienhoang/dualsubreplay/data/TranscriptWindowTest.kt",
                 "app/src/androidTest/java/com/kienhoang/dualsubreplay/data/StoreDeviceTest.kt",
                 "tools/retry_device_tests.py", "remote-config/switches.json", "README.md"]
        self.assertTrue(device_tests_needed(lines))
        self.assertFalse(ui_screenshots_needed(lines))

    def test_skipped_device_tests_take_no_pictures(self):
        self.assertFalse(ui_screenshots_needed(["docs/specs/a.md", "site/index.html", ".github/workflows/pages.yml"]))

    def test_a_screen_file_moved_into_data_still_takes_them(self):
        self.assertTrue(ui_screenshots_needed([
            "app/src/main/java/com/kienhoang/dualsubreplay/ui/Old.kt\tapp/src/main/java/com/kienhoang/dualsubreplay/data/Old.kt"]))

    def test_no_list_takes_them(self):
        self.assertTrue(ui_screenshots_needed([]))


if __name__ == "__main__":
    unittest.main()
