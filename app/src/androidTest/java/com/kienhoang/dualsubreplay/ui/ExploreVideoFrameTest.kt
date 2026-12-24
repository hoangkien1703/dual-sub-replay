package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExploreVideoFrameTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun portraitWithControlsSpace() = checkFrame(fullscreen = false, portrait = true)

    @Test
    fun portraitFullscreen() = checkFrame(fullscreen = true, portrait = true)

    @Test
    fun landscapeKeepsOverlay() = checkFrame(fullscreen = false, portrait = false)

    private fun checkFrame(
        fullscreen: Boolean,
        portrait: Boolean,
    ) {
        val size = if (portrait) ExploreVideoSize(1080, 1920) else ExploreVideoSize(1920, 1080)
        val line = SubtitleSegment(1, 0, 1000, "Good morning", "Buenos días")
        compose.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxSize()) {
                    ExploreVideoFrame(
                        modifier = if (fullscreen) Modifier.fillMaxSize() else Modifier.height(320.dp),
                        separateCaptions = size.portrait,
                        line = line,
                        fullscreen = fullscreen,
                        controlsShowing = !fullscreen,
                    ) { overlay ->
                        Surface(
                            modifier = Modifier.videoSurface(size, 0).testTag("frame"),
                            color = Color(0xFF168B92),
                        ) {}
                        overlay()
                    }
                }
            }
        }
        val frame = compose.onNodeWithTag("frame").fetchSemanticsNode().boundsInRoot
        assertEquals(frame.height * size.width / size.height, frame.width, 2f)
        for (text in listOf("Good morning", "Buenos días")) {
            val bounds =
                compose
                    .onNodeWithText(text)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot
            if (portrait) assertTrue(bounds.top >= frame.bottom) else assertTrue(bounds.top < frame.bottom)
        }
        if (portrait) {
            assertCaptionContrast(line.originalText)
            saveUiEvidence(if (fullscreen) "explore-portrait-fullscreen" else "explore-portrait")
        }
    }

    // The original can inherit black text even when the caption uses a dark surface.
    private fun assertCaptionContrast(text: String) {
        val pixels = compose.onNodeWithText(text).captureToImage().toPixelMap()
        var darkest = 1f
        var brightest = 0f
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val light = pixels[x, y].luminance()
                darkest = minOf(darkest, light)
                brightest = maxOf(brightest, light)
            }
        }
        assertTrue((brightest + .05f) / (darkest + .05f) >= 4.5f)
    }
}
