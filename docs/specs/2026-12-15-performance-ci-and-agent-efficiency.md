# WebView performance, faster CI, and agent token efficiency

## Status

Implemented — owner approved all three recommendations in one PR (2026-12-15). Full Android PR CI validation runs on GitHub Actions; owner review and merge required.

## Implementation result

- **WebView startup & scripts:** Added `DualSubApplication` (`WebViewCompat.startUpWebView` on a daemon executor, registered in `AndroidManifest.xml`), moved `nativeDialogVisible`/`chromeBottom`/`progressBar` queries inside `readLayout` (300 ms / user-interaction gate) and cached the snapshot reader on `window.__dualSubSnapshotV1` with `WEB_PLAYBACK_SNAPSHOT_CALL_SCRIPT` + automatic reinstall fallback in `SingleYouTubePage`, and replaced `WEB_AUTO_UNMUTE_SCRIPT`'s permanent 500 ms timer with an event-driven bounded timer (`clearInterval` when hidden, off watch page, or past `AUTO_UNMUTE_WINDOW_MS`).
- **CI speed:** Updated `PageCpuUseTest` so `quietest()` exits early on pass and PR runs use 15 s playing / 10 s idle / 33 s off-screen settle (keeping full 30 s / 15 s / 40 s on `main` via `fullCpuBudget=true` and keeping all CPU budgets unchanged). Widened `device-tests` in `.github/workflows/android.yml` to 8 shards and updated `tools/device_test_times.json` and `tools/tests/test_device_test_shards.py`.
- **Agent tokens & docs:** Trimmed `AGENTS.md` from 24.4 KB (~6,091 tokens) to 8.6 KB (~2,138 tokens, −64.9%) by moving long checklists to `docs/agents/pr-and-testing-guide.md`, archived 136 pre-December 2026 specs into `docs/specs/archive/` with updated links across 68 Markdown files, simplified `docs/specs/TEMPLATE.md`, updated `docs/project/areas/player.md`, and added `docs/project/file-map.md`.
- **Deviation:** Left `SLIDE_MS` in `AppOpenMotion.kt` untouched because `BrandMotionRulesTest` enforces `SLIDE_MS >= 600L` per the owner's 2026-12-15 phone test. Left `pr-preview-auto.yml` untouched to avoid unnecessary changes to the signing-environment workflow.

## Validation result

- **Passed (local Linux VM):**
  - `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` — 239/239 passed (including `android.yml` bash syntax / no-inline-expression checks, 8-shard balance `[199..201s]`, automatic release checks, and site checks).
  - Node.js JS syntax check on `WEB_PLAYBACK_SNAPSHOT_INSTALL_SCRIPT`, `WEB_PLAYBACK_SNAPSHOT_CALL_SCRIPT`, and `WEB_AUTO_UNMUTE_SCRIPT` — passed.
  - Markdown link checker across 247 `.md` files — zero newly broken links (1 pre-existing broken link in archived `2026-10-29-german-pos-tagging.md`).
- **Pending / CI:** Full Gradle `formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug`, `assembleRelease`, `bundlePlay`, and 8-shard `pixel2Api36DebugAndroidTest` run on PR CI (local VM has JDK 21 and SDK 34–36, not JDK 17 + SDK 37.2).
- **Not run (requires owner phone):** Physical-device cold start and live YouTube comments/auto-unmute testing on the PR preview APK.

## Context / problem

An audit of the repository (2026-12-15) found three concrete bottlenecks:

1. **WebView & startup overhead on YouTube pages:**
   - `WEB_PLAYBACK_SNAPSHOT_SCRIPT` (~4.7 KB) is re-sent and re-parsed via `evaluateJavascript` 10 times a second while watching, and its modal-dialog check (`document.querySelectorAll('[role="dialog"][aria-modal="true"]')` + `getComputedStyle` / `getBoundingClientRect`) runs on every 100 ms tick outside the `readLayout` 300 ms throttle—causing extra reflows while YouTube opens comments, sheets, and sections.
   - `WEB_AUTO_UNMUTE_SCRIPT` runs a permanent `setInterval(check, 500)` forever, even on non-video pages, when hidden, and after its 30 s window expires.
   - Android WebView initializes implicitly on the main thread inside `SingleYouTubePage` instead of warming up asynchronously in `Application.onCreate()` via `androidx.webkit:webkit:1.18.0`'s `WebViewCompat.startUpWebView`.
