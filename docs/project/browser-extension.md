# Browser extension: technical context

The Chrome extension in `browser-extension/` brings the app's learning to YouTube on a computer, ported from the app's
own code: the same caption capture, sentence joining, translation endpoints, AI prompt, word colors, English tagger and
grammar catalogue, review intervals and backup format. Its specs are `docs/specs/*-browser-extension-*.md`. It never
changes the APK, so a PR that only touches it, its specs and its tools takes `release:skip`. Port learner-facing
behavior from the app rather than inventing it, and say so in a spec. Android PRs don't have to update the extension:
it follows the app when its maintainer (@parastouh, named in `browser-extension/README.md`) ports a change. Core PR and
safety rules are in [AGENTS.md](../../AGENTS.md).

Bring DualSub Replay's way of learning from YouTube to the computer: watch real videos with the original subtitle
and its translation together, hear any line again with one click, understand every word, and keep the words worth
remembering.

Like the Android app, DualSub stays free and open source. It has no account, no ads, no tracking, no project server
and no required key. Learners on slow or filtered networks are first-class users: features must still work when a
service is slow or blocked, and must say so plainly when one fails.

The Android app is the reference for learner-facing behavior: colors, word help and practice. The browser
version changes only what the platform needs it to.

## Commands

```bash
cd browser-extension && node --test                       # all unit tests (test/*.test.js)
cd browser-extension && for f in $(find . -name '*.js'); do node --check "$f"; done   # syntax check
```

- Data: `python3 -I tools/english/build_extension_english_data.py <opennlp jar> <wordnet jar> browser-extension/data/learner-data`
  extracts the tagger model and WordNet lists; `python3 -I tools/english/build_extension_english_grammar.py . <commit>`
  regenerates the grammar catalogue. Never hand-edit generated files.
- Icons: `browser-extension/icons/logo.svg` is the app's logo (the same art as `site/favicon.svg` and the launcher icon)
  and the source of `icon16/32/48/128.png`; regenerate them with an SVG renderer that draws gradients, for example
  `python3 -I -c "import cairosvg; cairosvg.svg2png(url='logo.svg', write_to='icon128.png', output_width=128, output_height=128)"`
  (and the other sizes). ImageMagick without rsvg cannot read the SVG.
- Try it: `chrome://extensions` → Developer mode → Load unpacked → `browser-extension/`. After a change, press ↻ on the
  extension and reload the YouTube tab.
- Branded Google Chrome ignores `--load-extension`. Automated checks load the folder with the DevTools
  `Extensions.loadUnpacked` command (`--remote-debugging-pipe --enable-unsafe-extension-debugging`).
- YouTube returns empty caption replies to headless Chrome. Headless checks feed a sample track through the same
  `window.postMessage` the page hook sends. They never fake a user agent to get past YouTube's bot detection.

## Rules

These rules must never break:

