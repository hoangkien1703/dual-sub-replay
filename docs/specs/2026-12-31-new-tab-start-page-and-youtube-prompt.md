# New tab Start page, default setting, and YouTube-in-web-browser prompt

## Status

Implemented (owner approved Option A layout 1, YouTube-in-web-browser prompt bar, and `New tab opens` setting with long-press quick menu on 2026-12-31).

## Context & goals

- **Problem / trigger:** In the GitHub build, Linami's general web browser (`WebBrowserScreen`, for reading light novels/articles and watching non-YouTube web videos) is only discoverable inside **Menu → Explore → Files & web**, and tapping **+ New tab** always opens YouTube directly. In addition, learners who reach a YouTube link inside **Browse the web** (for example from Google Search) miss the full main YouTube dual-subtitle panel and study controls.
- **Goals:**
  1. Keep first-launch onboarding opening YouTube directly (zero extra friction after welcome pages).
  2. In the GitHub build, make **+ New tab** (and the all-tabs-closed state) open a clean **Start page** by default, with two clear cards (**YouTube** and **Browse the web**), a compact search/URL bar, and saved web bookmarks (`ExplorePlaces`), plus enabled Beta sites (Bilibili) when turned on.
  3. Add a **Settings → Video → YouTube tabs → New tab opens** choice (`Start page`, `YouTube`, `Browse the web`) in the GitHub build, searchable in Settings and changeable by the AI assistant, plus a **long-press on + New tab** quick menu to open any of the three on demand.
  4. In **Browse the web** (`WebBrowserScreen`), show a slim dismissible inline bar below the toolbar whenever the user visits a main YouTube page (`youtube.com`, `m.youtube.com`, `www.youtube.com`, `youtu.be`), offering **Open** to switch that exact URL (with playback timestamp carried over when `>= 5 s`) into main YouTube, cleaning up the web tab when it has no back history (`!canGoBack`), and staying hidden for the rest of that YouTube visit after tapping **✕**.
- **Non-goals:**
  - Never add the Start page, web browser, `New tab opens` setting, or YouTube-in-browser prompt to the Google Play build (`WEB_BROWSER_BUILT = false`, `tools/check_play_bundle.py`).
  - Do not auto-redirect YouTube links out of Browse the web without the user tapping **Open**.
  - Do not add a second drawer row for "New web tab" or an "Always open this" checkbox on the Start page.

## User-visible behavior & invariants

- **First launch:** Unchanged — finishes welcome/guide straight onto YouTube's home page.
- **New tab (GitHub build):**
  - Default (`New tab opens = Start page`): tapping **+ New tab** opens a `startPage` tab (or keeps the active one if already on Start page) showing:
    - Compact search/URL field (`Modifier.arrowsLeave()`): submitting a YouTube URL opens main YouTube; any other URL or search query opens in Browse the web.
    - Two large cards: **YouTube** (*Watch videos with dual subtitles*) and **Browse the web** (*Read light novels, articles & web videos*, opens Google).
    - Enabled Beta sites (e.g. Bilibili) when turned on.
    - **Bookmarks** section (from `ExplorePlaces`) when saved bookmarks exist, with site logo, 1-tap open, and remove button.
  - Choosing YouTube, Browse the web, a bookmark, or submitting a search replaces the active `startPage` tab in-place (or opens a new tab when every tab was closed).
  - Setting `New tab opens` to **YouTube** or **Browse the web** makes tapping **+ New tab** open that target directly.
  - Long-pressing **+ New tab** opens a dropdown menu (*Start page*, *YouTube*, *Browse the web*, plus enabled Beta sites).
- **YouTube in Browse the web (GitHub build):**
  - Visiting a main YouTube host (`youtube.com`, `m.youtube.com`, `www.youtube.com`, `youtu.be`) shows a slim inline bar below `WebBrowserToolbar` (hidden in fullscreen, never floating over the video): *"Use main YouTube for full dual subtitles"* · **Open** · **✕**.
  - Tapping **Open** pauses the web video, builds the canonical YouTube URL (preserving playback time via `watchUrlAt` when `>= 5 s`), and switches to main YouTube: replaces the current web tab in-place if `!canGoBack`, or keeps the web tab and opens/reuses a YouTube tab via `readyForVideoPage` if `canGoBack`.
  - Tapping **✕** hides the bar for the remainder of that YouTube visit in that tab; leaving YouTube for another site resets dismissal.
