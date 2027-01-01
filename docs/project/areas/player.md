# Player and YouTube page

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Component boundaries

- `ui/DualSubApp.kt` and `ui/LearningPlayerRoot.kt` compose the learning interface.
  `ui/AppViewModel.kt` coordinates selection, caption loading, and playback state rather than
  owning another video player, delegating settings (`ui/AppSettingsStore.kt`), browser tabs
  (`ui/BrowserTabController.kt`), word learning (`ui/WordLearningController.kt`), and subtitle
  translation loops (`ui/SubtitleTranslationPipeline.kt`).
- Fast-changing playback cursor fields (`currentIndex`, `activeWordIndex`, `liveOriginal`,
  `liveTranslated`) live on `AppViewModel.playbackCursor` (`PlaybackCursor` / `LocalPlaybackCursor`),
  not on `AppViewModel.state`, so spoken-word ticks do not recompose the root screen tree.
  Those four fields stay at their defaults in `AppViewModel.state`; read them through
  `currentPlaybackCursor(state)`, `currentPlaybackIndex(state)`, `state.withCursor(...)`, or
  `viewModel.currentStateSnapshot()`.
- `DualSubApplication.kt` warms Android WebView asynchronously at process start via
  `WebViewCompat.startUpWebView` so Chromium initialization runs in parallel with
  `MainActivity` and the first Compose frame.
- `ui/YouTubeBrowserScreen.kt` owns `SingleYouTubePage`, the persistent WebView.
  `ui/YouTubeWebScripts.kt` installs the snapshot helper once at document-start
  (`WEB_PLAYBACK_SNAPSHOT_INSTALL_SCRIPT`) and polls via `WEB_PLAYBACK_SNAPSHOT_CALL_SCRIPT`
  (with automatic reinstall fallback), gating dialog/controls/frame layout reads behind the
  300 ms / user-interaction `readLayout` check. `ui/AutoUnmuteScript.kt` runs a bounded
  event-driven timer only during a watch page's first 30 s while visible. Caption clock,
  snapshot gating, and presentation helpers keep playback observations separate from UI rendering.
- `playback/WebVideoPlaybackService.kt` is a `mediaPlayback` foreground service that owns the
  media session (earphone and headset buttons, lock screen) and the media notification for the
  page video. It is a remote control, not a player: `playback/WebVideoPlayback.kt`'s
  `WebVideoBridge` carries the state `SingleYouTubePage` polls once a second (also off screen) and
  sends play/pause/seek back as page scripts. A playing video is not paused when the app leaves
  the screen, and `WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT` always tells YouTube's page it is visible
  so it keeps playing without Premium too (owner decision 2026-10-13). See the
  [spec](../../specs/archive/2026-10-13-background-play-and-earphone-controls.md). That state can be a
  few seconds old, so never let it decide a button press: Play and Pause are always both offered, a
  one-button press is a `Toggle` the page decides, and `PlaybackGap` keeps the session while the page
  moves to its next video ([spec](../../specs/2026-12-24-earphone-button.md)). Only while
  sound output is still open, or closed a few seconds ago (`SoundOutput`), may a Pause key continue a paused video: Android then still tells Bluetooth
  earphones "playing", so they send Pause for both. Otherwise never: they also send it when taken out of the ear.

## Invariants

