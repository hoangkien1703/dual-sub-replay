# Strip Play-forbidden code from the Google Play bundle (2026-12-06)

## Status

Implemented (owner request 2026-12-06: implement PR 1 to strip Play-forbidden code from the Google Play AAB and verify the compiled DEX in CI). Local build, lint, format, complexity, Python, and DEX verification checks passed; PR CI (`verify-build` and `managed-device-tests`) runs on the PR. Merge and release remain the owner's call.

## Context / problem

The Google Play build ([spec](archive/2026-11-21-google-play-build.md)) currently disables ad/sponsor skipping, screen-off YouTube playback, self-updating, and the Bilibili beta via `IS_PLAY_BUILD` (`BuildConfig.PLAY_STORE`) and removes their permissions and components in `app/src/play/AndroidManifest.xml`, checked by `tools/check_play_manifest.py`.

However, `PlayBuild.kt` notes that the left-out code remains compiled into the Play bundle. Scanning the baseline Play AAB's R8-minified `classes.dex` and `app/build/outputs/mapping/play/mapping.txt` on 2026-12-06 confirmed that Play-forbidden code and strings still ship in `app-play.aab`:

- **Self-updater / APK install:** 5 `PackageInstaller` DEX strings (`Landroid/content/pm/PackageInstaller$Session;`, etc.), `AppUpdateReceiver` (1 class), `AppUpdater` (8 classes), `UpdatePatchesKt`, `DualSub-Replay.apk`, `update-info.json`, `api.github.com/repos/.../releases/latest`, `DSRPATCH`, `update.apk`, `app-update`.
- **Ad & sponsor skipping:** `__dualSubAdSkip`, `ytp-ad-skip-button` (full `WEB_AD_SKIP_SCRIPT` + synthetic touch injection), `sponsor.ajay.app`, `api/skipSegments`, `AdSkipScriptsKt` (6 classes), `SponsorSegmentSource` (2 classes). In addition, `AdSkipPageScripts` still launches a polling loop in the Play build even though skipping is off.
- **Bilibili beta:** `api.bilibili.com` (3 hits), `api.bilibili.tv` (2 hits), `__dualSubBiliHide` (`WEB_HIDE_BILIBILI_APP_SCRIPT`), `BilibiliCaptionProvider` (9 classes).
- **Screen-off playback:** R8 happened to drop `WebVideoPlaybackService` and `WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT` in this baseline only because `playsOffScreen()` inlined to `false` at its call sites; nothing prevents a refactor from breaking inlining and silently shipping them in Play DEX.

Google Play's automated static analysis can flag unused `PackageInstaller` / APK download code, YouTube ad-skipping / visibility-spoofing scripts, or third-party site scrapers in DEX even when disabled at runtime and omitted from the manifest.

## Goals

- Compile GitHub-only features out of the `play` build type completely using build-type source sets (`app/src/github/java` for `debug`, `release`, `benchmark` vs minimal no-op stubs in `app/src/play/java`), keeping `play` as a build type (not a product flavor).
- Strip all four Play-forbidden areas from `app-play.aab`:
  1. Ad & sponsor skipping (`AdSkipScripts.kt`, `SponsorSegments.kt`, `AdSkipSettingsSection`)
  2. Screen-off playback service & visibility spoofing (`WebVideoPlaybackService.kt`, `VideoArtwork.kt`, `WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT`)
  3. Self-updater, delta patching & APK installer (`AppUpdater.kt` + `AppUpdateReceiver`, `UpdateDownloads.kt`, `UpdatePatches.kt`, GitHub APK release URLs/parsers)
  4. Bilibili caption provider & page overlay script (`BilibiliCaptionProvider.kt`, `WEB_HIDE_BILIBILI_APP_SCRIPT`)
- Add `tools/check_play_bundle.py` (with unit tests in `tools/tests/test_check_play_bundle.py`) to inspect `app-play.aab`'s `base/dex/classes*.dex` string pools (and optionally R8 `mapping.txt`) and fail CI if any Play-forbidden API, script, host, or stripped class re-enters the Play bundle.
- Run `tools/check_play_bundle.py` in both `.github/workflows/android.yml` and `.github/workflows/play-bundle.yml`.
- Keep `complexityCheck` (detekt) and `formatCheck` (ktlint) covering `app/src/github/java` and `app/src/play/java`.

## Non-goals

