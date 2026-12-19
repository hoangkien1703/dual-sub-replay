package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.*
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SavedWordsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun firstWordReplacesTheEmptyGuideWithReviewControls() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "first-word-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
        val oldTheme = preferences.getString(APP_COLOR_THEME_PREFERENCE, null)
        val visible = androidx.compose.runtime.mutableStateOf(true)
        try {
            compose.setContent { DualSubTheme { if (visible.value) SavedWordsScreen(repository, {}, {}, {}) } }
            val search = context.getString(R.string.practice_search_label)
            val export = context.getString(R.string.practice_transfer_export)
            val save = context.getString(R.string.word_card_save_to_practice)
            compose.onNodeWithText(context.getString(R.string.practice_transfer_import)).assertIsDisplayed()
            saveUiEvidence("practice-first-word")
            compose.onNodeWithText(save, substring = true).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.practice_translate), substring = true).assertIsDisplayed()
            compose.onNodeWithText(search).assertDoesNotExist()
            compose.onNodeWithText(export).assertDoesNotExist()
            compose.onNodeWithTag("practice_words").assertDoesNotExist()
            compose.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit() }
            compose.waitForIdle()
            saveUiEvidence("practice-first-word-light")

            val selection =
                LearningWordSelection(
                    AnalyzedToken("learn", 0, 5, PartOfSpeech.VERB),
                    "en",
                    "vi",
                    "abcdefghijk",
                    SubtitleSegment(1, 1000, 3000, "Learn a word", "Học một từ"),
                    false,
                )
            runBlocking { repository.save(savedWordFrom(selection, "học", false)) }
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("practice_words").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(search).assertIsDisplayed()
            compose.onNodeWithText(export).assertIsDisplayed()
            compose.onNodeWithTag("practice_words").assertIsEnabled()
            compose.onNodeWithText(save, substring = true).assertDoesNotExist()
        } finally {
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, oldTheme).commit()
            repository.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun practiceRevealsMeaningAndPersistsRatingWithoutAnyClips() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-ui-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        val visible = androidx.compose.runtime.mutableStateOf(true)
        val word = savedWordFrom(LearningWordSelection(AnalyzedToken("learn", 0, 5, PartOfSpeech.VERB), "en", "vi",
            "dQw4w9WgXcQ", SubtitleSegment(1, 1000, 3000, "Learn a word", "Học một từ"), false), "học", false)
        runBlocking { repository.save(word) }
        try {
            compose.setContent { DualSubTheme { if (visible.value) SavedWordsScreen(repository, {}, {}, {}) } }
            compose.waitForIdle()
            // The page rises in; let it settle before the screenshot.
            compose.mainClock.advanceTimeBy(PAGE_ENTER_MILLIS + 100L)
            compose.waitForIdle()
            saveUiEvidence("saved-words")
            compose.onNodeWithTag("practice_words").performClick()
            compose.onNodeWithTag("review_meaning").assertDoesNotExist()
            // Speaker buttons as on the Anki card: the word and its line on the front, then the meaning and translation.
            compose.onNodeWithTag("practice_pronounce").assertIsDisplayed()
            compose.onNodeWithTag("practice_play_line").assertIsDisplayed()
            compose.onNodeWithTag("practice_read_translation").assertDoesNotExist()
            compose.onNodeWithTag("reveal_meaning").performClick()
            compose.onNodeWithTag("review_meaning").assertTextEquals("học")
            compose.onNodeWithTag("practice_read_meaning").assertIsDisplayed()
            compose.onNodeWithTag("practice_read_translation").assertIsDisplayed()
            compose.onNodeWithTag("play_online_clip").assertDoesNotExist()
            compose.onNodeWithTag("play_offline_clip").assertDoesNotExist()
            saveUiEvidence("word-practice")
            compose.onNodeWithTag("review_good").performClick()
            compose.waitUntil(5000) { repository.words.value.single().intervalMs == 3 * DAY_MS }
            compose.onNodeWithTag("practice_complete").assertIsDisplayed()
            assertTrue(repository.words.value.single().dueAt > System.currentTimeMillis())
        } finally {
            // Dispose the screen before closing the isolated test database.
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            repository.close(); context.deleteDatabase(name)
        }
    }

    @Test fun practiceShowsTheThirdSubtitleLineAfterTheMeaning() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-ui-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        val visible = androidx.compose.runtime.mutableStateOf(true)
        val selection =
            LearningWordSelection(
                AnalyzedToken("Hund", 4, 8, PartOfSpeech.NOUN),
                "de",
                "en",
                "dQw4w9WgXcQ",
                SubtitleSegment(1, 1000, 3000, "Der Hund schläft.", "The dog sleeps."),
                false,
                thirdText = "سگ می‌خوابد.",
                thirdLanguage = "fa",
            )
        runBlocking { repository.save(savedWordFrom(selection, "dog", false)) }
        try {
            compose.setContent { DualSubTheme { if (visible.value) SavedWordsScreen(repository, {}, {}, {}) } }
            compose.waitForIdle()
            compose.onNodeWithTag("practice_words").performClick()
            compose.onNodeWithTag("word_third_sentence").assertDoesNotExist()
            compose.onNodeWithTag("reveal_meaning").performClick()
            compose.onNodeWithTag("word_third_sentence").performScrollTo().assertTextEquals("سگ می‌خوابد.")
            saveUiEvidence("word-practice-third-line")
        } finally {
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            repository.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun closingAWordComesBackToItsPlaceInTheList() {
        // rim3l, Discussion #313: the list went back to the top after a word far down was opened and closed.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-ui-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        val visible = androidx.compose.runtime.mutableStateOf(true)
        val words =
            (1..40).map { n ->
                val text = "word$n"
                val selection =
                    LearningWordSelection(
                        AnalyzedToken(text, 0, text.length, PartOfSpeech.NOUN),
                        "en",
                        "vi",
                        "dQw4w9WgXcQ",
                        SubtitleSegment(n.toLong(), n * 1_000L, n * 1_000L + 900, "$text here", "từ $n"),
                        false,
                    )
                savedWordFrom(selection, "từ $n", false)
            }
        runBlocking { words.forEach { repository.save(it) } }
        try {
            compose.setContent { DualSubTheme { if (visible.value) SavedWordsScreen(repository, {}, {}, {}) } }
            compose.waitUntil(5000) { repository.words.value.size == 40 }
            // The list shows the words in the repository's order, so item 30 is the 31st word there.
            val shownId = repository.words.value[30].id
            compose.onNodeWithTag("saved_words_list").performScrollToIndex(30)
            compose.onNodeWithTag("saved_word_$shownId").performClick()
            compose.onNodeWithTag("saved_word_back").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("saved_word_$shownId").assertIsDisplayed()
            saveUiEvidence("saved-words-keeps-its-place")
        } finally {
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            repository.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun onlineExampleShowsAFloatingReturnBarAndComesBack() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-ui-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        val visible = androidx.compose.runtime.mutableStateOf(true)
        val played = mutableListOf<String>()
        val selection =
            LearningWordSelection(
                AnalyzedToken("due", 30, 33, PartOfSpeech.ADJECTIVE),
                "en",
                "vi",
                "dQw4w9WgXcQ",
                SubtitleSegment(1, 1000, 3000, "So just make sure you do your due diligence on", "Hãy thẩm định kỹ"),
                false,
            )
        val word = savedWordFrom(selection, "quá hạn", true)
        runBlocking { repository.save(word) }
        try {
            compose.setContent {
                DualSubTheme { if (visible.value) SavedWordsScreen(repository, { played += it.id }, {}, {}) }
            }
            compose.waitForIdle()
            compose.onNodeWithTag("practice_words").performClick()
            compose.onNodeWithTag("reveal_meaning").performClick()
            compose.onNodeWithTag("play_online_clip").performScrollTo()
            compose.onNodeWithTag("play_online_clip").performClick()
            compose.waitForIdle()
            assertEquals(listOf(word.id), played)
            compose.onNodeWithTag("online_example_bar").assertIsDisplayed()
            compose.onNodeWithTag("return_to_words").assertIsDisplayed()
            saveUiEvidence("online-example-return-bar")
            compose.onNodeWithTag("return_to_words").performClick()
            compose.mainClock.advanceTimeBy(PAGE_ENTER_MILLIS + 100L)
            compose.waitForIdle()
            compose.onNodeWithTag("online_example_bar").assertDoesNotExist()
            compose.onNodeWithTag("review_meaning").assertTextEquals("quá hạn")
        } finally {
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            repository.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun practiceShowsDictionaryFormOnDetailsAndRevealedReviewCard() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-ui-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
        val oldTheme = preferences.getString(APP_COLOR_THEME_PREFERENCE, null)
        val visible = androidx.compose.runtime.mutableStateOf(true)
        val selection =
            LearningWordSelection(
                AnalyzedToken("Hablo", 0, 5, PartOfSpeech.VERB, baseForm = "hablar"),
                "es",
                "en",
                "dQw4w9WgXcQ",
                SubtitleSegment(1, 1000, 3000, "Hablo español todos los días.", "I speak Spanish every day."),
                false,
            )
        val saved = savedWordFrom(selection, "I speak", false)
        runBlocking { repository.save(saved) }
        val expected = context.getString(R.string.practice_dictionary_form, "hablar")
        try {
            compose.setContent { DualSubTheme { if (visible.value) SavedWordsScreen(repository, {}, {}, {}) } }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(PAGE_ENTER_MILLIS + 100L)
            compose.waitForIdle()

            // Saved word detail screen shows the dictionary/infinitive form right away.
            compose.onNodeWithTag("saved_word_${saved.id}").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("practice_dictionary_form").assertIsDisplayed().assertTextEquals(expected)
            compose.onNodeWithTag("saved_word_back").performClick()
            compose.waitForIdle()

            // Practice card hides dictionary form on the unrevealed front, then shows it after revealing meaning.
            compose.onNodeWithTag("practice_words").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("practice_dictionary_form").assertDoesNotExist()
            compose.onNodeWithTag("reveal_meaning").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("practice_dictionary_form").assertIsDisplayed().assertTextEquals(expected)
            saveUiEvidence("word-practice-dictionary-form")

            // Light theme check.
            compose.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit() }
            compose.waitForIdle()
            compose.onNodeWithTag("practice_dictionary_form").assertIsDisplayed()
            saveUiEvidence("word-practice-dictionary-form-light")
        } finally {
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, oldTheme).commit()
            repository.close()
            context.deleteDatabase(name)
        }
    }
}
