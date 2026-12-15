package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/**
 * Settings → Colors & theme → Flat subtitle lines (owner pick 2026-12-03): flat lines with a soft fill on the playing
 * line, on by default for new installs (owner pick 2026-12-15); boxed lines when it is off.
 */
class FlatSubtitleLinesUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val density = context.resources.displayMetrics.density

    @After
    fun forgetTheSettings() {
        preferences
            .edit()
            .remove(FLAT_SUBTITLE_LINES_PREFERENCE)
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
    }

    private fun showTranscript() {
        composeRule.setContent {
            DualSubTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        CompactSubtitleCard(
                            SubtitleSegment(1, 0, 2_000, "It's not necessarily going to reduce the anxiety", "它不一定会减少焦虑，"),
                            false,
                            1f,
                            {},
                        )
                        CompactSubtitleCard(
                            SubtitleSegment(2, 2_000, 4_000, "but it will stop it from spinning out.", "但会阻止它蔓延。"),
                            true,
                            1f,
                            {},
                            wordLearningEnabled = true,
                            resolvedSourceLanguage = "en",
                            targetLanguage = "zh-CN",
                        )
                        Box(Modifier.testTag("quiet_line")) {
                            CompactSubtitleCard(
                                SubtitleSegment(3, 4_000, 6_000, "So the next time you begin to feel those anxiety", "所以，下次当你开始感受到这"),
                                false,
                                1f,
                                {},
                            )
                        }
                        CompactSubtitleCard(SubtitleSegment(4, 6_000, 8_000, "signs,", "些焦虑迹象时，"), false, 1f, {})
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** Whether the line's left edge, half way down, differs from the panel beside it: an outline. */
    private fun hasOutline(line: ImageBitmap): Boolean {
        val pixels = line.toPixelMap()
        val middle = line.height / 2
        val edge = pixels[(0.5f * density).toInt(), middle]
        val inside = pixels[(4 * density).toInt(), middle]
        val difference = abs(edge.red - inside.red) + abs(edge.green - inside.green) + abs(edge.blue - inside.blue)
        return difference > 0.04f
    }

    @Test
    fun linesAreFlatByDefault() {
        preferences.edit().remove(FLAT_SUBTITLE_LINES_PREFERENCE).commit()
        showTranscript()
        assertFalse(hasOutline(composeRule.onNodeWithTag("quiet_line").captureToImage()))
        saveUiEvidence("subtitle-lines-flat-dark", composeRule.onRoot().captureToImage())
    }

    @Test
    fun turningTheSettingOffBoxesTheLines() {
        preferences.edit().putBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, false).commit()
        showTranscript()
        assertTrue(hasOutline(composeRule.onNodeWithTag("quiet_line").captureToImage()))
        saveUiEvidence("subtitle-lines-boxed-dark", composeRule.onRoot().captureToImage())
    }

    @Test
    fun theLightThemeShowsBothStyles() {
        preferences
            .edit()
            .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key)
            .putBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, false)
            .commit()
        showTranscript()
        assertTrue(hasOutline(composeRule.onNodeWithTag("quiet_line").captureToImage()))
        saveUiEvidence("subtitle-lines-boxed-light", composeRule.onRoot().captureToImage())

        // The lines follow the setting while they are on screen, as when the AI assistant changes it.
        composeRule.runOnIdle { preferences.edit().putBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, true).commit() }
        composeRule.waitUntil(5_000) { !hasOutline(composeRule.onNodeWithTag("quiet_line").captureToImage()) }
        saveUiEvidence("subtitle-lines-flat-light", composeRule.onRoot().captureToImage())
    }

    @Test
    fun theColorsSectionMakesTheLinesFlat() {
        preferences.edit().putBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, false).commit()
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

        composeRule.onNodeWithTag("settings_section_colors").performScrollTo().performClick()
        composeRule.onNodeWithTag("flat_subtitle_lines_switch").performScrollTo().performClick()
        composeRule.waitUntil(5_000) { preferences.getBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, false) }
        assertEquals(true, preferences.getBoolean(FLAT_SUBTITLE_LINES_PREFERENCE, false))
        composeRule.onNodeWithTag("flat_subtitle_lines_switch").performScrollTo()
        composeRule.waitForIdle()
        saveUiEvidence("settings-flat-subtitle-lines")
    }
}
