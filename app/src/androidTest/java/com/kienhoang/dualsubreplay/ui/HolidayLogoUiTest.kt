package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.BRAND_SAPPHIRE
import com.kienhoang.dualsubreplay.ui.theme.LocalBrandCorner
import com.kienhoang.dualsubreplay.ui.theme.dualSubColorScheme
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** Screenshots of the holiday logo (Dec 15 to Jan 1) on the dark and light themes, for review. */
class HolidayLogoUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun menuLogoWearsTheHolidayHatOnDarkTheme() = menuEvidence(AppColorThemeOption.DEEP_TEAL.key, "holiday-logo-menu-dark")

    @Test fun menuLogoWearsTheHolidayHatOnLightTheme() = menuEvidence(AppColorThemeOption.LIGHT.key, "holiday-logo-menu-light")

    @Test fun subtitlesBubbleWearsTheHolidayHat() {
        compose.setContent {
            HolidayTheme(AppColorThemeOption.DEEP_TEAL.key) {
                Box(Modifier.size(160.dp).background(MaterialTheme.colorScheme.surface)) {
                    MovableSubtitleFab(onClick = {})
                }
            }
        }
        compose.onNodeWithTag("show_subtitles").assertIsDisplayed()
        compose.waitForIdle()
        saveUiEvidence("holiday-logo-subtitles-button", compose.onRoot().captureToImage())
    }

    private fun menuEvidence(
        themeKey: String,
        name: String,
    ) {
        compose.setContent {
            HolidayTheme(themeKey) {
                AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
            }
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithText("Practice").assertIsDisplayed()
        compose.waitForIdle()
        saveUiEvidence(name)
    }

    @Composable
    private fun HolidayTheme(
        themeKey: String,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(
            LocalHolidayLogoDate provides LocalDate.of(2026, 12, 24),
            LocalBrandCorner provides BRAND_SAPPHIRE,
        ) {
            MaterialTheme(colorScheme = dualSubColorScheme(DEFAULT_APP_THEME_ACCENT_KEY, themeKey), content = content)
        }
    }
}