- **Captions:** `page/hook.js` only reads `/api/timedtext` replies from the page's own player on YouTube hosts. It
  never changes a request, never sends the page's token anywhere, and only `postMessage`s the reply to the page's
  own origin. Its one request of its own is the original of a track the player asked for translated: the same
  YouTube address without `tlang`, once per address (as the app's page fetch).
- **Network:** only `background.js` makes requests (apart from the hook's one YouTube request above), and only to the
  hosts in `manifest.json`'s `host_permissions`.
  Never add a project server or a shared key. AI features use only the user's own key, kept in `chrome.storage.local`
  (never `sync`) and sent only to the chosen service; subtitle text goes to the model as JSON data, never as instructions.
- **Page text:** caption, dictionary and saved text always reaches the page through `textContent` or DOM nodes, never
  `innerHTML`. Wiktionary's HTML is parsed with `DOMParser`, which runs no scripts, and only its text is kept.
- **Data modules:** `data/*.js` hold the logic and stay free of DOM and page code so Node can test them. They add
  their names to `globalThis.DualSub`. Classic scripts share one global scope (content scripts, the service worker
  with its `importScripts`, and each page), so pages use those names through `DualSub.` and never redeclare them.
  `test/scopes.test.js` fails on a name declared twice in one group.
- **Saved words:** live in `chrome.storage.local` under `words`, read and written only through `data/vocabulary.js`.
  Keep old entries loadable: add fields with defaults in `savedWords()`, never rename them.
- **Android parity:** colors, part-of-speech rules and review intervals are ports of the Android code named in the
  file headers. Change them on purpose, say so in a spec, and keep the test that pins them.

## Stack

| Area | Current context | Source of truth |
| --- | --- | --- |
| Extension | Chrome Manifest V3, plain JavaScript, no build step | [manifest](../../browser-extension/manifest.json) |
| Tests | Node's built-in test runner and `node:assert` (`node --test`) | [tests](../../browser-extension/test) |
| Translation | Google Translate's web batch endpoints (`translate_a/t`, no key) | [background.js](../../browser-extension/background.js) |
| Dictionary | Wiktionary REST `page/definition` (English glosses for words of any language) | [background.js](../../browser-extension/background.js) |
| Word splitting | The browser's `Intl.Segmenter` (word granularity), which also splits Japanese and Chinese | [data/words.js](../../browser-extension/data/words.js) |
| AI translation | The user's own key: Gemini, OpenRouter, OpenAI (OpenAI chat API) or Claude (Messages API) | [translation/ai.js](../../browser-extension/translation/ai.js) |
| Anki | AnkiConnect version 6 at `http://127.0.0.1:8765` only | [background.js](../../browser-extension/background.js) |

## Components and their Android counterparts

| Extension | Role | Android counterpart |
| --- | --- | --- |
| `page/hook.js` | Page-world script: copies the caption tracks YouTube's player downloads | `WEB_CAPTION_CAPTURE_SCRIPT` in `ui/YouTubeWebScripts.kt` |
| `data/captions.js` | json3 parsing with word timing, cuts at sentence ends, joining pieces into sentences, active line, translation batches | `data/CaptionDocumentParser.kt`, `ui/TranslationCoordinator.kt` (`sentenceCaptionUnits`), `translation/GoogleWebTranslator.kt` (`googleBatches`) |
| `data/words.js` | Word tokens, part of speech and colors, Wiktionary meanings | `data/LanguageAwareTokenizer.kt` (`PartOfSpeech`, fallback rules) |
| `data/vocabulary.js` | Saved words storage, review intervals, JSON backup and Anki TSV in Android's formats | `data/SavedWord.kt` (`reviewInterval`), `data/VocabularyRepository.kt`, `data/PracticeTransfer.kt` |
| `data/english-tagger.js` | OpenNLP GIS model reader and part-of-speech tagger | `data/OpenNlpPosTagger.kt` (Android reads its packed form, `data/PosModel.kt`) |
| `data/english.js` | WordNet dictionary forms, CEFR-J levels, IPA, contraction split, morphemes for grammar | `data/EnglishLexicon.kt`, `data/EnglishMorphology.kt` |
| `data/english-grammar-match.js` | Pattern syntax, matcher, the 4 English rules, selection | `data/GrammarPattern.kt`, `data/GrammarMatcher.kt`, `data/EnglishGrammar.kt` |
| `data/english-grammar.js` | The 165 patterns and 172 explanations, generated by `tools/english/build_extension_english_grammar.py` | `data/EnglishGrammarCatalogue.kt`, `res/values/strings_grammar_en.xml` |
| `data/languages.js`, `data/language-codes.js` | The app's translation languages (generated) and their codes, default and Google codes | `translation/TranslationLanguages.kt`, `googleLanguageCode` |
| `translation/ai.js` | AI services, prompt, request batches, reply parsing, request pacing, cache size | `translation/AiSubtitleTranslator.kt`, `assistant/AiProvider.kt` |
| `background.js` | All network: translation, dictionary, AnkiConnect, opening the saved words tab | `translation/`, `data/AnkiConnectNotes.kt` |
| `ui/content.js`, `ui/content.css` | Overlay, transcript panel, word card on the watch page, in Android's dark teal look | `ui/LearningPlayerRoot.kt`, `ui/WordLearningSheet.kt`, `ui/SubtitleColors.kt` |
| `ui/guide.*` | Guide: watching, word help, AI setup per service, error table; opens on install | `GuideScreen`, `strings_ai.xml` (`ai_setup_step_*`) |
| `ui/theme.css` | The extension pages' shared colors | `ui/SubtitleColors.kt` |
| `ui/saved-words.*` | Saved words list and Practice | `ui/SavedWordsScreen.kt` |
| `ui/popup.*` | Translation language, subtitle size and the way to Saved words | Settings → Captions & translation, Reading (Text size, Fullscreen text size) |
| `data/text-size.js` | Subtitle size range, stored values, the size the overlay uses | `MIN_FONT_SCALE`, `normalizeFontScale` in `ui/DualSubUiState.kt`, `ui/FullscreenTextSize.kt` |

## Captions

The YouTube page player's own caption download is the only source. `page/hook.js` runs in the page's world at
document start, wraps `XMLHttpRequest` and `fetch`, and copies replies from `/api/timedtext` that have no `tlang`
(YouTube's own translations are skipped) and are up to 8 MiB. Those requests already carry the page's cookies and
proof-of-origin token, which YouTube now demands. The player only downloads captions while CC is on, so
`ui/content.js` presses CC once per video if it is off, and hides YouTube's own caption window while DualSub's
overlay shows. Only json3, the format the desktop player asks for, is parsed.

Found testing in a real Chrome (2026-11-23 to 25, [spec](../specs/archive/2026-11-23-browser-extension-review-changes.md)):

- With YouTube's auto-translate on, the player downloads only the translated track (`tlang`). The hook then asks once
  for the same address without `tlang`, from the page, and gets the original.
- After a page reload YouTube can show CC as on without loading the track. After 5 s without captions, CC is turned
  off and on once.
- During an ad (`#movie_player.ad-showing`) the page's video is the ad: the overlay is empty, and the wait for captions
  restarts after it. The ad's own captions carry another video id and are ignored.
- After the extension is reloaded or updated, the old content script stays in open tabs without an extension context.
  It removes its panel, overlay and card and stops its timer, so the new one works alone.
- Automatic tracks without word timing share each piece's time evenly among its words (the app's
  `estimateWordTimings`), so AI sentence splitting works for them too.

## Translation and word help

- Google's batches and the AI's requests start with the part being played (or the address's `t=` time before the
  player jumps), so a video opened from a saved word is translated there first
  ([spec](../specs/archive/2026-11-21-browser-extension-android-look-guide-and-playing-first.md)).
- Caption pieces are joined into sentences before anything else (`sentenceLines`, Android's `sentenceCaptionUnits`;
  [spec](../specs/archive/2026-11-21-browser-extension-whole-sentence-translation.md)). Rows, replay and translation all use sentences, like
  Android's Whole sentence format. Translating pieces alone gave broken Persian.
- Lines are translated in batches of at most 50 texts and 4,000 characters. The first endpoint that answers wins.
- Google's dictionary endpoint (`translate_a/single`) answered 429 or was refused on the contributor's network
  (2026-11-21), so meanings come from Wiktionary. The caption language's entries come first; Translingual entries
  are skipped.
- The word card shows the translation as soon as it arrives. Each line's words are translated in one request when
  the line starts playing. A hover starts the dictionary lookup, and the first line's first word opens the
  connection when captions load. Lookups are cached per video (`lookups` in `ui/content.js`).

## AI translation

Toolbar menu → Translate subtitles with → AI translation ([spec](../specs/archive/2026-11-21-browser-extension-ai-subtitle-translation.md)).
Google translates every line, while at the same time `translation/ai.js` batches the sentences into requests of 60
sentences or 6,000 characters, each with the 4 sentences before it as context. The batch at the playing time goes
first. The prompt is Android's, except that a piece of a longer sentence is translated on its own and never moves
meaning into another line's translation (version 3, [follow-up](../specs/archive/2026-11-21-browser-extension-ai-subtitle-translation.md)). Each answered line replaces Google's, Google keeps what the AI leaves
out. A busy service is asked again after 1 s and 3 s, then after a 30 s rest while Google's lines show, as Android
does; other failures stop the AI for that load. The service, key and model live in `chrome.storage.local.ai`
(never synced), and the key is sent only to that service's API host. Answers are kept per sentence under `aic:` keys
in `chrome.storage.local` (prompt version, service, model, languages and text), so only missing sentences are sent.
Each cache entry keeps its write time; once `storage.local` passes 80% of its quota, the oldest cached answers are
dropped until half is free (`aiCacheToDrop`), never saved words or settings. Every request to the service, retries
too, waits its turn so one key and model get at most 10 requests in any minute, the app's budget (`AiKeyPacer`;
`aiPacerWait`). The turns are kept in the service worker's memory.

## Translation languages

The menu offers the app's 102 languages in its order (`data/languages.js`, generated from `TranslationLanguages.kt`
by `tools/build_extension_languages.py`). Until the user picks one, the target is the browser's language
(`chrome.i18n.getUILanguage()`) when the app offers it, else English (`defaultTarget` in `data/language-codes.js`,
the one function the page, the menu and the service worker use). Codes are the app's: `zh` is Simplified Chinese and
`zh-TW` Traditional; Google is sent `zh-CN` for `zh` (`googleTarget`), and a `zh-CN` stored by earlier versions reads
as `zh`.