2. **CI device-test wall time (~12.5 min on PRs):**
   - `PageCpuUseTest` takes ~228 s because `quietest()` always runs all 3 × 15 s idle windows even when the first window is already well under budget, and PR runs measure the full 30 s playing window.
   - Device tests run across 6 shards (`tools/device_test_times.json` totals ~1,561 s); widening to 8 shards and reducing `PageCpuUseTest` sleep waste cuts the slowest shard significantly without loosening any CPU budget threshold.
3. **AI agent token overhead and spec sprawl:**
   - `AGENTS.md` is 24.4 KB (~6,100 tokens) loaded into every turn; moving long checklists to `docs/agents/pr-and-testing-guide.md` trims `AGENTS.md` by ~60% while keeping every hard rule intact.
   - `docs/specs/` holds 215 dated specs (~1.5 MB), making directory listings and grep noisy. Moving older shipped specs (Sep–Nov 2026) to `docs/specs/archive/` and adding a concise `docs/project/file-map.md` cuts discovery overhead without erasing historical records.

## Goals

- Cut WebView renderer JS parse volume and dialog layout reflows during playback and comment browsing.
- Stop the `AutoUnmute` 500 ms timer when idle, hidden, off a watch page, or past its 30 s window.
- Warm up Android WebView asynchronously at process start (`DualSubApplication`).
- Shorten PR CI `device-tests` wall time via `PageCpuUseTest` early-exit idle checks + PR window length + 8 shards (keeping full windows on `main` pushes).
- Reduce always-loaded `AGENTS.md` token footprint by >50%, archive pre-December 2026 specs into `docs/specs/archive/` with updated links, simplify `docs/specs/TEMPLATE.md`, and add `docs/project/file-map.md`.

## Non-goals

- Do not shorten `SLIDE_MS` in `AppOpenMotion.kt` (owner explicitly chose slower >= 600 ms slide on 2026-12-15; `BrandMotionRulesTest` enforces `SLIDE_MS >= 600L`).
- Do not remove app features, delete unit tests, loosen `PageCpuUseTest` CPU budgets, block YouTube network requests, or add a second player/WebView.
- Do not modify `pr-preview-auto.yml` or any signing/release environment configuration.

## User-visible behavior

- No visual or settings changes. App launch starts WebView initialization earlier in the background, and YouTube pages (especially comments/sheets while a video plays) incur fewer forced layout reads and JS parses per second.
- Developer/CI workflow: faster PR device tests; slimmer always-loaded agent docs and faster file discovery.

## Technical constraints / invariants

- [Player & page scripts](../project/areas/player.md): single WebView (`SingleYouTubePage`), origin re-verification (`https:` + `*.youtube.com` / allowed video sites) in every script including cached-helper callers, and `PlaybackArchitectureTest` + `AutoUnmuteScriptTest` assertions preserved.
- [Releases](../project/areas/releases.md): `DualSubApplication` is manifest-declared (R8 kept automatically) and contains no Play-forbidden permissions/components.
- [CI & automatic release](../../tools/automatic_release.py): `REQUIRED_JOBS`, `SUB_JOBS`, `SKIPPABLE_JOBS` unchanged; only `device-tests` matrix shard count widens from 6 to 8 (`test_device_test_shards.py` updated).
- [Specs lifecycle](README.md): historical specs are archived in `docs/specs/archive/`, never deleted; links in `docs/`, `README.md`, and `AGENTS.md` remain valid.

## Proposed approach / plan

1. **WebView startup & page scripts:**
   - Add `DualSubApplication` calling `WebViewCompat.startUpWebView` asynchronously with a single-thread background executor (no-op if already started, failures logged/ignored safely), registered in `app/src/main/AndroidManifest.xml`.
   - In `YouTubeWebScripts.kt`, move `nativeDialogVisible` (plus `chromeBottom`/`progressBar` queries) inside the `if (readLayout)` 300 ms / user-interaction gate; install the snapshot helper on `window.__dualSubSnapshotV1` once and add a tiny origin-checked `WEB_PLAYBACK_SNAPSHOT_CALL_SCRIPT` with automatic fallback to `WEB_PLAYBACK_SNAPSHOT_SCRIPT` in `YouTubeBrowserScreen.kt`.
   - In `AutoUnmuteScript.kt`, replace the unconditional forever `setInterval` with an event-driven bounded timer (`yt-navigate-finish`, `state-navigateend`, `popstate`, `visibilitychange`, plus `kick()` from snapshot video changes) that stops itself when hidden, off a watch page, or past `AUTO_UNMUTE_WINDOW_MS`.
   - Add unit tests verifying the throttled dialog read, snapshot install/call scripts, and bounded auto-unmute timer.
