# Translation

Part of the [technical context](../tech-stack.md). Paths are relative to
[`app/src/main/java/com/kienhoang/dualsubreplay`](../../../app/src/main/java/com/kienhoang/dualsubreplay).

## Component boundaries

- `translation/OnDeviceTranslator.kt` uses downloadable ML Kit models (59 languages) with memory
  and disk caches, plus bundled HanLP `zh-s2t.txt`/`zh-t2tw.txt` conversion (`data/ChineseScriptConverter.kt`,
  `BackgroundLoaded`) for offline Traditional Chinese (`zh-TW`) and Mozilla's Bergamot engine
  (`translation/BergamotCatalog.kt`, `BergamotModelStore.kt`, `BergamotNative.kt`, `BergamotTranslator.kt`,
  `Releasable` via `BackgroundMemory`) for 6 extra offline languages (`az`, `bs`, `eu`, `ml`, `sr`, `ug`) on
  64-bit devices in the GitHub build only (66 offline languages total; 60 on 32-bit devices and in the Google
  Play build, [spec](../../specs/2027-01-01-play-without-mozilla-engine.md)). Extra Mozilla models download on demand
  from Firefox Remote Settings with SHA-256 verification into `filesDir/translation-models/` (excluded from
  backups and device transfers), and pairs without English pivot cleanly through English with ML Kit.
  `ui/PlaybackTranslation.kt` and `TranslationCoordinator.kt`
  support playback-prioritized work; obsolete loads must not update current state.
  It also lists, downloads and removes whole languages for the
  Settings → Captions & translation → Languages on this device screen (`ui/LanguageDownloads.kt`).
  Languages download only when needed (owner decision 2026-12-07,
  [spec](../../specs/2026-12-07-offline-languages-on-demand.md)): "Preload translation models
  in background" is off by default, and onboarding, app start and per-video Wi-Fi warm-ups all
  follow it.
- `translation/GoogleWebTranslator.kt` is the default engine (Settings →
  Captions & translation → Google Translate, `translation/TranslationEngine.kt`). It calls Google Translate's
  unofficial web endpoints with its own caches, sending upcoming sentences in one batch request
  (`translatePlaybackWindow`'s `prefetch`) and retrying short outages; `SubtitleTranslationPipeline` routes every
  translation through the chosen engine. `prefetchInBackground` translates minutes 2 to 5 one request
  at a time while the video plays; the window itself (the next minute) is translated also while paused. A line Google leaves blank is asked again alone and, if still blank, translated on the
  device by itself. If Google repeats a line in a foreign script, the remaining individual attempts
  use automatic source detection. Only an unresolved line adds an echo warning to the problem log
  ([recovery spec](../../specs/2026-12-27-google-echo-recovery.md)).
  A failure moves that video off Google (`DualSubUiState.onDeviceFallback`): the
  page fetches YouTube's own translation of the caption track (`data/PageTranslationSource.kt`,
  `webPageTranslationScript`, matched to rows by `ui/YouTubeTranslation.kt`; see the
  [YouTube translation spec](../../specs/archive/2026-10-19-youtube-translation-fallback.md)) and rows it does
  not cover translate on the device. It shows `ui/OnlineTranslationNotice.kt`'s top-right icon, and
  checks Google again every 2 minutes; the next load tries Google first (on mobile data, right after a
  failure there, it starts without Google and checks it at once). A row waits for Google only
  `translation/GoogleWait.kt`'s `googleWaitMs` (Settings → Captions & translation → Wait for Google): `awaitWithin`
  then moves the video off Google while the request runs on in the load's supervisor scope, and its
  answer brings the video back to Google (see the
  [quick switch spec](../../specs/archive/2026-10-19-quick-switch-when-google-is-slow.md)). See the
  [blank-lines spec](../../specs/archive/2026-10-09-google-blank-lines-and-five-minutes-ahead.md).
  See the [spec](../../specs/archive/2026-10-05-opt-in-google-translate.md).
  When the captions are already in the language to translate to, Google is asked with `sl=auto`
  (`googleSourceCode`), so lines in another language, such as an English clip in a Vietnamese video, are
  translated and the rest come back unchanged (owner request 2026-12-09,
  [spec](../../specs/2026-12-09-translate-other-language-lines-in-same-language-videos.md)).