## Word card

Pronounce uses Google's voice (`translate_tts`, as Android's `GoogleWebSpeech`), played as a `data:` URL on the page,
and the browser's `speechSynthesis` when that fails. A second word clicked in the same line selects the phrase between
the two. Words selected with the mouse in one line open the card for them (`drawnLines` keeps each drawn line's
tokens; `selectedTokens` widens the range to whole words), and ☆ on a row opens it for the whole line, with the row's
translation and no dictionary. Pressing the mouse on a line pauses the video, so the line stays put while words are
selected. The card's meaning is a `textarea` (YouTube's shortcuts skip form fields, not `contenteditable`) and the card
has a note; they go into the saved word's existing `translation` and `notes`
([spec](../specs/2026-12-05-browser-extension-phrases-edited-meanings-and-notes.md)). English lines are tagged by the service worker with Android's OpenNLP model and analyzed as on Android: WordNet
dictionary forms, CEFR-J levels, IPA, and the grammar points of the clicked word in its sentence
([spec](../specs/archive/2026-11-21-browser-extension-english-grammar-points.md)). The data in `data/learner-data/` is extracted by
`tools/english/build_extension_english_data.py` from the same Maven Central jars as Android's build; the catalogue is generated
from the Android source by `tools/english/build_extension_english_grammar.py`.

