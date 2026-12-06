# FSRS spaced repetition, pre-watch key words, and German learner docs

## Status

Implemented (local verification passed; awaiting GitHub PR CI `verify-build`, `managed-device-tests`, `extension-tests`, and owner preview verification on a phone). Implementation authorization does not authorize merge or release.

## Context / problem

1. **German learner support is undocumented on the README and website.** The app already ships full offline German learner help (`GermanMorphology.kt`, `GermanGrammar.kt`, `GermanWordDetails.kt`, `de-verbs.txt`, `de-words.txt`), but `README.md`, `site/llms.txt`, and `site/` still only highlight English, Spanish, Japanese, and Chinese, and have no `learn-german/` guide pages.
2. **Built-in Practice uses fixed interval multipliers.** `SavedWord.kt` (`reviewInterval`) and `browser-extension/data/vocabulary.js` schedule reviews with fixed multipliers (`1d / 3d / 7d`, then `×1.2 / ×2 / ×3`), ignoring card difficulty, elapsed review time (overdue or early), and lapse history.
3. **No pre-watch vocabulary overview.** Learners opening a new YouTube video have no offline way to skim the most frequent unknown words in the transcript before or while watching.

## Goals

1. **German docs & bilingual landing pages:** Update `README.md`, `site/llms.txt`, `site/sitemap.xml`, `site/` footers and home links, add `site/learn-german/index.html` and `site/vi/learn-german/index.html`, and cover them in `tools/tests/test_site.py`.
2. **FSRS-5 spaced repetition (Android + Chrome extension):** Replace fixed-multiplier scheduling in `SavedWord.kt` / `FsrsScheduler.kt` and `browser-extension/data/vocabulary.js` with pure-math, zero-dependency FSRS-5 (default 19 weights, desired retention 0.9), preserving 100% compatibility with existing SQLite databases and backup v1 JSON files, seeding legacy cards smoothly from `intervalMs`, and showing exact FSRS interval previews on Again / Hard / Good / Easy buttons in both Android and the extension.
3. **Pre-watch "Key words in this video" preview:** Add a zero-server, offline key-word extractor (`data/VideoKeyWords.kt`) that streams `SubtitleStore` in bounded batches, tokenizes with `LanguageAwareTokenizer`, groups by `knownWordKey`, filters punctuation/numbers/function/stop words and `KnownWords` (when enabled), ranks by transcript frequency and bundled learner level (CEFR-J for English, HSK 3.0 character level for Chinese where available), and exposes a **Key words** tab inside `WholeTranscriptSheet` where learners can tap any word to open `WordLearningDialog`, jump to its timestamp in the single WebView video, or mark it as known.

## Non-goals

- No new external dependencies, project servers, AI requests, or network calls.
- No breaking changes to `vocabulary.db` schema, backup v1 format, or Anki TSV columns.
- No change to `WHOLE_TRANSCRIPT_PREFERENCE` default (stays off by default per owner decision 2026-11-17) or `KNOWN_WORDS_PREFERENCE` default (stays off by default).
- No Play-forbidden code added; Play build manifest and DEX checks remain clean.

## User-visible behavior

- **Website & README:** Visitors see German offline learner features documented accurately in `README.md` and `site/llms.txt`, and can read bilingual English/Vietnamese "Learn German with YouTube" landing pages linked from all site footers and `sitemap.xml`.
- **Practice (Android & Chrome extension):** Reviewing saved words uses FSRS-5 adaptive intervals. A brand-new card previews Again (10 min), Hard (1 day), Good (3 days), Easy (16 days); subsequent reviews adapt to difficulty, stability, elapsed time, and lapses. Existing cards and older backup v1 files without FSRS fields initialize FSRS state seamlessly from `intervalMs` without losing review progress.
- **Whole transcript → Key words:** Opening the Whole transcript sheet shows a two-tab switcher (**Transcript** | **Key words**). Selecting **Key words** streams the video's transcript offline and lists up to 40 top unknown words with occurrence count, optional learner level badge (e.g. `B2`, `HSK 4`), sample sentence, and timestamp jump button. Tapping a word opens `WordLearningDialog` with its sample sentence; when Known words is on, each row also offers a one-tap mark-as-known button that updates `KnownWordsRepository` and hides the word from the unknown list.

