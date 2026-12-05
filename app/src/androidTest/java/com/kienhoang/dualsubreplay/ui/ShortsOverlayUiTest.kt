package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ShortsOverlayUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    @After
    fun forgetTheSetting() {
        preferences.edit().remove(AUTO_OVERLAY_SHORTS_PREFERENCE).commit()
    }

    private fun showBox(
        original: String,
        translated: String,
    ) {
        composeRule.setContent {
            DualSubTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF3A3530))) {
                    LearningSubtitleOverlay(
                        content = LearningOverlayContent(originalText = original, translatedText = translated, statusText = null),
                        fontScale = 1f,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 18.dp),
                        onSettings = {},
                        onClose = {},
                    )
                }
            }
        }
    }

    @Test
    fun theBoxOnTheVideoFitsAShortLineAndCentersIt() {
        showBox("and I'm not a fan.", "và tôi không thích.")

        val screen = composeRule.onRoot().getBoundsInRoot()
        val box = composeRule.onNodeWithTag("learning_subtitle_overlay").getBoundsInRoot()
        val boxWidth = (box.right - box.left).value
        val screenWidth = (screen.right - screen.left).value
        assertTrue("box fits its text: $boxWidth of $screenWidth", boxWidth < screenWidth * 0.7f)
        assertEquals((screen.left + screen.right).value / 2f, (box.left + box.right).value / 2f, 2f)
        saveUiEvidence("overlay-short-line-centered", composeRule.onRoot().captureToImage())
    }

    @Test
    fun aLongLineStillStopsAtTheOldWidth() {
        showBox(
            "It's not necessarily going to reduce the anxiety you feel before a big game",
            "Nó không nhất thiết sẽ làm giảm sự lo lắng bạn cảm thấy trước một trận đấu lớn",
        )

        val screen = composeRule.onRoot().getBoundsInRoot()
        val box = composeRule.onNodeWithTag("learning_subtitle_overlay").getBoundsInRoot()
        val boxWidth = (box.right - box.left).value
        val screenWidth = (screen.right - screen.left).value
        assertTrue("box stays inside 90%: $boxWidth of $screenWidth", boxWidth <= screenWidth * 0.9f + 1f)
        assertEquals((screen.left + screen.right).value / 2f, (box.left + box.right).value / 2f, 2f)
        saveUiEvidence("overlay-long-line-centered", composeRule.onRoot().captureToImage())
    }

    @Test
    fun shortsSwitchIsOnByDefaultAndTurnsOff() {
        composeRule.setContent {
            DualSubTheme {
                SubtitleSettingsDialog(
                    sourcePreference = "auto",
                    targetLanguage = "vi",
                    availableSourceLanguages = emptyList(),
                    fontScale = 1f,
                    landscapeSplitEnabled = true,
                    onSourceChange = {},
                    onTargetChange = {},
                    onFontScaleChange = {},
                    onLandscapeSplitChange = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings_section_overlay").performScrollTo().performClick()
        composeRule.onNodeWithTag("auto_overlay_shorts_switch").performScrollTo().assertIsOn()
        composeRule.waitForIdle()
        // The section opens with an animation; the device screenshot waits for it to settle.
        Thread.sleep(1_000)
        saveUiEvidence("settings-overlay-on-shorts")
        composeRule.onNodeWithTag("auto_overlay_shorts_switch").performClick()
        composeRule.waitUntil(5_000) { !preferences.getBoolean(AUTO_OVERLAY_SHORTS_PREFERENCE, true) }
        assertFalse(preferences.getBoolean(AUTO_OVERLAY_SHORTS_PREFERENCE, true))
    }
}
