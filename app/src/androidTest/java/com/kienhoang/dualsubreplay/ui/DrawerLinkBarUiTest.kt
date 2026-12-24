package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The menu's link bar (Discord, GitHub, Report a problem) stays pinned at the bottom, so it is in view on
 * a short phone with ten tabs open and the tab list unfolded (owner pick 2026-12-16).
 */
class DrawerLinkBarUiTest {
    @get:Rule val compose = createComposeRule()

    @Before fun unfoldTheTabList() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        studyPreferences(context).edit().putBoolean(DRAWER_TABS_OPEN_PREFERENCE, true).commit()
    }

    @After fun foldTheTabList() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        studyPreferences(context).edit().remove(DRAWER_TABS_OPEN_PREFERENCE).commit()
    }

    private fun openTabs(count: Int): BrowserTabs =
        (1..count).fold(BrowserTabs()) { tabs, i ->
            tabs.opened("https://m.youtube.com/watch?v=video$i")!!.withActive { it.copy(title = "Listening practice, part $i") }
        }

    @Test fun theLinkBarStaysInViewWithTenTabsOnAShortScreen() {
        compose.setContent {
            DualSubTheme {
                // A short phone: 360 x 560 dp.
                Box(Modifier.size(360.dp, 560.dp)) {
                    AppNavigation(onPractice = {}, onSettings = {}, tabs = openTabs(MAX_BROWSER_TABS)) { menu -> menu() }
                }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.waitForIdle()
        // Check for updates is below the ten tabs, out of view, while the three links are still on screen.
        compose.onNodeWithTag("check_for_updates").assertIsNotDisplayed()
        compose.onNodeWithContentDescription("Join our Discord").assertIsDisplayed()
        compose.onNodeWithContentDescription("See the GitHub repo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Report a problem").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sponsor on GitHub").assertIsDisplayed()
        val sheet = compose.onNodeWithTag("navigation_menu_sheet").fetchSemanticsNode().boundsInRoot
        val bar = compose.onNodeWithTag("drawer_link_bar").fetchSemanticsNode().boundsInRoot
        assertTrue("link bar $bar inside the menu $sheet", bar.bottom <= sheet.bottom + 1f && bar.top >= sheet.top)
        saveUiEvidence("navigation-drawer-ten-tabs")
        // Scrolling to the end brings Check for updates up, and the bar is still there.
        compose.onNodeWithTag("check_for_updates").performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Join our Discord").assertIsDisplayed()
    }

    /** Tighter menu (owner pick 2026-12-24): 48 dp rows, so the whole menu fits with the tab list open. */
    @Test fun theWholeMenuFitsWithTwoTabsOpen() {
        val tabs = openTabs(2)
        compose.setContent {
            DualSubTheme {
                AppNavigation(onPractice = {}, onSettings = {}, tabs = tabs) { menu -> menu() }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.waitForIdle()
        listOf("open_tabs", "open_saved_words", "open_progress").forEach { compose.onNodeWithTag(it).assertHeightIsEqualTo(48.dp) }
        compose.onNodeWithTag("check_for_updates").assertIsDisplayed()
        saveUiEvidence("navigation-drawer-two-tabs")
    }

    @Test fun aLongPressNamesTheIcon() {
        compose.setContent {
            DualSubTheme {
                AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
            }
        }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        compose.onNodeWithTag("discord_link").performTouchInput { longClick() }
        compose.onNodeWithText("Join our Discord").assertIsDisplayed()
        saveUiEvidence("navigation-drawer-link-name")
    }

    @Test fun tappingSponsorHeartOpensSupportDialogAndDismissesCleanly() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("dual_sub_preferences", 0)
        val previousTheme = prefs.getString(APP_COLOR_THEME_PREFERENCE, null)
        try {
            prefs.edit().putString(APP_COLOR_THEME_PREFERENCE, DEFAULT_APP_COLOR_THEME_KEY).commit()
            compose.setContent {
                DualSubTheme {
                    AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
                }
            }
            compose.onNodeWithTag("navigation_menu_button").performClick()
            compose.onNodeWithTag("sponsor_link").performClick()
            compose.onNodeWithTag("support_sponsor_dialog").assertIsDisplayed()
            compose.onNodeWithText("Support DualSub Replay").assertIsDisplayed()
            compose.onNodeWithTag("sponsor_tier_3").assertIsDisplayed()
            compose.onNodeWithTag("sponsor_tier_5").assertIsDisplayed()
            compose.onNodeWithTag("sponsor_tier_10").assertIsDisplayed()
            compose.onNodeWithTag("sponsor_dialog_open").assertIsDisplayed()
            // $5 starts selected; a tier tap only selects, it never leaves the app.
            compose.onNodeWithTag("sponsor_tier_5").assertIsSelected()
            compose.onNodeWithText("Sponsor \$5 a month").assertIsDisplayed()
            compose.onNodeWithTag("sponsor_dialog_one_time").assertIsDisplayed()
            compose.onNodeWithTag(DIALOG_CLOSE_TAG).assertDoesNotExist()
            saveUiEvidence("sponsor-dialog-dark")
            compose.onNodeWithTag("sponsor_tier_10").performClick()
            compose.onNodeWithTag("support_sponsor_dialog").assertIsDisplayed()
            compose.onNodeWithTag("sponsor_tier_10").assertIsSelected()
            compose.onNodeWithText("Sponsor \$10 a month").assertIsDisplayed()
            compose.onNodeWithText("Champion", substring = true).assertIsDisplayed()

            prefs.edit().putString(APP_COLOR_THEME_PREFERENCE, "light").commit()
            compose.waitForIdle()
            saveUiEvidence("sponsor-dialog-light")

            compose.onNodeWithTag("sponsor_dialog_later").performClick()
            compose.onNodeWithTag("support_sponsor_dialog").assertDoesNotExist()
        } finally {
            prefs
                .edit()
                .apply {
                    if (previousTheme == null) {
                        remove(APP_COLOR_THEME_PREFERENCE)
                    } else {
                        putString(APP_COLOR_THEME_PREFERENCE, previousTheme)
                    }
                }.commit()
        }
    }
}