## Subtitle size

The menu's **Subtitle size** and **Fullscreen subtitle size** sliders are the app's Text size and Fullscreen text size:
80% to 200% of the overlay's 24 px original and 20 px translation, 100% by default. Fullscreen follows the normal size
until it is moved. Both live in `chrome.storage.sync` (`textScale`, `fullscreenTextScale`), saved when a slider is
let go; the content script sets `--ds-text-scale` on the overlay and again on `fullscreenchange`
([spec](../specs/2026-12-11-browser-extension-subtitle-size.md)). The transcript panel keeps its size.

## Listening tools and quick settings

The panel's sliders button opens a settings sheet in place of the list: target language, Google or AI, both subtitle
sizes (the overlay follows while a slider moves), and two learning options that the toolbar menu also has. Options
live in `chrome.storage.sync`: `blurTranslations` (false by default) blurs translations on the video and in the list
until pointed at; `shortcuts` (true by default) turns on A, S and D for the previous sentence, the same sentence and the
next one, read from `KeyboardEvent.code` with no modifier and never inside a form field or while composing text
(`data/captions.js` `stepLine`). Dragging the handle above the overlay saves `overlayLift`, the overlay's bottom as a
share of the player's height (2% to 90%, `data/text-size.js` `normalizeOverlayLift`); double-clicking the handle, or
**Reset position** in the menu, removes it. Scrolling the list stops it following the video until **Back to the
playing line** is clicked; clicking a row follows again. Icons are inline SVG built with `createElementNS`
([spec](../specs/2026-12-11-browser-extension-listening-tools.md)).

## Spoken word

Auto-generated json3 pieces keep their chunk times (`words`). Pieces are cut at sentence ends inside them before
joining ([spec](../specs/archive/2026-11-21-browser-extension-spoken-word-and-sentence-splits.md)). The content script underlines the latest
word whose time has come, every 150 ms.

## AI sentence splitting

With AI translation on, a track without punctuation and with word timing is split into sentences by the AI, in the
same requests that translate it (`aiSegment`, chunks of up to 300 words cut at long pauses, cached under `ais:` keys).
Each chunk's lines replace the ones in its time range. A line keeps the AI's punctuated text only when it has the
same words ([spec](../specs/archive/2026-11-21-browser-extension-ai-sentence-splitting.md)). Rows live on their line objects, so translations
for replaced lines go nowhere.

## Part of speech

`data/words.js` ports Android's `PartOfSpeech` colors and the fallback rules of `LanguageAwareTokenizer` (closed-class
word lists, then suffixes) for English, and its Japanese particle, adjective and verb-ending rules. Words of other
languages get `other`. English lines are then recolored by the tagger once the service worker has analyzed them.
Android's other analyzers (OpenNLP for Spanish and German, Kuromoji, jieba) are not ported yet. Colors are made for dark backgrounds and are mixed 55% toward black on light ones, matching Android's
45% darkening.

## Saved words and practice

`chrome.storage.local.words` is an array, newest first. Each entry holds `id` (word + sentence, so saving the same
word from the same line updates it; an imported word keeps its Android id), `word`, `pos`, `translation`, `meanings`,
`sentence`, `sentenceTr`, `lang`, `target`, `videoId`, `title`, `time`, `end`, `added`, `dueAt`, `intervalMs`, and
the optional `notes`, `base`, `ipa`, `level`, and FSRS-5 fields (`fsrsStability`, `fsrsDifficulty`, `fsrsReps`,
`fsrsLapses`, `fsrsLastReviewAt`). Export and import use Android's JSON backup v1 and Anki TSV
([spec](../specs/archive/2026-11-21-browser-extension-word-card-and-practice-parity.md)), so words move between the phone and the browser. Practice shows due words, oldest first, and
uses Android's FSRS-5 scheduler (`FsrsScheduler.kt`): Again 10 min; Hard, Good and Easy start at 1, 3 and 16 days for a new word and adapt to stability, difficulty, elapsed time and lapses on later reviews (capped at 10 years). Legacy cards without FSRS fields seed stability from `intervalMs`.
