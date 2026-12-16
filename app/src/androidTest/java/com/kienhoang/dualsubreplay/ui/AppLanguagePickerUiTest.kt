package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/** Settings > App > App language, out of the side menu (owner pick 2026-12-16). */
class AppLanguagePickerUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun appLanguageOffersEveryLanguageAndFollowsTheDeviceByDefault() {
        var chosen: AppLanguageOption? = null
        compose.setContent {
            DualSubTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { AppLanguageSettingsSection(onSelect = { chosen = it }) }
            }
        }
        compose.onNodeWithTag("app_language_option_device").assertIsSelected()
        compose.onNodeWithText("Device language").assertIsDisplayed()
        APP_LANGUAGES.forEach { compose.onNodeWithTag("app_language_option_${it.tag}").performScrollTo().assertIsDisplayed() }
        compose.onNodeWithTag("app_language_option_device").performScrollTo()
        saveUiEvidence("app-language-picker")
        compose.onNodeWithTag("app_language_option_vi").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("vi", chosen?.tag) }
        compose.onNodeWithTag("app_language_option_vi").assertIsSelected()
    }

    @Test
    fun settingsListsAppLanguageNearTheEndOfAppWithTheLanguageInUse() {
        compose.setContent {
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
        compose
            .onNodeWithTag("settings_section_app_language")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasText("App language"))
            .assert(hasText("Device language"))
        saveUiEvidence("settings-app-language-row")
        compose.onNodeWithTag("settings_section_app_language").performClick()
        compose.onNodeWithTag("app_language_option_device").assertIsSelected()
        saveUiEvidence("settings-app-language")
    }

    @Test
    fun theMenuNoLongerHoldsTheLanguage() {
        compose.setContent {
            val context = LocalContext.current
            val configuration = Configuration(LocalConfiguration.current).apply { setLocales(LocaleList(Locale.forLanguageTag("vi"))) }
            val vietnamese = context.createConfigurationContext(configuration)
            CompositionLocalProvider(
                LocalContext provides vietnamese,
                LocalResources provides vietnamese.resources,
                LocalConfiguration provides configuration,
            ) {
                DualSubTheme {
                    AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
                }
            }
        }
        compose.onNodeWithContentDescription("Mở menu điều hướng").performClick()
        compose.onNodeWithText("Luyện tập").assertIsDisplayed()
        compose.onNodeWithText("Ngôn ngữ thiết bị").assertDoesNotExist()
        compose.onNodeWithTag("check_for_updates").performScrollTo().assertIsDisplayed()
        saveUiEvidence("navigation-drawer-vietnamese")
    }
}
