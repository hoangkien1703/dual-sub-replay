package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.ChineseMorphology
import com.kienhoang.dualsubreplay.data.RubyGuide
import com.kienhoang.dualsubreplay.data.SubtitleReadingGuides
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Verifies Furigana/Pinyin rendering, Settings toggle, and gear-popup Caption format chips. */
class SubtitleReadingGuidesUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    @After
    fun restorePreferences() {
        preferences
            .edit()
            .remove(SUBTITLE_READING_GUIDES_PREFERENCE)
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
    }

    @Test
    fun japaneseFuriganaRendersInDarkAndLightAndHidesWhenDisabled() {
        preferences.edit().putBoolean(SUBTITLE_READING_GUIDES_PREFERENCE, true).commit()
        val rows =
            listOf(
                SubtitleSegment(
                    0,
                    0,
                    2_500,
                    "ふみさんはこの本で日本の観光地とか",
                    "Trong cuốn sách này, Fumi giới thiệu nhiều địa điểm tham quan",
                ),
                SubtitleSegment(
                    1,
                    2_500,
                    5_000,
                    "素敵な場所をたくさん紹介してくれています。",
                    "tuyệt vời ở Nhật Bản.",
                ),
                SubtitleSegment(
                    2,
                    5_000,
                    7_500,
                    "そして、実際にこの場所に行った時に",
                    "Và khi bạn thực sự đến địa điểm này,",
                ),
                SubtitleSegment(
                    3,
                    7_500,
                    10_000,
                    "使える日本語を紹介してくれています。",
                    "sách còn giới thiệu tiếng Nhật có thể dùng được.",
                ),
            )
        val mockGuides: (String, String?) -> List<RubyGuide> = { text, _ ->
            when (text) {
                rows[0].originalText ->
                    listOf(
                        RubyGuide(7, 8, "ほん"),
                        RubyGuide(9, 11, "にほん"),
                        RubyGuide(12, 15, "かんこうち"),
                    )
                rows[1].originalText ->
                    listOf(
                        RubyGuide(0, 2, "すてき"),
                        RubyGuide(3, 5, "ばしょ"),
                        RubyGuide(10, 12, "しょうかい"),
                    )
                rows[2].originalText ->
                    listOf(
                        RubyGuide(4, 6, "じっさい"),
                        RubyGuide(9, 11, "ばしょ"),
                        RubyGuide(12, 13, "い"),
                        RubyGuide(15, 16, "とき"),
                    )
                rows[3].originalText ->
                    listOf(
                        RubyGuide(0, 1, "つか"),
                        RubyGuide(3, 6, "にほんご"),
                        RubyGuide(7, 9, "しょうかい"),
                    )
                else -> emptyList()
            }
        }

        composeRule.setContent {
            DualSubTheme {
                CompositionLocalProvider(LocalSubtitleReadingGuidesOverride provides mockGuides) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Column(
                            Modifier.padding(6.dp).testTag("furigana_panel"),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            rows.forEachIndexed { index, segment ->
                                CompactSubtitleCard(
                                    segment = segment,
                                    active = index == 2,
                                    fontScale = 1f,
                                    onReplay = {},
                                    resolvedSourceLanguage = "ja",
                                    targetLanguage = "vi",
                                )
                            }
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val heightWithGuides =
            composeRule
                .onNodeWithText(rows[2].originalText, useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
                .height
        saveUiEvidence("dual-subtitles-furigana-dark", composeRule.onRoot().captureToImage())

        composeRule.runOnIdle {
            preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        }
        composeRule.waitForIdle()
        saveUiEvidence("dual-subtitles-furigana-light", composeRule.onRoot().captureToImage())

        composeRule.runOnIdle {
            preferences.edit().putBoolean(SUBTITLE_READING_GUIDES_PREFERENCE, false).commit()
        }
        composeRule.waitForIdle()
        val heightWithoutGuides =
            composeRule
                .onNodeWithText(rows[2].originalText, useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
                .height
        assertTrue(
            "Turning reading guides off should remove ruby line height ($heightWithGuides -> $heightWithoutGuides)",
            heightWithGuides > heightWithoutGuides,
        )
    }

    @Test
    fun chinesePinyinRendersFromBundledDictionary() {
        preferences.edit().putBoolean(SUBTITLE_READING_GUIDES_PREFERENCE, true).commit()
        assertTrue(ChineseMorphology.awaitReady())
        val rows =
            listOf(
                SubtitleSegment(0, 0, 3_000, "我在银行工作了三年。", "Tôi đã làm việc ở ngân hàng ba năm."),
                SubtitleSegment(1, 3_000, 6_000, "今天天气很好，我们去公园散步吧。", "Hôm nay thời tiết rất đẹp, chúng ta đi dạo công viên nhé."),
                SubtitleSegment(2, 6_000, 9_000, "我們在學校學習中文。", "Chúng tôi học tiếng Trung ở trường."),
            )
        assertTrue(SubtitleReadingGuides.guides(rows[0].originalText, "zh").isNotEmpty())
        assertTrue(SubtitleReadingGuides.guides(rows[1].originalText, "zh").isNotEmpty())

        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.padding(6.dp).testTag("pinyin_panel"),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        rows.forEachIndexed { index, segment ->
                            CompactSubtitleCard(
                                segment = segment,
                                active = index == 1,
                                fontScale = 1f,
                                onReplay = {},
                                resolvedSourceLanguage = "zh",
                                targetLanguage = "vi",
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        saveUiEvidence("dual-subtitles-pinyin-dark", composeRule.onRoot().captureToImage())
    }

    @Test
    fun gearPopupShowsOneTapCaptionFormatChips() {
        var picked = CaptionFormat.SHORT_PHRASES
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    var format by remember { mutableStateOf(CaptionFormat.SHORT_PHRASES) }
                    QuickLanguageSettingsDialog(
                        sourcePreference = "ja",
                        targetLanguage = "vi",
                        availableSourceLanguages = listOf(CaptionLanguage("ja", "Japanese")),
                        onSourceChange = {},
                        onTargetChange = {},
                        onOpenAllSettings = {},
                        captionFormat = format,
                        onCaptionFormatChange = {
                            format = it
                            picked = it
                        },
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_caption_format_short_phrases").assertIsDisplayed()
        composeRule.onNodeWithTag("quick_caption_format_whole_sentence").assertIsDisplayed()
        saveUiEvidence("gear-popup-caption-format")

        composeRule.onNodeWithTag("quick_caption_format_whole_sentence").performClick()
        composeRule.waitForIdle()
        assertEquals(CaptionFormat.WHOLE_SENTENCE, picked)
    }

    @Test
    fun readingGuidesSwitchUpdatesPreference() {
        assertFalse(readSubtitleReadingGuides(context))
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SubtitleReadingGuidesSetting()
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subtitle_reading_guides_switch").performClick()
        composeRule.waitUntil(5_000) { readSubtitleReadingGuides(context) }
        assertTrue(readSubtitleReadingGuides(context))

        composeRule.onNodeWithTag("subtitle_reading_guides_switch").performClick()
        composeRule.waitUntil(5_000) { !readSubtitleReadingGuides(context) }
        assertFalse(readSubtitleReadingGuides(context))
    }
}
