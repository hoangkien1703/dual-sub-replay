# Technical context

This is the top-level index of stack configuration, architectural areas, and delivery
boundaries. [AGENTS.md](../../AGENTS.md) holds operational commands and contributor
rules. Read this index and **only the area file(s) under `areas/`** that your change
touches. Follow source/build files if a version snapshot here drifts, and update the
matching area file in the same PR when a change moves a boundary or invariant.

## Stack and authoritative configuration

| Area | Current context | Source of truth |
| --- | --- | --- |
| Android application | `:app`, `com.kienhoang.dualsubreplay`; min SDK 26, compile SDK 37.2, target SDK 36 | [App build](../../app/build.gradle.kts) |
| Language/build | Kotlin and AGP (versions in the root build, raised monthly by Dependabot), JDK 17; committed Gradle wrapper | [Root build](../../build.gradle.kts), [wrapper](../../gradle/wrapper/gradle-wrapper.properties), [CI](../../.github/workflows/android.yml) |
| UI | Jetpack Compose / Material 3; Compose BOM (version in the app build) | [App dependencies](../../app/build.gradle.kts) |
| Translation/network | ML Kit Translate 17.0.3, OkHttp, Kotlin coroutines | [App dependencies](../../app/build.gradle.kts) |
| Japanese words | Kuromoji 0.9.0 (Apache-2.0, pure Java); its 13 MB IPADIC dictionary downloads on first Japanese use | [App dependencies](../../app/build.gradle.kts), [spec](../specs/archive/2026-09-29-word-audio-jump-back-japanese-words.md) |
| English words | Data files only, extracted at build time into `assets/learner-data/`: Apache OpenNLP's UD English part-of-speech model (Apache-2.0) and WordNet 3.1's word and irregular-form lists (WordNet licence), plus the committed CEFR-J word levels (`app/src/main/learner-data/`, free with citation); no library code | [App dependencies](../../app/build.gradle.kts), [spec](../specs/archive/2026-10-18-english-learner-help.md) |
| Spanish words | Data files only: Apache OpenNLP's UD Spanish GSD part-of-speech model (Apache-2.0, extracted at build time) and verb and word lists made from Wiktionary and FrequencyWords by `tools/spanish/build_spanish_data.py` (CC BY-SA 4.0, committed in `app/src/main/learner-data/`); no library code | [App dependencies](../../app/build.gradle.kts), [spec](../specs/archive/2026-11-13-spanish-learner-help.md) |
| Chinese words | Data files only, extracted at build time into `assets/learner-data/`: jieba's word list (MIT) and HanLP's pinyin and traditional-to-simplified tables (Apache-2.0); no library code | [App dependencies](../../app/build.gradle.kts), [spec](../specs/archive/2026-10-18-chinese-learner-help.md) |
| Media controls | `androidx.media` 1.7.1 media session and notification (no player library) | [App dependencies](../../app/build.gradle.kts) |
| Tests | JUnit4 4.13.2; Compose/Android instrumentation, API 36 AOSP x86_64 managed Pixel 2 | [App test configuration](../../app/build.gradle.kts) |
| Performance | Separate test-only `:benchmark` module, Macrobenchmark and app Baseline Profile | [Benchmark build](../../benchmark/build.gradle.kts), [methodology](../quality-and-performance.md) |
| Browser extension | Chrome extension in `browser-extension/` (Manifest V3, plain JavaScript); see [its technical context](browser-extension.md) | [manifest](../../browser-extension/manifest.json) |
| Website | Static landing site in `site/` (13-language home pages generated from `tools/site_i18n/` via `tools/build_site.py`, plus English/Vietnamese guides), published to GitHub Pages from `main`; offline checks in `tools/tests/test_site.py` | [Pages workflow](../../.github/workflows/pages.yml), [discoverability](../promotion/discoverability.md) |

## Architecture invariants

Tests enforce most of these. [AGENTS.md](../../AGENTS.md#architecture-invariants) keeps one
line per area with the rules that must never break; each area file below holds its
component boundaries and current invariants. Specs in [docs/specs](../specs/README.md)
are dated records of each change, so an older spec can be superseded by a later one:
these area files and the code describe the app as it is now. Update the matching area
file in the same PR when a change moves one of these rules.

Paths inside the area files are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../app/src/main/java/com/kienhoang/dualsubreplay).

### Player and YouTube page

See [areas/player.md](areas/player.md) — `SingleYouTubePage`, `DualSubApp`, `AppViewModel`, `YouTubeWebScripts`, `WebVideoPlaybackService`, tabs, resume, navigation/origin checks.