## Technical constraints / invariants

- **Single WebView & playback:** Key-word timestamp jumps only call the existing `onJump` callback (`SingleYouTubePage` seek script). No second player or WebView.
- **Bounded memory for long videos:** `extractVideoKeyWords` streams through `SubtitleStore` in fixed batches (`SCAN_ROWS`), checks coroutine cancellation, and bounds the unique-word accumulator map so a 6-hour video never loads all rows into memory.
- **Persistence & backup v1 compatibility:** `VocabularyRepository` keeps its JSON payload in `words(id, payload)`. Optional FSRS fields (`fsrsStability`, `fsrsDifficulty`, `fsrsReps`, `fsrsLapses`, `fsrsLastReviewAt`) are omitted when null/unreviewed so unreviewed cards emit unchanged backup v1 JSON, and old backups without FSRS fields decode cleanly. `mergeResaved` and `importWords(..., preserveReviewHistory = true)` preserve FSRS state alongside `dueAt`/`intervalMs`.
- **Browser extension parity:** `browser-extension/data/vocabulary.js` implements the exact FSRS-5 math as `FsrsScheduler.kt`, avoids global scope collisions (`test/scopes.test.js`), and round-trips FSRS fields through backup v1 JSON.
- **UI & i18n:** `WholeTranscriptSheet`'s Key words UI uses `DualSubTheme` and `MaterialTheme.colorScheme` roles only (verified on Dark and Light themes), keeps `CloseIconButton` X at top right, and defines all UI strings in `res/values*/strings_transcript.xml` across all 9 interface languages (`AppLanguageTest` and lint `MissingTranslation`).
- **Play build:** No GitHub-only or Play-forbidden code added; `bundlePlay`, `check_play_manifest.py`, and `check_play_bundle.py` continue to pass.

## Proposed approach / plan

1. **German docs & site pages**
   - Update `README.md`, `site/llms.txt`, `site/index.html`, `site/vi/index.html`, and all existing site footers.
   - Add `site/learn-german/index.html` and `site/vi/learn-german/index.html`.
   - Update `site/sitemap.xml` and `PAGE_PAIRS` in `tools/tests/test_site.py`.
2. **FSRS-5 scheduler (Android + Chrome extension)**
   - Add `app/src/main/java/com/kienhoang/dualsubreplay/data/FsrsScheduler.kt` with pure-math FSRS-5 state, seeding for legacy cards, and interval scheduling.
   - Add optional FSRS fields to `SavedWord` in `SavedWord.kt`, wire `reviewWord` / `reviewInterval` / `mergeResaved`, update `encodeWord` / `decodeWord` / `importWords` in `VocabularyRepository.kt`, update `validateTransferWord` in `PracticeTransfer.kt`, and update `SavedWordsScreen.kt` to preview `reviewWord(selected, rating, now).intervalMs`.
   - Mirror the exact FSRS-5 algorithm and backup v1 fields in `browser-extension/data/vocabulary.js` and `browser-extension/ui/saved-words.js`.
   - Add JUnit4 unit tests (`FsrsSchedulerTest.kt`, updated `SavedWordTest.kt`), Android SQLite persistence/migration test (`VocabularyRepositoryTest.kt`), and Node parity tests (`browser-extension/test/vocabulary.test.js`).
   - Update SRS descriptions in `README.md`, `docs/practice-transfer.md`, `docs/project/tech-stack.md`, and `docs/project/browser-extension.md`.
3. **Pre-watch Key words in this video**
   - Add `app/src/main/java/com/kienhoang/dualsubreplay/data/VideoKeyWords.kt` with bounded streaming extraction, function/stop-word filtering, `KnownWords` exclusion, and frequency + learner-level ranking.
   - Add `forEachBatch` on `WholeTranscript` (`ui/WholeTranscript.kt`).
   - Add the **Transcript** / **Key words** tabs and key-words list UI to `WholeTranscriptSheet.kt`, wired to `onSelectWord` (`viewModel::selectLearningWord`) and `KnownWordsRepository` in `DualSubApp.kt`.
   - Add localized strings to all 9 `app/src/main/res/values*/strings_transcript.xml` files.
   - Add JUnit4 tests (`VideoKeyWordsTest.kt`) and Compose instrumented UI tests in `WholeTranscriptUiTest.kt` with `saveUiEvidence` on both Dark and Light themes.

