# Website logos for Explore web tabs

## Status

Implemented

## Context & goals

- Problem / trigger: In the side menu's **Tabs** list (and **Explore → Files & web → Continue**), every website opened with Explore's web browser showed the same generic globe icon in the thumbnail slot, making multiple open web tabs hard to tell apart. Owner pick (2026-12-30): show each website's logo centered in the `64 × 36 dp` tab box and in **Explore → Files & web → Continue**, captured directly from WebView.
- Goals:
  - Capture the website's own favicon directly from Explore's WebView (`WebChromeClient.onReceivedIcon`) with zero third-party favicon API calls.
  - Show the logo centered inside the `64 × 36 dp` tab preview slot in the side menu's **Tabs** list and beside open web tabs in **Explore → Files & web → Continue**, falling back to the globe icon when no logo is available yet.
  - Keep logos legible in both dark and light themes (subtle contrast backing only for transparent dark logos on dark themes or transparent white logos on light themes) without stretching or cropping square icons.
  - Keep logos across tab switches, background memory trims, and app restarts via a small per-host PNG cache in `noBackupFilesDir`, pruned to only hosts currently open in web tabs so closed browsing history is not retained on disk.
- Non-goals:
  - Fetching favicons through external proxy services (such as Google's `s2/favicons` endpoint).
  - Fetching arbitrary `og:image` page previews over OkHttp.
  - Changing YouTube video thumbnails, YouTube home/search icons, or Explore starred bookmarks.

## User-visible behavior & invariants

- Before: Every Explore web browser tab displayed the generic globe icon (`Icons.Default.Public`) in the side menu's **Tabs** list and in **Explore → Files & web → Continue**.
- After: Once Explore's WebView receives a site's icon, that site's logo renders cleanly centered inside the `64 × 36 dp` pill in **Tabs** (with rounded corners, never stretched) and beside the tab in **Explore → Files & web → Continue**. Navigating a tab to another host drops the previous host's logo immediately; closing a tab prunes any cached disk icon no longer used by an open web tab.
- Invariants:
  - **Own logo only**: the bitmap `onPageStarted` passes is WebView's last icon, often the previous site's, so it is never saved. A logo is filed under the page that finished loading last, because WebView asks for a page's logo only then. `WebView.url` and the page that started last can both already be the next site, and a logo can arrive before `onPageStarted` or `onPageFinished` is reported, so a loaded page is read from WebView itself (2026-12-31).
  - **Privacy / no tracking**: Zero network requests outside the page WebView is already loading; cached files use SHA-256 hashed filenames under `noBackupFilesDir/web-tab-icons` (excluded from backups) and only persist for currently open web tabs.
  - **Background memory** (`docs/quality-and-performance.md`): In-memory bitmap cache implements `Releasable` and registers with `BackgroundMemory`; icons reload transparently from local disk when needed again.
  - **Theme rules** (`docs/agents/pr-and-testing-guide.md`): Uses `MaterialTheme.colorScheme` roles only (no hex literals), verified in both Dark (Deep Ocean) and Light themes.
  - **Play build**: Explore remains GitHub-only in UI, and `WebTabIcons` introduces no Play-disallowed APIs or permissions.

## Plan

1. Add `ui/WebTabIcons.kt`:
   - Pure host-key normalization (`webTabIconKey`), hashed filename helper, active-host extraction (`activeWebTabIconKeys`), pixel-contrast classification (`classifyWebIconContrast`), and bounded bitmap scaling.
   - `WebTabIcons` singleton (`Releasable`, registered with `BackgroundMemory`) managing an in-memory `LruCache`, a `StateFlow` revision counter for Compose reactivity, and serialized disk read/write/prune in `noBackupFilesDir/web-tab-icons`.
   - `rememberWebTabIcon` and `WebTabLogo` composables for centered rendering with theme-aware contrast backing only when needed.
2. Wire WebView capture in `ui/WebBrowserScreen.kt` (`WebChromeClient.onReceivedIcon`, filed under the page that finished loading last) and disk pruning on tab changes/startup in `ui/BrowserTabController.kt` + `ui/AppViewModel.kt`.
3. Render `WebTabLogo` inside `TabPicture` in `ui/YouTubeTabsUi.kt` and inside open web tab rows in `ui/ExplorePage.kt`.
4. Add unit tests (`WebTabIconsTest`), Compose + WebView instrumented tests with Dark/Light `saveUiEvidence` screenshots (`YouTubeTabsUiTest`, `ExploreUiTest`, `WebTabIconsWebViewTest`), and record the agreed UI rule in `docs/agents/ui-rules.md`.

## Acceptance criteria

- [ ] Loading a website in Explore's web browser captures its favicon via WebView and shows its logo centered in the `64 × 36 dp` tab thumbnail slot in the side menu and in **Explore → Files & web → Continue**.
- [ ] Navigating a web tab to another site immediately drops the old site's logo (falling back to the globe until the new site's icon arrives).
- [ ] Dark-on-transparent logos remain clearly visible on Dark themes, and light-on-transparent logos remain clearly visible on Light themes, while colorful/opaque logos sit cleanly without an unnecessary box.
- [ ] Background memory trim frees the in-memory cache (`BackgroundMemory.releaseAll()`) and logos reload cleanly from `noBackupFilesDir`; closing all tabs for a host deletes its disk cache file.
- [ ] Unit tests, instrumented WebView/UI tests, and Dark/Light UI screenshots pass.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest --tests "com.kienhoang.dualsubreplay.ui.WebTabIconsTest" --tests "com.kienhoang.dualsubreplay.ui.BrowserTabsTest"` | Local + CI |
| Lint & formatting | `./gradlew formatCheck complexityCheck` | Local + CI |
| Device & WebView tests | `YouTubeTabsUiTest`, `ExploreUiTest`, `WebTabIconsWebViewTest` pass; Dark/Light screenshots inspected via CI **UI screenshots** comment | CI emulator |
| Manual | Open Google and another website in Explore's web browser on a real phone, switch tabs, close and reopen the app, and confirm logos appear cleanly and disappear when closed | Real phone |

## Release intent

`release:patch` (no label): reaches the APK.

## Results (fill after implementation)

- Implementation & deviations: implemented as planned, with a `24 dp` centered slot in Explore's Continue rows so web logos align evenly with Material icon rows.
- Validation (passed / failed / not run): Python tool tests passed locally (`299` ran); unit tests (`WebTabIconsTest`), formatting/complexity/lint, Play bundle check, offline WebView test (`WebTabIconsWebViewTest`), and Compose Dark/Light screenshot tests (`YouTubeTabsUiTest`, `ExploreUiTest`) run in PR CI (see PR #624). Live websites on a real phone: not run.