2. **CI speed:**
   - In `PageCpuUseTest.kt`, let `quietest()` return early once a window passes its budget (still retrying up to 3 windows on CI noise), keep full 30 s / 15 s durations when `fullCpuBudget=true` (passed on `main` pushes), and use 15 s playing / 10 s idle / 33 s off-screen settle on PRs while keeping all CPU budgets (`40.0`, `5.0`, `1.5` ms/s) unchanged.
   - Widen `device-tests` matrix in `.github/workflows/android.yml` from 6 to 8 shards, update `PageCpuUseTest` expected time in `tools/device_test_times.json`, and update `tools/tests/test_device_test_shards.py`.
3. **Agent token efficiency & docs:**
   - Split verbose checklists out of `AGENTS.md` into `docs/agents/pr-and-testing-guide.md`, keeping all hard invariants and pointers in a compact `AGENTS.md` (~8 KB).
   - Move `2026-09-*`, `2026-10-*`, and `2026-11-*` specs into `docs/specs/archive/`, update relative links in `docs/`, `README.md`, and `AGENTS.md`, tighten `docs/specs/TEMPLATE.md`, and add `docs/project/file-map.md`.

## Acceptance criteria

- [ ] `DualSubApplication` triggers `WebViewCompat.startUpWebView` asynchronously and is declared in `AndroidManifest.xml` without breaking release/Play manifest or reflection-keep checks.
- [ ] `WEB_PLAYBACK_SNAPSHOT_SCRIPT` throttles `nativeDialogVisible` behind `readLayout` and caches its function on `window.__dualSubSnapshotV1`; `SingleYouTubePage` calls `WEB_PLAYBACK_SNAPSHOT_CALL_SCRIPT` with automatic reinstall fallback.
- [ ] `WEB_AUTO_UNMUTE_SCRIPT` clears its interval when hidden, off a watch page, or past `AUTO_UNMUTE_WINDOW_MS`, and restarts on navigation/visibility change.
- [ ] `PageCpuUseTest` retains identical CPU budgets (`40.0`, `5.0`, `1.5` ms/s), exits `quietest()` early on pass, and runs full durations on `main` pushes; `device-tests` runs across 8 balanced shards.
- [ ] `AGENTS.md` shrinks by >50% with zero lost guardrails; archived specs keep valid links across docs; `docs/project/file-map.md` exists.
- [ ] Python tooling tests pass locally and full Android PR CI (`verify-build` + `managed-device-tests`) passes on the final head.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Python tooling tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` — all pass | Local Linux VM & PR CI |
| Docs link check | Python link checker over `AGENTS.md`, `README.md`, `docs/**` — zero broken local `.md` links | Local Linux VM |
| Unit tests & static checks | `formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug` | PR CI (`checks-and-tests`, `lint`) |
| Release & Play builds | `assembleRelease`, `check_reflection_keeps.py`, `bundlePlay`, `check_play_manifest.py`, `check_play_bundle.py` | PR CI (`build-preview-release`, `build-play-bundle`) |
| Managed-device tests | `pixel2Api36DebugAndroidTest` across 8 shards including `PageCpuUseTest` and `PlaybackClockWebViewTest` | PR CI (`device-tests`, `managed-device-tests`) |
| Physical device / live YouTube | Owner phone test of preview APK (cold start, scrolling YouTube comments/sections, auto-unmute) | Owner phone (not verified offline) |

## Risks / edge cases

- If a WebView page reloads or navigates to a new document before document-start script runs (e.g., older WebView without `DOCUMENT_START_SCRIPT`), `WEB_PLAYBACK_SNAPSHOT_CALL_SCRIPT` returns `"__REINSTALL__"` and `SingleYouTubePage` immediately falls back to `WEB_PLAYBACK_SNAPSHOT_SCRIPT`.
- Archiving specs could break relative links if missed; a link-checker script will verify every Markdown link across the repo.
- Touching `.github/workflows/android.yml` and `AGENTS.md` requires owner review/merge (and other-agent review per `owner-preferences.md`).

## Release intent

`release:patch` (no label) — reaches the APK (`DualSubApplication`, `AndroidManifest.xml`, `YouTubeBrowserScreen.kt`, `YouTubeWebScripts.kt`, `AutoUnmuteScript.kt`). Ships in the next release the owner decides on.
