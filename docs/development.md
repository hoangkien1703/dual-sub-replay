# For developers

How to build DualSub Replay, how it is put together, and how CI, releases and the website work. Back to the
[README](../README.md). Before opening a pull request, read [CONTRIBUTING.md](../CONTRIBUTING.md) and
[AGENTS.md](../AGENTS.md).

## Build

Requirements: Android Studio compatible with Android Gradle Plugin 9.3, JDK 17, Android SDK 36, and an API 36 AOSP x86_64 system image for managed-device tests. The Gradle 9.5 wrapper is committed, so a separate Gradle installation is not required.

```bash
bash ./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
bash ./gradlew pixel2Api36DebugAndroidTest
```

On Windows, use `.\gradlew.bat` instead. The managed-device suite runs on a Pixel 2 profile with offline WebView fixtures, so it never calls the live YouTube site; on headless hosts also pass `-Pandroid.testoptions.manageddevices.emulator.gpu=swiftshader_indirect`.

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Release builds need the four `ANDROID_RELEASE_*` signing variables and `-PrequireReleaseSigning=true`; never commit signing material.

## Architecture

- `SingleYouTubePage` owns the app's only WebView and keeps normal YouTube navigation and playback intact. A small JavaScript polling bridge reads the page video's time and seeks that same video for replay.
- `YouTubeUrlParser` normalizes shared links; `YouTubeCaptionProvider` discovers and downloads timed captions; `SubtitleMerger` turns short cues into replayable sentences.
- `OnDeviceTranslator` translates with Google ML Kit when Google Translate (online) is off or fails.
- `AppViewModel` tracks the active video, caption loading, translation, and the current line; `DualSubApp` places the subtitle panel below the video in portrait or beside it in landscape.

See the [technical context](project/tech-stack.md) for the invariants that tests enforce.

## CI, releases, and the website

Pull requests run formatting, complexity, unit, lint, build, and managed-device checks, and publish a numbered test APK to the rolling preview release. Merged changes wait on `main` until the owner decides to publish an official release, which ships everything merged since the last one. See [Continuous integration and releases](releasing.md) for versioning, release labels, and recovery.

The landing page in `site/` (English and Vietnamese) deploys to GitHub Pages when `site/` or `docs/images/` changes on `main`. The demo video, README GIF, poster and social card are rendered from code in [tools/promo-video](../tools/promo-video/README.md).

## More

- [Project mission](project/mission.md), [technical context](project/tech-stack.md) and the
  [lightweight spec workflow](specs/README.md), shared by humans and coding agents.
- [Roadmap](../ROADMAP.md), [quality and performance checks](quality-and-performance.md), and the
  [browser extension](project/browser-extension.md).
