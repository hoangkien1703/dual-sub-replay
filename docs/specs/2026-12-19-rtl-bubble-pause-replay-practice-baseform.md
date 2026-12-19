# RTL floating bubble fix, pause after replaying a line, and dictionary form in Practice

## Status

Implemented — local formatting, complexity, and targeted unit tests pass; waiting on GitHub Actions PR CI (`verify-build`, `managed-device-tests`, `UI screenshots`) and owner phone test.

## Context & goals

- **Problem / trigger:**
  1. **JOKER (Gmail, 2026-12-18):** In Arabic (RTL) layout, swiping subtitles away or tapping **X** makes the floating DualSub logo bubble disappear off-screen. `MovableSubtitleFab` uses `BoxWithConstraints` with the default `Alignment.TopStart` (top-right in RTL), and `graphicsLayer { translationX = offsetXPx }` shifts it further physically right, pushing it completely off-screen.
  2. **Beto (Discord `#new-ideas`, 2026-12-17):** In Normal playback, tapping a sentence in the subtitle list replays it and then keeps playing. They requested an optional off-by-default toggle in Settings to pause right after the replayed sentence ends.
  3. **`@rim3l` (Discussion #482, 2026-12-18):** Tapping a conjugated/inflected word in a video shows its dictionary/infinitive form (e.g., `Hablo` → `Dictionary form: hablar`), but Practice does not show it for saved words.
- **Goals:**
  1. Keep `MovableSubtitleFab` positioned inside the visible container in both LTR and RTL layouts (`AbsoluteAlignment.TopLeft`).
  2. Add **Settings → Study tools → Pause after replaying a line** (`pause_after_replay`, off by default), registered in `SETTING_SPECS` (`SHARE`), `SearchableSetting`, `AiSetting`, and all 9 interface languages.
  3. Show each saved word's dictionary/infinitive form in Practice (saved-word details and revealed Practice review cards, hidden on the flashcard front before "Show meaning"), storing `baseForm` on newly saved words and resolving it offline for already-saved words too.
- **Non-goals:**
  - Changing existing Play modes (`Pause after each line`, `Repeat each line`, `Shadowing`, etc.) or adding on-screen buttons.
  - Adding a Settings toggle for dictionary form in Practice (kept on automatically whenever a word has a different base form, matching the video word card; owner explicitly invited pushback on defaults).

## User-visible behavior & invariants

- **RTL floating bubble:** In Arabic/Hebrew/Persian/Urdu RTL layouts, closing subtitles shows the floating DualSub logo bubble on screen (at the same physical coordinates as LTR, matching `SubtitleMinimizeMotion`), and dragging works identically.
- **Pause after replaying a line:** Off by default. When enabled in **Settings → Study tools**, tapping a subtitle line to replay it plays that line and pauses once at its end; pressing Play resumes continuous playback. Re-tapping (including slow replay on a second tap) pauses again at its end; scrubbing YouTube's timeline, changing video, or switching to a loop/picked-line practice cancels the pending pause.
- **Dictionary form in Practice:** Shown under the word/reading as `Dictionary form: <lemma>` (`R.string.practice_dictionary_form`, already localized in all 9 languages) on the saved-word detail screen and on the revealed back of a Practice review card (not on the unrevealed front, so irregular stems don't spoil recall). Practice search also matches `baseForm`.
- **Invariants:**
  - Study playback decisions remain in `StudyPlaybackDriver` on 33 ms ticks (`docs/project/areas/study-tools-and-anki.md`).
  - `pause_after_replay` is registered in `STUDY_SETTING_KEYS`, `SETTING_SPECS` (`SHARE`), `SearchableSetting`, and `AiSetting` (`docs/project/areas/settings-and-first-launch.md`).
  - All new UI strings exist in all 9 interface languages (`docs/project/areas/interface-languages.md`).
  - `SavedWord` keeps backward-compatible JSON payload encoding with no SQLite schema bump and no change to `savedWordId`.
  - Play build compliance is unaffected (zero network/YouTube changes).

## Plan

1. **RTL floating bubble (`MovableSubtitleFab.kt`, `SubtitlesStayClosedTest.kt`):**
   - Pass `contentAlignment = AbsoluteAlignment.TopLeft` to `BoxWithConstraints` in `MovableSubtitleFab`.
   - Add an RTL instrumented test verifying `show_subtitles` stays fully within the container bounds in `LayoutDirection.Rtl` and save a `saveUiEvidence` screenshot.
2. **Pause after replaying a line (`StudySettings.kt`, `StudyToolsSettings.kt`, `StudyPlayback.kt`, `SettingsTransfer.kt`, `SettingsSearch.kt`, `AiActions.kt`, `AiAssistantActions.kt`, `res/values*/strings_study.xml`):**
   - Add `PAUSE_AFTER_REPLAY_PREFERENCE = "pause_after_replay"` (`Boolean`, default `false`).
   - Track one-shot replay pause in `StudyPlaybackDriver` on `learnerSeek`, clearing on manual YouTube seeks, video changes, setting off, loop/practice start, or after pausing once at line end.
   - Add switch in **Settings → Study tools** next to Slow replay, register in backup/sharing, Settings search, and AI assistant actions, and localize in all 9 `strings_study.xml` files.
   - Add unit tests in `StudyPlaybackTest.kt` and update settings/AI tests as needed.
3. **Dictionary form in Practice (`SavedWord.kt`, `VocabularyRepository.kt`, `PracticeVideoFilter.kt`, `SavedWordsScreen.kt`, `PracticeDictionaryForm.kt`):**
   - Add optional `baseForm: String? = null` to `SavedWord`, serialize in `encodeWord`/`decodeWord`, preserve in `mergeResaved`, populate in `savedWordFrom` (including German lexicon lemmas when available), and include in `matchesPracticeSearch`.
   - Add `resolvePracticeDictionaryForm(word)` helper that returns stored `baseForm` or falls back to the bundled offline morphology analyzers (Spanish, English, German, Japanese) for older already-saved words, warming the analyzer when viewing a word.
   - Render `R.string.practice_dictionary_form` (`testTag("practice_dictionary_form")`) in `SavedWordsScreen` when `!practice || revealed`.
   - Add unit tests and a Compose UI test with `saveUiEvidence` (Dark + Light theme).

## Acceptance criteria

- [ ] `MovableSubtitleFab` stays inside visible bounds in `LayoutDirection.Rtl` (fails without the fix, passes with it).
- [ ] **Pause after replaying a line** defaults to off, pauses once at the end of a replayed line when on, resumes normally afterward, cancels on manual seek/video change, and is wired into backup/sharing, Settings search, and AI assistant.
- [ ] Practice displays `Dictionary form: <lemma>` for both newly saved words and legacy saved words (e.g. Spanish `Hablo` → `hablar`) on saved-word details and revealed Practice cards, hidden on unrevealed Practice fronts.
- [ ] All 9 interface languages have translations for the new setting strings.
- [ ] Local targeted unit tests, `formatCheck`, `complexityCheck`, and full Android CI (`verify-build`, `managed-device-tests`, `UI screenshots`) pass.

## Validation plan

| Check | Command / scenario & expected result | Environment |
| --- | --- | --- |
| Unit tests | `./gradlew testDebugUnitTest --tests ...` (StudyPlayback, SavedWord, SettingsSearch, BackupSharing, AiAssistantActions, AppLanguage) | Local Linux VM |
| Style & complexity | `./gradlew formatCheck complexityCheck` | Local Linux VM |
| Full build, lint & device tests | PR CI (`verify-build`, `managed-device-tests`, `UI screenshots` inspection) | GitHub Actions |
| Physical phone verification | Owner tests preview APK on phone (Arabic RTL bubble, pause-after-replay, Spanish Practice card) | Owner's phone |

## Release intent

`release:patch` (reaches APK, no label) — fixes an RTL UI bug and adds user-facing study/Practice improvements.

## Results (fill after implementation)

- **Implementation & deviations:** Implemented all three items as planned. Also fixed `StudyPlaybackDriver.syncVideo` so a `learnerSeek` issued before the first playback tick is preserved rather than cleared by initial `reset()`. Kept Practice dictionary form automatically shown (no extra toggle), matching the video word card, and noted this for owner review.
- **Validation (passed / failed / not run):**
  - Passed locally: `./gradlew formatCheck complexityCheck testDebugUnitTest --tests "com.kienhoang.dualsubreplay.ui.StudyPlaybackTest" --tests "com.kienhoang.dualsubreplay.ui.PracticeDictionaryFormTest" --tests "com.kienhoang.dualsubreplay.data.SavedWordTest" --tests "com.kienhoang.dualsubreplay.ui.SubtitleHighlightTest" --tests "com.kienhoang.dualsubreplay.ui.SettingsSearchTest" --tests "com.kienhoang.dualsubreplay.data.BackupSharingTest" --tests "com.kienhoang.dualsubreplay.ui.AiAssistantActionsTest" --tests "com.kienhoang.dualsubreplay.ui.AppLanguageTest"` and `compileDebugAndroidTestKotlin` (0 ktlint violations, 0 Detekt smells, all targeted unit tests passed).
  - Pending PR CI: full unit suite, lint, Play bundle check, `managed-device-tests` (including new RTL bubble & Practice dictionary form tests), and `UI screenshots` inspection.
  - Not run: physical-device & live YouTube verification (for owner phone test on preview APK).