- Exactly one WebView exists (`SingleYouTubePage` in `ui/YouTubeBrowserScreen.kt`). YouTube tabs (owner request 2026-10-27, [spec](../../specs/archive/2026-10-27-youtube-tabs.md)) are saved addresses (`ui/BrowserTabs.kt`) loaded one at a time into that page, so only the open tab plays; with every tab closed the page leaves composition and an empty page offers a new tab. Holding and dragging a tab row in the menu (`ui/BrowserTabReorder.kt`, [spec](../../specs/2026-12-06-reorder-browser-tabs.md)) reorders `BrowserTabs` without reloading the active page. A tab of another Google account (Settings → YouTube tabs → Use different Google accounts, off by default) replaces the WebView, because a WebView profile must be set before the WebView loads anything (`ui/YouTubeTabAccounts.kt`); use the tab's `tabCookieManager`, never `CookieManager.getInstance()`, in the page. Online replay seeks the native YouTube page video via a JS polling bridge. Replay and online vocabulary examples seek the same page video. Offline video downloading and local Media3 playback are removed; never add a second online player/WebView.
- Explore (GitHub build, owner pick 2026-12-19, [spec](../../specs/2026-12-19-explore-local-video.md)) plays a video file the learner picked on the phone in a framework `VideoView` inside its own full-screen page (`ui/ExplorePlayer.kt`). It is not a second online player: it never loads a YouTube address or a website, adds no WebView, no Media3 and no permission, and pauses the YouTube page when it opens. Its stopping points live in Explore's own recent list (`data/LocalVideos.kt`), never in `VideoResume`. Android takes the player away while another app is in front, so `ui/LocalVideoView.kt` keeps the place, the speed and play or pause (never read the time of a player that is gone: it says 0), and it seeks to the exact time, not to the key frame before it. Neither this player nor a web page's video reports its seeks, so `ui/SeekSpotter.kt` tells `StudyPlaybackDriver` of them from the jump in time ([spec](../../specs/2026-12-23-explore-player-bugs.md)).
- [Local video subtitles](../../specs/2026-12-31-local-video-shared-panel.md) share `SubtitlePanelHeader`,
  `SubtitleTimeline` and `QuickLanguageSettingsDialog` with YouTube. `localTimelineState` supplies the
  file's languages and playback state. Keep the file cursor, loop, seeks and source picker independent
  of the page. Speed and timing live with video sizing in the backup-excluded `explore_places` preferences.
  Replacing or removing a transcript clears timing. Forgetting the file clears its playback preferences.
- Explore's YouTube videos (both builds, owner 2026-12-24 and 2026-12-31, [spec](../../specs/2026-12-24-explore-video-shelves.md)) are a list of links with pictures, not a player: a tap goes through the same `acceptSharedText` as a shared link, so the one YouTube WebView plays it. A video whose picture YouTube answers with 404 leaves the shelves; other network errors never hide one.
- Explore Mods (beta) widgets (GitHub build, owner 2026-12-21, [spec](../../specs/2026-12-20-explore-mods-beta.md)) show a mod's own HTML in a sheet with a WebView of its own (`ui/ModWidgetSheet.kt`). It is not a second online player: it loads only the mod's `widget/` files from the made-up origin `https://mod.dsr.local/<mod id>/`, answers every other request with an empty 403, blocks every navigation outside that folder, keeps its own WebView profile, and never loads YouTube or a website. It reads the line and seeks, plays or pauses the one YouTube page only through `ModWidgetBridge` and `AiPlayerControls`, with the permissions the mod declared.
- Explore Mods (beta) page scripts (tier 3, GitHub build, owner 2026-12-21) run only in the mod browser (`ui/ModPageBrowser.kt`), a separate full-screen WebView with its own profile `dsr-mod-pages` and its own cookies. It is not a second online player and never shares a profile with the YouTube or web browser screens. It opens only the https sites the person ticked for that mod, never Google, YouTube, sign-in, payment or bank sites (`mods/ModSites.kt`), and the page sends caption text or subtitle files back only through `window.dsrMod` (`mods/ModPageScripts.kt`). Settings > Mods can sign the mod browser out by deleting that profile.
- Screen-off playback and earphone controls (owner decision 2026-10-13): `playback/WebVideoPlaybackService.kt` is a `mediaPlayback` foreground service owning a media session and notification that only send play/pause/seek scripts to the page video; it is not a second player. The YouTube page is always told it is visible (`WEB_KEEP_PLAYING_WHEN_HIDDEN_SCRIPT`), so videos keep playing with the screen off for every account. See the [spec](../../specs/archive/2026-10-13-background-play-and-earphone-controls.md). While a loop, Repeat, a play mode other than Normal or Skip silence steers a playing video (`StudyOffScreen.steering`), the page poll and the playback request keep running off screen (about once a second), so they keep working with Home or the screen off ([spec](../../specs/archive/2026-11-13-card-sound-places-and-background-loop.md)).
- Resume where you left (owner report 2026-11-30, [spec](../../specs/archive/2026-11-30-resume-where-you-left.md)): `playback/VideoResume.kt` keeps each video's last time (newest 1,000, own `video_positions` preferences file), saved from the 1-second media poll every 5 s of movement and at once on pause, video change and leaving the screen. A tab loads at its saved time; any other load that starts earlier jumps forward once with the `SeekTo` script, also when the same page is loaded again (`pageId` tells one load from the next, because the old page still answers the poll until the new one is there). Never trust a tab address's `t=` alone: YouTube keeps a link's `t=` in the page address.
- An empty page comes back by itself (owner reports 2026-12-24 and #649, [2026-12-24 spec](../../specs/2026-12-24-blank-youtube-page.md), [2027-01-01 spec](../../specs/2027-01-01-blank-youtube-tab-recovery.md)): YouTube's watch page starts `#player` right away while queueing `<ytm-app>` startup behind priority-0 `requestIdleCallback(..., { timeout: 3000 })` jobs that higher-priority work can cancel and restart. In both builds, `WEB_SHELL_IDLE_WAKE_SCRIPT` (`ui/BlankPageRepair.kt`, installed at document start) caps `requestIdleCallback` timeouts to a 250 ms rolling wait (floor 1 ms) only while `.ghost-header` is visible without `ytm-mobile-topbar-renderer`, then turns into a direct pass-through. The page also needs drawn frames to fill in, which this script cannot give it. `BlankPageRepair` also watches after each load on screen only, reloads once if still empty (`expectReload` keeps the video's time; wakes the surface with `onPause`/`onResume` only when no new frame came since the last look, or the view is hidden) and notes privacy-safe shell facts in the problem log. A reload that does not help must end it until a page fills in again: never reload in circles.
- Rows of videos that stay still under a sideways swipe (GitHub build, owner report 2026-12-25, [spec](../../specs/2026-12-26-stuck-video-rows.md)): `ui/StuckRowSwipe.kt` moves such a row, such as History on YouTube's You page, only after the page itself did not, and notes it in the problem log. It only watches the page's touches (passive listeners): never hold one back, so scrolling, taps and long presses stay YouTube's.
- The search list stays above YouTube's "All / Related" bar on a video page (both builds, owner report 2026-12-26,
  [spec](../../specs/2026-12-26-search-list-on-top.md)): `ui/SearchListOnTop.kt` gives the open search YouTube's own
  layer and hides nothing.
