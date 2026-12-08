# Crash safety: safe start, quick off switch, release-build check

## Status

Implemented in PR #346 with "Text on the video". Owner OK 2026-12-08 ("yes do what you recommend") after the
preview crashed on the owner's phone when "Text on the video" was picked.

## Context / problem

The PR #346 preview (build1110) closed the app as soon as "Text on the video" was picked. R8 full mode had removed
the no-argument constructors of ML Kit text recognition's `TextRegistrar` and `VisionCommonRegistrar`, which ML Kit
creates by name from the manifest. Debug builds and every test run unshrunk, so nothing caught it before the phone.
The owner asked how to stop a crash loop (the app reopens the last tab's page) and how to prevent this kind of bug.

## Goals

- A page that crashes the app can't crash it again on every start.
- A feature that crashes on users' phones can be turned off within about an hour, without a release.
- CI fails when the shrunk release build loses a constructor a library creates by name.
- An optional feature's failure shows that it can't run; it never closes the app.

## Non-goals

- No crash SDK, upload or server (crash reports stay person-sent).
- No catch-all handler that hides crashes everywhere.
- No safe start after a freeze or native crash (only crashes the app's own catcher sees).

## Behavior

- **Safe start:** the crash catcher leaves a `safe-start` mark in the crash-report folder. The next start reads it
  once (`CrashReports.takeSafeStart()`) and opens the open tab on YouTube's home page instead of its last page. Other
  tabs keep their pages. The crash card still offers Send report.
- **Remote switches** are read when the app opens, at most once an hour (was once a day), still only while Settings →
  App updates → Tell me about new versions is on. New switch `read_text_on_video: off` stops offering "Read the text
  on the video" and "Text on the video", and stops a reading in progress (its captions load again).
- **CI:** `tools/check_reflection_keeps.py` reads the merged release manifest's `ComponentRegistrar` entries and the
  release APK's dex (`dexdump`) and fails when one lost its no-argument constructor. It runs in `verify-build` after
  the release APK is built (about a second). `app/proguard-rules.pro` keeps every `ComponentRegistrar` constructor.
- **Contained:** the text reader catches `RuntimeException` and `LinkageError` and shows the unavailable status.

## Acceptance criteria

- [x] The check fails on the build1110 preview APK (`VisionCommonRegistrar`, `TextRegistrar` MISSING) and passes on a
  local release build with the new keep rule (all four registrars ok).
- [x] Unit tests: `BrowserTabsTest` (after a crash the open tab starts on home, other tabs stay),
  `AppUpdatesTest` (hourly switch check), `RemoteSwitchesTest` (`read_text_on_video`), `ScreenTextPresentationTest`
  (switch hides the offer), `tools/tests/test_check_reflection_keeps.py`.
- [x] Owner phone test (build1113): picking "Text on the video" no longer closes the app.

## Release intent

Patch (APK change), with PR #346.