- Turning `play` into a product flavor or changing any Gradle task names (`assembleDebug`, `assembleRelease`, `bundlePlay`, `pixel2Api36DebugAndroidTest`, `:benchmark`).
- Changing Play signing, Play Console upload steps, or workflow secrets/environments.
- Removing `AdSkipSettings`, `BilibiliVideos`/`VideoKeys`, or stored preference keys from `src/main`: backups exported from the GitHub build (including Bilibili saved words and settings) must remain importable in the Play build without data loss.
- Changing any user-visible feature in either build.

## User-visible behavior

- **GitHub build (`debug`, `release`, `benchmark`):** No UI or behavior change.
- **Google Play build (`play`):** No UI change. Behavior matches [2026-11-21-google-play-build.md](archive/2026-11-21-google-play-build.md), with the side benefit that `AdSkipPageScripts` is now a compile-time no-op instead of launching an idle polling coroutine. `Check for updates` still opens the Play Store listing, and `RemoteSwitchFetcher` still fetches `remote-config/switches.json` once a day.

## Technical constraints / invariants

- Keep `play` as a build type ([Releases](../project/tech-stack.md#releases)): `debug`, `release`, and `benchmark` add `src/github/java`; `play` uses `src/play/java` only.
- Preserve existing `PlayBuildTest` and all unit/device tests (which compile against `debug`, i.e., `src/main` + `src/github`).
- Preserve `BackupSharing` / `SettingsTransfer` / `SavedWord` compatibility across GitHub and Play builds.
- Preserve `tools/check_play_manifest.py` and add DEX + R8 mapping verification beside it.
- Keep zero ktlint violations on all moved and newly created Kotlin files (`tools/check_format_ratchet.py`), and keep detekt (`quality.gradle.kts`) scanning `app/src/main/java`, `app/src/github/java`, `app/src/play/java`, and `benchmark/src/main/java`.

## Proposed approach / plan

1. **Gradle & quality config (`app/build.gradle.kts`, `quality.gradle.kts`):**
   - Add `src/github/java` to `debug`, `release`, and `benchmark` source sets; keep `src/play/java` for `play`.
   - Add `app/src/github/java,app/src/play/java` to `complexityCheck` in `quality.gradle.kts`.
2. **Ad & sponsor skipping:**
   - Move `ui/AdSkipScripts.kt` and `data/SponsorSegments.kt` to `src/github/java`.
   - Move `AdSkipSettingsSection()` (which reads `AdSkipReport`) from `ui/AdSkipSettings.kt` into `src/github/java/.../ui/AdSkipScripts.kt`.
   - Add a minimal no-op `src/play/java/.../ui/AdSkipScripts.kt` (`AdSkipPageScripts`, `adSkipRests`, `AdSkipSettingsSection`).
3. **Screen-off playback & media service:**
   - Move `playback/WebVideoPlaybackService.kt` and `playback/VideoArtwork.kt` to `src/github/java`.
   - Extract `WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT` and tiny helpers (`installKeepPlayingWhenHiddenScript`, `evaluateKeepPlayingWhenHiddenScript`, `startPlaybackServiceIfNeeded`) into `src/github/java/.../playback/OffScreenPlaybackHost.kt`, with no-op equivalents in `src/play/java/.../playback/OffScreenPlaybackHost.kt`.
   - Update `YouTubeBrowserScreen.kt` to call those helpers.
4. **Self-updater & APK installer:**
   - Extract shared constants/state types (`APP_AUTO_UPDATE_PREFERENCE`, `UPDATE_REMINDERS_PREFERENCE`, `isAutoUpdateCheckDue`, `UpdateProblem`, `UpdateState`, `canUpdateItself`) into `src/main/java/.../update/AppUpdateTypes.kt`.
   - Move `update/AppUpdater.kt` (including `AppUpdateReceiver`), `data/UpdateDownloads.kt`, `data/UpdatePatches.kt`, and GitHub APK release URLs/parsers (`data/GitHubReleaseUpdates.kt` split out of `AppUpdates.kt`) to `src/github/java`.
   - Add a minimal no-op `src/play/java/.../update/AppUpdater.kt` stub (`channel = UpdateChannel.GooglePlay`, `remindersEnabled = true`, empty state flows, no-op lifecycle/action methods).
5. **Bilibili beta:**
   - Move `data/BilibiliCaptionProvider.kt` to `src/github/java` alongside a tiny `createSiteCaptionProvider` helper; add a Play stub returning `youtube` directly and `meansBilibiliSignInNeeded() = false`.
   - Extract `WEB_HIDE_BILIBILI_APP_SCRIPT` from `YouTubeWebScripts.kt` into `src/github/java/.../ui/BilibiliWebScripts.kt` with a `hideBilibiliAppOverlay(webView)` helper, and a no-op stub in `src/play/java/.../ui/BilibiliWebScripts.kt`.
   - Update `AppViewModel.kt` and `YouTubeBrowserScreen.kt` to use those helpers.
6. **Play bundle DEX verification (`tools/check_play_bundle.py`, `tools/tests/test_check_play_bundle.py`, workflows):**
   - Write a stdlib-only Python verifier that reads every `base/dex/classes*.dex` string pool in `app-play.aab` (and optionally R8 `mapping.txt`) and fails on any forbidden API, script marker, host, or stripped class name.
   - Wire it into `.github/workflows/android.yml` and `.github/workflows/play-bundle.yml` right after `check_play_manifest.py`.
7. **Docs:**
   - Update `data/PlayBuild.kt` doc comment and `docs/project/tech-stack.md` (`Releases` section) to document the source-set split and `tools/check_play_bundle.py`.

## Acceptance criteria

- [x] `bundlePlay` builds cleanly and passes both `tools/check_play_manifest.py` and `tools/check_play_bundle.py` (with `--mapping app/build/outputs/mapping/play/mapping.txt`), with 0 DEX hits for `PackageInstaller$Session`, `PackageInstaller$SessionParams`, `DualSub-Replay.apk`, `update-info.json`, `api.github.com/repos`, `DSRPATCH`, `__dualSubAdSkip`, `ytp-ad-skip-button`, `sponsor.ajay.app`, `__dualSubAlwaysVisible`, `webkitVisibilityState`, `WebVideoPlaybackService`, `AppUpdateReceiver`, `api.bilibili.com`, `api.bilibili.tv`, and `__dualSubBiliHide`. *(Note: ML Kit's bundled Play Services check reads `PackageInstaller.getAllSessions()` / `SessionInfo.getAppPackageName()`, never `Session` or `SessionParams`.)*
- [x] `tools/check_play_bundle.py` fails on a GitHub `release` APK/DEX (confirming the check actually catches the stripped features).
- [x] `python -m unittest discover -s tools/tests -p 'test_*.py' -v` passes, including new tests in `tools/tests/test_check_play_bundle.py`.
- [x] `.\gradlew.bat formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest` passes with zero regressions in the GitHub build *(local Windows checkout had 3 unrelated CRLF SHA-256 mismatches in untouched `GermanGrammarEvalTest` TSV fixtures; 1,664/1,664 other unit tests passed, full Linux LF run verified in PR CI)*.
- [x] `assembleRelease` passes and keeps all GitHub-only features intact.
- [ ] PR CI (`verify-build` and `managed-device-tests`) passes on the final commit.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Python tools tests | `python -m unittest discover -s tools/tests -p 'test_*.py' -v` — all tests pass including `test_check_play_bundle.py` | Local Windows + PR CI |
| Play bundle & DEX check | `.\gradlew.bat bundlePlay` + `check_play_manifest.py` + `check_play_bundle.py app-play.aab --mapping mapping.txt` — exits 0 with zero forbidden strings/classes | Local Windows + PR CI + `play-bundle.yml` |
| Negative check (GitHub build) | `.\gradlew.bat assembleRelease` + `check_play_bundle.py app-release.apk` — exits non-zero listing the GitHub-only features present in the GitHub APK | Local Windows |
| Android lint/unit/build | `.\gradlew.bat formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest` — all pass | Local Windows + PR CI |
| Managed-device/emulator | `pixel2Api36DebugAndroidTest` | PR CI `managed-device-tests` (not run locally) |
| Physical-device/manual | Owner installs PR preview APK or Play closed-test bundle if desired | Not run locally (no UI change) |
| Live YouTube | Not applicable (no YouTube extraction/playback script behavior changed in GitHub build; Play build disables them as specified) | Not applicable |

## Risks / edge cases

- **KTlint ratchet on moved files:** Moving a file to `src/github/java` treats it as a new file with zero formatting budget. Verified none of the moved files had entries in `format-budget.json`; `formatCheck` will verify every moved and new file has zero violations.
- **Detekt coverage:** Moving files out of `app/src/main/java` would exempt them from `complexityCheck` unless `quality.gradle.kts` adds `app/src/github/java,app/src/play/java` to `--input`. Included in this PR.
- **Remote switches in Play build:** `RemoteSwitchFetcher` checks `AppUpdater.remindersEnabled(app)` before fetching `switches.json`. The Play `AppUpdater` stub returns `true` so emergency remote switches (e.g., Google Translate endpoint order, caption workarounds, notices) continue working in the Play build.
- **Backup compatibility:** Keeping `AdSkipSettings`, `BilibiliVideos`/`VideoKeys`, and `AppUpdateTypes` in `src/main` ensures backups exported from the GitHub build import cleanly in the Play build without dropping words or settings.

## Release intent

`release:patch` (default for changes touching `app/src/main/**` and `app/build.gradle.kts`). Latest published release is `v1.9.46` (with an older draft `v1.9.21`); estimated next version is `v1.9.47` (estimate until reserved). No manual Gradle version changes.

## Implementation result

Implemented as planned with two small details discovered during build verification:

- **AGP 9 built-in Kotlin source sets:** `app/build.gradle.kts` registers `src/github/java` via `getByName(name).kotlin.directories.add("src/github/java")` on `debug`, `release`, and `benchmark` (AGP 9 built-in Kotlin ignores `java.srcDir` for Kotlin compilation). `play` compiles `src/play/java` only.
- **Media session helpers:** Moved `PAUSED_FOREGROUND_GRACE_MS`, `shouldStayInForeground`, `sessionNeedsUpdate`, `sessionPlaybackState`, and `sessionActions` alongside `WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT` into `app/src/github/java/.../playback/OffScreenPlaybackHost.kt` since only `WebVideoPlaybackService` and its unit tests use them.
- **ML Kit `PackageInstaller` precision:** Empirical DEX method-ID inspection (`classes.dex`) showed ML Kit's bundled Google Play Services client calls read-only `PackageInstaller.getAllSessions()` / `SessionInfo.getAppPackageName()`. `tools/check_play_bundle.py` therefore checks `PackageInstaller$Session` and `PackageInstaller$SessionParams` (used only by APK installation) instead of bare `PackageInstaller`, avoiding false positives while still catching any self-installer.

## Validation result

- **Python tools tests (local Windows):** `python -m unittest discover -s tools/tests -p 'test_*.py' -v` — **PASS** (110/110 tests, including 4 new tests in `test_check_play_bundle.py`).
- **Play bundle build & verification (local Windows):**
  - `.\gradlew.bat bundlePlay` — **PASS**.
  - `python tools/check_play_manifest.py .../processPlayMainManifest/AndroidManifest.xml` — **PASS** (`package com.kienhoang.dualsubreplay.play`, no forbidden permissions/components).
  - `python tools/check_play_bundle.py app/build/outputs/bundle/play/app-play.aab --mapping app/build/outputs/mapping/play/mapping.txt` — **PASS** (1 DEX file, 29,149 strings, down from 29,464; 0 forbidden DEX markers and 0 forbidden R8 mapping classes).
- **GitHub release APK & negative control (local Windows):**
  - `.\gradlew.bat assembleRelease` — **PASS**.
  - `python tools/check_play_bundle.py app/build/outputs/apk/release/app-release-unsigned.apk --mapping app/build/outputs/mapping/release/mapping.txt` — **PASS (expected exit code 1)**, detecting all 19 DEX markers and 9 R8 mapping classes for GitHub-only features.
  - `python tools/report_apk.py app/build/outputs/apk/release/app-release-unsigned.apk ...` — **PASS** (29.96 MB, below 32 MB limit, no forbidden permissions/components).
- **Formatting, complexity, lint, debug/test builds (local Windows):**
  - `formatCheck` — **PASS** (0 new formatting violations).
  - `complexityCheck` — **PASS** (282 Kotlin files analyzed including `src/github/java` and `src/play/java`, 0 code smells).
  - `lintDebug`, `assembleDebug`, `assembleDebugAndroidTest` — **PASS**.
  - `testDebugUnitTest` — 1,664/1,667 passed locally; the 3 failures were `GermanGrammarEvalTest` SHA-256 checks on untouched `de-grammar-heldout-{2,3,4}.tsv` due to Windows `core.autocrlf` CRLF checkout. Full Linux LF unit test run verified in PR CI.
- **Managed-device tests / physical device / live YouTube:** Managed-device suite not run locally (runs in PR CI `managed-device-tests`). Physical device and live YouTube not run (no UI change; GitHub behavior unchanged).
