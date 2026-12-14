# Keep WebView's error document out of the offline screen

## Status

Implemented for a contributor fix to [offline recovery](2026-12-08-offline-notice-and-auto-recover.md).

## Problem and goal

On an API 35 cold start with DNS unavailable, the dark app showed a white WebView error document,
a broken Android icon and a raw network code behind the localized message. The existing test put
the notice over an empty box. A learner should see one explanation and one way to retry.

## Plan and constraints

Cover the browser bounds with a themed, scrollable offline surface. Keep the existing strings,
manual Reload callback, single WebView, connectivity listener and other error paths. Keep the
failed document out of accessibility navigation while covered. No permanent banner or new setting.

## Acceptance and validation plan

- [x] Put a contrasting page behind the notice in SubtitleUiTest. Verify coverage and Reload.
- [x] Check dark and Light, a short viewport, a real offline launch and retry on the emulator.
- [x] Run InternetConnectionTest, formatCheck, complexityCheck, lintDebug and both debug builds.
- [x] Check the unaffected online error action. Record remaining device and network gaps.

## Release intent

`release:patch` in the next owner-selected release. No version change.

## Implementation and validation

A full-size themed Surface shields the failed document. The underlying view leaves the
accessibility tree until the cover goes away. Recording the first iteration showed the old
document again during recovery. A progress indicator now covers the interval until page
commit or finish. The original connection classification and retry timing are unchanged.

- On the API 35 emulator, the added background pixel check failed on main and passed here.
  All 14 selected tests passed (two error cases, BrowseWebViewLifecycleTest and
  NavigationRecoveryUiTest). The UI Automator dump did not expose the network code.
- Launched with Wi-Fi and data disabled, tried Reload, and restored networking. Observed
  recovery to YouTube and checked the transition on video. Checked dark and Light, including
  landscape at 1.5 font scale. No physical device or TalkBack audio test.
- Windows, JDK 21. Both debug builds, formatCheck, complexityCheck and lintDebug passed
  (188 warnings, 6 hints). testDebugUnitTest passed, 1,973 passed and one optional exam
  skipped. Restored upstream LF bytes for checksum fixtures and escaped the local SDK path.
  No tracked build changes.
