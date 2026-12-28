package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.SPLIT_SENTENCE_MAX_CHARACTERS
import com.kienhoang.dualsubreplay.data.SubtitleMerger
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Verifies improved CJK dual subtitle cards in Ocean dark and Light themes, plus symmetric ABOVE spacing. */
class DualSubtitlesPolishUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val density = context.resources.displayMetrics.density

    @After
    fun forgetTheme() {
        preferences.edit().remove(APP_COLOR_THEME_PREFERENCE).commit()
    }

    private fun japaneseDualRows(): List<SubtitleSegment> {
        val firstSentence = "ふみさんはこの本で日本の観光地とか素敵な場所をたくさん紹介してくれています。"
        val firstTranslation = "Trong cuốn sách này, Fumi giới thiệu nhiều địa điểm tham quan tuyệt vời ở Nhật Bản."
        val firstRunawayPrefix = "Trong cuốn sách này, Fumi giới thiệu nhiều địa điểm tham quan tuyệt vời ở Nhật Bản"
        val firstParts = SubtitleMerger.splitSentenceChunks(firstSentence, SPLIT_SENTENCE_MAX_CHARACTERS)
        val firstSlices =
            translationSlices(
                translated = firstTranslation,
                sourceLength = firstSentence.length,
                cuts = listOf(firstParts[0].length),
                prefixTranslations = listOf(firstRunawayPrefix),
            )

        val secondSentence = "そして、実際にこの場所に行った時に使える日本語を紹介してくれています。"
        val secondTranslation = "Nó cũng giới thiệu những từ tiếng Nhật mà bạn có thể sử dụng khi thực sự đến địa điểm này."
        val secondParts = SubtitleMerger.splitSentenceChunks(secondSentence, SPLIT_SENTENCE_MAX_CHARACTERS)
        val secondSlices =
            translationSlices(
                translated = secondTranslation,
                sourceLength = secondSentence.length,
                cuts = listOf(secondParts[0].length),
            )

        val activeWords =
            listOf(
                SubtitleWord("そして、", 4_000, 4_500),
                SubtitleWord("実際", 4_500, 5_000),
                SubtitleWord("に", 5_000, 5_200),
                SubtitleWord("この", 5_200, 5_500),
                SubtitleWord("場所", 5_500, 6_000),
                SubtitleWord("に", 6_000, 6_200),
                SubtitleWord("行った", 6_200, 6_600),
                SubtitleWord("時に", 6_600, 7_000),
            )
        return listOf(
            SubtitleSegment(0, 0, 2_000, firstParts[0], firstSlices[0]),
            SubtitleSegment(1, 2_000, 4_000, firstParts[1], firstSlices[1]),
            SubtitleSegment(2, 4_000, 7_000, secondParts[0], secondSlices[0], words = activeWords),
            SubtitleSegment(3, 7_000, 10_000, secondParts[1], secondSlices[1]),
        )
    }

    private fun renderJapaneseTranscript() {
        val rows = japaneseDualRows()
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(
                        Modifier.padding(6.dp).testTag("dual_subtitles_polish"),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        rows.forEachIndexed { index, segment ->
                            CompactSubtitleCard(
                                segment = segment,
                                active = index == 2,
                                fontScale = 1f,
                                onReplay = {},
                                activeWordIndex = if (index == 2) 4 else -1,
                                wordLearningEnabled = true,
                                resolvedSourceLanguage = "ja",
                                targetLanguage = "vi",
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun japaneseDualSubtitlesRenderCleanlyInDarkAndLightThemes() {
        renderJapaneseTranscript()
        saveUiEvidence("dual-subtitles-polish-dark", composeRule.onRoot().captureToImage())

        composeRule.runOnIdle {
            preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        }
        composeRule.waitForIdle()
        saveUiEvidence("dual-subtitles-polish-light", composeRule.onRoot().captureToImage())
    }

    @Test
    fun translationAboveHasVisibleGapBeforeOriginalLine() {
        val segment = SubtitleSegment(1, 0, 2_000, "Original line", "Translated line")
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(12.dp)) {
                        CompactSubtitleCard(
                            segment = segment,
                            active = true,
                            fontScale = 1f,
                            onReplay = {},
                            translationPosition = TranslationPosition.ABOVE,
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        val translationBounds = composeRule.onNodeWithText("Translated line", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val originalBounds = composeRule.onNodeWithText("Original line", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val gapDp = (originalBounds.top - translationBounds.bottom) / density
        assertTrue("Expected at least 3dp gap between ABOVE translation and original, got $gapDp dp", gapDp >= 3f)
    }
}
