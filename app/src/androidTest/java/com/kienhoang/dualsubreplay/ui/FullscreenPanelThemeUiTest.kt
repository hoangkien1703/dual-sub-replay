package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/**
 * The fullscreen subtitle box and its settings pill in every app theme (owner question 2026-12-15:
 * "did the panel in Fullscreen mode follow the theme?"). Each theme's picture goes to the UI
 * screenshots, and the colors are checked so a fixed color can't slip back in.
 */
class FullscreenPanelThemeUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val density = context.resources.displayMetrics.density

    @After
    fun forgetTheColors() {
        preferences
            .edit()
            .remove(APP_COLOR_THEME_PREFERENCE)
            .remove(SUBTITLE_BOX_BACKGROUND_PREFERENCE)
            .commit()
    }

    @Test
    fun theFullscreenBoxAndItsPillFollowEveryTheme() {
        preferences.edit().remove(SUBTITLE_BOX_BACKGROUND_PREFERENCE).commit()
        composeRule.setContent {
            DualSubTheme {
                // Black stands in for the video under the box, as in fullscreen.
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    val boxKey = storedSubtitleBoxBackgroundKey(preferences.getString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, null))
                    LearningSubtitleOverlay(
                        content = LearningOverlayContent("We still have time.", "Chúng ta vẫn còn thời gian.", null),
                        fontScale = 1.2f,
                        isFullscreen = true,
                        backgroundColor = subtitleBoxBackgroundColor(boxKey, LocalAppColorTheme.current),
                        tapToLearnEnabled = false,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp),
                        onSettings = {},
                        onClose = {},
                    )
                }
            }
        }
        AppColorThemeOption.entries.forEach { theme ->
            composeRule.runOnIdle { preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, theme.key).commit() }
            composeRule.waitForIdle()
            val expected = themeSubtitleBoxColor(theme)

            val box = composeRule.onNodeWithTag("learning_subtitle_overlay").captureToImage()
            val boxPixel = box.pixelAt(12f, 3f)
            assertTrue("${theme.name} box is $boxPixel, not $expected", boxPixel.looksLike(expected))

            composeRule.onNodeWithTag("learning_subtitle_overlay").performClick()
            // Past the pill's 160 ms fade-in, so it is checked at full strength.
            composeRule.mainClock.advanceTimeBy(PILL_FADE_IN_MS)
            composeRule.waitForIdle()
            val pill = composeRule.onNodeWithTag(OVERLAY_TOOLS_TAG).captureToImage()
            val pillPixel = pill.pixelAtX(pill.width / 2f, 4f)
            assertTrue("${theme.name} pill is $pillPixel, not $expected", pillPixel.looksLike(overlayToolsColor(expected)))
            saveUiEvidence("fullscreen-panel-${theme.key.replace('_', '-')}")

            // The pill hides itself after a moment, so the next tap shows it again.
            composeRule.mainClock.advanceTimeBy(3_000)
            composeRule.onNodeWithTag(OVERLAY_TOOLS_TAG).assertDoesNotExist()
        }
    }

    private fun ImageBitmap.pixelAt(
        xDp: Float,
        yDp: Float,
    ): Color = toPixelMap()[(xDp * density).toInt(), (yDp * density).toInt()]

    private fun ImageBitmap.pixelAtX(
        xPx: Float,
        yDp: Float,
    ): Color = toPixelMap()[xPx.toInt(), (yDp * density).toInt()]

    /**
     * The see-through [color] either as it is (a picture that keeps transparency, like the pill's own
     * window) or laid over the black video.
     */
    private fun Color.looksLike(color: Color): Boolean {
        fun close(
            red: Float,
            green: Float,
            blue: Float,
        ) = abs(this.red - red) <= TOLERANCE && abs(this.green - green) <= TOLERANCE && abs(this.blue - blue) <= TOLERANCE
        return close(color.red, color.green, color.blue) ||
            close(color.red * color.alpha, color.green * color.alpha, color.blue * color.alpha)
    }

    private companion object {
        const val TOLERANCE = 0.035f
        const val PILL_FADE_IN_MS = 400L
    }
}
