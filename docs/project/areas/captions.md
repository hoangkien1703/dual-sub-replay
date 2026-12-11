# Captions and transcript storage

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Component boundaries

- `data/CaptionProvider.kt` is the provider interface. `YouTubeCaptionProvider.kt`
  discovers caption tracks from watch-page player metadata and undocumented
  Innertube player fallbacks, then fetches timed text. `CaptionDocumentParser.kt`
  handles formats. Do not spread YouTube extraction details into UI/translation code.
  `RecentCaptionTracks.kt` wraps the provider with a small, expiring disk cache of recent tracks,
  so a video reopened after Android closed the app does not download its captions again.
  `PageFirstCaptionProvider.kt` sits under that cache: the YouTube page in the WebView gets the
  chosen track through `PageTranscriptSource.kt` (`ui/PageTranscriptReader.kt` runs the page
  scripts) while `YouTubeCaptionProvider` runs alongside as the fallback; the first success wins.
  The page keeps a copy of the caption replies its own player downloads (they carry the page's
  cookies and proof-of-origin token), and keeps watching after live subtitles take over, so
  captions the player loads later still give the full transcript. When the player never downloads
  the track, the page opens YouTube's own transcript panel and `data/TranscriptPanelParser.kt`
  reads its lines (line timing only). See the
  [spec](../../specs/2026-10-18-page-first-full-transcript.md). With Settings → Captions & translation →
  Load captions with a page token (beta, owner request 2026-10-20; Automatic by default, On, Off), a page whose plain
  track request comes back empty mints its own proof-of-origin token the way YouTube's web player
  does (`ui/PageTokenScript.kt`: BotGuard's challenge from the page's own `att/get`, its interpreter
  only from `https://www.google.com/js/th/`, `GenerateIT` on the page's own origin) and asks again
  with `pot`. After a token worked, Automatic asks with it first on later videos until a plain
  request works again; On always asks with it first. The token stays in the page; only a short state code reaches the problem detail.
- `data/SubtitleMerger.kt` prepares readable segments; `SubtitleStore.kt` keeps
  transcript text/timing on disk and exposes bounded playback windows. Preserve
  bounded loading and cancellation when changing long-video behavior.
  The Whole transcript sheet (`ui/WholeTranscript.kt`, 2026-11-17) reads the same store a page at
  a time (at most 8 pages of 50 rows), and its search, export and pre-watch Key words preview
  (`data/VideoKeyWords.kt`) stream through it; never load
  every row of a video into memory (a 6-hour video once used up the app's memory).

## Invariants

- Caption discovery uses watch-page metadata and undocumented Innertube player fallbacks, then timed-text downloads, isolated behind `data/CaptionProvider.kt` / `YouTubeCaptionProvider.kt` (host allowlist, 8 MiB response cap). Keep that replaceable boundary, its timeout budgets and cancellation, so undocumented YouTube behaviour can change without rewriting the learning UI. The YouTube page fetches the track first (owner decision 2026-10-18, [spec](../../specs/2026-10-18-page-first-full-transcript.md)): `PageFirstCaptionProvider` races the page (`PageTranscriptSource`, scripts in `YouTubeWebScripts.kt`) against that download; the first success wins. The page keeps a copy of the caption replies its own player downloads (`WEB_CAPTION_CAPTURE_SCRIPT`, a document-start script that only reads `/api/timedtext` and `/youtubei/v1/get_transcript` replies on YouTube hosts and never changes a request), so the app never re-sends the page's token; captions the player loads later still replace live subtitles. An empty track list in the player's details is no dead end: the player's captions menu and its downloads count too. As the last resort (owner decision 2026-10-18) the page opens YouTube's own transcript panel and takes its lines. With Settings → Captions & translation → Load captions with a page token (beta, owner request 2026-10-20: Automatic by default, On, Off), a page whose plain request comes back empty mints its own proof-of-origin token as YouTube's web player does (`ui/PageTokenScript.kt`; BotGuard's interpreter only from `https://www.google.com/js/th/`) and asks again with `pot`; once that worked, Automatic asks with the token first on later videos (`page_token_needed`) until a plain request works again, and On always asks with it first; the token never leaves the page and `webPageTranscriptScript` keeps its one `fetch(`.
- Spoken-word highlight on creator-written captions (owner pick 2026-12-06, [spec](../../specs/2026-12-06-auto-caption-word-times.md)): such tracks have no word times, so `AutoCaptionWordTimes` (`data/AutoCaptionWordTimes.kt`, wrapping the YouTube provider) loads the same language's auto-generated track through the same provider, waiting at most 6 s, and `borrowWordTimes` matches the two tracks letter by letter (NFKC, lower case, katakana as hiragana, runs of 2+, within 2.5 s of each line) to give each creator word the spoken start of its auto-caption twin. A line where under half its words match, and every line of an auto track YouTube sent as whole phrases (no word times), keeps the letter-count estimate (`estimateWordTimings`). Remote switch `auto_caption_word_times: off` turns the second request off.
- Read the text on the video (owner pick 2026-12-08, [spec](../../specs/2026-12-08-read-text-on-the-video.md)): only a tap on the no-captions card or box starts it, and it is live only (no transcript). `ui/ScreenTextScripts.kt` draws the bottom 40% of the page's own video into a canvas (the MSE blob is same-origin; never `fetch(`, play or pause) and skips unchanged frames; `ui/ScreenTextReader.kt` reads changed frames with unbundled ML Kit text recognition (Play services downloads the model) every 600 ms while the video plays on screen, and `data/ScreenText.kt` keeps the subtitle-like lines. The result enters the live subtitles path as a `LiveCaptionSample` with `screenText = true`, only while the page shows no captions of its own, so translation and word cards work unchanged. Frames stay in memory. Original language → Text on the video (`SCREEN_TEXT_CHOICE`) reads it in place of the video's own captions for that video only (`replacesCaptions`: the ticker takes only the read line, and `loadVideo` for that video keeps reading until another pick calls `leaveScreenText()`).
- Live streams (owner pick 2026-11-19, [spec](../../specs/2026-11-19-live-stream-captions.md)) list no caption tracks. When the player draws a live stream's own TV-style captions (roll-up window), the live subtitles fallback takes their language from the caption window's `lang`, and `RollUpCaptionAssembler` (`ui/LiveRollUpCaptions.kt`) turns the rolling text into one finished sentence at a time before translating. A live stream without captions gets its own no-captions card without AI subtitles, which can't open a live stream. In the GitHub build the panel on any live stream (waiting or no-captions) offers Start AI live captions, and Original language → AI live real-time (Gemini) (`LIVE_AI_CHOICE`) offers it for any video (owner ask 2026-12-12, [spec](../../specs/2026-12-11-live-ai-captions-from-page-sound.md)): the page's line recorder (no permission) feeds Gemini's live transcription (`gemini-transcribe-live-1`, about 1 to 2 s behind); it replaces the video's captions like Text on the video (`replacesCaptions`, `takeOverCaptions`, `leaveLiveAudio`), and lines enter the live subtitles path through `LiveAudioCaptionBridge` with `aiAudio = true`, only while the video plays on screen without an ad. Only a tap starts it.
- Fix sentence breaks with AI (issue #355, owner pick 2026-12-09, [spec](../../specs/2026-12-09-controller-word-buttons-and-ai-sentence-breaks.md), `data/AiSentenceBreaks.kt`): off by default. For unpunctuated auto-generated tracks in spaced languages, the AI translation model adds only punctuation and capitals to the raw cues (word cores must match exactly, else the part is dropped), in 250-word background parts through `AiKeyPacer`; answers are cached in `files/ai-sentence-breaks/` and applied before `SubtitleMerger`, so word timing never changes. "Hide sound descriptions" was off by default from the same day until the owner turned the default back on (2026-12-11, [spec](../../specs/2026-12-11-hide-sound-descriptions-on-by-default.md)); a saved choice is kept.
