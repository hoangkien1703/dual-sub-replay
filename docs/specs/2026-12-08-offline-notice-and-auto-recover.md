# Offline notice and automatic recovery

## Status

Implemented. Owner picked "Friendly card + auto recover" on 2026-12-08 after asking whether the app
tells people when they lose the internet or open the app without it.

## Context / problem

The app had no offline notice of its own:

- Opening the app (or a page) with no internet showed the page error card "YouTube unavailable"
  with WebView's own words, such as `YouTube could not load: net::ERR_INTERNET_DISCONNECTED`, and
  it stayed until the person tapped Reload, even after the internet came back.
- Losing the connection during a video showed nothing from the app. Subtitles that failed to load
  waited for a Retry tap, and Google Translate failures moved the video to on-device translation
  and only asked Google again every 2 minutes.

## Goals

- The page card says "No internet connection" (all 9 interface languages) when the page failed
  because the phone is offline.
- That card reloads the page by itself once the phone is back online.
- When the internet comes back, subtitles or translation that failed load again by themselves,
  and a video that fell back to on-device translation asks Google again at once.

## Non-goals

- No permanent "Offline" banner or new main-screen element: YouTube's player already shows its
  own offline state, and the owner wants a minimal main screen with no hint text.
- No change to the 2-minute Google recheck while the phone stays online.

## User-visible behavior

- Offline page load: card titled "No internet connection" with the Reload button, no WebView
  error code. Other page errors (HTTP errors, a renderer crash, a failure while online) keep their
  card unchanged.
- Internet back (stays back 1.5 s): the offline card disappears and the page reloads; failed
  subtitles reload (without reopening a subtitle panel the person closed); a stopped translation
  restarts from the stored captions; on-device fallback goes back to Google.

## Technical constraints / invariants

- One WebView (`SingleYouTubePage`); the reload uses the same path as the Reload button.
- No polling: `ConnectivityManager.registerDefaultNetworkCallback` reports changes
  (`ACCESS_NETWORK_STATE` is already declared; it is a normal permission with no prompt).
- Strings in `strings_player.xml` with every translated copy.

## Proposed approach / plan

1. `ui/InternetConnection.kt`: `hasInternetNow()`, `internetOnline()` flow (internet + validated),
   `onInternetBack` / `whileOnline` helpers with a 1.5 s settle, `pageFailedOffline`, and
   `internetBackRetry(state)`.
2. `YouTubeBrowserScreen.kt`: page errors become `PageProblem(message, offline)`; offline cards
   reload once online.
3. `AppViewModel.kt`: one network listener for the view model's life runs `retryAfterInternetBack`.

## Acceptance criteria

- [x] A main-frame connection failure while offline shows "No internet connection" without
  WebView's error text (`pageFailedOffline` unit test, `offlinePageSaysNoInternetWithoutWebViewWords`).
- [x] A failure while online, or a non-connection error, keeps the old card (unit test).
- [x] The internet coming back runs the retry once after 1.5 s; starting online, or a network that
  drops again within 1.5 s, runs nothing (unit tests with virtual time).
- [x] The retry choice: failed subtitles reload, a stopped translation restarts, on-device fallback
  goes back to Google, a video without captions or a live stream is left alone (unit tests).
- [ ] Real phone: open the app in airplane mode, see the card, turn airplane mode off, page reloads.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `testDebugUnitTest --tests "*InternetConnectionTest"` passes | Cloud container |
| Android lint/build | `formatCheck complexityCheck lintDebug` pass | Cloud container |
| Managed-device/emulator | `SubtitleUiTest` (offline card, screenshot `page-offline-card`) | PR CI |
| Physical-device/manual | Airplane mode on/off with the PR preview | Owner's phone |

## Risks / edge cases

- Networks that never pass Android's internet check (some captive portals) are treated as offline:
  they get the friendly card but no automatic reload; Reload still works.
- WebView's error code for `ERR_INTERNET_DISCONNECTED` can be `ERROR_UNKNOWN`, so unknown errors
  count as connection failures, but only while the phone is offline.

## Release intent

`release:patch` (changes the APK). Ships in the next release the owner decides on.

## Implementation result

As planned. `retryCaptions()`'s translation branch moved into `restartTranslation()` so the
automatic retry can share it.

## Validation result

- Passed (cloud container): `InternetConnectionTest` (12 tests), `formatCheck`, `complexityCheck`,
  `lintDebug`, `compileDebugAndroidTestKotlin`.
- Device tests and the full unit suite: PR CI.
- Not run: real phone and live YouTube (no device in the cloud).
