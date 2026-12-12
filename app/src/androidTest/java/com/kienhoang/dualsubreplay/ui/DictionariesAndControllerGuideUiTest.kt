package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.OWN_DICTIONARIES_PREFERENCE
import com.kienhoang.dualsubreplay.data.parseOwnDictionaries
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The tap bar's Dictionaries list (jhonecard, Discussion #81, 2026-12-11) and Settings → Game
 * controller (lion737, #81, 2026-12-10); spec 2026-12-12-controller-guide-and-dictionary-links.md.
 */
class DictionariesAndControllerGuideUiTest {
    @get:Rule val compose = createComposeRule()

    private val preferences get() =
        InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences(
            "dual_sub_preferences",
            0,
        )

    @Before
    fun start() {
        closeSystemDialogs()
        clear()
    }

    @After
    fun clear() {
        preferences
            .edit()
            .remove(OWN_DICTIONARIES_PREFERENCE)
            .remove(GAME_CONTROLLER_SEEN_PREFERENCE)
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
    }

    @Test
    fun theListHasTheLanguagesDictionariesAndSavesYourOwnForThatLanguage() {
        compose.setContent { DualSubTheme { DictionaryChooserDialog(DictionaryLookup("בית", "iw")) {} } }
        compose.onNodeWithTag("dictionary_Pealim").assertIsDisplayed()
        compose.onNodeWithTag("dictionary_Wiktionary").assertIsDisplayed()
        saveUiEvidence("dictionaries-hebrew")

        compose.onNodeWithTag("dictionary_add").performClick()
        compose.onNodeWithTag("dictionary_name").performTextInput("Milog")
        compose.onNodeWithTag("dictionary_address").performTextInput("https://milog.co.il/search?q=")
        compose.onNodeWithTag("dictionary_save").performClick()
        compose.onNodeWithTag("dictionary_problem").assertIsDisplayed()
        saveUiEvidence("dictionaries-add-needs-word-place")

        compose.onNodeWithTag("dictionary_address").performTextReplacement("https://milog.co.il/search?q={word}")
        compose.onNodeWithTag("dictionary_save").performClick()
        compose.onNodeWithTag("dictionary_Milog").assertIsDisplayed()
        compose.onNodeWithTag("dictionary_remove_Milog").assertIsDisplayed()
        compose.runOnIdle {
            val own = parseOwnDictionaries(preferences.getString(OWN_DICTIONARIES_PREFERENCE, null))
            assertEquals(listOf("he"), own.map { it.language })
        }
        saveUiEvidence("dictionaries-hebrew-with-own")

        compose.onNodeWithTag("dictionary_remove_Milog").performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag("dictionary_Milog").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun anotherLanguageNeverListsThatOwnDictionary() {
        preferences
            .edit()
            .putString(OWN_DICTIONARIES_PREFERENCE, """[{"name":"Milog","address":"https://milog.co.il/?q={word}","language":"he"}]""")
            .putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key)
            .commit()
        compose.setContent { DualSubTheme { DictionaryChooserDialog(DictionaryLookup("猫", "ja")) {} } }
        compose.onNodeWithTag("dictionary_Jisho").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("dictionary_Milog").fetchSemanticsNodes().isEmpty())
        saveUiEvidence("dictionaries-japanese-light")
    }

    private fun showSettings(jumpTo: MoreSettingsSection? = null) {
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
                    jumpToSection = jumpTo,
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun settingsListGameControllerOnlyOnceAControllerWasUsed() {
        // The test emulator has no controller connected.
        showSettings()
        compose.onNodeWithTag("settings_section_playback").performScrollTo()
        assertTrue(compose.onAllNodesWithTag("settings_section_game_controller").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun gameControllerShowsWhatEachButtonDoes() {
        preferences.edit().putBoolean(GAME_CONTROLLER_SEEN_PREFERENCE, true).commit()
        showSettings(jumpTo = MoreSettingsSection.GAME_CONTROLLER)
        compose.onNodeWithTag("controller_guide_0").assertIsDisplayed()
        compose.onNodeWithText("A · Start").assertIsDisplayed()
        compose.onNodeWithText("Mark the word known").performScrollTo().assertIsDisplayed()
        saveUiEvidence("settings-game-controller")
    }
}
