package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import org.junit.Rule
import org.junit.Test

class CaptionPresentationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun referenceKeepsBothEnglishRowsInPlace() {
        val full = "我们用钥匙开了门。"
        val rows =
            withSentenceSlices(
                "We opened the door with a key",
                listOf(SubtitleSegment(0, 0, 2000, "We opened the door"), SubtitleSegment(1, 2000, 4000, "with a key")),
                semantic = true,
            )
        val shown = withTranslation(rows, 0, full)
        check(shown.all { it.sentenceReference && it.translatedText == full }) { shown.toString() }
        val index = mutableStateOf(0)
        compose.setContent {
            MaterialTheme {
                Column {
                    shown.forEachIndexed { i, row ->
                        CompactSubtitleCard(
                            row,
                            index.value == i,
                            1.2f,
                            {},
                            targetLanguage = "zh",
                            showTranslation = showsRowTranslation(shown, i, TranslationPosition.BELOW),
                        )
                    }
                }
            }
        }
        val first = top("We opened the door")
        val second = top("with a key")
        val reference = top(full)
        saveUiEvidence("reference-at-rest")
        for (target in listOf(1, 0, 1)) {
            compose.runOnIdle { index.value = target }
            compose.onAllNodesWithText(full, useUnmergedTree = true).assertCountEquals(1)
            checkTop("first", first, top("We opened the door"))
            checkTop("second", second, top("with a key"))
            checkTop("reference", reference, top(full))
        }
    }

    private fun top(text: String) =
        compose
            .onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
            .top

    private fun checkTop(
        name: String,
        expected: Float,
        actual: Float,
    ) {
        check(expected == actual) { "$name moved from $expected to $actual" }
    }

    @Test
    fun bottomAnchoredEnglishStaysPutWhenAReferenceAppears() {
        val text = "We opened the door"
        val translated = "我们打开门。"
        val full = "我们小心地用钥匙打开了那扇大门。"
        val first =
            withSentenceSlices(
                "$text with a key",
                listOf(SubtitleSegment(0, 0, 2000, text), SubtitleSegment(1, 2000, 4000, "with a key")),
                semantic = true,
            ).first().copy(translatedText = translated)
        val state = mutableStateOf(first)
        val order = mutableStateOf(TranslationPosition.BELOW)
        val tappable = mutableStateOf(true)
        compose.setContent {
            val current = state.value
            MaterialTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    LearningSubtitleOverlay(
                        LearningOverlayContent(current.originalText, current.translatedText, null, segment = current),
                        fontScale = 1.2f,
                        isFullscreen = true,
                        orientation = Configuration.ORIENTATION_LANDSCAPE,
                        translationPosition = order.value,
                        targetLanguageCode = "zh",
                        tapToLearnEnabled = tappable.value,
                        onSettings = {},
                        onClose = {},
                    )
                }
            }
        }
        for (position in TranslationPosition.entries) {
            for (taps in listOf(true, false)) {
                compose.runOnIdle {
                    tappable.value = taps
                    order.value = position
                    state.value = first
                }
                val start = top(text)
                compose.runOnIdle { state.value = first.copy(sentenceReference = true, translatedText = full) }
                compose.onAllNodesWithText(full, useUnmergedTree = true).assertCountEquals(1)
                checkTop("overlay-$position-$taps", start, top(text))
                check((top(full) > start) == (position == TranslationPosition.BELOW))
                compose.runOnIdle { state.value = first }
                checkTop("back-$position-$taps", start, top(text))
            }
        }
    }

    @Test fun pauseVisibilityUpdatesBothPresentationsWithoutReopening() {
        val state =
            mutableStateOf(
                DualSubUiState(
                    activeVideoId = "dQw4w9WgXcQ",
                    currentIndex = 0,
                    originalVisibility = CaptionVisibility.ALWAYS,
                    translatedVisibility = CaptionVisibility.PAUSED,
                    segments =
                        listOf(
                            SubtitleSegment(
                                0,
                                0,
                                2000,
                                "Hello world",
                                "Xin chào",
                                listOf(SubtitleWord("Hello", 0, 1000), SubtitleWord("world", 1000, 2000)),
                            ),
                        ),
                ),
            )
        compose.setContent {
            MaterialTheme {
                Column(Modifier.systemBarsPadding()) {
                    val current = state.value
                    CompactSubtitleCard(
                        current.segments.single(),
                        true,
                        1f,
                        {},
                        activeWordIndex = current.activeWordIndex,
                        showOriginal = current.showOriginal(),
                        showTranslation = current.showTranslation(),
                    )
                    LearningSubtitleOverlay(
                        learningOverlayContent(current)!!,
                        1f,
                        0f,
                        orientation = Configuration.ORIENTATION_LANDSCAPE,
                        onPositionChange = {},
                        onSettings = {},
                        onClose = {},
                    )
                }
            }
        }
        compose.onAllNodesWithText("Xin chào").assertCountEquals(0)
        compose.runOnIdle { state.value = state.value.copy(playbackPaused = true, activeWordIndex = 1) }
        compose.onAllNodesWithText("Xin chào").assertCountEquals(2)
        // Capture the synchronized Compose frame, rather than a possibly older
        // compositor frame from UiAutomation immediately after state changes.
        val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { directory ->
            java.io.File(directory).mkdirs()
            java.io.File(directory, "caption-pause-both-presentations.png").outputStream().use {
                screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        compose.runOnIdle { state.value = state.value.copy(playbackPaused = false) }
        compose.onAllNodesWithText("Xin chào").assertCountEquals(0)
    }
}
