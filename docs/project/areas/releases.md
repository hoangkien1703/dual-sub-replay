# Releases and Google Play build

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Invariants

- Google Play build (owner picks 2026-11-21, [spec](../../specs/2026-11-21-google-play-build.md); code stripping 2026-12-06, [spec](../../specs/2026-12-06-play-strip-forbidden-code.md)): the `play` build type (`./gradlew bundlePlay`, an App Bundle with the same version as the GitHub release and its own package `com.kienhoang.dualsubreplay.play`, owner pick 2026-12-01, so both install side by side) sets `BuildConfig.PLAY_STORE`, read as `IS_PLAY_BUILD` in `data/PlayBuild.kt`. It leaves out what Play's rules forbid: ad and sponsor skipping, screen-off playback with its media service, checking for and installing its own updates (Check for updates opens the Play Store page) and the Bilibili beta. GitHub-only implementations live in `app/src/github/java` (added to `debug`, `release`, and `benchmark` build types) while `app/src/play/java` provides minimal no-op stubs so none of that code compiles into the Play bundle; `src/play/AndroidManifest.xml` removes their permissions and components, `tools/check_play_manifest.py` checks the merged manifest, and `tools/check_play_bundle.py` checks the Play bundle's DEX string tables and R8 mapping in CI. Gate a new feature of that kind through a small function with a `playStore` parameter next to its code, keep Play-forbidden implementations in `src/github/java`, and test both builds. Every AI assistant answer has Report (both builds), which opens an email to the report inbox; never add a server for it.
- Preserve release/signing continuity and preview package isolation. Normal feature branches do
  not change Gradle version constants or release reservations. See [releasing](../../releasing.md).