- **Google Play build invariant:** `WEB_BROWSER_BUILT = false`. `NewTabStartPage` is a stub in `app/src/play/java`, `EmptyTabsPage` keeps the existing Play-only layout, `NEW_TAB_DEFAULT` is excluded from `SETTINGS_NOT_IN_PLAY_BUILD` and `AI_SETTINGS_NOT_IN_PLAY_BUILD`, and saved `startPage` tabs are dropped by `decodeBrowserTabs(..., webBrowserBuilt = false)`.
- **Permanent docs updated in the same PR:** `docs/agents/ui-rules.md` (new UI rules agreed 2026-12-31) and `app/src/main/assets/ai/assistant-guide.md`.

## Plan

1. Add `NewTabDefault` (`START_PAGE`, `YOUTUBE`, `WEB_BROWSER`), `NEW_TAB_DEFAULT_PREFERENCE`, `storedNewTabDefault`, `rememberNewTabDefault`, and the Settings choice UI in `YouTubeTabAccounts.kt`; register in `YOUTUBE_TABS_SETTING_KEYS`, `SETTING_SPECS`, `SearchableSetting`, `SettingsSummaries`, `AiActions`, and `AiAssistantActions`.
2. Extend `BrowserTab` (`startPage: Boolean = false`), `BrowserTabKind.START_PAGE`, `encodeBrowserTabs` / `decodeBrowserTabs`, `BrowserTabController` (open start page, resolve start page in-place, `openFromWebBrowserInYouTube`), and `BrowserTabActions`.
3. Add `NewTabStartPage` in `app/src/github/java/.../ui/NewTabStartPage.kt` and a Play stub in `app/src/play/java/.../ui/NewTabStartPage.kt`; wire into `DualSubApp.kt` (`NonYouTubeTabPane`) and `YouTubeTabsUi.kt` (`NewTabRows` tap default + long-press quick menu, `EmptyTabsPage`, `browserTabName`, `TabPicture`).
4. Add pure helpers (`mainYouTubeRedirectUrl`, `isMainYouTubePromptUrl`) and the inline prompt bar in `app/src/github/java/.../ui/WebBrowserScreen.kt`, wired to `AppViewModel.openFromWebBrowserInYouTube`.
5. Add all new strings across all 9 interface languages (`values`, `values-az`, `values-es`, `values-in`, `values-ja`, `values-ko`, `values-pt-rBR`, `values-vi`, `values-zh-rCN`).
6. Add unit tests (`BrowserTabsTest`, `WebBrowserUrlTest`, `SettingsSearchTest`, `SubtitleHighlightTest`, etc.) and instrumented Compose UI tests with `saveUiEvidence` (Light & Dark themes for Start page and YouTube-in-browser bar).
7. Update `docs/agents/ui-rules.md`, `app/src/main/assets/ai/assistant-guide.md`, and run formatting, unit tests, lint, Play bundle check, and PR CI checks.

## Acceptance criteria

- [ ] First launch after onboarding still opens YouTube directly.
- [ ] In GitHub build, tapping **+ New tab** opens the Start page by default (with search/URL bar, YouTube card, Browse the web card, saved bookmarks, and enabled Beta sites), and picking an option replaces the Start tab in-place.
- [ ] **Settings → Video → YouTube tabs → New tab opens** switches **+ New tab** between `Start page`, `YouTube`, and `Browse the web`, appears in Settings search, resets with Reset all settings, exports/imports in `SETTING_SPECS`, and can be changed by the AI assistant.
- [ ] Long-pressing **+ New tab** opens a quick menu for Start page, YouTube, Browse the web, and enabled Beta sites.
- [ ] Opening a YouTube URL in Browse the web shows the slim inline prompt bar below the toolbar; **Open** pauses the web video, carries over playback time (`>= 5 s`), and switches to main YouTube (replacing the web tab when `!canGoBack`, keeping it when `canGoBack`); **✕** hides it until the user leaves YouTube and returns.
- [ ] Google Play build compiles cleanly with no Start page UI, no `New tab opens` setting, and passes `tools/check_play_bundle.py`.
- [ ] All strings translated across all 9 UI languages; unit tests and instrumented UI tests (including Light & Dark `saveUiEvidence` screenshots) pass.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Targeted unit tests | `./gradlew testDebugUnitTest --tests "com.kienhoang.dualsubreplay.ui.BrowserTabsTest" --tests "com.kienhoang.dualsubreplay.ui.WebBrowserUrlTest" --tests "com.kienhoang.dualsubreplay.ui.SettingsSearchTest" --tests "com.kienhoang.dualsubreplay.ui.SubtitleHighlightTest" --tests "com.kienhoang.dualsubreplay.data.SettingsTransferTest" --tests "com.kienhoang.dualsubreplay.assistant.AiActionsTest"` | Local VM |
| Play flavor compile & bundle check | `./gradlew testPlayUnitTest` and PR CI `verify-build` (includes `check_play_bundle.py`) | Local VM + PR CI |
| Format, complexity, lint, full tests | PR CI `verify-build` and `managed-device-tests` + **UI screenshots** comment inspection (Light & Dark) | PR CI |
| Phone test | Owner installs `DualSub-Replay-PR<N>-build<run>-preview.apk` from `releases/tag/preview` | Physical phone |

