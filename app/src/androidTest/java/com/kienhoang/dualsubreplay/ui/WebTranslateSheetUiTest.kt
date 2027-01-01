package com.kienhoang.dualsubreplay.ui

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WebTranslateSheetUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences = context.getSharedPreferences("dual_sub_preferences", Context.MODE_PRIVATE)
    private val theme = preferences.getString(APP_COLOR_THEME_PREFERENCE, null)
    private lateinit var session: WebBrowserSession
    private var open by mutableStateOf(true)
    private var selected = false

    @After
    fun restoreTheme() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, theme).commit()
    }

    private fun show(narrow: Boolean = false) {
        val actions = ExploreActions({ _, _ -> AiSubtitlePart("", emptyList()) }, { _, _, lines -> lines }, {})
        compose.setContent {
            val density = if (narrow) Density(context.resources.displayMetrics.widthPixels / 320f, 1.15f) else LocalDensity.current
            CompositionLocalProvider(LocalDensity provides density) {
                DualSubTheme {
                    val scope = rememberCoroutineScope()
                    session = remember { WebBrowserSession(actions, scope, "en", "vi") {} }
                    Surface(Modifier.fillMaxSize()) {
                        if (open) WebTranslateSheet(session, "m.webnovel.com", { selected = true }, { open = false })
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    @Test
    fun modesComeFirstAndRecommendedStaysWithBilingualRead() {
        show()
        compose.onNodeWithTag("reader_mode_0").assertIsSelected()
        compose.onNodeWithTag("reader_auto").assertIsOff()
        compose.onNodeWithTag("reader_micts").assertDoesNotExist()
        saveUiEvidence("explore-translate-modes")
        tap("reader_mode_1")
        compose.onNodeWithTag("reader_mode_1").assertIsSelected()
        compose.onNodeWithTag("reader_mode_0").assertIsNotSelected()
        compose.onNodeWithTag("reader_recommended", useUnmergedTree = true).assertIsDisplayed()
        tap("reader_auto")
        tap("reader_swap")
        compose.runOnIdle {
            assertFalse(session.bilingualReadEnabled)
            assertNull(session.autoHost)
            assertEquals("en", session.readerSource)
        }
        tap("web_browser_translate_on")
        compose.runOnIdle {
            assertTrue(session.bilingualReadEnabled)
            assertEquals("vi", session.readerSource)
            assertEquals("en", session.readerTarget)
            assertEquals(1, session.readerMode)
            assertEquals("m.webnovel.com", session.autoHost)
            open = true
        }
        compose.onNodeWithTag("reader_auto").assertIsOn()
        tap("web_browser_translate_off")
        compose.runOnIdle {
            assertFalse(session.bilingualReadEnabled)
            assertNull(session.autoHost)
        }
    }

    @Test
    fun closingDiscardsEditsAndToolsRemainAccessibleOnNarrowPhones() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, AppColorThemeOption.LIGHT.key).commit()
        show(narrow = true)
        tap("reader_mode_2")
        compose.onNodeWithTag("reader_scale").assertExists()
        compose.waitForIdle()
        saveUiEvidence("explore-translate-modes-light-narrow")
        tap("reader_auto")
        tap("web_browser_translate_close")
        compose.onNodeWithTag("web_browser_translate_popup").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, session.readerMode)
            assertNull(session.autoHost)
            open = true
        }
        compose.onNodeWithTag("novel_open").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("reader_scan").assertIsDisplayed()
        compose.onNodeWithTag("reader_file").assertIsDisplayed()
        tap("reader_more")
        compose.onNodeWithTag("reader_micts").assertIsDisplayed()
        compose.onNodeWithTag("reader_selection").performClick()
        compose.runOnIdle { assertTrue(selected) }
    }
}
