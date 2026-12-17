package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class SubtitleUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingsKeepsLanguageAndTextOptionsWithoutFocus() {
        var selectedLanguage: String? = null
        var selectedTarget: String? = null
        var dismissed = false
        composeRule.setContent {
            DualSubTheme {
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages =
                        listOf(
                            CaptionLanguage("en", "English"),
                            CaptionLanguage("ja", "Japanese"),
                        ),
                    fontScale = 1f,
                    landscapeSplitEnabled = false,
                    onSourceChange = { selectedLanguage = it },
                    onTargetChange = { selectedTarget = it },
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = { dismissed = true },
                )
            }
        }

        // Languages is a closed section like the others (owner request 2026-11-06).
        composeRule.onNodeWithText("Original language").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_section_languages").performClick()
        composeRule.onNodeWithText("Original language").assertIsDisplayed()
        composeRule.onNodeWithText("Translate to").assertIsDisplayed()
        composeRule.onNodeWithText("Vietnamese").assertIsDisplayed()
        saveUiEvidence("settings")
        composeRule.onNodeWithText("Focus").assertDoesNotExist()
        composeRule.onNodeWithTag("source_language_picker").performClick()
        composeRule.onNodeWithTag("language_option_source_ja").performClick()
        composeRule.runOnIdle { assertEquals("ja", selectedLanguage) }
        composeRule.onNodeWithTag("target_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("English")
        composeRule.onNodeWithTag("language_option_target_en").performClick()
        composeRule.runOnIdle { assertEquals("en", selectedTarget) }
        composeRule.onNodeWithTag("close_settings").performClick()
        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun aSongsOriginalLanguageListOffersItsFreeLyrics() {
        // Owner pick 2026-11-25: the song lyrics are their own choice, apart from YouTube's track and the AI transcript.
        var selected: String? = null
        WebVideoBridge.publish(WebVideoPlayback("dQw4w9WgXcQ", "Opalite - Taylor Swift (Lyrics)", false, 0L, 210_000L, 1f))
        try {
            composeRule.setContent {
                DualSubTheme {
                    CompositionLocalProvider(LocalAiSubtitleActions provides AiSubtitleActions(make = {}, openAiSettings = {})) {
                        QuickLanguageSettingsDialog(
                            sourcePreference = SONG_LYRICS_CHOICE,
                            targetLanguage = "vi",
                            availableSourceLanguages = listOf(CaptionLanguage("en", "English (auto-generated)", "a.en", generated = true)),
                            onSourceChange = { selected = it },
                            onTargetChange = {},
                            onOpenAllSettings = {},
                            onDismiss = {},
                        )
                    }
                }
            }
            composeRule.onNodeWithText("Song lyrics (LRCLIB)").assertIsDisplayed()
            composeRule.onNodeWithTag("source_language_picker").performClick()
            Thread.sleep(700)
            saveUiEvidence("original-language-song-lyrics")
            composeRule.onNodeWithTag("language_option_source_track:a.en").performClick()
            composeRule.runOnIdle { assertEquals("track:a.en", selected) }
        } finally {
            WebVideoBridge.publish(null)
        }
    }

    @Test
    fun theOriginalLanguageListOffersTheTextOnTheVideo() {
        // Owner OK 2026-12-08: burned-in subtitles can be read in place of YouTube's own captions.
        var selected: String? = null
        val actions = AiSubtitleActions(make = {}, openAiSettings = {}, screenTextChoice = { true })
        composeRule.setContent {
            DualSubTheme {
                CompositionLocalProvider(LocalAiSubtitleActions provides actions) {
                    QuickLanguageSettingsDialog(
                        sourcePreference = "auto",
                        targetLanguage = "vi",
                        availableSourceLanguages = listOf(CaptionLanguage("ja", "Japanese (auto-generated)", "a.ja", generated = true)),
                        onSourceChange = { selected = it },
                        onTargetChange = {},
                        onOpenAllSettings = {},
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("source_language_picker").performClick()
        Thread.sleep(700)
        saveUiEvidence("original-language-text-on-the-video")
        composeRule.onNodeWithTag("language_option_source_$SCREEN_TEXT_CHOICE").performClick()
        composeRule.runOnIdle { assertEquals(SCREEN_TEXT_CHOICE, selected) }
    }

    @Test
    fun gearPopupShowsOnlyLanguagesAndOpensFullSettings() {
        var selectedTarget: String? = null
        var openedAllSettings = false
        var dismissed = false
        composeRule.setContent {
            DualSubTheme {
                QuickLanguageSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = listOf(CaptionLanguage("en", "English")),
                    onSourceChange = {},
                    onTargetChange = { selectedTarget = it },
                    onOpenAllSettings = { openedAllSettings = true },
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.onNodeWithText("Subtitles").assertIsDisplayed()
        composeRule.onNodeWithText("Vietnamese").assertIsDisplayed()
        composeRule.onNodeWithText("Text size: 100%").assertDoesNotExist()
        composeRule.onNodeWithText("Done").assertDoesNotExist()
        // The Sleep timer is in Settings → Playback unless Show in quick settings is on.
        composeRule.onNodeWithTag("sleep_timer").assertDoesNotExist()
        // The dialog fades in after Compose is idle; the screenshot waits for it.
        Thread.sleep(700)
        saveUiEvidence("subtitle-languages-quick")
        composeRule.onNodeWithTag("target_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("English")
        composeRule.onNodeWithTag("language_option_target_en").performClick()
        composeRule.runOnIdle { assertEquals("en", selectedTarget) }
        composeRule.onNodeWithText("Subtitles").assertIsDisplayed()
        composeRule.onNodeWithTag("open_all_settings").performClick()
        composeRule.runOnIdle { assertTrue(openedAllSettings) }
        composeRule.onNodeWithTag(DIALOG_CLOSE_TAG).performClick()
        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun translateToListsSimplifiedAndTraditionalChinese() {
        var selectedTarget: String? = null
        composeRule.setContent {
            DualSubTheme {
                QuickLanguageSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "zh-TW",
                    availableSourceLanguages = listOf(CaptionLanguage("en", "English")),
                    onSourceChange = {},
                    onTargetChange = { selectedTarget = it },
                    onOpenAllSettings = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("Chinese (Traditional)", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("target_language_picker").performClick()
        composeRule.onNodeWithTag("language_search").performTextInput("Chinese")
        composeRule.onNodeWithTag("language_option_target_zh").assertIsDisplayed()
        composeRule.onNodeWithTag("language_option_target_zh-TW").assertIsDisplayed()
        Thread.sleep(700)
        saveUiEvidence("translate-to-chinese-scripts")
        composeRule.onNodeWithTag("language_option_target_zh").performClick()
        composeRule.runOnIdle { assertEquals("zh", selectedTarget) }
    }

    @Test
    fun quickSettingsShowWhilePlayingTogglesCaptionVisibility() {
        var original by mutableStateOf(CaptionVisibility.ALWAYS)
        var translated by mutableStateOf(CaptionVisibility.PAUSED)
        composeRule.setContent {
            DualSubTheme {
                QuickLanguageSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = listOf(CaptionLanguage("en", "English")),
                    onSourceChange = {},
                    onTargetChange = {},
                    onOpenAllSettings = {},
                    originalVisibility = original,
                    translatedVisibility = translated,
                    onCaptionVisibilityChange = { isOriginal, visibility ->
                        if (isOriginal) original = visibility else translated = visibility
                    },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithText("Show while playing").assertIsDisplayed()
        composeRule.onNodeWithTag("show_original_while_playing").assertIsSelected()
        // Only when paused: the translation doesn't show while playing, so the chip is not ticked.
        composeRule.onNodeWithTag("show_translation_while_playing").assertIsNotSelected()
        composeRule.onNodeWithTag("show_translation_while_playing").performClick()
        composeRule.runOnIdle { assertEquals(CaptionVisibility.ALWAYS, translated) }
        composeRule.onNodeWithTag("show_translation_while_playing").assertIsSelected()
        Thread.sleep(700)
        saveUiEvidence("subtitle-quick-show-while-playing")
        composeRule.onNodeWithTag("show_translation_while_playing").performClick()
        composeRule.runOnIdle { assertEquals(CaptionVisibility.PAUSED, translated) }

        // Both off turns on Listening practice: the panel keeps the lines as dots (owner pick 2026-11-27).
        composeRule.onNodeWithTag("show_original_while_playing").performClick()
        composeRule.runOnIdle {
            assertEquals(CaptionVisibility.PAUSED, original)
            assertTrue(listeningPractice(original, translated))
        }
        composeRule.onNodeWithTag("show_original_while_playing").assertIsNotSelected()
        Thread.sleep(700)
        saveUiEvidence("subtitle-quick-show-while-playing-both-off")
    }

    @Test
    fun translateToListShowsRecentLanguagesFirst() {
        composeRule.setContent {
            DualSubTheme {
                QuickLanguageSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    recentTargetLanguages = listOf("vi", "en", "ja"),
                    availableSourceLanguages = listOf(CaptionLanguage("en", "English")),
                    onSourceChange = {},
                    onTargetChange = {},
                    onOpenAllSettings = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("target_language_picker").performClick()
        composeRule.onNodeWithText("Recent").assertIsDisplayed()
        composeRule.onNodeWithTag("language_recent_target_vi").assertIsDisplayed()
        composeRule.onNodeWithTag("language_recent_target_en").assertIsDisplayed()
        composeRule.onNodeWithTag("language_recent_target_ja").assertIsDisplayed()
        saveUiEvidence("translate_to_recent")
        composeRule.onNodeWithTag("language_search").performTextInput("Jap")
        composeRule.onNodeWithText("Recent").assertDoesNotExist()
        composeRule.onNodeWithTag("language_recent_target_ja").assertDoesNotExist()
        composeRule.onNodeWithTag("language_option_target_ja").assertIsDisplayed()
    }

    @Test
    fun recentLanguageSwitchesInOneTap() {
        var selectedTarget: String? = null
        composeRule.setContent {
            DualSubTheme {
                QuickLanguageSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    recentTargetLanguages = listOf("vi", "ja"),
                    availableSourceLanguages = listOf(CaptionLanguage("en", "English")),
                    onSourceChange = {},
                    onTargetChange = { selectedTarget = it },
                    onOpenAllSettings = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("target_language_picker").performClick()
        composeRule.onNodeWithTag("language_recent_target_ja").performClick()
        composeRule.runOnIdle { assertEquals("ja", selectedTarget) }
    }

    @Test
    fun webPageErrorOffersReload() {
        var reloaded = false
        composeRule.setContent {
            DualSubTheme {
                WebPageErrorCard(
                    problem = PageProblem("Renderer stopped"),
                    onReload = { reloaded = true },
                )
            }
        }

        composeRule.onNodeWithText("YouTube unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Renderer stopped").assertIsDisplayed()
        composeRule.onNodeWithText("Reload").performClick()
        composeRule.runOnIdle { assertTrue(reloaded) }
    }

    @Test
    fun offlinePageSaysNoInternetWithoutWebViewWords() {
        var reloaded = false
        composeRule.setContent {
            DualSubTheme {
                // A failed WebView paints its own error document behind the app notice.
                Box(Modifier.fillMaxSize().background(Color.Magenta)) {
                    WebPageErrorCard(
                        problem = PageProblem("No internet connection", offline = true),
                        onReload = { reloaded = true },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("page_offline_card").assertIsDisplayed()
        composeRule.onNodeWithText("No internet connection").assertIsDisplayed()
        composeRule.onAllNodesWithText("YouTube unavailable").assertCountEquals(0)
        val screen = composeRule.onRoot().captureToImage()
        saveUiEvidence("page-offline-card", screen)
        val pixels = screen.toPixelMap()
        assertTrue("WebView still visible beside the notice", pixels[4, screen.height / 2] != Color.Magenta)
        composeRule.onNodeWithText("Reload").performClick()
        composeRule.runOnIdle { assertTrue(reloaded) }
    }

    @Test
    fun activeSubtitleIsIdentifiedAndReplays() {
        var replayed = false
        composeRule.setContent {
            DualSubTheme {
                CompactSubtitleCard(
                    segment = SubtitleSegment(1, 1_000, 2_000, "Active original", "Bản dịch"),
                    active = true,
                    fontScale = 1f,
                    onReplay = { replayed = true },
                )
            }
        }

        composeRule
            .onNodeWithText("Active original")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Active subtitle"))
            .performClick()
        composeRule.onNodeWithText("Bản dịch").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue(replayed) }
    }

    @Test
    fun inactiveSubtitleSupportsLargeTextAndVietnamese() {
        composeRule.setContent {
            DualSubTheme {
                CompactSubtitleCard(
                    segment = SubtitleSegment(2, 2_000, 3_000, "Next sentence", "Câu tiếp theo"),
                    active = false,
                    fontScale = 2f,
                    onReplay = {},
                )
            }
        }

        composeRule
            .onNodeWithText("Next sentence")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Subtitle"))
        composeRule.onNodeWithText("Câu tiếp theo").assertIsDisplayed()
    }

    @Test
    fun pausingKeepsTheActiveLineAndItsTranslationOnScreen() {
        val segments =
            (0 until 16).map { index ->
                SubtitleSegment(
                    id = index.toLong(),
                    startMs = index * 2_000L,
                    endMs = index * 2_000L + 1_900L,
                    originalText = "Original line $index",
                    translatedText = "Translated line $index, long enough to wrap onto a second line in the panel",
                )
            }
        var state by mutableStateOf(
            DualSubUiState(
                segments = segments,
                currentIndex = 0,
                translatedVisibility = CaptionVisibility.PAUSED,
                wordHighlightEnabled = false,
                wordLearningEnabled = false,
            ),
        )
        composeRule.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxWidth().height(360.dp).testTag("timeline_viewport")) {
                    SubtitleTimeline(state, onReplay = {})
                }
            }
        }

        fun viewport() = composeRule.onNodeWithTag("timeline_viewport").getUnclippedBoundsInRoot()

        fun rowBounds(text: String): DpRect? =
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().firstOrNull()?.let {
                composeRule.onNodeWithText(text).getUnclippedBoundsInRoot()
            }

        fun fits(bounds: DpRect?) = bounds != null && bounds.top >= viewport().top && bounds.bottom <= viewport().bottom

        // Play forward one line at a time until the spoken line is the last one that fits, as in the report.
        var active = 0
        while (fits(rowBounds("Original line ${active + 1}")) && rowBounds("Original line ${active + 2}") != null) {
            active++
            state = state.copy(currentIndex = active)
            composeRule.waitForIdle()
        }
        assertTrue("active line must fit before the pause", fits(rowBounds("Original line $active")))

        state = state.copy(playbackPaused = true)
        composeRule.waitForIdle()

        val original = rowBounds("Original line $active")
        val translation = rowBounds("Translated line $active, long enough to wrap onto a second line in the panel")
        assertTrue("active original stays on screen: $original in ${viewport()}", fits(original))
        assertTrue("active translation stays on screen: $translation in ${viewport()}", fits(translation))
    }

    @Test
    fun pausingOnTheLastLineAtTheEndOfAVideoKeepsItOnScreen() {
        val segments =
            (0 until 16).map { index ->
                SubtitleSegment(
                    id = index.toLong(),
                    startMs = index * 2_000L,
                    endMs = index * 2_000L + 1_900L,
                    originalText = "Original line $index",
                    translatedText = "Translated line $index, long enough to wrap onto a second line in the panel",
                )
            }
        // The video reaches its last line; the list is scrolled to its end.
        var state by mutableStateOf(
            DualSubUiState(
                segments = segments,
                currentIndex = segments.lastIndex,
                translatedVisibility = CaptionVisibility.PAUSED,
                wordHighlightEnabled = false,
                wordLearningEnabled = false,
            ),
        )
        composeRule.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxWidth().height(360.dp).testTag("timeline_viewport")) {
                    SubtitleTimeline(state, onReplay = {})
                }
            }
        }
        composeRule.waitForIdle()

        // The video ends and YouTube pauses it, so every row shows its translation. Before the fix
        // the list scrolled back and forth without end here and the app stopped responding.
        state = state.copy(playbackPaused = true)
        composeRule.waitForIdle()

        val viewport = composeRule.onNodeWithTag("timeline_viewport").getUnclippedBoundsInRoot()
        val original = composeRule.onNodeWithText("Original line 15").getUnclippedBoundsInRoot()
        val translation =
            composeRule
                .onNodeWithText("Translated line 15, long enough to wrap onto a second line in the panel")
                .getUnclippedBoundsInRoot()
        assertTrue(
            "last original stays on screen: $original in $viewport",
            original.top >= viewport.top && original.bottom <= viewport.bottom,
        )
        assertTrue(
            "last translation stays on screen: $translation in $viewport",
            translation.top >= viewport.top && translation.bottom <= viewport.bottom,
        )
    }

    @Test
    fun jumpBackPillShowsWhileScrollingAwayAndReturnsToTheSpokenLine() {
        val segments =
            (0 until 40).map { index ->
                SubtitleSegment(
                    id = index.toLong(),
                    startMs = index * 2_000L,
                    endMs = index * 2_000L + 1_900L,
                    originalText = "Original line $index",
                    translatedText = "Translated line $index",
                )
            }
        val state =
            DualSubUiState(
                segments = segments,
                currentIndex = 4,
                playbackPaused = true,
                wordHighlightEnabled = false,
                wordLearningEnabled = false,
            )
        composeRule.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxWidth().height(360.dp).testTag("timeline_viewport")) {
                    SubtitleTimeline(state, onReplay = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Original line 4").assertIsDisplayed()
        composeRule.onNodeWithTag("jump_back_pill").assertDoesNotExist()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("timeline_viewport").performTouchInput { swipeUp() }
        composeRule.mainClock.advanceTimeBy(800)
        composeRule.onNodeWithTag("jump_back_pill").assertExists()
        composeRule.onNodeWithText("Now playing · 0:08").assertExists()

        // Stopping to read hides it; scrolling again brings it back.
        composeRule.mainClock.advanceTimeBy(JUMP_BACK_LINGER_MS + 3_000)
        composeRule.onNodeWithTag("jump_back_pill").assertDoesNotExist()
        composeRule.onNodeWithTag("timeline_viewport").performTouchInput { swipeUp() }
        composeRule.mainClock.advanceTimeBy(800)
        composeRule.onNodeWithTag("jump_back_pill").assertExists().performClick()

        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Original line 4").assertIsDisplayed()
        composeRule.onNodeWithTag("jump_back_pill").assertDoesNotExist()
    }

    @Test
    fun pausedSeekFollowsOnceInBothModesAndANewerDragCancelsIt() {
        val rows = List(100) { SubtitleSegment(it.toLong(), it * 2000L, it * 2000L + 1900, "Line $it", "Translation $it") }
        var state by mutableStateOf(
            DualSubUiState(
                segments = rows,
                currentIndex = 30,
                playbackPaused = true,
                wordLearningEnabled = false,
                tapToLearnEnabled = false,
            ),
        )
        composeRule.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxWidth().height(300.dp).testTag("paused")) {
                    SubtitleTimeline(state, onReplay = {})
                }
            }
        }
        val panel = composeRule.onNodeWithTag("paused")
        for (mode in TranscriptFollow.entries) {
            composeRule.runOnIdle {
                state =
                    state.copy(transcriptFollow = mode, currentIndex = 30, pausedSeek = PausedSeek("start$mode", 60001))
            }
            composeRule.onNodeWithText("Line 30").assertIsDisplayed()
            panel.performTouchInput { swipeDown() }
            composeRule.onNodeWithText("Line 31").assertDoesNotExist()
            composeRule.runOnIdle { state = state.copy(currentIndex = 31, pausedSeek = PausedSeek("near$mode", 62001)) }
            composeRule.onNodeWithText("Line 31").assertIsDisplayed()
            composeRule.runOnIdle { state = state.copy(currentIndex = -1, pausedSeek = PausedSeek("far$mode", 162001)) }
            panel.performTouchInput { swipeDown() }
            composeRule.runOnIdle { state = state.copy(currentIndex = 81) }
            composeRule.onNodeWithText("Line 81").assertDoesNotExist()
            composeRule.runOnIdle { state = state.copy(currentIndex = 81, pausedSeek = PausedSeek("last$mode", 162001)) }
            composeRule.onNodeWithText("Line 81").assertIsDisplayed()
            // A pause between two captions should show the next line without inventing a playing word.
            composeRule.runOnIdle { state = state.copy(currentIndex = -1, pausedSeek = PausedSeek("gap$mode", 39950)) }
            composeRule.onNodeWithText("Line 20").assertIsDisplayed()
            composeRule.runOnIdle { state = state.copy(currentIndex = 81, pausedSeek = PausedSeek("again$mode", 162001)) }
            composeRule.onNodeWithText("Line 81").assertIsDisplayed()
            saveUiEvidence("paused-scrub-${mode.storageValue}")
        }
    }

    @Test
    fun aPageTurnWaitsWhileReadingBackButASeekStillWins() {
        val segments =
            List(90) { index ->
                SubtitleSegment(
                    id = index.toLong(),
                    startMs = index * 2_000L,
                    endMs = index * 2_000L + 1_900L,
                    originalText = "Line $index",
                    translatedText = "Translation $index",
                )
            }
        var state by mutableStateOf(
            DualSubUiState(segments = segments, currentIndex = 30, wordLearningEnabled = false, tapToLearnEnabled = false),
        )
        composeRule.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxWidth().height(300.dp).testTag("page")) {
                    SubtitleTimeline(state, onReplay = {})
                }
            }
        }
        val page = composeRule.onNodeWithTag("page")
        composeRule.onNodeWithText("Line 30").assertIsDisplayed()
        composeRule.mainClock.autoAdvance = false
        try {
            page.performTouchInput { swipeDown() }
            composeRule.mainClock.advanceTimeBy(1_200)
            composeRule.onNodeWithText("Now playing · 1:00").assertIsDisplayed()
            state = state.copy(currentIndex = 31)
            composeRule.mainClock.advanceTimeBy(600)
            composeRule.onNodeWithText("Now playing · 1:02").assertIsDisplayed()
            composeRule.onNodeWithText("Line 31").assertDoesNotExist()

            // Ending the grace period alone must not pull the page away.
            composeRule.mainClock.advanceTimeBy(JUMP_BACK_LINGER_MS + 500)
            composeRule.onNodeWithTag("jump_back_pill").assertDoesNotExist()
            composeRule.onNodeWithText("Line 31").assertDoesNotExist()
            state = state.copy(currentIndex = 32)
            composeRule.mainClock.advanceTimeBy(1_500)
            composeRule.onNodeWithText("Line 32").assertIsDisplayed()

            page.performTouchInput { swipeDown() }
            composeRule.mainClock.advanceTimeBy(1_200)
            composeRule.onNodeWithTag("jump_back_pill").assertIsDisplayed()
            state = state.copy(currentIndex = 80)
            composeRule.mainClock.advanceTimeBy(400)
            composeRule.onNodeWithText("Line 80").assertIsDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun inTheMiddleKeepsTheSpokenLineCenteredAsEachLineEnds() {
        val segments =
            (0 until 40).map { index ->
                SubtitleSegment(
                    id = index.toLong(),
                    startMs = index * 2_000L,
                    endMs = index * 2_000L + 1_900L,
                    originalText = "Original line $index",
                    translatedText = "Translated line $index",
                )
            }
        var state by mutableStateOf(
            DualSubUiState(
                segments = segments,
                currentIndex = 0,
                transcriptFollow = TranscriptFollow.CENTER,
                wordHighlightEnabled = false,
                wordLearningEnabled = false,
            ),
        )
        composeRule.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxWidth().height(360.dp).testTag("timeline_viewport")) {
                    SubtitleTimeline(state, onReplay = {})
                }
            }
        }
        val viewport = composeRule.onNodeWithTag("timeline_viewport").getUnclippedBoundsInRoot()
        val middle = (viewport.top + viewport.bottom) / 2

        fun offCenter(index: Int): Dp {
            val row = composeRule.onNodeWithText("Original line $index").getUnclippedBoundsInRoot()
            val translation = composeRule.onNodeWithText("Translated line $index").getUnclippedBoundsInRoot()
            return abs(((row.top + translation.bottom) / 2 - middle).value).dp
        }

        // Each new line glides to the middle, one line at a time, as when a video plays.
        for (index in 1..12) {
            state = state.copy(currentIndex = index)
            composeRule.waitForIdle()
        }
        assertTrue("line 12 is centered: ${offCenter(12)} off", offCenter(12) < 12.dp)
        composeRule.onNodeWithText("Original line 9").assertIsDisplayed()
        composeRule.onNodeWithText("Original line 15").assertIsDisplayed()
        saveUiEvidence("transcript-in-the-middle", composeRule.onRoot().captureToImage())

        // A far seek jumps straight there and centers that line too.
        state = state.copy(currentIndex = 30)
        composeRule.waitForIdle()
        assertTrue("line 30 is centered: ${offCenter(30)} off", offCenter(30) < 12.dp)
    }

    @Test
    fun translationFailureKeepsOriginalRowsAndOffersRetry() {
        var retries = 0
        val state =
            DualSubUiState(
                activeVideoId = "video",
                segments = listOf(SubtitleSegment(0, 0, 2000, "Original line 0")),
                currentIndex = 0,
                wordLearningEnabled = false,
                translationError = "The translation model download took too long.",
            )
        composeRule.setContent {
            DualSubTheme {
                Column {
                    TranslationIssueButton(state.translationIssue(), onTryGoogleAgain = {}, onRetryTranslation = { retries++ })
                    Box(Modifier.fillMaxWidth().height(360.dp)) {
                        TranslatedSubtitleTimeline(state, onWordClick = {}, onReplay = {})
                    }
                }
            }
        }
        composeRule.onNodeWithText("Original line 0").assertIsDisplayed()
        composeRule.onNodeWithTag("translation_issue_button").performClick()
        composeRule.onNodeWithText("The translation model download took too long.").assertIsDisplayed()
        composeRule.onNodeWithText("Retry translation").performClick()
        assertEquals(1, retries)
    }
}
