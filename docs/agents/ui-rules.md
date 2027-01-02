# UI rules the owner agreed

Standing rules for how the app looks and behaves, one line each with the owner's date. Every agent changing the UI
reads this file first. The longer reasoning lives in [ui-and-motion.md](../project/ui-and-motion.md) and
[holiday-effects.md](../project/holiday-effects.md).

**Keep this file current.** When the owner agrees a new UI rule, or changes one, add or edit it here in the same PR
as the work (owner request 2026-12-16: "remember to automatically write to .md when we have new rule").

## Name

- **The app is called Linami** (owner decision 2026-12-23, logo final 2026-12-24). Say "Linami" in everything people
  read. Names that phones, links and Anki rely on keep the old name for good: the GitHub repository, the website
  address, `DualSub-Replay.apk`, the package name, saved-data names, backup formats and the "DualSub Replay" Anki deck.
  Changing one loses people's words or breaks their updates; `tools/tests/test_app_names.py` checks them.
- **The current logo stays until the owner says to switch** (owner, 2027-01-01). The owner has chosen a next version
  of the logo for later; it is kept outside this repo. Until then, use today's logo for every icon, page and picture,
  and don't swap, redraw or restyle it.

## Where things show

- **Celebrations, effects, banners and notifications show only on the YouTube home page** (owner rule 2026-12-16,
  after a milestone card closed at once because the app opened straight into a playing video). This covers the
  holiday effects and greeting, the star and milestone cards, the Ocean theme card, the update banner and the Play
  build's restart card. On a TV it is the app's own TV home.
  - If one comes up anywhere else (a video, search, a channel, or an app open that reopens a video tab), it waits and
    shows the next time the person reaches the home page. Nothing is skipped.
  - Once shown it stays, whatever page opens next, until it is tapped or `HOME_CARD_SHOW_MS` (10 s) passes. A star
    card left alone asks again later, like Maybe later; a milestone card left alone counts as seen; the Ocean card
    comes back after the app opens again. A holiday effect still ends once a video plays.
  - **Errors and important notices are not covered:** the security update dialog, the crash card, a remote notice and
    errors such as a video that won't load show where they happen.
  - Code: `ui/HomePageMoments.kt` (`rememberHomeCardShows`, `YouTubeHomePage`); tests in `HomePageMomentsTest`,
    `AppNoticesUiTest`, `StarPromptUiTest`, `OceanThemeOfferUiTest` and `HolidayEffectsUiTest`.
- **Holiday effects wait 0.5 s after the app-open animation** on a cold start (owner ask 2026-12-15).

## Welcome guide

- **The guide's pictures are our own drawings** (owner, 2026-12-23): no real people, and no YouTube logo, player
  controls or other brand. Both pages draw the same café in the languages just chosen: the first with the subtitle box
  over it, the replay page with the caption panel under it. Code: `ui/GuideReplayPicture.kt` and
  `drawable/guide_cafe_scene.xml`; a new guide language needs its lines in `CAFE_LINES` (they must fit: at most two rows
  each).

## Side menu

- **Nothing more goes in the menu's header** (owner, 2026-12-23): only the logo, the name, the inbox and the X, so the
  name and tagline keep their width. Anything else gets a row of its own under it.
- **Menu rows are 48 dp high** (owner pick 2026-12-24, [spec](../specs/2026-12-24-short-title-tight-menu.md)),
  so the whole menu fits with a few tabs open. Never lower: 48 dp is Android's smallest comfortable touch size. A new
  row uses `menuRowHeight()` (`ui/AppNavigation.kt`), which gives very large text its height back.
- **The names on the menu's rows are 18 sp** (owner ask 2026-12-24, "Make names bigger"), a little bigger than the usual
  16 sp; the header, the tab list and Check for updates keep their size. A new row uses `MenuRowName`, which keeps the
  name on one line. Code: `ui/AppNavigation.kt`; test `MenuNamesUiTest`.