## Release intent

`release:patch` (reaches APK, no label) — adds user-facing GitHub-build Start page, tab setting, and YouTube-in-web-browser prompt bar.

## Results (fill after implementation)

- **Implementation & deviations:**
  - Implemented GitHub-build `NewTabStartPage` (`app/src/github/java/.../NewTabStartPage.kt`, Play stub in `app/src/play/java/.../NewTabStartPage.kt`), `NewTabDefault` setting (`Settings → Video → YouTube tabs → New tab opens` + `SETTING_SPECS` + `SearchableSetting` + `SettingsSummaries` + `AiActions`/`AiAssistantActions`), long-press `+ New tab` quick menu, and inline `WebYouTubePromptBar` in `WebBrowserScreen.kt` (pauses web video, carries playback timestamp `>= 5 s`, replaces web tab when `!canGoBack` or keeps it when `canGoBack`, dismisses per YouTube visit).
  - Updated all 9 interface languages, `docs/agents/ui-rules.md`, and `app/src/main/assets/ai/assistant-guide.md`.
- **Validation (passed / failed / not run):**
  - Local: `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passed (302 OK, 8 skipped); `python3 tools/check_agent_docs.py` passed.
  - PR #643 CI: `formatCheck`, `complexityCheck`, `lint`, `build-play-bundle` (including `check_play_bundle.py`), `build-preview-release`, CodeQL, unit tests, and 8 managed-device shards — running on final head after aligning test assertions to `VideoKeys.watchUrl`'s canonical `www.youtube.com` URL; Light & Dark UI screenshots inspected (`start-page-dark`, `start-page-light`, `tabs-new-tab-quick-menu`, `web-youtube-prompt-dark`, `web-youtube-prompt-light`).
  - Physical phone / live YouTube: pending owner verification on the PR preview APK.

## Review fixes (Claude, 2027-01-01)

- "Open" follows YouTube's own page changes (`history.pushState`), so it opens the video on screen, not the page the tab first loaded.
- A link's start time and playlist are kept. Where the video is now wins over the link's start time.
- "Open" keeps the website tab's Google account. With all 10 tabs open it takes the website's place, never another tab's.
- "New tab with another account" uses the picked account in Browse the web too.
- A Start page tab never counts as the YouTube home page or as the TV layout's YouTube page.

## YouTube hero card sizing (owner pick Option B, 2027-01-01)

- **Goal:** Visually prioritize YouTube over Browse the web on the Start page without adding new strings or changing tap behavior.
- **Design:** YouTube becomes a centered, stacked hero card (`heightIn(min = 188.dp)`, ~2× its original height) with the theme's `primaryContainer` surface (`selectedRowBrush` sapphire corner in Deep Ocean), an accented `primary` border, a `56 dp` brand-filled icon tile (`onPrimary` icon tint), and `headlineSmall` title over its subtitle. **Browse the web** keeps its original horizontal `StartPageChoiceCard` height and calm `surfaceContainerLow` styling.
- **Acceptance criteria:**
  - [ ] `start_page_youtube` is roughly double the height of `start_page_web` (`youtubeBounds.height >= webBounds.height * 1.6f`) in `YouTubeTabsUiTest`.
  - [ ] Both `start-page-dark` and `start-page-light` screenshots show crisp contrast, balanced spacing, and visible Bookmarks.
  - [ ] Play build stays untouched (`WEB_BROWSER_BUILT = false`, `tools/check_play_bundle.py` green).
