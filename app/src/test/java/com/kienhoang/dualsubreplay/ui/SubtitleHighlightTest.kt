package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import com.kienhoang.dualsubreplay.data.ChineseMorphology
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.MESSAGES_FROM_US_PREFERENCE
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SubtitleWordHighlightTest {
    @Test
    fun capitalizationDoesNotMoveTheFirstHighlightToTheRepeatedWord() {
        val times = listOf(SubtitleWord("we", 0, 210), SubtitleWord("we", 1300, 1410))
        val spans = subtitleWordSpans("We agree we can.", times)
        assertEquals(listOf(SubtitleWordSpan(0, 0, 2), SubtitleWordSpan(1, 9, 11)), spans)
    }

    @Before
    fun loadEnglishAndChinese() {
        // The app tags English and splits Chinese once their bundled data loads; test that, not the stand-in.
        assertTrue(EnglishMorphology.awaitReady())
        assertTrue(ChineseMorphology.awaitReady())
    }

    @Test fun mapsWordTimingsOntoCharacterRanges() {
        val segment =
            SubtitleSegment(
                id = 1,
                startMs = 0,
                endMs = 2_000,
                originalText = "Hello brave world",
                words =
                    listOf(
                        SubtitleWord("Hello", 0, 600),
                        SubtitleWord("brave", 600, 1_200),
                        SubtitleWord("world", 1_200, 2_000),
                    ),
            )

        val spans = subtitleWordSpans(segment.originalText, segment.words)

        assertEquals(3, spans.size)
        assertEquals(0, spans[0].start)
        assertEquals(5, spans[0].end)
        assertEquals(6, spans[1].start)
        assertEquals(11, spans[1].end)
        assertEquals(12, spans[2].start)
        assertEquals(17, spans[2].end)
    }

    @Test fun returnsEmptyWhenAlignmentFails() {
        val words = listOf(SubtitleWord("mismatched", 0, 500))

        assertTrue(subtitleWordSpans("different text entirely", words).isEmpty())
    }

    @Test fun malformedAutoCaptionChunkDoesNotDisableLaterHighlights() {
        val words =
            listOf(
                SubtitleWord("stale overlapping text", 0, 300),
                SubtitleWord("changes", 300, 600),
                SubtitleWord("being", 600, 900),
                SubtitleWord("applied", 900, 1_200),
            )

        val spans = subtitleWordSpans("changes being applied on web", words)

        assertEquals(listOf(1, 2, 3), spans.map { it.wordIndex })
        assertEquals("changes", "changes being applied on web".substring(spans[0].start, spans[0].end))
    }

    @Test fun spokenWordUsesColorAndUnderlineWithoutBold() {
        val segment =
            SubtitleSegment(
                id = 1,
                startMs = 0,
                endMs = 1_000,
                originalText = "really useful",
                words =
                    listOf(
                        SubtitleWord("really", 0, 500),
                        SubtitleWord("useful", 500, 1_000),
                    ),
            )

        val annotated =
            annotatedSpokenText(
                segment = segment,
                activeWordIndex = 0,
                baseColor = Color.White,
                highlightColor = Color.Yellow,
            )
        val style = annotated.spanStyles.single().item

        assertEquals(Color.Yellow, style.color)
        assertEquals(TextDecoration.Underline, style.textDecoration)
        assertEquals(null, style.fontWeight)
    }

    @Test fun wordLearningSpokenWordUsesUnderlineOnlyWithoutBoldOrBackground() {
        val segment =
            SubtitleSegment(
                id = 1,
                startMs = 0,
                endMs = 1_000,
                originalText = "really useful",
                words =
                    listOf(
                        SubtitleWord("really", 0, 500),
                        SubtitleWord("useful", 500, 1_000),
                    ),
            )

        val annotated =
            annotatedSubtitleText(
                text = segment.originalText,
                words = segment.words,
                activeWordIndex = 0,
                baseColor = Color.White,
                highlightColor = Color.Yellow,
                wordLearningEnabled = true,
            )

        val activeStyles = annotated.spanStyles.filter { it.start == 0 && it.item.textDecoration == TextDecoration.Underline }
        assertTrue("Should have active karaoke underline style", activeStyles.isNotEmpty())
        val activeStyle = activeStyles.last().item
        assertEquals(TextDecoration.Underline, activeStyle.textDecoration)
        assertEquals(Color.Unspecified, activeStyle.background)
        assertEquals(null, activeStyle.fontWeight)
    }

    @Test fun returnsEmptyWithoutWordsOrText() {
        assertTrue(subtitleWordSpans("text", emptyList()).isEmpty())
        assertTrue(
            subtitleWordSpans(
                "text",
                listOf(SubtitleWord("text", 0, 10)),
            ).isNotEmpty(),
        )
    }

    @Test fun customColorTogglesFallBackToDefaults() {
        val state =
            DualSubUiState(
                originalColorKey = "amber",
                translatedColorKey = "rose",
                highlightColorKey = "lavender",
            )
        assertEquals(subtitleColor("amber"), effectiveOriginalColor(state))
        assertEquals(subtitleColor("rose"), effectiveTranslatedColor(state))

        val disabled = state.copy(customColorsEnabled = false, wordHighlightEnabled = false)
        assertEquals(subtitleColor(DEFAULT_ORIGINAL_COLOR_KEY), effectiveOriginalColor(disabled))
        assertEquals(subtitleColor(DEFAULT_TRANSLATED_COLOR_KEY), effectiveTranslatedColor(disabled))
    }

    @Test fun storedColorKeyRejectsUnknownValues() {
        assertEquals(DEFAULT_ORIGINAL_COLOR_KEY, storedSubtitleColorKey(null, DEFAULT_ORIGINAL_COLOR_KEY))
        assertEquals("mint", storedSubtitleColorKey("mint", DEFAULT_HIGHLIGHT_COLOR_KEY))
        assertEquals(
            DEFAULT_HIGHLIGHT_COLOR_KEY,
            storedSubtitleColorKey("neon_pink", DEFAULT_HIGHLIGHT_COLOR_KEY),
        )
    }

    @Test fun backgroundAndThemeKeysRejectUnknownValues() {
        assertEquals(DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY, storedSubtitleBoxBackgroundKey(null))
        assertEquals("navy", storedSubtitleBoxBackgroundKey("navy"))
        assertEquals(DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY, storedSubtitleBoxBackgroundKey("hot_pink"))

        assertEquals(DEFAULT_APP_THEME_ACCENT_KEY, storedAppThemeAccentKey(null))
        assertEquals("rose", storedAppThemeAccentKey("rose"))
        assertEquals(DEFAULT_APP_THEME_ACCENT_KEY, storedAppThemeAccentKey("unknown"))
    }

    @Test fun resettableSettingKeysCoverEveryUserFacingPreference() {
        val expected =
            setOf(
                "font_scale",
                FULLSCREEN_FONT_SCALE_PREFERENCE,
                SUBTITLE_FONT_PREFERENCE,
                PORTRAIT_PANEL_OFFSET_PREFERENCE,
                "preferred_caption_language",
                "target_language",
                THIRD_LANGUAGE_PREFERENCE,
                THIRD_LINE_ENABLED_PREFERENCE,
                "landscape_split_enabled",
                PLAYER_EXPERIENCE_MODE_PREFERENCE,
                AUTO_OVERLAY_FULLSCREEN_PREFERENCE,
                AUTO_OVERLAY_LANDSCAPE_PREFERENCE,
                AUTO_OVERLAY_SHORTS_PREFERENCE,
                AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE,
                REMEMBER_OVERLAY_POSITION_PREFERENCE,
                OVERLAY_VERTICAL_POSITION_PREFERENCE,
                OVERLAY_HORIZONTAL_POSITION_PREFERENCE,
                MOVABLE_OVERLAY_PREFERENCE,
                COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE,
                COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE,
                FULLSCREEN_OVERLAY_VERTICAL_POSITION_PREFERENCE,
                FULLSCREEN_OVERLAY_HORIZONTAL_POSITION_PREFERENCE,
                SPLIT_LONG_SENTENCES_PREFERENCE,
                CAPTION_FORMAT_PREFERENCE,
                TRANSLATION_POSITION_PREFERENCE,
                TRANSCRIPT_FOLLOW_PREFERENCE,
                LANDSCAPE_VIDEO_FRACTION_PREFERENCE,
                SUBTITLE_ORIGINAL_COLOR_PREFERENCE,
                SUBTITLE_TRANSLATED_COLOR_PREFERENCE,
                SUBTITLE_HIGHLIGHT_COLOR_PREFERENCE,
                SUBTITLE_BOX_BACKGROUND_PREFERENCE,
                BOX_OPACITY,
                BOX_TEXT_SHADOW,
                APP_THEME_ACCENT_PREFERENCE,
                APP_COLOR_THEME_PREFERENCE,
                THEME_BRIGHTNESS_PREFERENCE,
                FLAT_SUBTITLE_LINES_PREFERENCE,
                BRIGHT_PLAYING_LINE_PREFERENCE,
                WORD_HIGHLIGHT_ENABLED_PREFERENCE,
                SUBTITLE_READING_GUIDES_PREFERENCE,
                KARAOKE_TIMING_MODE_PREFERENCE,
                CUSTOM_SUBTITLE_COLORS_ENABLED_PREFERENCE,
                LOCK_OVERLAY_TO_VIDEO_PREFERENCE,
                PRELOAD_MODELS_ENABLED_PREFERENCE,
                NATURAL_SUBTITLES_PREFERENCE,
                HIDE_SOUND_CUES_PREFERENCE,
                WORD_LEARNING_ENABLED_PREFERENCE,
                WORD_LEARNING_TARGET_PREFERENCE,
                TAP_TO_LEARN_PREFERENCE,
                WORD_LEARNING_ACTIVE_ONLY_PREFERENCE,
                com.kienhoang.dualsubreplay.translation.TRANSLATION_ENGINE_PREFERENCE,
                com.kienhoang.dualsubreplay.translation.GOOGLE_WAIT_PREFERENCE,
                com.kienhoang.dualsubreplay.update.APP_AUTO_UPDATE_PREFERENCE,
                com.kienhoang.dualsubreplay.update.UPDATE_REMINDERS_PREFERENCE,
                com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_PREFERENCE,
                com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_ONLY_PREFERENCE,
                com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_MODEL_PREFERENCE,
                com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_THINKING_PREFERENCE,
                "auto_pronounce",
                PRONUNCIATION_VOLUME_PREFERENCE,
                PHONE_VOICE_PREFERENCE,
                MEANING_IN_CONTEXT_PREFERENCE,
                MEANING_ORDER_PREFERENCE,
                PREPARE_MEANINGS_PREFERENCE,
                TRANSLATE_AGAIN_PREFERENCE,
                TAP_BAR_READING_PREFERENCE,
                TAP_BAR_WORD_FORM_PREFERENCE,
                OTHER_MEANINGS_PREFERENCE,
                LINKED_WORDS_PREFERENCE,
                *TAP_BAR_BUTTON_PREFERENCES.toTypedArray(),
                STUDY_PLAY_MODE_PREFERENCE,
                STUDY_REPEAT_COUNT_PREFERENCE,
                SKIP_SILENCE_PREFERENCE,
                KNOWN_WORDS_PREFERENCE,
                MARK_NEW_WORDS_PREFERENCE,
                MARK_LEARNING_WORDS_PREFERENCE,
                MARK_LOOKED_UP_WORDS_PREFERENCE,
                EASY_LINE_TRANSLATION_PREFERENCE,
                ANKIDROID_PREFERENCE,
                SEND_TO_APP_PREFERENCE,
                ANKICONNECT_DECK_PREFERENCE,
                CARD_AUDIO_PREFERENCE,
                CARD_PICTURE_PREFERENCE,
                CARD_FRONT_PREFERENCE,
                CARD_FRONT_SOUND_PREFERENCE,
                CARD_WORD_SOUND_PREFERENCE,
                CARD_SENTENCE_SOUND_PREFERENCE,
                CARD_PICTURE_PLACE_PREFERENCE,
                CARD_SOUND_FIRST_PREFERENCE,
                CARD_READING_PLACE_PREFERENCE,
                CARD_TRANSLATION_PLACE_PREFERENCE,
                CARD_READ_MEANING_PREFERENCE,
                CARD_READ_DICTIONARY_PREFERENCE,
                CARD_READ_TRANSLATION_PREFERENCE,
                BLUR_BOX_PREFERENCE,
                LOOP_BUTTON_PREFERENCE,
                OVERLAY_LINE_BUTTONS_PREFERENCE,
                STUDY_REPEAT_PAUSE_PREFERENCE,
                STUDY_LISTEN_REPLAY_PREFERENCE,
                STUDY_LISTEN_HIDDEN_PLAYS_PREFERENCE,
                STUDY_LISTEN_SHOWN_PLAYS_PREFERENCE,
                STUDY_LISTEN_PAUSE_AFTER_PREFERENCE,
                SLOW_REPLAY_PREFERENCE,
                SLOW_REPLAY_SPEED_PREFERENCE,
                PAUSE_AFTER_REPLAY_PREFERENCE,
                KANJI_DETAILS_PREFERENCE,
                PAGE_TOKEN_CAPTIONS_PREFERENCE,
                PAGE_TOKEN_NEEDED_PREFERENCE,
                KNOWN_WORDS_AFTER_PREFERENCE,
                SEND_ON_SAVE_PREFERENCE,
                SAVED_WORD_VIDEO_EXAMPLE_PREFERENCE,
                WORD_CARD_KANJI_OPEN_PREFERENCE,
                WORD_CARD_HANZI_OPEN_PREFERENCE,
                WORD_CARD_GRAMMAR_OPEN_PREFERENCE,
                WORD_CARD_GERMAN_CONJUGATION_OPEN_PREFERENCE,
                WORD_CARD_WORD_PARTS_OPEN_PREFERENCE,
                SKIP_ADS_PREFERENCE,
                SKIP_SPONSORS_PREFERENCE,
                ALWAYS_SKIP_SPONSORS_PREFERENCE,
                RECENT_TARGET_LANGUAGES_PREFERENCE,
                DIFFERENT_TAB_ACCOUNTS_PREFERENCE,
                NEW_TAB_DEFAULT_PREFERENCE,
                *PIP_KEYS.toTypedArray(),
                SLEEP_TIMER_QUICK_PREFERENCE,
                WHOLE_TRANSCRIPT_PREFERENCE,
                DRAWER_TABS_OPEN_PREFERENCE,
                TV_LAYOUT_PREFERENCE,
                BETA_BILIBILI_PREFERENCE,
                BETA_BILIBILI_TV_PREFERENCE,
                BETA_SCREEN_TEXT_PREFERENCE,
                MESSAGES_FROM_US_PREFERENCE,
                HOLIDAY_EFFECTS_PREFERENCE,
                SUGGEST_LYRICS_PREFERENCE,
                MY_TRANSCRIPTS_PREFERENCE,
            )
        assertEquals(expected, RESETTABLE_SETTING_KEYS.toSet())
        assertEquals(RESETTABLE_SETTING_KEYS.size, RESETTABLE_SETTING_KEYS.distinct().size)
    }

    @Test fun wordLearningModeDefaultsToEnabled() {
        val state = DualSubUiState()
        assertTrue("Word Learning Mode should be enabled by default", state.wordLearningEnabled)
        assertEquals("original", state.wordLearningTarget)
        assertTrue(state.wordLearningActiveOnly)
        assertTrue(state.tapToLearnEnabled)
    }

    @Test fun translationLineAppliesAlignedPosColorsAndDarkGrayForUnalignedWords() {
        val origTokens = LanguageAwareTokenizer.tokenize("Both Cursor and OpenAI", "en")
        val translation = "Cả con trỏ và Openai được"

        val annotated =
            annotatedSubtitleText(
                text = translation,
                words = emptyList(),
                activeWordIndex = -1,
                baseColor = Color.White,
                highlightColor = Color.Yellow,
                wordLearningEnabled = true,
                languageCode = "vi",
                alignedOriginalTokens = origTokens,
            )

        // Find style applied to "được"
        val duocStart = translation.indexOf("được")
        val duocStyles = annotated.spanStyles.filter { it.start == duocStart }
        assertTrue("Should have style for unaligned word được", duocStyles.isNotEmpty())
        assertEquals(Color(0xFF78909C), duocStyles.first().item.color) // Dark Gray for unaligned
    }

    @Test fun wordLearningActiveOnlyRestrictsPosColoringToActiveSentence() {
        val text = "Kotlin is fun"
        val words = emptyList<SubtitleWord>()

        // Inactive sentence with wordLearningActiveOnly = true -> should NOT have POS styles
        val inactiveAnnotated =
            annotatedSubtitleText(
                text = text,
                words = words,
                activeWordIndex = -1,
                baseColor = Color.White,
                highlightColor = Color.Yellow,
                wordLearningEnabled = false, // When inactive and active-only is ON
                languageCode = "en",
            )
        assertTrue("Inactive sentence should have no POS spans", inactiveAnnotated.spanStyles.isEmpty())

        // Active sentence with wordLearningActiveOnly = true -> should have POS styles
        val activeAnnotated =
            annotatedSubtitleText(
                text = text,
                words = words,
                activeWordIndex = -1,
                baseColor = Color.White,
                highlightColor = Color.Yellow,
                wordLearningEnabled = true, // When active
                languageCode = "en",
            )
        assertTrue("Active sentence should have POS spans", activeAnnotated.spanStyles.isNotEmpty())
    }

    @Test
    fun newAndLearningWordRangesUseDistinctBackgroundColors() {
        val newColor = newWordTint(Color.Cyan)
        val learningColor = learningWordTint(Color.Yellow)
        val annotated =
            annotatedSubtitleText(
                text = "I need coffee",
                words = emptyList(),
                activeWordIndex = -1,
                baseColor = Color.White,
                highlightColor = Color.Cyan,
                wordLearningEnabled = false,
                newWordRanges = listOf(7..12),
                newWordColor = newColor,
                learningWordRanges = listOf(2..5),
                learningWordColor = learningColor,
            )
        val newSpan = annotated.spanStyles.first { it.start == 7 && it.end == 13 }
        val learningSpan = annotated.spanStyles.first { it.start == 2 && it.end == 6 }
        assertEquals(newColor, newSpan.item.background)
        assertEquals(learningColor, learningSpan.item.background)
    }
}