- [Selected words](../../specs/2026-12-30-google-word-lookups.md) in the player and Explore use
  `GoogleWebTranslator.translateSelection`. For a word made of letters and combining marks,
  the single-text address returns the translation, dictionary and alternatives together.
  Only a sole dictionary entry scoring at least 0.5 for that exact form can replace the main
  translation, and Google must also list it as an alternative. Word cache keys are separate
  from subtitle keys. An unavailable dictionary or a two-second timeout falls back to ordinary
  translation without changing the preferred subtitle address.
- [Other meanings](../../specs/2026-12-28-other-meanings-in-word-popup.md) stay off by default.
  `GoogleWebTranslator.otherMeanings` reuses the word reply in memory. On a cache miss it can
  make one extra request after the main meaning appears, only while enabled and on Google.
  It never retries or counts as a Google failure.

## AI subtitle alignment

[Each timed row has its own ID](../../specs/2027-01-01-ai-subtitle-row-alignment.md).
The input group number keeps rows of a sentence together for context. Both streaming
and complete replies use the same reader to collect one translation per ID. A sentence
with a missing row or a clearly misplaced name or number stays with the fallback.
The player applies the AI row breaks even when the earlier wording was identical.

## Invariants

- [Play review candidate](../../specs/2026-12-18-play-review.md) overrides the GitHub defaults below. Play uses device translation and omits generative AI, lyrics lookup and caption URL retries.

