package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleStore
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** The Whole transcript sheet (25kiuo, Discussion #81, 2026-11-17). */
class WholeTranscriptUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val folder = File(context.cacheDir, "whole-transcript-test").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @After
    fun cleanUp() {
        preferences.edit().remove(APP_COLOR_THEME_PREFERENCE).commit()
        folder.deleteRecursively()
    }

    /** A 2-hour talk with a line every 6 seconds; one line in the middle says "kimchi". */
    private fun transcript(): WholeTranscript =
        runBlocking {
            val rows =
                List(1_200) { index ->
                    val text = if (index == 600) "Let's make kimchi together." else "This is line ${index + 1} of the talk."
                    SubtitleSegment(index.toLong(), index * 6_000L, index * 6_000L + 5_000, text)
                }
            WholeTranscript(SubtitleStore.create(folder, rows), { text -> "Dịch: $text" }, null)
        }

    /** Practice picked lines (ansidalia-lansi, Discussion #257, 2026-11-27). */
    @Test
    fun pickedLinesArePracticedInVideoOrderInsteadOfJumping() {
        val whole = transcript()
        val practice = LinePractice()
        var jumped: SubtitleSegment? = null
        var closed = false
        composeRule.setContent {
            DualSubTheme {
                WholeTranscriptSheet(
                    transcript = whole,
                    currentStartMs = 60_000,
                    exporter = TranscriptExporter(scope, context.contentResolver),
                    title = "Kimchi talk",
                    onJump = { jumped = it },
                    onDismiss = { closed = true },
                    picks =
                        TranscriptPicks(
                            picked = practice.pickedLines("abcdefghijk").keys,
                            onToggle = { practice.toggle("abcdefghijk", it.toPracticeLine()) },
                            onClear = practice::clearPicks,
                            onPractice = {
                                practice.start("abcdefghijk")
                                closed = true
                            },
                        ),
                )
            }
        }
        composeRule.onNodeWithTag("whole_transcript_practice_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("whole_transcript_pick").performClick()
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("This is line 13 of the talk.").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithTag("whole_transcript_row_12").performClick()
        composeRule.onNodeWithTag("whole_transcript_row_10").performClick()
        composeRule.onNodeWithText("Practice 2 lines").assertIsDisplayed()
        saveUiEvidence("whole-transcript-pick-lines")
        composeRule.runOnIdle {
            assertEquals(null, jumped)
            assertEquals(setOf(10L, 12L), practice.pickedLines("abcdefghijk").keys)
        }
        composeRule.onNodeWithTag("whole_transcript_practice").performClick()
        composeRule.runOnIdle {
            assertTrue(closed)
            assertEquals(listOf(60_000L, 72_000L), practice.list?.lines?.map { it.startMs })
        }
    }

    @Test
    fun theSheetOpensAtThePlayingLineTranslatesItAndJumpsWhereTapped() {
        val whole = transcript()
        var jumped: SubtitleSegment? = null
        var closed = false
        composeRule.setContent {
            DualSubTheme {
                WholeTranscriptSheet(
                    transcript = whole,
                    currentStartMs = 60_000,
                    exporter = TranscriptExporter(scope, context.contentResolver),
                    title = "Kimchi talk",
                    onJump = { jumped = it },
                    onDismiss = { closed = true },
                )
            }
        }
        composeRule.onNodeWithTag("whole_transcript").assertIsDisplayed()
        // Opens at the playing line (row 10 starts at 1:00), not at the start.
        composeRule.onNodeWithTag("whole_transcript_row_10").assertIsDisplayed()
        // A row is clickable, so its translation's tag lives in the unmerged tree.
        composeRule.waitUntil(5_000) {
            composeRule
                .onAllNodesWithTag("whole_transcript_translation_10", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onNodeWithText("Dịch: This is line 11 of the talk.").assertIsDisplayed()
        saveUiEvidence("whole-transcript")
        composeRule.onNodeWithTag("whole_transcript_search").performTextInput("kimchi")
        // Waits for the row's text, which loads from disk after the row appears.
        composeRule.waitUntil(5_000) { composeRule.onAllNodesWithText("Let's make kimchi together.").fetchSemanticsNodes().isNotEmpty() }
        saveUiEvidence("whole-transcript-search")
        composeRule.onNodeWithTag("whole_transcript_row_600").performClick()
        composeRule.runOnIdle {
            assertEquals(3_600_000L, jumped?.startMs)
            assertTrue(closed)
        }
    }

    @Test
    fun exportAsksForTheFormatAndTheTranslation() {
        val whole = transcript()
        composeRule.setContent {
            DualSubTheme {
                WholeTranscriptSheet(whole, null, TranscriptExporter(scope, context.contentResolver), "Kimchi talk", {}, {})
            }
        }
        composeRule.onNodeWithTag("whole_transcript_export").performClick()
        composeRule.onNodeWithTag("whole_transcript_format_srt").assertIsDisplayed()
        composeRule.onNodeWithTag("whole_transcript_with_translation").assertIsDisplayed()
        Thread.sleep(500)
        saveUiEvidence("whole-transcript-export")
    }

    @Test
    fun theGearPopupOpensTheWholeTranscript() {
        var opened = false
        composeRule.setContent {
            DualSubTheme {
                QuickLanguageSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = listOf(CaptionLanguage("en", "English")),
                    onSourceChange = {},
                    onTargetChange = {},
                    onOpenAllSettings = {},
                    onOpenWholeTranscript = { opened = true },
                    onDismiss = {},
                )
            }
        }
        Thread.sleep(700)
        saveUiEvidence("gear-popup-whole-transcript")
        composeRule.onNodeWithTag("open_whole_transcript").performClick()
        composeRule.runOnIdle { assertTrue(opened) }
    }

    @Test
    fun keyWordsTabListsUnknownWordsSupportsSelectionMarkKnownJumpAndLightTheme() {
        val whole =
            runBlocking {
                val rows =
                    listOf(
                        SubtitleSegment(1, 5_000, 9_000, "Fermentation transforms fresh cabbage into kimchi."),
                        SubtitleSegment(2, 12_000, 16_000, "Fermentation brings complex flavor to every jar."),
                        SubtitleSegment(3, 20_000, 24_000, "Traditional kimchi stays crisp after fermentation."),
                    )
                WholeTranscript(SubtitleStore.create(folder, rows), { it }, null)
            }
        var known by mutableStateOf(setOf("cabbage"))
        var selectedWord: WordTap? = null
        var jumped: SubtitleSegment? = null
        var closed = false
        composeRule.setContent {
            DualSubTheme {
                WholeTranscriptSheet(
                    transcript = whole,
                    currentStartMs = 0,
                    exporter = TranscriptExporter(scope, context.contentResolver),
                    title = "Kimchi talk",
                    onJump = { jumped = it },
                    onDismiss = { closed = true },
                    keyWords =
                        KeyWordsAccess(
                            languageCode = "en",
                            knownWords = known,
                            onSelectWord = { selectedWord = it },
                            onMarkKnown = { key -> known = known + key },
                        ),
                )
            }
        }
        composeRule.onNodeWithTag("whole_transcript_tab_key_words").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("key_word_row_fermentation").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("key_word_row_cabbage").assertDoesNotExist()
        saveUiEvidence("whole-transcript-key-words-dark")

        // Switch to Light theme and capture evidence to verify contrast and color roles.
        composeRule.runOnIdle {
            preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        }
        composeRule.waitForIdle()
        saveUiEvidence("whole-transcript-key-words-light")

        // Tap word row -> opens word card selection with sample sentence.
        composeRule.onNodeWithTag("key_word_row_fermentation").performClick()
        composeRule.runOnIdle {
            assertEquals("Fermentation", selectedWord?.token?.text)
            assertEquals(5_000L, selectedWord?.segment?.startMs)
        }

        // Mark word as known -> disappears from unknown key words list.
        composeRule.onNodeWithTag("key_word_mark_known_fermentation").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("key_word_row_fermentation").fetchSemanticsNodes().isEmpty()
        }

        // Tap timestamp on another key word -> seeks video and closes sheet.
        composeRule.onNodeWithTag("key_word_jump_kimchi").performClick()
        composeRule.runOnIdle {
            assertEquals(5_000L, jumped?.startMs)
            assertTrue(closed)
        }
    }
}