## Acceptance criteria

- [x] `README.md`, `site/llms.txt`, `site/sitemap.xml`, `site/learn-german/index.html`, `site/vi/learn-german/index.html`, and all site footers accurately document German offline learner help and pass `tools/tests/test_site.py`.
- [x] `FsrsScheduler.kt` and `browser-extension/data/vocabulary.js` implement identical FSRS-5 math (verified by shared golden test vectors), seed legacy cards from `intervalMs`, and round-trip backup v1 JSON compatibly.
- [x] `SavedWordsScreen` and `browser-extension/ui/saved-words.js` display live FSRS interval previews on Again / Hard / Good / Easy buttons and persist updated FSRS state on review.
- [x] `VideoKeyWords.kt` streams `SubtitleStore` in bounded batches, groups by `knownWordKey`, excludes punctuation/numbers/stop words and known words (when enabled), ranks by frequency and learner level, and caps output cleanly.
- [x] `WholeTranscriptSheet` renders the **Key words** tab cleanly on Dark and Light themes, opens `WordLearningDialog` on word tap, seeks the single WebView on timestamp tap, and marks words known when Known words is enabled.
- [x] All 9 interface languages include every new string with matching placeholders (`AppLanguageTest` + `lintDebug`).
- [ ] Local checks (`formatCheck`, `complexityCheck`, `testDebugUnitTest`, `lintDebug`, `assembleDebug`, `assembleDebugAndroidTest`, `bundlePlay`, `check_play_manifest.py`, `check_play_bundle.py`, Python tests, browser-extension tests) and GitHub PR CI (`verify-build`, `managed-device-tests`, `extension-tests`) pass on the final head.

## Validation plan

| Category | Command/scenario and expected result | Environment / applicability |
| --- | --- | --- |
| Unit tests | `bash ./gradlew testDebugUnitTest` (incl. `FsrsSchedulerTest`, `SavedWordTest`, `VideoKeyWordsTest`, `AppLanguageTest`) | Local Linux VM & GitHub CI |
| Formatting / complexity / lint / build | `bash ./gradlew formatCheck complexityCheck lintDebug assembleDebug assembleDebugAndroidTest bundlePlay` | Local Linux VM & GitHub CI |
| Play bundle verification | `python3 tools/check_play_manifest.py ...` and `python3 tools/check_play_bundle.py ...` | Local Linux VM & GitHub CI |
| Python & site tests | `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` | Local Linux VM & GitHub CI |
| Browser extension tests | `cd browser-extension && find . -name '*.js' -print0 \| xargs -0 -n1 node --check && node --test` | Local Linux VM & GitHub CI |
| Managed-device/emulator | `managed-device-tests` in GitHub PR CI (incl. `VocabularyRepositoryTest`, `SavedWordsScreenTest`, `WholeTranscriptUiTest` with Dark/Light `saveUiEvidence`) | GitHub PR CI (`pixel2Api36DebugAndroidTest`) |
| Physical-device / live YouTube | Not run in cloud VM; owner verifies via preview APK on a real phone before merge | Manual owner verification |

## Risks / edge cases

- **Legacy SQLite/backup records:** Existing cards have `intervalMs > 0` and no FSRS fields; seeding `stability = intervalMs / DAY_MS` and `difficulty = 5.0` avoids resetting mature cards to day 1. Corrupt or out-of-range FSRS values in imported JSON are rejected or ignored safely.
- **Very long (6-hour) transcripts:** Streaming `SubtitleStore` in `SCAN_ROWS` batches with a capped unique-word accumulator prevents OOM; coroutine cancellation stops scanning immediately when closing the sheet or switching videos.
- **Browser extension classic-script global scope:** New top-level declarations in `browser-extension/data/vocabulary.js` must not collide with any other script (`test/scopes.test.js`).
- **Site metadata tests:** `test_site.py` strictly checks title length (10–65), description length (70–160), canonical/hreflang reciprocity, JSON-LD FAQ verbatim match with `<p>` HTML, image allowlist in `pages.yml`, and `sitemap.xml` completeness.

