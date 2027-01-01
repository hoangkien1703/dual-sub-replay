package com.kienhoang.dualsubreplay.data

import com.kienhoang.dualsubreplay.BuildConfig

/**
 * The Google Play build (owner picks 2026-11-21, docs/specs/2026-11-21-google-play-build.md): the same
 * app as the GitHub release, built as the `play` build type with its own package, [PLAY_APPLICATION_ID]
 * (owner pick 2026-12-01), so a person can keep both installed. Google Play's rules forbid some of what
 * the GitHub build does, so the Play build leaves it out:
 *
 * - web translation and speech, AI requests, synced lyrics lookup and caption URL retries (Play review candidate),
 * - ad and sponsor skipping (Settings → Ads & sponsors),
 * - playing a video with the screen off or the app in the background, with its media notification,
 * - checking for, downloading and installing its own updates (Play updates the app),
 * - the Bilibili beta sites,
 * - live AI captions from a live stream's sound (docs/specs/2026-12-11-live-ai-captions-from-page-sound.md),
 * - YouTube's proof-of-origin token, the app's own caption download (watch page and Innertube player) and
 *   YouTube's Innertube search: the Play build uses player-loaded captions and the transcript panel
 *   (docs/specs/2026-12-17-play-page-captions-only.md),
 * - Explore's files from the phone, website browser and mods: Explore has its YouTube videos only
 *   (docs/specs/2026-12-31-explore-shelves-in-play-build.md),
 * - Mozilla's offline translation engine and its six languages, until the library is rebuilt from source
 *   (docs/specs/2027-01-01-play-without-mozilla-engine.md).
 *
 * Each part of the app asks the small function next to its own code, with this value as the default,
 * so unit tests can check both builds. GitHub-only implementations live in `src/github/java` (compiled
 * into `debug`, `release`, and `benchmark` only) while `src/play/java` provides no-op stubs so Play-forbidden
 * code and strings are not compiled into the Play bundle (`tools/check_play_bundle.py`), and
 * `src/play/AndroidManifest.xml` removes the permissions and components (`tools/check_play_manifest.py`).
 */
internal const val IS_PLAY_BUILD: Boolean = BuildConfig.PLAY_STORE

/** The Play build's package: the GitHub one plus `.play`, so the two install side by side with their own data. */
internal const val PLAY_APPLICATION_ID = "$OFFICIAL_APPLICATION_ID.play"

/** The app's Play Store page: Check for updates opens it in the Play build. */
internal const val PLAY_STORE_PAGE_URL = "https://play.google.com/store/apps/details?id=$PLAY_APPLICATION_ID"
