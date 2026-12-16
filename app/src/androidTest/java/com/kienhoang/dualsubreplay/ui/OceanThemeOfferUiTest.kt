package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Card motion settles before a screenshot. */
private const val CARD_SETTLE_MS = 600L

/**
 * The one-time Ocean card for people who had the app before Ocean (owner request 2026-12-15): their
 * colors stay as they were until they tap Try it, Undo puts them back, and the card never comes back.
 */
class OceanThemeOfferUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val keys =
        listOf(
            COLOR_DEFAULTS_CHECKED_PREFERENCE,
            OCEAN_OFFER_PREFERENCE,
            OCEAN_OFFER_KEPT_BOX_PREFERENCE,
            APP_COLOR_THEME_PREFERENCE,
            SUBTITLE_BOX_BACKGROUND_PREFERENCE,
        )
    private var shownTheme: AppColorThemeOption? = null
    private val setupDoneBefore = preferences.getBoolean("onboarding_completed", false)

    @Before
    fun anEarlierInstall() {
        preferences
            .edit()
            .apply { keys.forEach { remove(it) } }
            .putBoolean("onboarding_completed", true)
            .commit()
        keepColorsForEarlierInstall(preferences)
        YouTubeHomePage.set(true)
    }

    @After
    fun forget() {
        YouTubeHomePage.set(false)
        preferences
            .edit()
            .apply { keys.forEach { remove(it) } }
            .putBoolean("onboarding_completed", setupDoneBefore)
            // Marks this install as checked again, as it was at the start of the test process.
            .putBoolean(COLOR_DEFAULTS_CHECKED_PREFERENCE, true)
            .commit()
    }

    @Composable
    private fun Host() {
        shownTheme = LocalAppColorTheme.current
        AppNoticesHost()
    }

    private fun waitForNoCard() =
        composeRule.waitUntil(5_000) { composeRule.onAllNodes(hasTestTag(OCEAN_OFFER_TAG)).fetchSemanticsNodes().isEmpty() }

    @Test
    fun tryItSwitchesToOceanAndUndoGoesBack() {
        composeRule.setContent { DualSubTheme { Host() } }
        composeRule.onNodeWithText("There's a new Ocean theme").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(AppColorThemeOption.DEEP_TEAL, shownTheme) }
        composeRule.mainClock.advanceTimeBy(CARD_SETTLE_MS)
        saveUiEvidence("ocean-offer")

        composeRule.onNodeWithTag(OCEAN_OFFER_TRY_TAG).performClick()
        composeRule.onNodeWithText("Theme changed to Ocean").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(AppColorThemeOption.OCEAN, shownTheme)
            assertEquals("app_theme", preferences.getString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, null))
        }
        composeRule.mainClock.advanceTimeBy(CARD_SETTLE_MS)
        saveUiEvidence("ocean-offer-undo")

        composeRule.onNodeWithTag(OCEAN_OFFER_UNDO_TAG).performClick()
        waitForNoCard()
        composeRule.runOnIdle {
            assertEquals(AppColorThemeOption.DEEP_TEAL, shownTheme)
            assertEquals("deep_teal", preferences.getString(APP_COLOR_THEME_PREFERENCE, null))
            assertEquals("deep_teal", preferences.getString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, null))
            assertFalse(oceanOfferPending(preferences))
        }
    }

    @Test
    fun undoGoesAwayByItselfAndOceanStays() {
        composeRule.setContent { DualSubTheme { Host() } }
        composeRule.onNodeWithTag(OCEAN_OFFER_TRY_TAG).performClick()
        composeRule.onNodeWithTag(OCEAN_OFFER_UNDO_TAG).assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(7_000)
        waitForNoCard()
        composeRule.runOnIdle { assertEquals(AppColorThemeOption.OCEAN, shownTheme) }
    }

    @Test
    fun notNowKeepsTheColorsAndTheCardShowsOnlyOnce() {
        composeRule.setContent { DualSubTheme { Host() } }
        composeRule.onNodeWithTag(OCEAN_OFFER_NOT_NOW_TAG).performClick()
        waitForNoCard()
        composeRule.runOnIdle {
            assertEquals(AppColorThemeOption.DEEP_TEAL, shownTheme)
            assertEquals(OCEAN_OFFER_ANSWERED, preferences.getString(OCEAN_OFFER_PREFERENCE, null))
            // The next start of the app checks again: nothing changes and nothing is asked.
            keepColorsForEarlierInstall(preferences)
            assertFalse(oceanOfferPending(preferences))
        }
        composeRule.onNodeWithTag(OCEAN_OFFER_TAG).assertDoesNotExist()
    }
}