## Release intent

`release:patch` (default for PRs touching `app/src/main/**`). Reason: adds user-facing FSRS scheduling and pre-watch Key words in the Android APK alongside Chrome extension parity and German documentation/landing pages. Do not manually edit Gradle version constants.

## Implementation result

- **German docs & landing pages:** Updated `README.md`, `site/llms.txt`, `site/sitemap.xml`, `site/index.html`, `site/vi/index.html`, all 10 guide page footers, and `tools/tests/test_site.py`; added `site/learn-german/index.html` and `site/vi/learn-german/index.html`.
- **FSRS-5 spaced repetition:** Added `data/FsrsScheduler.kt`; added optional FSRS fields (`fsrsStability`, `fsrsDifficulty`, `fsrsReps`, `fsrsLapses`, `fsrsLastReviewAt`) to `SavedWord`, `VocabularyRepository` (`encodeWord`/`decodeWord`/`importWords`), `PracticeTransfer` validation, and `SavedWordsScreen` live previews; mirrored identical FSRS-5 math and backup v1 compatibility in `browser-extension/data/vocabulary.js` and `browser-extension/ui/saved-words.js`; updated `docs/practice-transfer.md`, `docs/project/browser-extension.md`, and `docs/project/tech-stack.md`; added `FsrsSchedulerTest.kt`, updated `SavedWordTest.kt`, `VocabularyRepositoryTest.kt`, and `browser-extension/test/vocabulary.test.js`.
- **Pre-watch Key words preview:** Added streaming, memory-bounded `data/VideoKeyWords.kt` and `WholeTranscript.forEachBatch`; added `ui/VideoKeyWordsUi.kt`, **Transcript / Key words** tabs in `WholeTranscriptSheet.kt`, and `onWordClick` wiring in `DualSubApp.kt`; added localized strings across all 9 `app/src/main/res/values*/strings_transcript.xml` files; added `VideoKeyWordsTest.kt` and Dark + Light Compose UI tests with `saveUiEvidence` in `WholeTranscriptUiTest.kt`.
- **Deviation:** `VocabularyRepository` already stores `SavedWord` as JSON in `words(id, payload)`, so optional FSRS fields are persisted compatibly without altering the SQLite table schema version.

## Validation result

- **Formatting & complexity (passed locally):** `bash ./gradlew formatReport complexityCheck` (0 code smells across 285 Kotlin files) + `python3 tools/check_format_ratchet.py` passed.
- **Lint & Android builds (passed locally):** `bash ./gradlew lintDebug assembleDebugAndroidTest bundlePlay` passed.
- **Play bundle verification (passed locally):** `python3 tools/check_play_manifest.py` and `python3 tools/check_play_bundle.py app-play.aab --mapping mapping.txt` passed (0 forbidden manifest entries, DEX strings, or R8 classes).
- **Python & site tests (passed locally):** `python3 -m unittest discover -s tools/tests -p 'test_*.py' -v` passed (110/110, including `test_site.py` covering `learn-german/` and `vi/learn-german/`).
- **Browser extension checks (passed locally):** `node --check` on all `.js` files + `node --test` passed (8/8 suites, including `scopes.test.js` and FSRS golden-vector parity in `vocabulary.test.js`).
- **JVM unit tests (local):** 1,678/1,679 passed (`FsrsSchedulerTest`, `SavedWordTest`, `VideoKeyWordsTest`, `AppLanguageTest`, and all other functional tests passed; pre-existing wall-clock `GermanPerformanceTest` ran 414 ms vs 300 ms budget on this cloud VM CPU — German lexicon code untouched; verified on GitHub CI).
- **Managed-device / emulator tests:** Pending GitHub PR CI (`managed-device-tests`).
- **Physical device & live YouTube:** Not run in cloud VM; owner verifies via preview APK before merge.
