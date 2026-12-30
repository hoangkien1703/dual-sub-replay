# App updates, remote switches and problem reports

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Component boundaries

- App updates (owner request 2026-10-20, [spec](../../specs/archive/2026-10-20-check-for-updates.md)):
  `update/AppUpdater.kt` asks GitHub's releases API only when the drawer's Check for updates is
  tapped, or once a day with Settings → App updates → Update automatically (off by default; Wi-Fi
  downloads, installed when the app leaves the screen and no video plays). Official builds follow
  `releases/latest`, preview builds newer builds of the same PR on `preview`
  (`data/AppUpdates.kt`). Each APK must match GitHub's SHA-256 digest, be this package and be
  newer before `PackageInstaller` gets it (`REQUEST_INSTALL_PACKAGES`); Android checks the signature.
  Since 2026-10-30 ([spec](../../specs/archive/2026-10-30-scale-readiness.md)) Settings → App updates → Tell
  me about new versions (on by default) makes the same daily check read the latest release's
  `update-info.json` from GitHub's download hosts (not the API's 60-an-hour limit), falling back to
  the API, and shows a banner (at most once a week whatever the version, and not in the week after the app was
  installed or updated; Skip this version) or, below the
  newest `security:critical` release, a Security update dialog (daily for the fix's first 3 days,
  then weekly; a newer fix starts again), never over a
  playing video (`data/UpdateReminders.kt`, `ui/AppNotices.kt`).
  The same host shows the one-time star card and the watched-hours milestone cards (5 h to 10,000 h)
  ([spec](../../specs/archive/2026-11-29-star-prompt.md)): star after 2 watched hours (1 more for people who updated),
  never on TV (`data/StarPrompt.kt`, `ui/StarPrompt.kt`, `ui/LearningMilestones.kt`). The star and milestone cards,
  the Ocean card, the update banner and the restart card show only on the YouTube home page and stay until tapped
  or for 10 s (owner rule 2026-12-16, `ui/HomePageMoments.kt`, [ui-rules.md](../../agents/ui-rules.md)).
  Since 2026-11-08 ([spec](../../specs/archive/2026-11-08-smaller-app-updates.md)) an update from one of the
  last 15 releases (or the previous preview build) downloads a ~3 MB patch and rebuilds the APK
  from the installed one (`tools/apk_patch.py`, `data/UpdatePatches.kt`), falling back to the
  whole APK; the release APK carries ARM libraries only (about 25 MB). Since 2026-12-20
  ([spec](../../specs/2026-12-20-finer-update-patches.md)) a format 2 patch (`-v2.patch`, about
  1.8 MB instead of 4.3 MB) also patches inside `classes.dex` and `resources.arsc`, and the phone
  compresses them again with zlib level 6; it falls back to the format 1 patch, then the whole APK.
- Google Play build updates (owner pick 2026-12-06, [spec](../../specs/2026-12-06-play-in-app-updates.md)):
  `src/play/.../update/AppUpdater.kt` asks Google Play's in-app updates (`com.google.android.play:app-update`,
  Play build only) in Flexible mode: Play's own offer when Play has had the update 3+ days, at most weekly and
  never over a playing video (`update/PlayUpdatePrompt.kt`), or at once from Check for updates; Play downloads
  it, and the "A new version is ready." card's Restart calls `completeUpdate()` so Play installs it (the card waits
  for the YouTube home page).
- Remote switches (owner decision 2026-10-30, switches only): `update/RemoteSwitchFetcher.kt` reads
  `remote-config/switches.json` from `raw.githubusercontent.com` when the app opens, at most hourly since 2026-12-08
  (owner OK: a crashing feature must turn off fast; still only while Tell me about new versions is on; 64 KiB cap,
  saved 30 days). `data/RemoteSwitches.kt` can only reorder or drop built-in Google Translate
  addresses, slow background translation (3–60 s), turn Skip ads, Skip sponsors or page-token
  captions off, and show one of the notices in `strings_notices.xml`; it never carries code,
  scripts, selectors or addresses. See [remote-config/README.md](../../../remote-config/README.md).