- Fullscreen buttons (owner report 2026-12-26, [spec](../../specs/2026-12-26-fullscreen-taps-and-box.md)): whether
  YouTube's buttons show comes from `fadein` on `#player-control-overlay`; the older `ytp-` classes are wrong there and
  answer only on pages without that layer, such as Shorts. The subtitle box moves up by it. In both builds
  `ui/FullscreenTapHelp.kt` keeps finger slides under 10 px from YouTube in full screen, so a tap that hides the
  buttons does not bring them back. It never stops a tap, a longer pull or a touch on a button.
- Ads have their own clock (owner report 2026-12-22, [spec](../../specs/2026-12-22-subtitles-wait-during-ads.md)): YouTube plays an ad in the same `<video>`, so the page's time is not the video's. `playback/AdHold.kt` says when, and `YouTubeWebController.adShowing` carries it: nothing that follows the video's time (subtitles, word highlight, watch time, play modes) may use a tick while it is true. Every script that seeks the page video returns first when `adPlays(video)` (`AD_PLAYS_FUNCTION`), so the app never moves an ad.
- Main-frame navigation goes through `classifyMainFrameUrl` → `YOUTUBE_WEB` (embed) / `GOOGLE_SIGN_IN` (embed during sign-in flow; while it runs, only Google's own hosts such as country domains and gstatic stay inside, `isGoogleSignInStepUrl`, and other pages go to the browser) / `OPEN_EXTERNAL` (browser) / `BLOCK`. JS snapshot/replay scripts must keep re-verifying the executing origin (`https:` + `*.youtube.com`); including asynchronous callbacks, and `PlaybackArchitectureTest` asserts the literal script text. Sign-in pages are a distinct navigation case, not permission to run playback scripts on arbitrary origins.

## Automatic picture-in-picture

Settings → Explore → Floating window (PiP) offers Automatic PiP (off by default, GitHub build,
phones only). It arms Android 12+ automatic entry or the Android 8–11 user-leave callback only
for a playing Explore phone video (`BindLocalVideoPip` in `ui/VideoPictureInPicture.kt`).
YouTube tabs never enter PiP: do not force YouTube to keep playing in a floating window
(YouTube terms and Play policy). In PiP only the Explore video and the lines chosen under
Settings → Explore → PiP subtitles show (Original only by default); the YouTube overlay and the
Explore page header stay out. Play and Pause are the only PiP actions. The Explore video pauses
on ON_STOP, not ON_PAUSE, so it keeps playing in the floating window and pauses when it closes.
Website PiP (`BindWebVideoPip`) exists but is not connected yet.
