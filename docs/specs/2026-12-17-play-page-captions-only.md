# Play build reads only the captions YouTube's own player loads (2026-12-17)

## Status

Implemented (owner request 2026-12-17: "Yes, make the PR", after a Play review risk check found this the most likely rejection reason). PR CI builds and checks the Play bundle; the owner tests the preview APK and the Play test bundle before merging.

## Context & goals

- Problem / trigger: a read-only check of Google Play's rules before the production application (about 2026-12-23) found one likely rejection risk. The Play build still (1) makes YouTube's proof-of-origin token in the page (BotGuard's `att/get` challenge, `GenerateIT`, Settings → Load captions with a page token, Automatic by default), (2) downloads captions with the app's own requests to the watch page and YouTube's private Innertube player endpoint (`youtubei/v1/player`, with client names YouTube's own apps use), and (3) asks YouTube's private Innertube search endpoint (`youtubei/v1/search`) for TV home and the assistant's Find YouTube videos. Google Play's policies on unauthorized use of a third party's service and on getting around a service's protections cover all three.
- Goals: the Play build reads captions only the way the Chrome extension does, from what YouTube's own player and page already show, and makes no YouTube token and no request to YouTube's private endpoints. A CI check keeps that code out of the Play bundle.
- Non-goals: any change to the GitHub build; removing the page's other steps (the player's own caption downloads, the transcript panel, the page's same-origin request for the track address the page lists); removing stored preferences (backups stay importable both ways).

## User-visible behavior & invariants

- GitHub build (`debug`, `release`, `benchmark`): no change.
- Google Play build (`play`):
  - Captions come only from the YouTube page: the track address the page's player lists (same-origin, with the page's cookies), the captions the player itself downloads (the app switches the player's captions on for a few seconds, as before), and YouTube's transcript panel. There is no app-side download to race against the page, and no page token.
  - When the page gives nothing, a video whose player lists no caption track shows the no-captions card as before; anything else keeps live subtitles, and the page keeps watching for a late full transcript as before.
  - Settings → Captions & translation → Load captions with a page token is gone (and from settings search and the assistant).
  - AI assistant: Find YouTube videos (`find_youtube_videos`) and its switch are gone. The assistant can still open YouTube's search page for the user (`search_youtube`).
  - TV home: a search opens YouTube's own results page (`m.youtube.com/results`, with YouTube's own subtitles filter when "Subtitles only" is on) instead of the in-app grid.
- Invariants: [captions.md](../project/areas/captions.md), [PlayBuild.kt](../../app/src/main/java/com/kienhoang/dualsubreplay/data/PlayBuild.kt), the Play build rules in [AGENTS.md](../../AGENTS.md) and [owner-preferences.md](../agents/owner-preferences.md). `webPageTranscriptScript` keeps its one `fetch(`.

## Plan

1. Move the app's own caption download (`YouTubeCaptionProvider`, its player clients and watch-page parsing) to `src/github/java/.../data/YouTubeCaptionDownload.kt`; the track choice and address checks stay in `YouTubeCaptionProvider.kt`. `youTubeCaptionDownload()` is null in the Play stub, and `PageFirstCaptionProvider` without a download asks only the page and throws from `PageTranscriptSource.problem` (`pageOnlyFailure`).
2. Move `ui/PageTokenScript.kt` to `src/github/java`, with the page script's token step (`state.withToken`, `state.addToken`) as `PAGE_TOKEN_TRANSCRIPT_FUNCTIONS`; the Play stub's `state.withToken` only goes on to the next step. `PageTranscriptSource` never asks for a token when `pageTokensInBuild()` is false; the setting is hidden in Play.
3. Move YouTube's search request (`YOUTUBE_SEARCH_URL`, `youTubeSearchRequestBody`, `YouTubeVideoSearch`) to `src/github/java/.../data/YouTubeSearchRequests.kt`; the reply parser stays in `YouTubeVideoSearch.kt`. With `youTubeVideoSearchInBuild()` false the assistant leaves out `find_youtube_videos` and its setting, and TV home opens `youTubeResultsPageUrl`.
4. `tools/check_play_bundle.py`: fail when the Play DEX holds `youtubei/v1/player`, `INNERTUBE_API_KEY`, `youtubei/v1/search`, the token script's key, `att/get`, `GenerateIT`, BotGuard's interpreter check or request key, or the `pot` parameter, or when the R8 mapping holds `YouTubeCaptionProvider`, `YouTubePlayerClient` or `CaptionLookupTimeoutException`.
5. `.github/secret_scanning.yml`: the two files with YouTube's public web keys moved, so their paths there move too (not a workflow file).
6. Rule in [owner-preferences.md](../agents/owner-preferences.md) and AGENTS.md; update captions.md and PlayBuild.kt.

## Acceptance criteria

- [x] The Play bundle has no YouTube token code and no `youtubei/v1/player` or `youtubei/v1/search` request (`check_play_bundle.py`, run by the `build-play-bundle` CI job).
- [x] Play: captions still come from the page; no tracks → no-captions card; other failures → live subtitles (`PageTranscriptSourceTest`).
- [x] Play: page token, Find YouTube videos and their settings are gone; TV search opens YouTube's results page (`PlayBuildTest`).
- [x] GitHub build unchanged; existing page, token and download tests still pass (unit tests compile the GitHub build).

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit / tool tests | `./gradlew testDebugUnitTest`; `python3 -m unittest discover -s tools/tests -p 'test_*.py'` | PR CI / local |
| Play bundle | `./gradlew bundlePlay` then `tools/check_play_bundle.py` with the mapping: passes | PR CI (`build-play-bundle`) |
| Manual / live YouTube | Play test build on a phone: a video with creator captions, one with only auto-generated captions, one without captions, a music video; TV home search on a TV | Owner's phone / TV |

## Release intent

`release:patch` — changes the Play APK (and moves code in the GitHub APK without changing behavior).

## Results (fill after implementation)

- Implementation & deviations: as planned. The page's own same-origin request for the track address its player lists stays in the Play build (it is how the page reads what YouTube shows, like the extension re-asking the player's address); flagged for the owner in the PR.
- Validation: tool tests pass locally; Gradle builds, unit tests and the Play bundle check run in PR CI (no Android SDK in the agent's environment). Not tested on a phone or TV yet.
