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

/** Screenshots of the holiday logos (Christmas, New Year, Tết) on the dark and light themes, for review. */
class HolidayLogoUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun menuLogoWearsTheHolidayHatOnDarkTheme() = menuEvidence(AppColorThemeOption.DEEP_TEAL.key, "holiday-logo-menu-dark")

    @Test fun menuLogoWearsTheHolidayHatOnLightTheme() = menuEvidence(AppColorThemeOption.LIGHT.key, "holiday-logo-menu-light")

    @Test fun subtitlesBubbleWearsTheHolidayHat() = bubbleEvidence(CHRISTMAS_EVE, "holiday-logo-subtitles-button")

    @Test fun menuLogoWearsFireworksOnNewYear() =
        menuEvidence(
            AppColorThemeOption.DEEP_TEAL.key,
            "holiday-logo-new-year-menu-dark",
            NEW_YEAR,
        )

    @Test fun menuLogoWearsFireworksOnNewYearOnLightTheme() =
        menuEvidence(AppColorThemeOption.LIGHT.key, "holiday-logo-new-year-menu-light", NEW_YEAR)

    @Test fun subtitlesBubbleWearsFireworksOnNewYear() = bubbleEvidence(NEW_YEAR, "holiday-logo-new-year-subtitles-button")

    @Test fun menuLogoWearsBlossomsOnTet() = menuEvidence(AppColorThemeOption.DEEP_TEAL.key, "holiday-logo-tet-menu-dark", TET)

    @Test fun menuLogoWearsBlossomsOnTetOnLightTheme() = menuEvidence(AppColorThemeOption.LIGHT.key, "holiday-logo-tet-menu-light", TET)

    @Test fun subtitlesBubbleWearsBlossomsOnTet() = bubbleEvidence(TET, "holiday-logo-tet-subtitles-button")

    private fun bubbleEvidence(
        date: LocalDate,
        name: String,
    ) {
        compose.setContent {
            HolidayTheme(AppColorThemeOption.DEEP_TEAL.key, date) {
                Box(Modifier.size(160.dp).background(MaterialTheme.colorScheme.surface)) {
                    MovableSubtitleFab(onClick = {})
                }
            }
        }
        compose.onNodeWithTag("show_subtitles").assertIsDisplayed()
        compose.waitForIdle()
        saveUiEvidence(name, compose.onRoot().captureToImage())
    }

    private fun menuEvidence(
        themeKey: String,
        name: String,
        date: LocalDate = CHRISTMAS_EVE,
    ) {
        compose.setContent {
            HolidayTheme(themeKey, date) {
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
        date: LocalDate,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(
            LocalHolidayLogoDate provides date,
            LocalHolidayLogoCulture provides "vi",
            LocalBrandCorner provides BRAND_SAPPHIRE,
        ) {
            MaterialTheme(colorScheme = dualSubColorScheme(DEFAULT_APP_THEME_ACCENT_KEY, themeKey), content = content)
        }
    }

    private companion object {
        val CHRISTMAS_EVE: LocalDate = LocalDate.of(2026, 12, 24)
        val NEW_YEAR: LocalDate = LocalDate.of(2027, 1, 1)

        /** Tết 2027 in Vietnam. */
        val TET: LocalDate = LocalDate.of(2027, 2, 6)
    }
}