- Translation uses Google Translate's unofficial web endpoint by default (`translation/GoogleWebTranslator.kt`, owner decision 2026-10-05); Settings → Captions & translation switches to on-device ML Kit (`translation/OnDeviceTranslator.kt`). No user-provided/developer-provisioned service key is ever required; YouTube's internal client key handling is an extraction detail, not a key the user sets up. Settings → Captions & translation → Translate subtitles with is one choice, listed first in the section (owner request 2026-10-28, `SubtitleTranslator`): Google (default), AI translation (best quality: Google's lines while the AI is loading), AI only, or on this device only (no "beta" label, owner decision); only the chosen translator's settings show below it. The AI choices ([spec](../../specs/archive/2026-10-28-ai-subtitle-translation.md)) let the AI assistant's service and keys translate, with the AI assistant's model unless another is chosen (`translation/AiSubtitleTranslator.kt`: windows of sentences split into their rows plus earlier sentences as context, one translation per row in JSON); with Google while waiting, Google's lines show first and each sentence switches to the AI's as soon as the streamed reply contains it, while AI only waits for the AI (owner request 2026-10-28); Google keeps whatever the AI leaves out or fails on, and the assistant cannot change this setting. A row the AI writes in the source language instead of translating (a copy, or the source cleaned up) is never shown or cached: those sentences are asked once more in one request, then left to Google (`translation/AiTranslationLanguageCheck.kt`, owner report 2026-12-11, [spec](../../specs/2026-12-11-ai-translation-in-source-language.md)). A reply that is not the JSON asked for is read as a bare list when it is one, else asked once more with a stricter instruction; Gemini/OpenAI's `json_schema` steps down to `{"type":"json_object"}` before dropping `response_format`, remembers a lower level only when it works, logs format fallbacks and privacy-safe reply-shape diagnostics to `ProblemLog` (`ProblemArea.AI_TRANSLATION`), and when the AI answered but unusably, the notice says the key works (owner reports 2026-12-11 and 2026-12-17, [spec](../../specs/2026-12-11-ai-reply-not-json.md), [follow-up](../../specs/2026-12-17-ai-json-fallback-and-steady-status.md)). Settings → Captions & translation → AI thinking for translation (owner request 2026-11-02, [spec](../../specs/archive/2026-11-02-ai-translation-thinking.md)) is Off by default, or Low or Medium (no High: long windows would time out), shown only for Gemini and OpenAI; each level keeps its own translation cache, and the assistant may change it after the user's tap. When Google still fails after its retries (1 s, 3 s, 7 s; none for a block), that video uses YouTube's own translated captions, as LingoTube does (owner decision 2026-10-19, [spec](../../specs/archive/2026-10-19-youtube-translation-fallback.md): the page fetches the track with `tlang`, `PageTranslationSource`), and quietly translates on-device what YouTube does not cover; a top-right icon explains why (naming the Google address and status), and Google is checked again every 2 minutes and on every load. A row never waits long for Google (owner decision 2026-10-19, [spec](../../specs/archive/2026-10-19-quick-switch-when-google-is-slow.md)): after Settings → Captions & translation → Wait for Google (Automatic: 2 s on mobile data, 4 s on Wi-Fi; or 2, 4, 8 s) the video switches the same way while Google's request runs on, and goes back to Google, replacing the shown lines, once it answers; an unreachable address hands over to the next, and the address that last worked is tried first, kept across restarts in `google_addresses` preferences for translation and voice alike (owner request 2026-10-19, [spec](../../specs/archive/2026-10-19-remember-working-google-address.md)); after a failure on mobile data the next load on mobile data starts without Google and checks it as soon as a row plays. A line Google leaves blank is asked again alone at each address and, if still blank, only that line translates on-device; a reply with every line blank counts as a refusal. While a video plays, minutes 2 to 5 are translated in the background, one request every 3 s (owner decision 2026-10-09, [spec](../../specs/archive/2026-10-09-google-blank-lines-and-five-minutes-ahead.md)); the current minute is translated also while paused (owner request 2026-10-27, [spec](../../specs/archive/2026-10-27-translate-while-paused-and-fullscreen-menu.md)). See the [Google Translate spec](../../specs/archive/2026-10-05-opt-in-google-translate.md). The "Translate to" list (`TranslationLanguages`) holds ML Kit's 59 languages, offline Traditional Chinese (`zh-TW`, via ML Kit `zh` + bundled HanLP `zh-s2t.txt`/`zh-t2tw.txt`), 6 Mozilla Firefox Translations (Bergamot) offline languages on 64-bit devices (`az`, `bs`, `eu`, `ml`, `sr`, `ug`; [spec](../../specs/2026-12-31-more-offline-languages.md)), plus the remaining online-only languages (`onDevice = false, bergamotOnDevice = false`, owner pick 2026-11-02, [spec](../../specs/archive/2026-11-02-azerbaijani-and-online-only-languages.md)): those remaining online-only languages never move to the device; after a Google failure their rows take YouTube's translation, else ask Google again, a line Google leaves blank stays blank, and "On this device only" shows `status_translation_needs_online` instead of translating. Chinese is two entries (owner pick 2026-11-20, [spec](../../specs/archive/2026-11-20-simplified-and-traditional-chinese.md)): "Chinese (Simplified)" keeps the old code `zh`, and "Chinese (Traditional)" is `zh-TW` (on-device via ML Kit + HanLP on every CPU). A language to translate to goes through `TranslationLanguages.targetCode` (keeps `zh-TW`); captions and the learning language keep `normalize` (base `zh`).

## Character names in AI subtitles

The [automatic glossary](../../specs/2027-01-01-video-character-glossary.md)
uses the existing AI subtitle request. An optional final item with ID zero
lists up to eight source and target name pairs. Positive IDs carry subtitles.
Only spellings present in the same accepted row can enter the glossary.
The app sends up to 16 pairs as quoted guidance in later batches. It never
edits the original captions or requests a separate name lookup.

`VideoTranslationModel` includes the video ID in local cache keys for both
the glossary and the translations it influences. The existing cache limits,
model, thinking level and language separation apply. The video ID stays out
of the prompt. Cached names can be evicted just like cached lines.

## Explore web video captions

GitHub build only: the browser's files are in `src/github`, with an empty stub in `src/play`
([spec](../../specs/2026-12-31-explore-shelves-in-play-build.md)). Explore installs `WebBrowserScripts` at document start in HTTPS frames on supported
WebViews. The hook observes subtitle responses from fetch and XHR, including
ASS/SSA used by canvas players. `WebSubtitleParser` keeps timed dialogue and skips
WebVTT sprite references. The hook also skips those references in text tracks.
Only nonempty tracks reach translation, and a manually attached file takes priority.
Streaming players add cues to a text track in parts. The hook sends the track again
when its list changes, and the session keeps the translations it already has.
`joinTrackParts` puts the parts of one track in one list, in order of time, also after seeking back; a
line that two parts share, or that was cut in two where a part ends, is listed once. A part that says
something else at the same times is another track and replaces it. `WebSubtitleTracks` keeps tracks apart
by language and by where they came from (`webTrackSource`, never a signed address), so two tracks in one
language are not mixed, and shows the one that began last. Parts that count from zero are placed by their
`X-TIMESTAMP-MAP` ([spec](../../specs/2026-12-31-explore-join-subtitle-parts.md)). No site names or rules
for single sites belong here. When a page or live captions give one line at a time,
`WebHeardLines` keeps each line with the time it came up, so the list grows as the video plays and a
line can be played again. `heldLineIndex` keeps a finished line on screen through short pauses.
Run `tools/test_explore_web_subtitles.cjs` with Node, Playwright and Chromium to
check the embedded player bridge offline.

## Explore web reading

WebTranslateSheet starts with Bilingual Read selected. The recommendation stays with that mode when the checkmark moves. PageTranslationDraft holds edits until Translate or Apply. Closing drops the draft. Automatic translation applies only to the chosen HTTPS host in this tab. Reader, scan and file shortcuts take the language pair without enabling automatic translation. Translate selection is the fourth shortcut.

The browser reader uses a run number to discard old results. WebBrowserScripts observes visible text, new nodes and open shadow roots. WebBrowserSession bounds concurrent translation batches and retries missing results once. The browser acknowledges rendered passages separately from translation requests. A page or language change starts a new run. Reader requests use the existing Explore translator. Automatic reading is opt-in for the current HTTPS host and session. Embedded documents, canvas and image text can be inaccessible.

ReadingWebView enables selection in top-level page text by default. WebSelectionScripts restores native selection and copy for prose. The Android tap detector and WebView's floating selection callbacks both feed PageWordBar. Chromium moves the selection bounds during handle drags and prepares a menu on release. Keep the native selection alive and return its toolbar for editors, unsupported ranges or more than 400 characters. Chromium prepares no new menu after a scroll, so ReadingWebView asks again once the page rests and shows the bar only if the text is unchanged. The bar uses the reader's language pair for quick translation and Anki. A site's declared language is only a guess, because it is often the menus' (an English chapter under Indonesian buttons was read by an Indonesian voice): pageTextLanguage in data/LyricsLanguage.kt checks it on the phone against the text and the prose around it, for the voice, translation, dictionaries, Anki and Bilingual Read. The speech preference applies to single words in both languages. No page bridge can trigger these actions. Run tools/test_web_selection.cjs with Chromium for the gesture and language fixtures.

The fixture in tools/test_explore_reader.cjs runs with Playwright and Chromium. Set CHROMIUM to a local Chromium executable if needed. WebBrowserSessionTest covers retries and reader feedback. ExploreStudy shares timed practice with StudyPlaybackDriver. ExplorePlaces stores explicit bookmarks and local video layout preferences outside Android backups. The Continue learning section uses existing browser tabs without retaining a second browsing log.

Explore matches the saved source to track metadata, a language query parameter
or a subtitle filename. Up to 20 detected tracks stay in memory per page for
switching languages. Unlabeled tracks can supply a fallback. The page reader has
separate language choices. The video panel opens the shared Quick settings dialog.
When the page has no accessible video, replay and pause can reach a direct HTTPS
player frame that announced a video. Only playback commands cross that boundary.

## Novel reader in Explore (GitHub build)

In Translate page, Novel reader takes a text snapshot from the current WebView. NovelChapter reads only the visible text and ordinary previous and next links, with no code for a single site. The languages come from Translate page. Chapter links must be HTTPS on the same host and port. Follow them in the existing browser. ExplorePlaces stores a paragraph index only for an explicit bookmark.

NovelHost also opens a picked file or recognizes the visible WebView on request. NovelBook processes bounded UTF-8 text and EPUB spine documents without running any file content. NovelSource rasterizes one PDF page at a time. ScreenTextReader shares its ML Kit recognizer setup with still images. No screen capture service runs. NovelStudy uses ExploreActions for visible text and remembers translations only while the page is open. One explicit AI tap sends the top paragraph and glossary to the configured translation model. Test extraction with tools/test_novel_reader.cjs.
