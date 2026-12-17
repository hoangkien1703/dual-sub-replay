package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.*
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class WordLearningDialogTest {
    @get:Rule val compose = createComposeRule()
    private val selection = LearningWordSelection(AnalyzedToken("word", 0, 4, PartOfSpeech.NOUN), "en", "vi",
        "dQw4w9WgXcQ", SubtitleSegment(1, 1000, 3000, "a word", null), false)

    @Before
    @After
    fun openAllSections() {
        val editor = studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext).edit()
        WORD_CARD_SECTION_KEYS.forEach(editor::remove)
        editor.commit()
    }

    @Test fun pronouncesOnceAndSavesOnlineClipChoiceWithoutOfflineOption() {
        var spoken = 0
        var saved: Pair<String, Boolean>? = null
        val recompose = mutableStateOf<String?>(null)
        compose.setContent { DualSubTheme {
            WordLearningDialog(selection, true, { "từ" }, { meaning, online -> saved = Pair(meaning, online) },
                { spoken++ }, recompose.value, {})
        } }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, spoken); recompose.value = "Voice ready" }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, spoken) }
        saveUiEvidence("word-definition")
        compose.onNodeWithTag("offline_clip_choice").assertDoesNotExist()
        // The Online example box moved to Settings → Flashcards & Anki (owner pick 2026-11-17); on by default.
        compose.onNodeWithTag("online_clip_choice").assertDoesNotExist()
        compose.onNodeWithTag("save_word").assertTextContains("Save to Practice").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(Pair("từ", true), saved) }
        compose.onNodeWithTag("word_saved").assertIsDisplayed().assertTextContains("Practice tab", substring = true)
        compose.onNodeWithTag("save_word").assertTextContains("In Practice").assertIsNotEnabled()
        saveUiEvidence("word-card-saved")
    }

    @Test
    fun videoExampleSettingOffSavesTheWordWithoutItsClip() {
        val preferences = studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext)
        preferences.edit().putBoolean(SAVED_WORD_VIDEO_EXAMPLE_PREFERENCE, false).commit()
        try {
            var saved: Pair<String, Boolean>? = null
            compose.setContent {
                DualSubTheme {
                    WordLearningDialog(selection, false, { "từ" }, { meaning, online -> saved = Pair(meaning, online) }, {}, null, {})
                }
            }
            compose.onNodeWithTag("save_word").performClick()
            compose.waitForIdle()
            compose.runOnIdle { assertEquals(Pair("từ", false), saved) }
        } finally {
            preferences.edit().remove(SAVED_WORD_VIDEO_EXAMPLE_PREFERENCE).commit()
        }
    }

    @Test
    fun aNewUsersBarHasSaveAndMoreAtTheFarRightAndMoreOpensWordCardSettings() {
        var settingsOpened = 0
        compose.setContent {
            DualSubTheme {
                WordLearningDialog(selection, false, { "từ" }, { _, _ -> }, {}, null, {}, onOpenSettings = { settingsOpened++ })
            }
        }
        compose.onNodeWithTag("save_word").assertIsDisplayed()
        // No assistant, no flashcard app and Known words off: Ask AI, Anki and "I know this word" stay hidden.
        compose.onNodeWithTag("grammar_ask_ai").assertDoesNotExist()
        compose.onNodeWithTag("send_to_anki").assertDoesNotExist()
        compose.onNodeWithTag("deck_chip").assertDoesNotExist()
        val bar = compose.onNodeWithTag("word_card_actions").fetchSemanticsNode().boundsInRoot
        val more = compose.onNodeWithTag("word_card_more").fetchSemanticsNode().boundsInRoot
        assertEquals("More stays at the far right", bar.right, more.right, 1f)
        saveUiEvidence("word-card-bar-new-user")
        compose.onNodeWithTag("word_card_more").performClick()
        compose.onNodeWithTag("known_word_toggle").assertDoesNotExist()
        compose.onNodeWithTag("word_card_settings").assertIsDisplayed()
        saveUiEvidence("word-card-more-menu-new-user")
        compose.onNodeWithTag("word_card_settings").performClick()
        compose.runOnIdle { assertEquals(1, settingsOpened) }
    }

    @Test
    fun showFirstDictionaryMeaningPutsTheSentenceMeaningUnderIt() {
        val preferences = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("dual_sub_preferences", 0)
        preferences.edit().putString(MEANING_ORDER_PREFERENCE, MEANING_ORDER_DICTIONARY_FIRST).commit()
        try {
            val go =
                selection.copy(
                    token = AnalyzedToken("go", 2, 4, PartOfSpeech.VERB),
                    meaningLanguage = "az",
                    segment = SubtitleSegment(1, 1000, 3000, "I go to school.", null),
                )
            var saved: String? = null
            compose.setContent {
                DualSubTheme {
                    WordLearningDialog(
                        go,
                        false,
                        { "getmək" },
                        { meaning, _ -> saved = meaning },
                        {},
                        null,
                        {},
                        onMeaningInContext = { ContextMeaning.Found("gedirəm") },
                    )
                }
            }
            compose.onNodeWithTag("word_meaning_text").assertTextEquals("getmək")
            compose.onNodeWithTag("meaning_in_context_under").assertTextEquals("In this sentence: gedirəm")
            compose.onNodeWithTag("meaning_in_context_text").assertDoesNotExist()
            saveUiEvidence("word-card-dictionary-first")
            compose.onNodeWithTag("save_word").performClick()
            compose.waitForIdle()
            compose.runOnIdle { assertEquals("getmək (gedirəm)", saved) }
        } finally {
            preferences.edit().remove(MEANING_ORDER_PREFERENCE).commit()
        }
    }

    @Test
    fun onlyTheMeaningInThisSentenceHidesAndDropsTheDictionaryMeaning() {
        val preferences = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("dual_sub_preferences", 0)
        preferences.edit().putString(MEANING_ORDER_PREFERENCE, MEANING_ORDER_SENTENCE_ONLY).commit()
        try {
            val go =
                selection.copy(
                    token = AnalyzedToken("go", 2, 4, PartOfSpeech.VERB),
                    meaningLanguage = "az",
                    segment = SubtitleSegment(1, 1000, 3000, "I go to school.", null),
                )
            var saved: String? = null
            compose.setContent {
                DualSubTheme {
                    WordLearningDialog(
                        go,
                        false,
                        { "getmək" },
                        { meaning, _ -> saved = meaning },
                        {},
                        null,
                        {},
                        onMeaningInContext = { ContextMeaning.Found("gedirəm") },
                    )
                }
            }
            compose.onNodeWithTag("meaning_in_context_text").assertTextEquals("gedirəm")
            compose.onNodeWithTag("dictionary_meaning_text").assertDoesNotExist()
            saveUiEvidence("word-card-sentence-meaning-only")
            compose.onNodeWithTag("save_word").performClick()
            compose.waitForIdle()
            compose.runOnIdle { assertEquals("gedirəm", saved) }
        } finally {
            preferences.edit().remove(MEANING_ORDER_PREFERENCE).commit()
        }
    }

    @Test
    fun meaningInTheSentenceShowsAboveTheDictionaryMeaningAndIsSavedWithIt() {
        // lion737 (#81): "go" in "I go to school" is "gedirəm" there, "getmək" in a dictionary.
        val go =
            selection.copy(
                token = AnalyzedToken("go", 2, 4, PartOfSpeech.VERB),
                meaningLanguage = "az",
                segment = SubtitleSegment(1, 1000, 3000, "I go to school.", null),
            )
        var saved: String? = null
        compose.setContent {
            DualSubTheme {
                WordLearningDialog(
                    go,
                    false,
                    { "getmək" },
                    { meaning, _ -> saved = meaning },
                    {},
                    null,
                    {},
                    onMeaningInContext = { ContextMeaning.Found("gedirəm") },
                )
            }
        }
        compose.onNodeWithTag("meaning_in_context_text").assertTextEquals("gedirəm")
        compose.onNodeWithTag("dictionary_meaning_text").assertTextEquals("Dictionary: getmək")
        compose.onNodeWithText("In this sentence", substring = true).assertIsDisplayed()
        saveUiEvidence("word-card-meaning-in-sentence")
        compose.onNodeWithTag("save_word").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("gedirəm (getmək)", saved) }

        // Editing starts from what is saved, and the edit is then the one meaning.
        compose.onNodeWithTag("edit_meaning").performClick()
        compose.onNodeWithTag("word_meaning").assertTextContains("gedirəm (getmək)")
        compose.onNodeWithTag("word_meaning").performTextReplacement("gedirəm")
        compose.onNodeWithTag("edit_meaning").performClick()
        compose.onNodeWithTag("meaning_in_context_text").assertDoesNotExist()
        compose.onNodeWithTag("word_meaning_text").assertTextEquals("gedirəm")
    }

    @Test
    fun meaningInTheSentenceWithoutAKeySaysWhereToAddOne() {
        compose.setContent {
            DualSubTheme {
                WordLearningDialog(
                    selection,
                    false,
                    { "từ" },
                    { _, _ -> },
                    {},
                    null,
                    {},
                    onMeaningInContext = { ContextMeaning.NoKey },
                )
            }
        }
        compose.onNodeWithTag("meaning_in_context_no_key").assertIsDisplayed()
        compose.onNodeWithTag("word_meaning_text").assertTextEquals("từ")
        compose.onNodeWithTag("meaning_in_context_text").assertDoesNotExist()
    }

    @Test
    fun englishWordShowsItsDictionaryFormAndLevel() {
        LearnerData.useAssets(InstrumentationRegistry.getInstrumentation().targetContext.assets)
        assertTrue(EnglishMorphology.awaitReady())
        val line = "We went home."
        val went = LanguageAwareTokenizer.tokenize(line, "en").first { it.text == "went" }
        val wentSelection = selection.copy(token = went, segment = SubtitleSegment(1, 1000, 3000, line, null))
        compose.setContent {
            DualSubTheme { WordLearningDialog(wentSelection, false, { "đi" }, { _, _ -> }, {}, null, {}) }
        }
        compose.onNodeWithTag("dictionary_form").assertTextEquals("Dictionary form: go")
        compose.onNodeWithTag("english_word_form").assertTextEquals("Form: Past tense")
        compose.onNodeWithContentDescription("Word level: CEFR A1").assertIsDisplayed()
        saveUiEvidence("word-card-english")
    }

    @Test
    fun englishAmbiguousVerbTranslatesItsBaseFormAndShowsPastParticiple() {
        LearnerData.useAssets(InstrumentationRegistry.getInstrumentation().targetContext.assets)
        assertTrue(EnglishMorphology.awaitReady())
        val line = "I have felt that way before."
        val felt = LanguageAwareTokenizer.tokenize(line, "en").first { it.text == "felt" }
        val feltSelection =
            LearningWordSelection(felt, "en", "zh-CN", "dQw4w9WgXcQ", SubtitleSegment(1, 1000, 3000, line, null), false)
        assertEquals("feel", feltSelection.meaningQuery())
        compose.setContent {
            DualSubTheme { WordLearningDialog(feltSelection, false, { "感觉" }, { _, _ -> }, {}, null, {}) }
        }
        compose.onNodeWithTag("word_meaning_text").assertTextEquals("感觉")
        compose.onNodeWithTag("dictionary_form").assertTextEquals("Dictionary form: feel")
        compose.onNodeWithTag("english_word_form").assertTextEquals("Form: Past participle")
        saveUiEvidence("word-card-english-felt")
    }

    @Test
    fun spanishVerbShowsItsFormAttachedPronounsAndGrammar() {
        LearnerData.useAssets(InstrumentationRegistry.getInstrumentation().targetContext.assets)
        assertTrue(SpanishMorphology.awaitReady())
        val line = "Dámelo ahora mismo, por favor."
        val word = LanguageAwareTokenizer.tokenize(line, "es").first { it.text == "Dámelo" }
        val spanish = LearningWordSelection(word, "es", "en", "dQw4w9WgXcQ", SubtitleSegment(1, 1000, 3000, line, null), false)
        compose.setContent {
            DualSubTheme { WordLearningDialog(spanish, false, { "give it to me" }, { _, _ -> }, {}, null, {}) }
        }
        compose.onNodeWithTag("dictionary_form").assertTextEquals("Dictionary form: dar")
        compose.onNodeWithTag("spanish_verb_form").assertTextContains("Command · tú", substring = true)
        compose.onNodeWithTag("spanish_attached_pronouns").assertTextEquals("Pronouns attached: me, lo")
        compose.onNodeWithText("dímelo, hacerlo", substring = true).assertExists()
        saveUiEvidence("word-card-spanish")
    }

    @Test fun manualSpeechWorksWhenAutomaticSpeechIsDisabled() {
        var spoken = 0
        compose.setContent { DualSubTheme {
            WordLearningDialog(selection, false, { "từ" }, { _, _ -> }, { spoken++ }, null, {})
        } }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, spoken) }
        compose.onNodeWithTag("pronounce_word").performClick()
        compose.runOnIdle { assertEquals(1, spoken) }
    }

    @Test fun liveWordCanBeSavedWithoutOfferingUnreliableClipExamples() {
        var saved: Pair<String, Boolean>? = null
        compose.setContent { DualSubTheme {
            WordLearningDialog(selection.copy(videoId = null, segment = null), false, { "từ" },
                { meaning, online -> saved = Pair(meaning, online) }, {}, null, {})
        } }
        compose.onNodeWithTag("offline_clip_choice").assertDoesNotExist()
        compose.onNodeWithTag("online_clip_choice").assertDoesNotExist()
        compose.onNodeWithTag("save_word").performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(Pair("từ", false), saved) }
    }

    @Test
    fun missingVoiceOffersSettingsAndAllowsPronunciationRetry() {
        var settingsOpened = 0
        var spoken = 0
        compose.setContent {
            DualSubTheme {
                WordLearningDialog(
                    selection = selection,
                    autoPronounce = false,
                    onTranslateWord = { "từ" },
                    onSave = { _, _ -> },
                    onSpeak = { spoken++ },
                    speechMessage = "No installed speech engine has a voice for this language.",
                    onDismiss = {},
                    onSpeechSettings = { settingsOpened++ },
                )
            }
        }
        compose.onNodeWithTag("speech_settings").performScrollTo().performClick()
        compose.onNodeWithTag("pronounce_word").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, settingsOpened)
            assertEquals(1, spoken)
        }
    }

    @Test
    fun closeSitsApartFromSaveAndPhraseListsEachWord() {
        val parts =
            listOf(
                AnalyzedToken("looking", 2, 9, PartOfSpeech.VERB),
                AnalyzedToken("forward", 10, 17, PartOfSpeech.ADVERB),
                AnalyzedToken("to", 18, 20, PartOfSpeech.PREPOSITION),
            )
        val phrase =
            selection.copy(
                token = AnalyzedToken("looking forward to", 2, 20, PartOfSpeech.OTHER),
                parts = parts,
            )
        val spokenParts = mutableListOf<String>()
        var dismissed = 0
        compose.setContent {
            DualSubTheme {
                WordLearningDialog(
                    selection = phrase,
                    autoPronounce = false,
                    onTranslateWord = { "mong chờ" },
                    onSave = { _, _ -> },
                    onSpeak = {},
                    speechMessage = null,
                    onDismiss = { dismissed++ },
                    onSpeakPart = { spokenParts += it.text },
                )
            }
        }
        compose.onNodeWithText("Phrase").assertIsDisplayed()
        compose.onNodeWithTag("save_word").assertTextContains("Save to Practice")
        compose.onNodeWithText("Word by word").performScrollTo().assertIsDisplayed()
        saveUiEvidence("phrase-card")
        compose.onNodeWithTag("pronounce_part_1").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("forward"), spokenParts) }
        compose.onNodeWithTag("close_word_card").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, dismissed) }
    }

    @Test
    fun japaneseWordShowsItsMeaningBoxAndEachKanjisPage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        LearnerData.useAssets(context.assets)
        val stories = MyKanjiStories.inDirectory(context.filesDir)
        stories.set("葉", "")
        val word = AnalyzedToken("葉っぱ", 0, 3, PartOfSpeech.NOUN)
        val leaf =
            selection.copy(
                token = word,
                parts = listOf(word),
                wordLanguage = "ja",
                segment = SubtitleSegment(1, 1000, 3000, "葉っぱが落ちた", null),
            )
        compose.setContent {
            DualSubTheme { WordLearningDialog(leaf, false, { "lá cây" }, { _, _ -> }, {}, null, {}) }
        }
        compose.onNodeWithTag("word_meaning_panel").assertIsDisplayed()
        compose.onNodeWithTag("word_meaning_text").assertTextEquals("lá cây")
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("kanji_row_葉")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("kanji_row_葉").performScrollTo().assertIsDisplayed()
        saveUiEvidence("word-card-japanese-kanji")

        compose.onNodeWithTag("kanji_row_葉").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("kanji_han_viet")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("kanji_han_viet").assertTextEquals("DIỆP")
        compose.onNodeWithTag("kanji_part_世").performScrollTo().assertIsDisplayed()
        // Parts come before How to write (owner request 2026-12-05).
        assertTrue(
            compose.onNodeWithTag("kanji_part_世").getBoundsInRoot().top <
                compose.onNodeWithTag("kanji_play_strokes").getBoundsInRoot().top,
        )
        saveUiEvidence("kanji-page-parts-first")
        compose.onNodeWithTag("kanji_story").performScrollTo().assertTextContains("DIỆP", substring = true)
        saveUiEvidence("kanji-page")
        compose.onNodeWithTag("kanji_play_strokes").performScrollTo().performClick()
        compose.onNodeWithTag("kanji_my_story").performScrollTo().performTextInput("Leaves of the world tree")
        compose.waitUntil(5_000) { stories.get("葉") == "Leaves of the world tree" }
        compose.onNodeWithTag("kanji_back").performScrollTo().performClick()
        compose.onNodeWithTag("kanji_section").assertExists()
        compose.onNodeWithTag("kanji_section_header").performScrollTo().performClick()
        compose.onNodeWithTag("kanji_row_葉").assertDoesNotExist()
        compose.onNodeWithTag("kanji_section_count", useUnmergedTree = true).assertTextEquals("1")
        saveUiEvidence("word-card-kanji-hidden")
        stories.set("葉", "")
    }

    @Test
    fun chineseWordShowsEachCharactersPage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        LearnerData.useAssets(context.assets)
        val stories = myHanziStories(context.filesDir)
        stories.set("叶", "")
        val word = AnalyzedToken("树叶", 0, 2, PartOfSpeech.NOUN, reading = "shù yè")
        val leaves =
            selection.copy(
                token = word,
                parts = listOf(word),
                wordLanguage = "zh-Hans",
                segment = SubtitleSegment(1, 1000, 3000, "树叶掉了", null),
            )
        compose.setContent {
            DualSubTheme { WordLearningDialog(leaves, false, { "lá cây" }, { _, _ -> }, {}, null, {}) }
        }
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("hanzi_row_叶")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("hanzi_row_树").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("hanzi_row_叶").performScrollTo().assertIsDisplayed()
        saveUiEvidence("word-card-chinese-characters")

        compose.onNodeWithTag("hanzi_row_叶").performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag("hanzi_han_viet")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("hanzi_han_viet").assertTextEquals("DIỆP")
        compose.onNodeWithTag("hanzi_pinyin").assertTextContains("yè", substring = true)
        compose.onNodeWithTag("hanzi_part_口").performScrollTo().assertIsDisplayed()
        assertTrue(
            compose.onNodeWithTag("hanzi_part_口").getBoundsInRoot().top <
                compose.onNodeWithTag("kanji_play_strokes").getBoundsInRoot().top,
        )
        saveUiEvidence("hanzi-page-parts-first")
        compose.onNodeWithTag("hanzi_story").performScrollTo().assertTextContains("DIỆP", substring = true)
        saveUiEvidence("hanzi-page")
        compose.onNodeWithTag("kanji_play_strokes").performScrollTo().performClick()
        compose.onNodeWithTag("hanzi_my_story").performScrollTo().performTextInput("A mouth on ten leaves")
        compose.waitUntil(5_000) { stories.get("叶") == "A mouth on ten leaves" }
        compose.onNodeWithTag("hanzi_back").performScrollTo().performClick()
        compose.onNodeWithTag("hanzi_section").assertExists()
        compose.onNodeWithTag("hanzi_section_header").performScrollTo().performClick()
        compose.onNodeWithTag("hanzi_row_叶").assertDoesNotExist()
        compose.onNodeWithTag("hanzi_section_count", useUnmergedTree = true).assertTextEquals("2")
        stories.set("叶", "")
    }
}
