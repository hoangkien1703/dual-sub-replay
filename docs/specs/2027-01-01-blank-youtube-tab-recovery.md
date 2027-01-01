# Stop YouTube watch tabs from stalling on the blank shell (#649)

## Status

Implemented (owner request on [#649](https://github.com/hoangkien1703/dual-sub-replay/issues/649), 2027-01-01). Extends [2026-12-24-blank-youtube-page.md](2026-12-24-blank-youtube-page.md).

## Context & goals

- Problem / trigger: owner report #649 (2027-01-01, app 2.0.0 GitHub build, OnePlus PKG110, Android 17). Returning to a YouTube tab plays the video normally while the rest of the page stays black (`ytm-header .ghost-header`, no top bar or watch metadata) and lags for several seconds before recovering.
- What the phone log disproved: all five `Blank YouTube page` entries in #649 (2026-12-26 to 2027-01-01) reported `frames 4` or `frames 5`, `loaded yes`, `view shown yes`, `5 s` (or `6 s`) after opening, with zero `Slow video open` entries. `requestAnimationFrame` was firing normally, so missing WebView frames were not the cause on this device. On 2027-01-01 both the first load and the automatic reload hit the 5 s limit (`still empty after a reload`), after which the page still recovered by itself a few seconds later.
- Mechanism proved offline against a saved `m.youtube.com/watch` page + `scheduler.js` + `c3_base.js` in headless Chrome:
  - Returning to a YouTube tab triggers a cold full-document `/watch` load (`SingleYouTubePage`), where `#player` starts immediately from inline HTML while `<ytm-app>` shows `.ghost-header`.
  - Unlike Home/Search (which render synchronously at scheduler priority 10), watch-page startup queues two sequential priority-0 stages (`initialized` and `rendering` -> `getInitialData`) in YouTube's `yt.scheduler`.
  - `scheduler.js` runs priority-0 jobs only inside `window.requestIdleCallback(..., { timeout: 3000 })`, never inside `requestAnimationFrame`, and cancels/restarts that `requestIdleCallback` whenever any higher-priority job (priority 1–5 or 8) arrives.
  - When frames stay busy (e.g. autoplay + high-refresh frame budget + startup page work), each priority-0 stage waits the full 3,000 ms timeout (7.15 s measured in Chrome, or 10+ s / indefinite under periodic priority-3 jobs), crossing `BlankPageRepair`'s 4 s post-load limit (`5 s` after opening). `BlankPageRepair` then pauses/resumes and reloads the live WebView, repeating the black screen and stutter.
- **Not** proved yet: that idle-callback starvation is the sole cause on the owner's OnePlus PKG110 / Android 17 phone (other causes such as a slow or erroring watch-page startup script could still occur on a real device).
- Goals:
  1. Prevent `requestIdleCallback` starvation while `m.youtube.com` is still showing its empty `.ghost-header` shell so watch tabs fill in promptly without triggering a reload.
  2. When a fallback reload is still needed on a WebView that is already visible and drawing frames (`frames > 0 && viewShown`), reload directly instead of calling `onPause()` / `onResume()`.
  3. Record privacy-safe page-shell facts (`data waiting|used|none`, `idle N`, `errors N`) in `Blank YouTube page` problem-log lines so any remaining device-side recurrence immediately identifies the stage that stalled.
- Non-goals: changing YouTube network requests, tokens, visibility spoofing, Play-build restrictions, or adding a second WebView.

## User-visible behavior & invariants

- Behavior before / after:
  - Before: returning to a busy watch tab could stay black past 5 s, trigger an `onPause`/`onResume`/`reload` hiccup, and take 10+ s to settle.
  - After: while `ytm-header .ghost-header` is visible and `ytm-mobile-topbar-renderer` is absent (for at most 15 s after the first idle request, and never while `document.hidden`), `window.requestIdleCallback` caps its timeout to a 250 ms rolling wait budget (floor `1 ms`, since `timeout: 0` disables timeouts per spec). Once the top bar renders (or the 15 s window expires), the wrapper becomes a direct pass-through.
  - `BlankPageRepair` keeps its one-reload guard (never reloads in circles) and only runs the `onPause`/`onResume`/`dispatchWindowVisibilityChanged` surface wake when no new frame came since the last look or `!viewShown`.
  - Problem log lines remain privacy-safe (fixed words and counts only, never URLs, video IDs, titles, or error text).
- Relevant invariants ([docs/project/areas/player.md](../project/areas/player.md)):
  - Single WebView (`SingleYouTubePage`), works identically in both GitHub and Google Play builds (`tools/check_play_bundle.py` clean).
  - Every YouTube script re-verifies executing origin (`https:` + `*.youtube.com`).
  - Zero ongoing overhead once the page fills in (`PageCpuUseTest` stays within budget).

## Plan

1. Add `WEB_SHELL_IDLE_WAKE_SCRIPT` in `app/src/main/java/com/kienhoang/dualsubreplay/ui/BlankPageRepair.kt`:
   - Verifies `https:` + `*.youtube.com`, runs once per document (`window.__dualSubShellWake`), wraps `window.requestIdleCallback` with a 250 ms rolling wait budget (floor `1 ms`, resetting each time a capped callback fires) only while `.ghost-header` is shown without `ytm-mobile-topbar-renderer`, `document.hidden` is false, and within 15 s of the first capped request.
   - Counts fired capped callbacks (`wakes`) and uncaught page errors/rejections (`errors`, integer only) on `window.__dualSubShellWake`.
2. Install `WEB_SHELL_IDLE_WAKE_SCRIPT` at document start in `SingleYouTubePage` (`YouTubeBrowserScreen.kt`), with a safe `onPageFinished` fallback for WebViews without `DOCUMENT_START_SCRIPT`.
3. Extend `WEB_PAGE_SHELL_SCRIPT`, `PageShell`, and `BlankPageWatch` (`BlankPageRepair.kt`):
   - Return whitelisted `data` (`waiting` / `used` / `none`), `idle`, and `errors` counts and log them in `Blank YouTube page` entries.
   - Split `BlankPageStep.RELOAD` (frames already moving on a visible WebView -> `reload()` only) from `BlankPageStep.WAKE_AND_RELOAD` (no new frame since the last look, or `!viewShown` -> `onPause(); onResume(); dispatchWindowVisibilityChanged(View.VISIBLE); reload()`).
4. Add regression tests that fail without the fix:
   - Unit tests in `BlankPageWatchTest.kt` (wake vs plain reload decision, script origin/bounds checks, whitelisted diagnostic parsing and `problemCode` preservation).
   - Offline WebView device test in `BlankPageRepairTest.kt` simulating busy `requestAnimationFrame` frames + two-stage `requestIdleCallback({ timeout: 3000 })` cancelled every 100 ms: verifies hydration on the first load (`loads == 1`, zero reloads, zero blank-page logs).
5. Update `docs/project/areas/player.md` to record the shell idle-wake invariant.

## Acceptance criteria

- [ ] A watch page whose two-stage `requestIdleCallback({ timeout: 3000 })` startup is starved by busy frames and periodic cancellations fills in on load 1 without triggering a reload (`BlankPageRepairTest`).
- [ ] A page that gets no `requestAnimationFrame` frames still triggers surface wake + one reload and fills in (`BlankPageRepairTest`, `BlankPageWatchTest`).
- [ ] A page that already draws frames (`frames > 0`) on a visible WebView reloads without calling `onPause()` / `onResume()` (`BlankPageWatchTest`).
- [ ] `WEB_SHELL_IDLE_WAKE_SCRIPT` checks `https:` + `*.youtube.com`, caps timeouts with a positive floor (`>= 1 ms`), stops immediately once `ytm-mobile-topbar-renderer` exists or after 15 s, and preserves `cancelIdleCallback` handles.
- [ ] `Blank YouTube page` log entries stay privacy-safe and pass `problemCode(...)` unchanged (`BlankPageWatchTest`).
- [ ] Play bundle DEX/mapping check (`tools/check_play_bundle.py`) and `PageCpuUseTest` stay green in PR CI.
- [ ] Owner phone test (OnePlus PKG110, Android 17): switching back to a YouTube tab fills in quickly without black screen/lag (or, if anything still stalls, logs `data`/`idle`/`errors`).

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Offline saved `m.youtube.com` benchmark | Saved `m_yt.html` + `scheduler.js` + `c3_base.js` in headless Chrome with 18 ms/frame load and 100 ms priority-3 jobs: hydrates in ~1.4 s (vs 7.15–10.37 s before), 0 JS errors | Local VM |
| Unit / tool tests | `./gradlew formatCheck complexityCheck testDebugUnitTest --tests "...BlankPageWatchTest" --tests "...PlaybackArchitectureTest"` + `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` | Local VM + PR CI |
| CI / device tests | Full `verify-build`, `build-play-bundle`, and `managed-device-tests` (`BlankPageRepairTest`, `PageCpuUseTest`) | PR CI |
| Manual / live YouTube | Switch back and forth between YouTube tabs and non-YouTube tabs on OnePlus PKG110 (Android 17) using the PR preview APK | Owner's phone |

## Release intent

`release:patch` (reaches APK, no label) — bug fix in shared `app/src/main/**` (both GitHub and Google Play builds).

## Results (fill after implementation)

- Implementation & deviations: implemented as planned in `BlankPageRepair.kt`, `YouTubeBrowserScreen.kt`, `BlankPageWatchTest.kt`, `BlankPageRepairTest.kt`, and `docs/project/areas/player.md`.
- Validation (passed / failed / not run):
  - **Passed (local VM, headless Chrome + extracted Kotlin JS scripts):**
    - Saved `m.youtube.com/watch` + `scheduler.js` + `c3_base.js`: normal load hydrated in `1.16 s` (`0` JS errors); 18 ms/frame busy load improved from `7.04 s` to `1.44 s`; 18 ms/frame busy load + 100 ms priority-3 jobs improved from `10.35 s` to `1.86 s` (`idle: 2`, `data: 'used'`, `errors: 0`).
    - `BlankPageRepairTest.starvedIdleWatchHtml()` fixture: remained empty past `6 s` without `WEB_SHELL_IDLE_WAKE_SCRIPT`, hydrated in `0.67 s` (`idle: 2`) with it.
    - Pass-through & guard verification: capped `3000 ms` -> `250 ms`, preserved `cancelIdleCallback` handle, passed `80 ms` untouched, passed `3000 ms` untouched after `ytm-mobile-topbar-renderer` mounted, returned `false` on `https://example.com/`.
  - **Passed (local VM):** `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` (302 tests OK, 8 skipped), `python3 tools/check_agent_docs.py` (OK), Play forbidden-marker check on modified Kotlin files (0 hits).
  - **Deferred to PR CI (local VM cannot reach Maven/Gradle plugin repos):** `./gradlew formatCheck complexityCheck testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest`, `build-play-bundle` (`check_play_bundle.py`), and `managed-device-tests` (`BlankPageRepairTest`, `PageCpuUseTest`).
  - **Not run yet:** live YouTube on owner's OnePlus PKG110 (Android 17) via the PR preview APK.
- Review follow-up 2027-01-01 (Claude): the surface wake now depends on a new frame since the last look, not on
  `frames == 0`, so a page whose frames stop after the first few still gets the 2026-12-24 recovery. On the live watch
  page (signed out, mobile page in a desktop test browser, one run each): with 18 ms of work per frame it filled in
  after 7.2 s without the script and 1.2 s with it; with the processor slowed 15 times, 6.4 s and 4.7 s; without
  frames it stayed empty both ways. In the GitHub build the page is always told it is visible, so there the 15 s limit,
  not `document.hidden`, is what bounds the script.
