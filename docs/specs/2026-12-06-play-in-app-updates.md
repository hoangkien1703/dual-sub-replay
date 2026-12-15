# Google Play in-app updates for the Play build (2026-12-06)

## Status

Implemented (owner pick 2026-12-06: "yes" to option 1, Google Play In-App Updates in Flexible mode for the Play build only; the GitHub build keeps its own updater and keeps the tap before installing). Merge and release remain the owner's call.

## Context / problem

The Google Play build ([spec](archive/2026-11-21-google-play-build.md)) has no updater: Check for updates only opens the Play Store page, and the self-updater is compiled out ([spec](2026-12-06-play-strip-forbidden-code.md)). Play's own auto-update keeps most people current, but people who turned it off (or whose phone waits for Wi-Fi and charging) keep an old version with no hint inside the app.

Google Play's [in-app updates](https://developer.android.com/guide/playcore/in-app-updates/kotlin-java) let an app ask Play for a newer version. In Flexible mode Play shows its own offer, downloads in the background while the app keeps working, and the app then asks for a quick restart (`completeUpdate()`); Play installs it. This is allowed on Play, unlike the GitHub build's own APK installer.

## Goals

- The Play build asks Play for updates and offers a Flexible update: Play's own offer, a background download, then a "A new version is ready." card with **Not now** and **Restart**.
- Check for updates in the Play build asks Play: a downloaded update shows the restart card, a waiting update opens Play's offer at once, anything else opens the Play Store page as before.
- Ask rarely: Google asks apps to be mindful of how often they prompt. The automatic offer waits until Play has known about the update for 3 days (Play's auto-update usually installs it first) and comes at most once a week, never over a playing video.
- The GitHub build stays free of Google's Play library and keeps its updater unchanged.

## Non-goals

- Immediate (blocking) updates, or update priorities set at upload (`inAppUpdatePriority`): that needs the Play upload workflow and is a possible follow-up.
- Any change to the GitHub build's updater, including silent updates with `UPDATE_PACKAGES_WITHOUT_USER_ACTION` (owner kept the tap).
- A settings switch: the Play build has no App updates section, and Play's own auto-update setting covers it.

## User-visible behavior

- **Google Play build:** on opening the app, if Play has had a newer version for 3+ days and the app last offered one over a week ago, and no video plays, Play's own update offer appears. After the person accepts, Play downloads in the background. When the download is done, a card at the bottom of the main screen says "A new version is ready." with Not now and Restart (never over a playing video). Restart shows Play's install screen and reopens the app. Not now hides the card until the app is opened fresh; Check for updates shows it again.
- **Check for updates (Play build):** same as above, without the 3-day and weekly wait; otherwise opens the Play Store page.
- **GitHub build:** no change.

## Technical constraints / invariants

- Play's rules: the Play build never installs or downloads its own APK; Play does both (`completeUpdate()` hands over to Play). `tools/check_play_manifest.py` and `tools/check_play_bundle.py` must still pass.
- The library (`com.google.android.play:app-update:2.1.0`, Play Core SDK terms) is a `playImplementation` dependency, so `debug`, `release` and `benchmark` never contain it. `PlayUpdatePromptTest` checks this in `build.gradle.kts`.
- Shared state and the pacing rule live in `src/main` (`update/PlayUpdatePrompt.kt`) so unit tests (which compile the GitHub build) cover them; only `src/play/.../update/AppUpdater.kt` talks to Play.
- No explanatory hint text (owner rule 2026-11-27). Strings in all 9 interface languages. Licence screen and `THIRD_PARTY_NOTICES.md` name the library's terms (Play build only: `src/play/assets/licenses/google-play.txt`).

## Proposed approach / plan

1. `app/build.gradle.kts`: `"playImplementation"("com.google.android.play:app-update:2.1.0")`.
2. `update/PlayUpdatePrompt.kt` (main): `playUpdateOfferDue(stalenessDays, lastOfferedMs, nowMs)` (3 days, weekly via `UPDATE_REMINDER_AGAIN_MS`) and `PlayUpdateRestart` (ready flow, offer / offerAgain / notNow / restart / clear).
3. `src/play/.../update/AppUpdater.kt`: `onAppStarted` registers an `InstallStateUpdatedListener`, reads `appUpdateInfo`, offers restart on `DOWNLOADED`, otherwise starts `startUpdateFlow(..., AppUpdateType.FLEXIBLE)` when due and no video plays; `onAppStopped` unregisters; `check()` does the same without pacing and falls back to the Play Store page.
4. `ui/AppUpdateUi.kt`: Check for updates in the Play build calls `AppUpdater.check`. `ui/AppNotices.kt`: the restart card beside the other notices (small helpers keep `AppNoticesHost` under the complexity limit).
5. Strings `updates_play_ready`, `updates_restart` in all 9 languages; licence asset and notices.
6. Tests: `PlayUpdatePromptTest` (pacing, card states, library only in Play build), `LicenseAssetsTest` (Play terms only in the Play build), `AppNoticesUiTest.thePlayBuildsDownloadedUpdateAsksForARestart` (card, Restart, screenshot `play-update-restart`).

## Acceptance criteria

- [x] `bundlePlay` builds; `check_play_manifest.py` and `check_play_bundle.py` pass on it (no installer permission, no new permissions or components).
- [x] The `release` runtime classpath has no `com.google.android.play:app-update`; the `play` one has it.
- [x] Unit tests for pacing (3 days, weekly, clock set back) and the restart card (Not now stays hidden on return, Check for updates brings it back, Restart runs once) pass.
- [x] `formatCheck complexityCheck lintDebug assembleDebugAndroidTest` pass.
- [ ] Device test shows the restart card and Restart runs Play's install (PR CI `managed-device-tests`, screenshot artifact).
- [ ] Real Play flow on a phone: needs two Play uploads (install the first build with this code from the closed test, then a newer upload) — owner/testers.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest` (`PlayUpdatePromptTest`, `LicenseAssetsTest`, `PlayBuildTest`, update tests) pass | Cloud container + PR CI |
| Android lint/build | `formatCheck complexityCheck lintDebug assembleDebug assembleDebugAndroidTest`; `bundlePlay` + both Play checks pass | Cloud container + PR CI |
| Managed-device/emulator | `AppNoticesUiTest` shows the card; screenshot `play-update-restart.png` | PR CI |
| Physical-device/manual | Closed-test phone: after the next Play upload, Check for updates opens Play's offer; after download the card appears; Restart reopens the new version | Owner / testers, after two Play uploads |
| Live YouTube | Not applicable (no player change) | — |

## Risks / edge cases

- Play's in-app updates only work for an app installed from Play (closed test included); sideloaded Play bundles get an error and Check for updates falls back to the Play Store page.
- `clientVersionStalenessDays` is null when Play has no update or has not learned of one yet: no automatic offer.
- A person who accepts and then plays a video sees the card only after pausing.
- Not now on the card keeps the download on the phone until the next fresh start, or until Play installs it with its own auto-update.

## Release intent

`release:patch` (APK change: `app/src/main/**` and `app/build.gradle.kts`). Latest release v1.9.48; estimated next v1.9.49 (estimate until reserved). The GitHub APK changes only by the shared card code and strings.

## Implementation result

As planned. `AppNoticesHost` went over the detekt complexity limit (25) with the new card, so the update banner, the remote notice card, the notice id and its save, and the restart card's visibility moved into small private helpers with the same behavior and test tags.

## Validation result

- `./gradlew bundlePlay` — PASS. `check_play_manifest.py` — PASS (no installer or foreground service permission). `check_play_bundle.py --mapping` — PASS (no self-updater, ad/sponsor skipping, screen-off service or Bilibili code).
- `:app:dependencies`: `releaseRuntimeClasspath` has 0 `app-update` entries, `playRuntimeClasspath` has it — PASS.
- `testDebugUnitTest` for `PlayUpdatePromptTest` (4), `LicenseAssetsTest` (4), `PlayBuildTest` (9), `UpdateRemindersTest`, `AppUpdatesTest` — PASS.
- `formatCheck complexityCheck lintDebug assembleDebugAndroidTest` — PASS.
- Managed-device test and screenshot: PR CI. Physical device and real Play flow: not run (needs two Play uploads).