- **The menu's bottom bar is pinned** outside the scrolling part, so it stays in view however many tabs are open
  (owner pick 2026-12-16). It holds Discord, GitHub and Report a problem as small round icons (owner pick "A, icon
  row"), each named for TalkBack and in a long-press tooltip. Play links to source code. Only GitHub adds a voluntary Sponsors heart. Keep the
  bar short: only Check for updates scrolls with the menu. App language lives in Settings > App, near the end, with
  the language in use on its line (owner pick 2026-12-16: rarely changed, but easy to find there, not the first row),
  and Privacy policy and Open-source licenses live in Settings > About. Code: `DrawerLinkBar` in `ui/DrawerFooter.kt`; test `DrawerLinkBarUiTest`.
- **The Sponsors heart opens a small "Support Linami" box, GitHub build only** (owner ask 2026-12-19,
  [spec](../specs/2026-12-19-support-sponsor-dialog.md); polish picked 2026-12-20, "All six"). It never opens
  automatically or nags—only on an explicit tap of the heart, closing the drawer first like Report a problem. On open
  it plays the "Heartbloom Burst" animation once at normal speed (about 1.5 s, zero idle loop), resting on the calm
  sculpted crest; when Android's "Remove animations" setting (`systemAnimationsOff`) is on, it shows the static crest
  immediately. The message says the **core features** stay free (not "free for everyone": a paid plan may come later).
  - The $3, $5 and $10 chips sit in one row and **only select** ($5 first); the selected tier's GitHub name and perk
    show under them, and the main button reads "Sponsor $5 a month" and opens GitHub's own link for that tier
    (`/sponsorships?tier_id=…`, ids in `SponsorTier`; update them if a tier is retired on GitHub).
  - "Or give once" opens the Sponsors page's One-time tab. "Maybe later" closes it; there is no X (Back and a tap
    outside also close it).
  - On returning from the Sponsors page, the app shows one soft "Thank you, it means a lot ❤️" snackbar once for that
    visit (exempt from the home-page-only rule as a direct response to the user's tap), worded as thanks for support
    rather than assuming they sponsored.
  - Code: `app/src/github/java/com/kienhoang/dualsubreplay/ui/SupportSponsorDialog.kt` (no-op stub in
    `app/src/play/java`).

## Explore (videos on the phone)
- In Files & web, Dictionary follows Browse the web. Keep Mods last among the action cards, above recent files.

- **Explore sits in the side menu between Practice and Progress** (owner pick 2026-12-19,
  "Start fresh PR" after the PR 484 review). It opens a full-screen page: an "Open local video or audio" card that uses
  Android's file picker (an audio file shows a music note where the picture would be), a "Browse the web" card that opens Explore's own web browser tab, and a Recent files list that remembers
  where each file stopped.
- **The Play build's Explore has the YouTube videos only** (owner, 2026-12-31: "update the Play store version to have
  features we discussed like Explore"; [spec](../specs/2026-12-31-explore-shelves-in-play-build.md)): no tabs, no gear,
  no files, no websites, no mods. Phone videos may come in a later Play update; the website browser and mods stay in
  the GitHub build, and `tools/check_play_bundle.py` refuses a Play bundle that carries them.
- **Explore is marked beta** (owner, 2026-12-19: "add the small “(beta)“ label to it next to "Explore""). A small
  "(beta)" follows the word Explore in the side menu and on the page's title, so people know it may still change.
- **Explore has its own group in Settings** (owner, 2026-12-20: "i want the Explore in Setting become the whole new
  setting category, not just in "Video", because later we will have more setting for features in Explore"). The
  Explore group sits between Video and App, carries the same small "(beta)" after its heading, and holds one row per
  Explore feature: Floating window (PiP) and PiP subtitles today. New Explore settings go in this group as their own
  rows, never under Video. The group is GitHub build only and is left out of the TV layout. The gear on
  the Explore page opens Settings at this group.
- **PiP never covers YouTube.** Automatic PiP is for Explore phone videos only. Don't force YouTube to keep playing in
  a floating window or add background-audio tricks for it (YouTube terms and Play policy).
- **No new permissions.** Explore uses the file picker's grant (kept with a persistable read permission) and a plain
  `VideoView` for the local file. Never add RECORD_AUDIO, screen capture, overlay or media-projection permissions for
  it, and never capture other apps' sound (owner preference: as few permission prompts as possible). Websites open only
  in Explore's own web browser (`ui/WebBrowserScreen.kt`, PR 493) and the mod browser below; neither needs a new
  permission.
- **Subtitles come from the video's own subtitle file first.** "Make subtitles with AI" sends the file's sound to
  Gemini only on that tap, a clip at a time with real times, through the same subtitle request YouTube AI subtitles
  use; it is never started by itself. Lines translate with the app's translator, and a word tap opens the usual word
  card. Code: `ui/ExplorePage.kt`, `ui/ExplorePlayer.kt`, `ui/ExploreSession.kt`; tests `ExploreUiTest`,
  `LocalVideosTest`, `AudioClipsTest`.
- **The video page keeps its tools readable** (owner's phone screenshots, 2026-12-19). Buttons and language
  choices wrap onto new lines rather than squeeze (long names like "Translate to Vietnamese" must not push a button
  down to one letter per line). The line over the small video is smaller (two lines at most) so the video stays
  visible; in full screen the line moves up above the play controls while they show. "Remove subtitles" asks first,
  since AI subtitles take a while to make again.
- **Mods are off until the learner picks a level** (owner, 2026-12-21: "let people choose the tier they want, and
  warning them if they choose tier 3"; [spec](../specs/2026-12-20-explore-mods-beta.md)). Settings → Explore (beta) →
  Mods offers Off (default), Themes and AI questions, Widgets and Page scripts; each level includes the ones before
  it. Choosing Page scripts asks first with a warning, and a tier 3 mod names the sites it wants to change so the
  learner allows each one. Page scripts run only in their own guest browser, never in the YouTube or web browser
  screens and never on Google, YouTube, sign-in or banking pages. AI questions from mods carry a small "Mod" label on
  the line card, and the Mods page always offers "Use the app's own colors" and "Turn off all mods". A widget opens
  from an "Open <mod name>" chip on that card (or Open on the Mods page): the AI panel closes first and the widget
  shows in a sheet over the lower part of the screen, with the video still in view and a close button at the top.
  The Mods page lists what each widget may do (reads subtitles, controls playback, uses your AI service). A page-script
  mod, once added, asks at once which of its sites it may run on: one checkbox per site, none ticked at first, with
  the warning above the list. Its row says which sites it runs on and has **Sites** (change them) and **Open
  <site>** (the mod browser). The mod browser is a full-screen page with its own sign-ins, the mod's name and site at
  the top, and a caption bar at the bottom that shows what the mod sends; it opens only the allowed sites and says so
  when a link leads elsewhere. "Sign out of the mod browser" on the Mods page clears its sign-ins. GitHub
  build only. **How to use mods** sits beside Import mod, and shows at Off too: it opens the website's guide
  (`site/mods/`) in the app's language (owner ask 2026-12-22). Code: `ui/ExploreMods.kt` (github and play), `ui/ModWidgetSheet.kt`, `ui/ModPageBrowser.kt`,
  `ui/ModsTier.kt`, `mods/`; tests `ModArchiveImporterTest`, `ModThemeValidatorTest`, `ModBridgePolicyTest`,
  `ModWidgetFilesTest`, `ModSitesTest`, `ModPageScriptsTest`.
- **YouTube videos by level and topic come first in Explore** (owner, 2026-12-24: "how about do all of that now, and
  add to Github build first, in Explore?"; [spec](../specs/2026-12-24-explore-video-shelves.md)). Explore has two tabs,
  YouTube videos and Files & web, and reopens on the one left open. A label is only shown when we can explain it: the
  level is the one the video's makers give, on their own scale and never converted; for English without one it is
  measured from the words said. Pace is always measured from the captions. YouTube's picture is shown whole with
  nothing drawn over it, and a tap opens the app's normal YouTube page, never a second player. Both
  builds have the shelves; the Play build shows them without the tabs. Videos are added with a PR to `remote-config/explore/`
  ([how](../../remote-config/README.md#explores-videos)). Code: `ui/ExploreVideoShelves.kt`,
  `data/ExploreVideos.kt`, `update/ExploreVideoList.kt`; tests `ExploreVideosTest`, `ExploreVideoShelvesUiTest`.
- **Explore's filters are level buttons and one row of menus** (owner, 2026-12-27: "Build the filters";
  [spec](../specs/2026-12-27-explore-video-filters.md)). Levels are buttons, never an A1 to C1 slider: each language
  keeps its own steps (A1, N4, HSK 3), because the scales don't convert. Order, topic, length and channel are menu
  chips on the row below, so the page stays two rows high; a chip shows what is picked. A choice that would show
  nothing is grey, and a menu with nothing to choose is not there. A menu chip that changes size scrolls into view. If the
  last matching video is taken down, the choices clear and the order stays. Newest first means newest on YouTube, so each row
  shows the year.
- **A search button stays at the right edge of Explore's language buttons** (owner, 2026-12-29: "when people want to find
  language to watch they can find it easily just by text it instead of wipe to find"). The buttons scroll beside it, so it
  never has to be swiped to. It opens the app's normal language picker with only the languages that have videos, A to Z;
  the picked language's button scrolls into view.
  The search has the language buttons' own shape, height and outline, with its icon in the theme colour, and its edge
  lines up with the videos below. The buttons fade out before it instead of being cut (owner ask 2026-12-31).
- **Explore web tabs show the website's logo in their thumbnail slot** (owner pick 2026-12-30,
  [spec](../specs/2026-12-30-explore-web-tab-logos.md)): centered inside the `64 × 36 dp` tab pill in the side menu and
  beside open web tabs in **Explore → Files & web → Continue**, never stretched or cropped, falling back to the globe
  icon when a site has no icon. Logos come directly from WebView (`onReceivedIcon`, never a third-party favicon API,
  and never `onPageStarted`'s bitmap, which can be the previous site's),
  use a subtle contrast backing only for transparent dark logos on dark themes or transparent light logos on light
  themes, release their RAM cache in the background (`BackgroundMemory`), and keep disk copies in `noBackupFilesDir`
  only for currently open web tabs. Code: `ui/WebTabIcons.kt`; tests `WebTabIconsTest`, `YouTubeTabsUiTest`,
  `ExploreUiTest`, `WebTabIconsWebViewTest`.
- **New tabs open a Start page by default in the GitHub build** (owner pick 2026-12-31,
  [spec](../specs/2026-12-31-new-tab-start-page-and-youtube-prompt.md); YouTube hero card pick Option B 2027-01-01):
  first launch after the welcome screens still opens YouTube directly; tapping **+ New tab** (or closing every tab)
  opens a Start page with a search/URL bar, a 2× tall accented centered **YouTube** hero card (to prioritize YouTube),
  a calmer **Browse the web** card at its original height, enabled Beta sites, and saved web bookmarks
  (`ExplorePlaces`). Choosing an option replaces the Start page tab in-place. **Settings → Video → YouTube tabs → New
  tab opens** switches **+ New tab** between Start page (default), YouTube, and Browse the web, and long-pressing **+
  New tab** opens a quick menu with all three. GitHub build only; Play build keeps opening YouTube directly. Code:
  `app/src/github/java/.../ui/NewTabStartPage.kt`, `ui/YouTubeTabAccounts.kt`, `ui/YouTubeTabsUi.kt`.
- **Visiting YouTube inside Browse the web shows a slim inline prompt bar** (owner pick 2026-12-31, same spec):
  placed right below the browser address bar (never floating over the video, hidden in fullscreen), recommending main
  YouTube for full dual subtitles with **Open** and **✕**. **Open** pauses the web video, carries over playback time
  (`>= 5 s`), and switches to main YouTube (replacing the web tab when it has no back history, or keeping it when
  `canGoBack` is true). **✕** hides the bar until the learner leaves YouTube for another site and returns. GitHub build
  only. Code: `WebYouTubePromptBar` in `app/src/github/java/.../ui/WebBrowserScreen.kt`, `ui/WebBrowserUrl.kt`.
- **Translate page in Explore's browser is the "Modes first" sheet** (owner pick, design A, 2027-01-01,
  [spec](../specs/2026-12-31-explore-novel-reader.md)): the two languages with a swap button on top, then the three reading
  modes. Bilingual Read starts selected and always keeps its Recommended badge, also when another mode is ticked. Novel
  reader, Scan screen, Open file and Translate selection sit under Translate. No button that only opens another app
  (MiCTS was removed, owner 2027-01-01). Nothing changes until Translate or Apply is pressed. GitHub build only. Code: `ui/WebTranslateSheet.kt`; test `WebTranslateSheetUiTest`.
- **Use the subtitle bar for both taps and long presses on website prose** (owner, 2027-01-01).
  Keep Android's handles. Hide the bar when the range moves and translate the final selection.
  Follow Pronounce tapped words for single words. Phrases wait for the speaker. Selections
  containing digits need an explicit tap for speech or translation because they can contain
  codes. Keep Share and Select all in the list and leave editing controls to Android.
  Selected text always has controls: after a scroll the bar returns, without speaking or translating again.
  A selection may include links; text being typed never gets the bar. Select all needs a long press.
  See `ui/WebTextSelection.kt` and [the spec](../specs/2027-01-01-browser-selection-bar.md).
- **No code written for one novel site** (owner, 2027-01-01): the novel reader uses the visible text and ordinary
  previous and next links only, because such sites' terms can forbid getting around copy limits. Use made-up sites in
  tests and examples. Code: `ui/NovelChapter.kt`.

## AI assistant panel

- **The panel moves like a chat app, calmly** (owner ask 2026-12-18, [spec](../specs/2026-12-18-ai-panel-motion.md)):
  it springs in and leaves faster; a sent question rises from the chat box; three dots breathe only while an answer is
  on its way (no spinner); the answer appears word by word in at most 1.4 s; only a message that just arrived animates,
  never a saved chat or a scroll back. Code: `ui/AiAssistantMotion.kt`.
- **Short suggestions under the last answer** (owner ask 2026-12-18): "Explain it more simply", "Give me an example"
  and, with a video line on screen, "Explain the current line". One tap sends (except "Explain the current line",
  which opens the line card); hidden while an answer is on its way.
  After a greeting or a thank you ("hi", "xin chào") they don't fit, so the empty chat's suggestions show there instead
  (owner ask 2026-12-24, `assistant/AiGreeting.kt`).
- **Layout is design A, "tidy chat box"** (owner pick 2026-12-18): the header shows a small sparkle, the whole title,
  new chat, one ⋮ menu (chat history, AI settings, memory) and close; keep the title from being cut. +, the model,
  thinking and Send all sit inside one rounded chat box under the question, not in a bar of their own.
- **The model's name gets the room in the chat box** (owner ask 2026-12-18): thinking is a lightbulb only (lit in the
  theme colour above Auto, the level shown in its menu), and memory has no button there, since it is on for every chat
  (turn it off in AI settings).
- **The empty chat's suggestions are full-width rows** with an icon: with a video line on screen "Explain the current
  line" and "Quiz me on words from this video", then "What can this app do?" and "Change the app's theme".
- **"Explain the current line" opens the line card** (design C, owner pick 2026-12-18): the line on screen, its
  translation, and Explain, Word by word, Grammar and Quiz me. Each sends its question with the line as hidden
  context; the cross goes back to the suggestions. Code: `ui/AiAssistantSuggestions.kt`.
- **"Change the app's theme" shows the themes as chips** with their colour (owner ask 2026-12-18): a tap switches the
  app at once, the same as Settings > Colors & theme, and nothing is sent to the assistant.

## Holiday effects are a surprise

- Never describe them in settings text, release notes, README or the website (owner rule 2026-12-14). Internal docs
  like this one are fine.

## Colours and themes

- **Ocean (Deep Ocean) is the default theme for new installs** (owner picks 2026-12-15), with the darkest gradient on
  the top bar.
- **Existing users keep their theme** and get a one-time card: "There's a new Ocean theme" with Not now and Try it,
  then Undo for a few seconds (owner request 2026-12-15).
- **Everything follows the theme**, including the panels over the video in fullscreen, and each such surface has a
  test that checks it (owner request 2026-12-15).
- **Rainbow words are kept** in the transcript panel (owner, 2026-12-15).
- **"Brighter playing line" is on by default** (owner pick 2026-12-16); the dimmer soft fill stays as the switch's
  off setting.
- **Theme brightness** (a slider under the theme cards, owner idea 2026-12-24) makes a dark theme's backgrounds darker
  or brighter. The middle is always the theme's own look, and Black and Light have no slider. A new dark theme or a
  changed background must pass `ThemeBrightnessTest` at both ends.

## README

- Keep the linked 180×180 app logo centered below the project heading, with badges above the heading. Place the community invitation after the app screenshots.

- **No Google Play and GitHub comparison table** (owner, 2027-01-01: the table made the Play version less attractive):
  the README and website use a short "Which one should I get?" note, Google Play first. Keep the 200-word sync limit
  beside the sign-in promise, and keep naming what is only in the GitHub version in the FAQ.
- **Two download buttons, Google Play first** (owner ask 2026-12-31, when the app went live there): Google's official
  badge `docs/images/google-play-badge.svg` at 243×72, then our own `docs/images/download-for-android.svg` at 300×72 in
  the Deep Ocean badge style (owner pick "B1", 2026-12-16). The GitHub one keeps the green Android robot, "Free" and its
  link to `releases/latest/download/DualSub-Replay.apk`.
- **Google's badge, on the README and the website, is used exactly as Google gives it** (owner accepted its terms
  2026-12-31): one file per language in `site/images/google-play/`, never recolored, redrawn, cropped, animated or
  hotlinked. At least 28px high, a quarter of its height clear on every side, and never shorter than the GitHub button
  beside it. The page's footer says "Google Play and the Google Play logo are trademarks of Google LLC." A new website
  language needs its badge from Google's Partner Marketing Hub; downloading there is the owner's step.

## Subtitles

- **The highlight fades from line to line; it does not slide** (owner, 2026-12-24, after trying a sliding version on their
  phone).
- **The panel's title is only the two languages**, "English → Vietnamese" (owner pick 2026-12-24). The caption track's
  country or "auto-generated" stays in the language picker. My transcript, AI subtitles and lyrics keep their label.
- **My transcript lives in the gear popup only while Settings → Music → My transcripts is on** (owner request
  2026-12-18, off by default). Settings → Music → Suggest synced lyrics is on by default. Spec:
  [2026-12-18-my-transcripts.md](../specs/2026-12-18-my-transcripts.md).
- **Timing for a learner's own subtitles moves in a big and a fine step**, −0.5 / −0.1 / +0.1 / +0.5 s, and is kept per
  video (owner pick "Both now" 2026-12-18, as video players do it, but saved).
- **Sync by tapping floats at the bottom over the video**, which stays visible and usable; one big Now button, with
  Undo, Done and an X that asks before dropping taps (owner pick 2026-12-18).
- **Hiding subtitles shrinks them into the floating logo bubble** (owner ask 2026-12-18,
  [spec](../specs/2026-12-18-subtitle-minimize-bubble.md)): tapping X or swiping the subtitle panel away smoothly
  shrinks the panel or subtitle box directly to the floating DualSub logo bubble's location, and the bubble catches it
  with a brief pop and one soft ring (never looping during playback), so the user always sees where to tap to reopen
  subtitles. Code: `ui/SubtitleMinimizeMotion.kt`, `ui/MovableSubtitleFab.kt`.
- **YouTube's own captions hide only where they would repeat the app's line** (issue #538, 2026-12-23,
  [spec](../specs/2026-12-23-keep-own-youtube-captions.md); extended to portrait panel 2026-12-28): over the video in
  landscape, fullscreen, the scroll-friendly overlay, and while the dual-subtitle panel is open on a video with
  captions, same-language YouTube captions hide while captions the learner picked in another language on YouTube stay
  visible. They stay until the panel has lines (loading, or a failed load), and closing the panel brings them back;
  live subtitles and study modes that hide the lines still hide them all. No setting for it. Code: `pageCaptions` in `ui/CaptionVisibility.kt`.
  In fullscreen without the subtitle box and without the panel beside the video, they show
  (2026-12-30, [spec](../specs/2026-12-30-fullscreen-captions-and-corner-camera.md)).
- **Fullscreen with the subtitle box off keeps the panel beside the video** (owner pick 2026-12-30: "Yes, add it",
  [spec](../specs/2026-12-30-side-panel-in-fullscreen.md)): the same panel, divider and width as in landscape, no
  setting of its own. Its X gives the video the whole screen and leaves the dimmed bubble. Held upright, with
  **Landscape split view** off, or on a TV, fullscreen stays the video alone. Code: `ui/FullscreenSidePanel.kt`.
- **A long gap in the captions names the time they return** (owner, 2027-01-01: "yes do it"): when a video has no
  captions for a while (a song, music, silence), the subtitle line says "No captions until 1:21:37" instead of "Waiting
  for the next caption…", so the app does not look stuck. Only for gaps of 30 seconds or more between two captions'
  starts; short pauses keep the old words. Code: `longGapEndAfter` in `data/SubtitleStore.kt`, `betweenLinesText` in
  `ui/CaptionPresentation.kt`.
- **The top bar's two buttons stay on one line** (2026-12-30, same spec): a camera hole over one corner moves both
  down by the same amount. Code: `topBarRoom` and `TopBarCorners` in `ui/CornerCutout.kt`.
- **Reading guides (Furigana / Pinyin) sit above Japanese kanji and Chinese hanzi** (owner pick 2026-12-28,
  [spec](../specs/2026-12-28-better-dual-subtitles.md)): off by default (owner, 2026-12-29:
  "Off by default"); on, they show in original subtitle lines (kanji-only okurigana alignment via Kuromoji for Japanese; tone-marked pinyin via bundled HanLP data for Chinese; zero extra
  APK data), toggleable in Settings → Subtitle text (`subtitle_reading_guides`). Code: `data/SubtitleReadingGuides.kt`,
  `ui/SubtitleReadingGuides.kt`.
- **Caption format is only in full Settings** (Subtitle text), never in the gear popup (owner, 2026-12-29: "people don't
  change it regularly"; this replaces the owner's pick of 2026-12-28). The popup is for what changes from video to video.
- **Subtitles wait while a YouTube ad plays** (owner report 2026-12-22,
  [spec](../specs/2026-12-22-subtitles-wait-during-ads.md)): the line, highlight and scrolling stand still, then go on
  at the video's own time. A line tapped during an ad plays after it. Show no notice, never cover or touch the ad, and
  never leave the subtitles waiting once the video is back. Code: `playback/AdHold.kt`.
- **The learner's own subtitle font is for the subtitle lines only** (two learners asked,
  2026-12-23; [spec](../specs/2026-12-23-own-subtitle-font.md)): a new place that draws a subtitle line adds
  `withSubtitleFont()` to its text style. Menus, dialogs, the word card and Practice keep the app's font. Don't bundle fonts: each one makes the app bigger.

## Dictionaries

- **Rarely used actions go in a ⋯ menu** (jhonecard, Discussion #81; owner "Build both" 2026-12-21,
  [spec](../specs/2026-12-21-readable-dictionary-links-and-tidier-card.md)): on the Dictionaries card, Add a
  dictionary has its own row under the list, and Restore built-in sits in a ⋯ menu beside it, shown only when a
  built-in dictionary is hidden for that language. A pasted link shows its letters, not %XX codes, and is saved
  as plain ASCII. Code: `ui/DictionaryChooser.kt`, `data/Dictionaries.kt`.

## Text

- **No explanatory hint text in the UI** (owner, 2026-11-27; details in [owner-preferences.md](owner-preferences.md)).
- **Describe a choice by what it does, not by what it lacks** (owner, 2026-12-21): the "On this device only" translation
  choice reads "Works offline. Your subtitles stay on your phone." (not "sends nothing online": ML Kit sends Google
  some usage numbers, and downloads the languages) with no "Less accurate", because in the Play build it is
  the only choice and that word could make people feel bad about using it.
- **Translations made on the phone say "Translated by Google"** (ML Kit's terms follow Google's
  [attribution rules](https://docs.cloud.google.com/translate/attribution), 2026-12-25): small, in the subtitle panel's
  header under the title, and under the meaning on the word card; Settings → Translation shows "Powered by Google
  Translate", with Google's long disclaimer closed behind "Show more" (owner: no "wall of texts"). Google's words stay in
  English. Never draw or change Google's logo or badge. A new
  place that shows such a translation uses `TranslationCredit()` (`ui/TranslationCredit.kt`).
- **No Android TV in the Google Play build** (same terms: phones, tablets and computers only, 2026-12-25): the TV home
  screen entry is in `app/src/github/AndroidManifest.xml`, and `isTelevisionDevice()` is always false there. Don't turn
  on Android TV in Play Console.
- **Every page works with a remote** (2026-12-28, [spec](../specs/2026-12-28-settings-with-a-remote.md)): a search field or
  slider gets `Modifier.arrowsLeave()` so ▲/▼ leave it, a page that begins with a search field starts key focus on an
  item (`rememberKeyStartFocus`), and nothing may disappear while focus is on it. Many TV boxes call themselves a phone,
  so don't tie this to `LocalTvLayout`. Inside a dialog or `FullScreenPage`, take `LocalFocusManager` from its content.
- **No "Preparing nearby translations…" status line** (owner, 2026-12-17): once subtitles are on screen, sliding-window translation runs quietly with no status line under the panel header so it never blinks during playback. Keep status lines only for initial loading, on-device model downloads, and translation errors.

## Website

- **The website uses the app's Deep Ocean look** (owner, 2026-12-17): near-black blue background, cyan to sapphire
  accents, mint for translations, the app's part-of-speech colours. Home pages load `site/home.css` on top of
  `site/styles.css`; guide pages get the colours and fonts from `styles.css`.
- **The site stays plain HTML from `tools/build_site.py`** (owner picked "Keep the generator", 2026-12-17): no Astro or
  other framework, and no new build step in the Pages workflow. Workflow changes are the owner's to decide.
- **The English home page's try-it demo starts with English → Chinese** (owner, 2026-12-17: many Chinese users and
  supporters). Every other language page starts with its own language (`DEMO_DEFAULTS` in `build_site.py`).
- **Only real numbers on the site** (owner, 2026-12-17): stars and downloads come live from GitHub, testers from
  `testers.json`. Never write made-up counts, ratings or testimonials.
- **Fonts are served from the site itself**, never from Google Fonts, which is slow or blocked in mainland China
  (2026-12-17).
- **Motion respects "reduce motion"**: with it on, or with JavaScript off, every section still shows, without movement
  (2026-12-17).
- **Text comes in with a fade and a small rise only** (owner report 2026-12-17): no rotate or skew on headings or
  paragraphs, and at most about 16 px of movement, so on a phone no line tilts or lands on the text below it.
- **No flash on load** (owner report 2026-12-18): nothing may show at the first paint and then be hidden by a
  script to animate in. The home hero comes in with plain CSS (`hero-in`, `demo-in` in `site/home.css`) from the first
  paint; scroll reveals are hidden by CSS from the first paint (`.js .reveal`). Don't add `gsap.from()` entrances
  for content that is above the fold, because `motion.js` only runs after the page has shown.
- **The headline comes in letter by letter, from the first paint** (owner ask 2026-12-18): `build_site.py`
  (`render_headline`) splits it into `.word` / `.char` spans in the HTML, with `aria-label` holding the full line,
  and CSS animates each letter (`hero-in`, 14 px rise, no rotate). Chinese and Japanese headlines are not split and
  fade in as one line. Never split the headline from a script.
- **Full animations on phones too** (owner, 2026-12-18): phones keep the WebGL ocean, GSAP and every effect. Don't
  turn effects off or skip scripts on small screens to save weight; "reduce motion" is the only switch.
- **Phones get a download bar** (owner picked it, 2026-12-18): on screens up to 760 px wide, a small bar with the app
  icon and the Google Play button slides up once the hero has scrolled away, and hides again near the final call to
  action and the footer. It must never cover the try-it demo or the hero. On screens up to 430 px it shows only the
  icon and a wider button, never a cut-off name.
- **On phones the top bar hides while scrolling down** (owner ask 2026-12-18): on screens up to 760 px, the floating
  top bar slides up out of view when the reader scrolls down, and slides back as soon as they scroll up a little. It
  always shows near the top of the page, while the language menu is open, and when it has keyboard focus.
- **The try-it phone is never empty** (owner picked it, 2026-12-18): the first subtitle lines of the demo are
  written into the HTML by `build_site.py` from `site/demo-data.js`, with the same markup `motion.js` renders.
- **Website motion is slow and soft** (owner ask 2026-12-18): reveals take about 1.2 to 2 s with a gentle ease-out
  (`cubic-bezier(0.33, 1, 0.68, 1)`), small staggers of about 0.12 s, no bounce or overshoot, and no rotate on
  pictures either.
- **The website is ocean blue, not teal** (owner ask 2026-12-17): the accent is `#2ea8f5`, the water shader and
  glows stay blue (hue about 205 to 215), and translations on the site use light blue `#a3d4f7`. Don't bring back the
  old teal `#13c6d7` or mint `#7fe0c4` on the website. The app's own colors are a separate choice.
- The holiday looks in `site/site.js` stay a surprise on the website too: never describe them in page text.
- **Ocean Light above, gemstones below** (owner choice 2026-12-19). Keep the original left-aligned headline,
  the two download buttons and live download count. Preserve native page scrolling. Reserve sapphire and aquamarine
  rocks for the final download section. Only display vocabulary that a visitor actually saved in the demo.
- **GitHub star visibility without crowding the hero** (owner pick 2026-12-19): keep only the two download buttons in the hero (Google Play first, then GitHub, since 2026-12-31) so the interactive demo stays visible above the fold on phones. Show the navbar GitHub pill with a `★` icon and live star count on phones too (using a compact globe + caret language picker under 430 px), reveal a dismissible post-download `#star-toast` prompt when a visitor taps an APK download link, and keep the full `★ Star on GitHub` button (with live star count) in the closing download section.

### Explore reader and study controls

- **Local video uses the same learning UI as YouTube** (owner, 2026-12-31,
  [spec](../specs/2026-12-31-local-video-shared-panel.md)). Keep import and AI creation visible until
  there is a transcript. Then use the subtitle header, timeline, Now playing pill and gear popup.
  Put replacement and removal under Subtitle source, timing in the popup, and sizing and the local
  study controls in the video menu. Keep the resize handle. Close into the floating logo and tap it to reopen.
- Use one set of study controls for local and timed web captions. Keep floating, docked and transcript views available. Only start AI on an explicit request.
- Show reader progress, empty pages, partial translations, matching languages and failures. A success indicator requires a rendered translation. Automatic reading is an explicit choice for one HTTPS host in the current browser session.
- Explore web videos start in Floating. Tap the panel background for Quick settings,
  a word to study it, or the play button to replay. Drag to reposition. Keep layout,
  timing and file controls in Quick settings with a link to full Settings.
- **One three-dot menu, no floating subtitle button** (owner picked it, 2026-12-30): the browser bar ends with a
  three-dot menu holding Subtitles, Translate page and Bookmark. Nothing floats over the video when there is no line.
  A small dot on the three dots is the only sign that a video has no subtitles. Translate page keeps its own languages.
- **The subtitle panel must not blink** (owner report 2026-12-30): a finished line stays through a pause of up to
  10 s before the next one, and 5 s when nothing follows. The panel hides only in a longer silence.
- **List works like the YouTube panel** (owner ask 2026-12-30): scroll the lines and tap one to hear it again, with
  the list following from there. Drag the handle to resize it. The X goes back to Floating. The chosen layout stays
  from page to page in a tab.