- Explore's video list (both builds; the Play build always checks, as it has no Tell me about new versions; owner 2026-12-24, [spec](../../specs/2026-12-24-explore-video-shelves.md)):
  `update/ExploreVideoList.kt` reads `remote-config/explore/explore-videos.json` through the same fetcher when Explore
  opens, at most once a day, only while Tell me about new versions is on; 256 KiB cap, saved outside backups, checked
  entry by entry, shown the next time Explore opens. The APK's own copy is used until then. Facts only: no code,
  scripts or addresses.
- Mailbox (owner picks 2026-12-01 and 2026-12-08, [spec](../../specs/2026-12-08-gmail-style-inbox.md)): a Gmail-style
  inbox (`ui/MailboxUi.kt`, `data/Mailbox.kt`) with per-message read, swipe or trash to delete (Undo), and a number
  on the menu's envelope. Holding a message opens Mark as read/unread and Move to Trash; deleted messages wait 7 days
  in Trash (Restore, Delete forever, Empty Trash), then go for good ([spec](../../specs/2026-12-10-inbox-long-press-and-trash.md)).
  The envelope's number and the ☰ dot count only unread messages that came after the inbox was last opened (a look at
  the list clears them; rows stay bold until opened), and the inbox's ✓✓ icon marks all read after a confirm
  ([spec](../../specs/2026-12-14-mailbox-seen-and-mark-all-read.md)). Its messages are built-in ones the switches turn on (and take back: one no longer listed leaves every
  inbox, owner request 2026-12-25), and **signed messages**
  (`data/RemoteMessages.kt`): `remote-config/messages.json`, signed by the hand-run `send-messages.yml` with the
  key in the main-only `messages` environment, read from the `messages` branch with the switches (and every hour
  while the app is open). The app shows only text its built-in public key signed, as plain text, with links only to
  the project's own pages (`isAllowedMessageLink`); a file signed before the saved one is refused. No notifications.
  A signed letter arrives during its `from`..`until` days, then stays 6 months or until deleted (owner rule
  2026-12-08), or until its own `keep_until` day, or until a later file lists it under `withdrawn`.
  `"hold": true` keeps a message out of the signed file; `"live": "play-test"` messages carry the Google Play
  test status, filled in daily from Discussion #259 by the scheduled run, which only re-signs what a hand run
  already sent ([spec](../../specs/2026-12-09-live-play-test-status-and-messages-switch.md)). Settings →
  Updates & messages → **Messages from us** (both builds, on by default) stops new messages and the unread number.
- Problem log (owner decision 2026-10-30, no server): `data/ProblemLog.kt` keeps the last 50 failed
  steps (Google statuses and addresses, caption step names, update problems, how many seconds
  a slow video open held up the page or the app, what kept a row of videos still; never video IDs, titles or text) in the cache folder. Menu → Report a problem shows them and opens a prefilled
  GitHub bug report the person sends themselves. Background translation pauses double while Google
  refuses (3 s to 60 s) and failed background steps rest 2 to 16 minutes (`PlaybackTranslation.kt`).
- Crash reports (owner pick 2026-12-08, [spec](../../specs/2026-12-08-crash-reports.md), no library, no
  server): `data/CrashReports.kt` installs the default uncaught-exception handler from `MainActivity`, saves
  the crash's error names, safe messages and stack frames (no thread names, no quoted text or addresses) in
  `cache/crash-report/`, and on Android 11+ reads `ApplicationExitInfo` for freezes (main-thread stack) and
  native crashes. The next start shows one card (Not now / Send report, never over a playing video); Send
  report opens Report a problem, which includes the last crash for 7 days. The Play build also has Play's
  Android vitals.

## Invariants

