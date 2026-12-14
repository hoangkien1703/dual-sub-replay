#!/usr/bin/env python3
"""
Says whether a PR needs the managed-device tests (owner OK 2026-12-08,
docs/specs/2026-12-08-faster-pr-checks.md).

Reads the PR's changed paths, one per line (a renamed file gives its old and new path, tab-separated),
and prints `true` or `false`. The answer is `false` only when every path is in the short list below:
files the app, its tests and the device-test job never read. Anything else, an empty list, or a path
this script does not know runs the tests, so a new folder is tested until someone adds it here.

With `--ui-screenshots` it says instead whether the device tests should also save their screenshots
(`saveUiEvidence`) for the UI screenshots comment (owner, 2026-12-14: "Only for UI changes",
docs/specs/2026-12-14-screenshots-only-for-ui-prs.md). The answer is `true` when any path can change
what a screen looks like: the app's `ui` packages and resources, the manifest and assets, the device
tests' own `ui` folder, the Gradle build (Compose and Material versions), and android.yml itself.
Logic-only changes (data, translation, assistant, playback, unit tests, tools) still run the device
tests, without the pictures.
"""

import fnmatch
import sys

# Folders whose files never reach the APK, the device tests or the device-test job.
SKIP_FOLDERS = (
    "docs/",
    "site/",
    "browser-extension/",
    ".github/ISSUE_TEMPLATE/",
    "tools/site_i18n/",
    "tools/promo-video/",
)
# Single files of the same kind. Root-level Markdown files are skipped too (README.md and friends);
# Markdown inside app/ (the assistant guide) is an app asset and still runs the tests.
SKIP_FILES = {
    "LICENSE",
    ".all-contributorsrc",
    ".github/pull_request_template.md",
    ".github/dependabot.yml",
    ".github/secret_scanning.yml",
    "tools/build_site.py",
    "tools/build_extension_languages.py",
    "tools/download_badge.py",
    "tools/indexnow.py",
    "tools/play_testers.py",
    "tools/usage_estimate.py",
    "tools/ui_screenshots.py",
    "tools/tests/test_site.py",
    "tools/tests/test_download_badge.py",
    "tools/tests/test_indexnow.py",
    "tools/tests/test_play_testers.py",
    "tools/tests/test_usage_estimate.py",
    "tools/tests/test_ui_screenshots.py",
    "tools/tests/test_ui_screenshots_workflow.py",
}
# The workflow that runs the device tests always runs them when it changes; other workflows never touch them.
DEVICE_WORKFLOW = ".github/workflows/android.yml"


def skippable(path: str) -> bool:
    if path == DEVICE_WORKFLOW or path.startswith("/") or ".." in path.split("/"):
        return False
    if path in SKIP_FILES or path.startswith(SKIP_FOLDERS):
        return True
    if "/" not in path and path.endswith(".md"):
        return True
    return path.startswith(".github/workflows/") and path.count("/") == 2 and path.endswith((".yml", ".yaml"))


# Paths that can change a screenshot. `*` here matches across folders (fnmatch), so
# `app/src/*/java/*/ui/*` covers every source set's `ui` package, the device tests' included.
UI_PATTERNS = (
    "app/src/*/java/*/ui/*",
    "app/src/*/java/*/MainActivity.kt",
    "app/src/*/res/*",
    "app/src/*/assets/*",
    "app/src/*/AndroidManifest.xml",
    "app/build.gradle.kts",
    "build.gradle.kts",
    "settings.gradle.kts",
    "gradle.properties",
    "gradle/*",
    DEVICE_WORKFLOW,
)


def changed_paths(lines) -> list[str]:
    return [path.strip() for line in lines for path in line.split("\t") if path.strip()]


def device_tests_needed(lines) -> bool:
    paths = changed_paths(lines)
    return not paths or not all(skippable(path) for path in paths)


def ui_screenshots_needed(lines) -> bool:
    paths = changed_paths(lines)
    if not paths:
        return True
    if not device_tests_needed(lines):
        return False
    return any(
        path.startswith("/") or ".." in path.split("/") or any(fnmatch.fnmatchcase(path, p) for p in UI_PATTERNS)
        for path in paths
    )


def main() -> int:
    lines = sys.stdin.read().splitlines()
    needed = ui_screenshots_needed(lines) if "--ui-screenshots" in sys.argv[1:] else device_tests_needed(lines)
    print("true" if needed else "false")
    return 0


if __name__ == "__main__":
    sys.exit(main())
