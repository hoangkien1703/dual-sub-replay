package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Settings → Word learning → Other meanings in the tap bar (owner, 2026-12-28: off by default). */
class OtherMeaningsSettingUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)

    @Before
    @After
    fun forget() {
        preferences.edit().remove(OTHER_MEANINGS_PREFERENCE).commit()
    }

    @Test
    fun theSwitchIsInWordLearningAndOffByDefault() {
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
        assertFalse(readOtherMeanings(context))
        compose.onNodeWithTag("settings_section_word_learning").performScrollTo().performClick()
        compose.onNodeWithTag("other_meanings_switch").performScrollTo().assertIsOff()
        saveUiEvidence("other-meanings-setting-off")
        compose.onNodeWithTag("other_meanings_switch").performClick()
        compose.onNodeWithTag("other_meanings_switch").assertIsOn()
        compose.runOnIdle { assertTrue(readOtherMeanings(context)) }
    }

    /** Off, the bar gets nothing to ask Google with; on, it does from the next change of the screen. */
    @Test
    fun theBarCanAskOnlyWhileTheSettingIsOn() {
        val controller = PhraseSelectionController()
        var state by mutableStateOf(DualSubUiState())
        compose.setContent {
            CompositionLocalProvider(LocalPhraseSelection provides controller) {
                BindPhraseActions(
                    state = state,
                    webController = remember { YouTubeWebController() },
                    pronouncer = rememberWordPronouncer(),
                    translate = { text, _ -> text },
                    otherMeanings = { _, _, _ -> listOf("another") },
                )
            }
        }
        compose.runOnIdle { assertNull(controller.actions.otherMeanings) }

        preferences.edit().putBoolean(OTHER_MEANINGS_PREFERENCE, true).commit()
        compose.runOnIdle { state = state.copy(targetLanguage = "ja") }
        compose.runOnIdle { assertNotNull(controller.actions.otherMeanings) }
    }
}