- App updates (owner request 2026-10-20, [spec](../../specs/archive/2026-10-20-check-for-updates.md)): the drawer's Check for updates asks GitHub's releases API only when tapped; Settings → App updates → Update automatically (off by default) checks once a day on opening, downloads on Wi-Fi and installs when the app leaves the screen, never while a video plays. Downloads come only from GitHub hosts, must match GitHub's SHA-256 digest and be a newer version of this package before `update/AppUpdater.kt` hands them to `PackageInstaller` (`REQUEST_INSTALL_PACKAGES`, allowed in `tools/report_apk.py` for this only). Preview builds update to newer builds of the same PR from the `preview` release; local builds only open GitHub. Interrupted updates (owner pick 2026-11-08, [spec](../../specs/archive/2026-11-08-retry-interrupted-updates.md)): the download lives in `cacheDir/app-update/` with `update.json` describing it, so it survives the app being closed, a broken one carries on with an HTTP `Range` request, an install Android never answered shows Install again when the app returns, and the APK is deleted once the new version opens. Smaller updates (owner pick 2026-11-08, [spec](../../specs/archive/2026-11-08-smaller-app-updates.md)): each release publishes patches from its last 15 releases (`tools/apk_patch.py`, listed in `update-info.json`'s `patches`), and each preview build one from the build it replaces; the app rebuilds the new APK from its installed one (`data/UpdatePatches.kt`), which must still match the release's SHA-256, and downloads the whole APK when anything about the patch fails. Format 2 patches (owner pick 2026-12-20, [spec](../../specs/2026-12-20-finer-update-patches.md)) also patch inside changed files and fall back to format 1; making them needs `bsdiff4`, pinned by hash in `tools/requirements-patches.txt`. The release APK carries ARM libraries only (`abiFilters` in `app/build.gradle.kts`; debug and benchmark builds keep every ABI), so a device that can't run ARM apps gets `UpdateChannel.UnsupportedDevice`. Never add a project server or a store. Scale readiness (owner request 2026-10-30, [spec](../../specs/archive/2026-10-30-scale-readiness.md)): Settings → App updates → Tell me about new versions (on by default) makes the daily check read the latest release's `update-info.json` (download hosts, not the rate-limited API) and show a banner for a new version (at most once a week whatever the version, so daily releases never bring a daily banner, and not in the week after the app was installed or updated; Skip this version) or, below the newest `security:critical` release, a Security update dialog (no skip; after Not now daily for that fix's first 3 days, then weekly, and a newer fix starts again), never over a playing video; turning the setting off sends nothing and says that security updates go unannounced too; the release workflow writes that file and publishing requires it. The same check reads `remote-config/switches.json` (remote switches, switches only: reorder or drop built-in Google addresses, slow background translation, turn Skip ads, Skip sponsors or page-token captions off, show a built-in notice); never let it carry code, scripts, selectors or addresses. Menu → Report a problem shows the local problem log (`data/ProblemLog.kt`: step names, statuses, Google addresses; never video IDs, titles or text) and opens an email to `PROBLEM_REPORT_EMAIL` (dualsubreplay.help@gmail.com, the project's report inbox) or a prefilled GitHub issue in an in-app browser tab, which the person sends; nothing is uploaded by itself. Crashes and freezes follow the same rule: the app saves them on the phone and only a tap on Send report opens a report the person sends ([spec](../../specs/2026-12-08-crash-reports.md)); never add a crash SDK or automatic upload without the owner. Safe start (owner OK 2026-12-08): the crash catcher also leaves a `safe-start` mark, and the next start (`CrashReports.takeSafeStart()`, read once) opens the open tab on YouTube's home instead of its last page, so a page that crashes the app can't do it again on every start. New optional features get a remote off switch (e.g. `read_text_on_video`) and catch their own failures, showing that they can't run instead of closing the app.

## Community links (2026-12-18)

The Play drawer links to source and Discord. GitHub alone has the Sponsors URL and a star request.
Keep the Play inbox destinations in CommunityLinks.kt and tools/messages.py aligned, including messages for both builds.
The app also accepts `linamiapp.com` (setup links and message buttons), but `tools/messages.py` refuses it on purpose:
versions up to v1.13.2 drop a message with that address, and the old address forwards to the new one.
The setup page's Copy link always gives the `github.io` address, the only one those versions accept when pasted.
Play setup links use ?play before the private fragment so the web fallback opens Google Play.
See [acceptance criteria](../../specs/2026-12-18-play-community-links.md).
