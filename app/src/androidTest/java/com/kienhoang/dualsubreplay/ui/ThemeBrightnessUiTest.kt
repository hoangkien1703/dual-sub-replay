package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import com.kienhoang.dualsubreplay.ui.theme.dualSubColorScheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The Theme brightness slider under the theme cards, and the subtitle panel at its middle and both ends. */
class ThemeBrightnessUiTest {
    @get:Rule val compose = createComposeRule()

    private val preferences = studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext)
    private var background = Color.Unspecified

    @Before
    @After
    fun forgetTheTheme() {
        preferences
            .edit()
            .remove(APP_COLOR_THEME_PREFERENCE)
            .remove(THEME_BRIGHTNESS_PREFERENCE)
            .remove(APP_THEME_ACCENT_PREFERENCE)
            .commit()
    }

    private fun show(content: @Composable () -> Unit) =
        compose.setContent {
            DualSubTheme {
                background = MaterialTheme.colorScheme.background
                content()
            }
        }

    private fun slide(to: Int) {
        compose.onNodeWithTag(THEME_BRIGHTNESS_PREFERENCE).performSemanticsAction(SemanticsActions.SetProgress) { it(to.toFloat()) }
        compose.waitForIdle()
        assertEquals(to, storedThemeBrightness(preferences))
    }

    @Test
    fun theSliderChangesTheWholeAppAndTheMiddleGivesTheThemeBack() {
        show {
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
        compose.onNodeWithTag("settings_section_colors").performScrollTo().performClick()
        compose.onNodeWithTag(THEME_BRIGHTNESS_PREFERENCE).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Brighter").performScrollTo().assertIsDisplayed()
        val normal = background
        saveUiEvidence("theme-brightness-settings-normal")

        slide(DARKEST_THEME)
        assertTrue(background.luminance() < normal.luminance())
        saveUiEvidence("theme-brightness-settings-darker")

        slide(BRIGHTEST_THEME)
        assertTrue(background.luminance() > normal.luminance())
        saveUiEvidence("theme-brightness-settings-brighter")

        slide(DEFAULT_THEME_BRIGHTNESS)
        assertEquals(normal, background)

        // Black has nothing to darken, so it has no slider.
        compose.onNodeWithTag("color_option_app_colors_black").performScrollTo().performClick()
        compose.onNodeWithTag(THEME_BRIGHTNESS_PREFERENCE).assertDoesNotExist()
    }

    @Test
    fun oceanSubtitlesDarkerNormalAndBrighter() {
        show {
            SideSubtitlePanel(PANEL, Modifier.fillMaxSize(), onHide = {}, onSettings = {}, onRetry = {}, onReplay = {})
        }
        val levels = listOf("darker" to DARKEST_THEME, "normal" to DEFAULT_THEME_BRIGHTNESS, "brighter" to BRIGHTEST_THEME)
        for ((name, level) in levels) {
            preferences.edit().putInt(THEME_BRIGHTNESS_PREFERENCE, level).commit()
            val expected = dualSubColorScheme(DEFAULT_APP_THEME_ACCENT_KEY, brightness = level).background
            compose.waitUntil(5_000) { background == expected }
            compose.waitForIdle()
            compose.onNodeWithText("Are you ready?").assertIsDisplayed()
            saveUiEvidence("theme-brightness-ocean-$name")
        }
    }

    private companion object {
        val LINES =
            listOf(
                "Good morning, everyone." to "Chào buổi sáng mọi người.",
                "Today we are going to learn how to order coffee in a small cafe." to
                    "Hôm nay chúng ta sẽ học cách gọi cà phê trong một quán nhỏ.",
                "Are you ready?" to "Bạn sẵn sàng chưa?",
                "Let's begin with the menu." to "Hãy bắt đầu với thực đơn.",
                "What would you like to drink?" to "Bạn muốn uống gì?",
                "A coffee with milk, please." to "Cho tôi một cà phê sữa.",
                "Anything else?" to "Còn gì nữa không?",
                "No, that is all." to "Không, vậy là đủ rồi.",
            )

        /** Synthetic lines, the second one playing. */
        val PANEL =
            DualSubUiState(
                activeVideoId = "synthetic",
                segments =
                    LINES.mapIndexed { index, (original, translated) ->
                        SubtitleSegment(index.toLong(), index * 2_000L, index * 2_000L + 2_000L, original, translated)
                    },
                currentIndex = 1,
                resolvedSourceLanguage = "en",
                loadedTrackId = "en",
                targetLanguage = "vi",
                wordHighlightEnabled = false,
                wordLearningEnabled = false,
            )
    }
}
