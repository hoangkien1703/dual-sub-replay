package com.kienhoang.dualsubreplay.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Explore's Mods page: the way to the website's guide (docs/specs/2026-12-20-explore-mods-beta.md). */
class ExploreModsUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val opened = mutableListOf<String>()

    /** Notes each link the page opens and keeps the browser closed. */
    private val browser =
        object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                opened += intent.dataString.orEmpty()
                return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
            }
        }

    @Before
    fun watchLinks() = instrumentation.addMonitor(browser)

    @After
    fun forget() {
        instrumentation.removeMonitor(browser)
        preferences
            .edit()
            .remove(MODS_TIER_PREFERENCE)
            .remove(APP_COLOR_THEME_PREFERENCE)
            .commit()
    }

    private fun showMods(tier: ModTier) {
        preferences.edit().putString(MODS_TIER_PREFERENCE, tier.key).commit()
        composeRule.setContent { DualSubTheme { ExploreModsPage {} } }
    }

    @Test
    fun theGuideOpensFromBesideImport() {
        showMods(ModTier.THEMES)
        composeRule.onNodeWithTag("mods_import").assertIsDisplayed()
        composeRule.onNodeWithTag("mods_guide").assertIsDisplayed()
        saveUiEvidence("mods-page-dark")
        composeRule.runOnIdle {
            preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        }
        composeRule.waitForIdle()
        saveUiEvidence("mods-page-light")
        composeRule.onNodeWithTag("mods_guide").performClick()
        composeRule.runOnIdle {
            assertEquals(1, opened.size)
            assertTrue(opened.single().startsWith("https://hoangkien1703.github.io/dual-sub-replay/mods/"))
        }
    }

    @Test
    fun theGuideIsThereWhileModsAreOff() {
        showMods(ModTier.OFF)
        composeRule.onNodeWithTag("mods_guide").assertIsDisplayed()
        saveUiEvidence("mods-page-off")
    }
}