### Captions

See [areas/captions.md](areas/captions.md) — `CaptionProvider`, `PageFirstCaptionProvider`, `PageTokenScript`, `PageTranscriptRequestScript`, `SubtitleMerger`, `SubtitleStore`, `WholeTranscript`, auto-caption word times, live streams.

### Translation

See [areas/translation.md](areas/translation.md) — `GoogleWebTranslator`, `OnDeviceTranslator`, `AiSubtitleTranslator`, YouTube fallback, quick switch, online-only languages, Chinese Simplified/Traditional.

### AI features

See [areas/ai.md](areas/ai.md) — `assistant/`, `AiChatClient`, `AiKeyStore`, `AiActions`, full access, web search/screen, AI subtitles, translate-again, meaning-in-context.

### Interface languages

See [areas/interface-languages.md](areas/interface-languages.md) — `AppLanguage`, `locales_config.xml`, `res/values*/strings_<area>.xml`.

### Learner languages

See [areas/learner-languages.md](areas/learner-languages.md) — Japanese, Chinese, English, Spanish and German tokenizers, grammar catalogues, English IPA, kanji/hanzi details and stories.

### Study tools and Anki

See [areas/study-tools-and-anki.md](areas/study-tools-and-anki.md) — play modes, dictation, listening practice, known words, word card & tap bar, AnkiDroid/AnkiConnect, card sound & pictures, Practice, sleep timer, Bilibili beta, blur box.

### App updates, remote switches and problem reports

See [areas/updates-and-reports.md](areas/updates-and-reports.md) — `AppUpdater`, `update-info.json`, patches, security update dialog, star/milestone cards, remote switches, problem log.

### Ads and sponsors

See [areas/ads-and-sponsors.md](areas/ads-and-sponsors.md) — `WEB_AD_SKIP_SCRIPT`, SponsorBlock (`SponsorSegments`).

### Settings backup and sharing

See [areas/settings-and-first-launch.md#settings-backup-and-sharing](areas/settings-and-first-launch.md#settings-backup-and-sharing) — `SETTING_SPECS`, `BackupSharingTest`.

### First launch

See [areas/settings-and-first-launch.md#first-launch](areas/settings-and-first-launch.md#first-launch) — `LanguageSetupScreen` → `GuideScreen` migration and data preservation.

### Releases

See [areas/releases.md](areas/releases.md) — Google Play build (`IS_PLAY_BUILD`, `src/github` vs `src/play`, manifest/DEX checks) and signing continuity.

## Validation and delivery boundaries

Plain JUnit4 tests exercise small `internal` functions without Robolectric or mocking
libraries. Android framework calls return defaults in local unit tests, so these
cannot establish actual Android/WebView behavior. Compose instrumentation and WebView
fixtures run offline; they do not establish live YouTube or physical-device behavior.
Choose evidence appropriate to the change in its [spec](../specs/README.md).

[Android CI](../../.github/workflows/android.yml) runs formatting/complexity checks,
unit tests, lint, APK builds, optimized-build checks, and managed-device tests.
[PR previews](../../.github/workflows/pr-preview-auto.yml) publish the APK of a PR whose build job
passed (device tests may still be running), including fork PRs, and clean up closed-PR previews.
[UI screenshots](../../.github/workflows/ui-screenshots.yml) compares a PR's device-test screenshots
with main's last green run and posts the ones that changed as a before/after comment (own-branch PRs only;
[spec](../specs/2026-12-11-ui-screenshots-on-prs.md)).
CodeQL runs as GitHub's default setup (no workflow file in the repo). Its Kotlin scan builds every
app variant in one Kotlin daemon, so `kotlin.daemon.jvmargs` in `gradle.properties` keeps a heap above
Gradle's own; lower it only if that scan still passes.

Merges publish nothing. When the owner decides to release, [release-on-main.yml](../../.github/workflows/release-on-main.yml)
and [automatic_release.py](../../tools/automatic_release.py) verify final-head PR CI of every
PR merged since the last release, reserve monotonic versions, and build `main` via a release-only
commit; [next-release-notes.yml](../../.github/workflows/next-release-notes.yml) keeps a draft list of
what is waiting. Production signature/package/version checks, APK/checksum publication, serialized
reservations and retries are existing safeguards. See
[release operation and recovery](../releasing.md#official-releases-only-when-we-decide)
and [PR preparation](../agents/pr-and-testing-guide.md#preparing-prs-for-owner-merge); specs do not control automation.
