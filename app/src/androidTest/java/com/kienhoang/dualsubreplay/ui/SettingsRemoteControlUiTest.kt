package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Settings with a TV box's remote (a Discussion #81 report: the remote was stuck in Search settings and the
 * keyboard kept coming back). The keys go through Android as a remote's do, not straight to Compose, and the
 * TV layout is off, as on the many boxes that call themselves a phone or tablet.
 */
class SettingsRemoteControlUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val usage = instrumentation.targetContext.getSharedPreferences("settings_usage", Context.MODE_PRIVATE)
    private var settingsOpen by mutableStateOf(true)

    @Before
    fun useKeys() {
        closeSystemDialogs()
        instrumentation.setInTouchMode(false)
    }

    @After
    fun backToTouch() {
        instrumentation.setInTouchMode(true)
        usage.edit().clear().commit()
    }

    private fun showSettings() {
        composeRule.setContent {
            DualSubTheme {
                if (settingsOpen) {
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
                        onDismiss = { settingsOpen = false },
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun press(keyCode: Int) {
        instrumentation.sendKeyDownUpSync(keyCode)
        composeRule.waitForIdle()
    }

    private fun focused(tag: String): Boolean =
        composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrNull(SemanticsProperties.Focused) == true }

    /** Presses [keyCode] until [tag] has focus, and fails if the remote lands in Search settings on the way. */
    private fun pressUntilFocused(
        keyCode: Int,
        tag: String,
    ) {
        repeat(MAX_PRESSES) {
            if (focused(tag)) return
            press(keyCode)
            assertFalse("The remote went back to Search settings", focused("settings_search"))
        }
        composeRule.onNodeWithTag(tag).assertIsFocused()
    }

    private fun startInTheSearchField() {
        composeRule.onNodeWithTag("settings_search").requestFocus()
        composeRule.onNodeWithTag("settings_search").assertIsFocused()
    }

    @Test
    fun settingsStartsOnTheFirstSectionNotInTheSearchField() {
        showSettings()
        composeRule.onNodeWithTag("settings_section_languages").assertIsFocused()
        saveUiEvidence("settings-remote-start")
        press(KeyEvent.KEYCODE_DPAD_UP)
        composeRule.onNodeWithTag("settings_search").assertIsFocused()
    }

    @Test
    fun theFirstArrowAfterATouchGoesToTheSectionsToo() {
        instrumentation.setInTouchMode(true)
        showSettings()
        // Android spends the first press on leaving touch mode.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNodeWithTag("settings_search").assertIsNotFocused()
        pressUntilFocused(KeyEvent.KEYCODE_DPAD_DOWN, "settings_section_translation")
    }

    @Test
    fun downLeavesTheSearchFieldAndReachesTheEndOfThePage() {
        showSettings()
        startInTheSearchField()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNodeWithTag("settings_search").assertIsNotFocused()
        pressUntilFocused(KeyEvent.KEYCODE_DPAD_DOWN, "reset_all_settings")
        composeRule.onNodeWithTag("reset_all_settings").assertIsDisplayed()
    }

    @Test
    fun downGoesThroughOftenChangedWithoutJumpingBack() {
        val now = System.currentTimeMillis()
        val changedAt = listOf(now - 60_000, now - 10_000)
        val history = listOf("TEXT_SIZE", "LOOP_BUTTON").flatMap { setting -> changedAt.map { SettingChange(setting, it) } }
        usage.edit().putString("changes", encodeSettingHistory(history)).commit()
        showSettings()
        startInTheSearchField()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(focused("often_changed_TEXT_SIZE") || focused("often_changed_LOOP_BUTTON"))
        saveUiEvidence("settings-remote-often-changed")
        pressUntilFocused(KeyEvent.KEYCODE_DPAD_DOWN, "settings_section_languages")
        composeRule.onNodeWithTag("settings_section_languages").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("often_changed_settings").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun backLeavesTheSearchFieldAndThenClosesSettings() {
        showSettings()
        startInTheSearchField()
        backUntil { !focused("settings_search") }
        composeRule.onNodeWithTag("settings_search").assertIsNotFocused()
        assertTrue(settingsOpen)
        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntil { !settingsOpen }
    }

    @Test
    fun backLeavesATappedSearchFieldOnAPhone() {
        instrumentation.setInTouchMode(true)
        showSettings()
        composeRule.onNodeWithTag("settings_search").performClick()
        composeRule.onNodeWithTag("settings_search").assertIsFocused()
        backUntil { !focused("settings_search") }
        composeRule.onNodeWithTag("settings_search").assertIsNotFocused()
        assertTrue(settingsOpen)
    }

    @Test
    fun aSearchResultOpensWithTheRemote() {
        showSettings()
        startInTheSearchField()
        composeRule.onNodeWithTag("settings_search").performTextInput("loop")
        pressUntilFocused(KeyEvent.KEYCODE_DPAD_DOWN, "settings_search_result_LOOP_BUTTON")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        // The jump waits for the page to slide in, then scrolls to the setting and puts the remote on it.
        composeRule.waitUntil(WAIT_MILLIS) { focused("loop_button_switch") }
        composeRule.onNodeWithTag("loop_button_switch").assertIsDisplayed()
    }

    @Test
    fun aSectionOpensAndBackReturnsToItsRow() {
        showSettings()
        pressUntilFocused(KeyEvent.KEYCODE_DPAD_DOWN, "settings_section_reading")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        // ▲ and ▼ pass the sliders on the page instead of changing them.
        pressUntilFocused(KeyEvent.KEYCODE_DPAD_DOWN, "word_highlight_switch")
        press(KeyEvent.KEYCODE_BACK)
        composeRule.onNodeWithTag("settings_section_reading").assertIsFocused()
        assertTrue(settingsOpen)
    }

    /** The first Back can go to closing the on-screen keyboard. */
    private fun backUntil(done: () -> Boolean) {
        repeat(3) { if (!done()) press(KeyEvent.KEYCODE_BACK) }
    }

    private companion object {
        const val MAX_PRESSES = 60
        const val WAIT_MILLIS = 5_000L
    }
}
