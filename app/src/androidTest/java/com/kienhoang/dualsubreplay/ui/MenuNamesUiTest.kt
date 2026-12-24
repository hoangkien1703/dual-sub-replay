package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/** The names on the side menu's rows (Tabs to Settings), on a usual phone and on a narrow one with large text. */
class MenuNamesUiTest {
    @get:Rule val compose = createComposeRule()

    private val preferences
        get() = studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext)
    private var savedTheme: String? = null

    @Before fun startFolded() {
        savedTheme = preferences.getString(APP_COLOR_THEME_PREFERENCE, null)
        preferences
            .edit()
            .remove(DRAWER_TABS_OPEN_PREFERENCE)
            .putString(APP_COLOR_THEME_PREFERENCE, DEFAULT_APP_COLOR_THEME_KEY)
            .commit()
    }

    @After fun putBack() {
        preferences
            .edit()
            .remove(DRAWER_TABS_OPEN_PREFERENCE)
            .putString(APP_COLOR_THEME_PREFERENCE, savedTheme)
            .commit()
    }

    private fun openTabs(count: Int): BrowserTabs =
        (1..count).fold(BrowserTabs()) { tabs, i ->
            tabs.opened("https://m.youtube.com/watch?v=video$i")!!.withActive { it.copy(title = "Listening practice, part $i") }
        }

    /** The menu on a phone of this size, drawn as large as the test screen allows. */
    @Composable
    private fun MenuOn(
        phone: DpSize,
        fontScale: Float,
        language: String,
        tabs: BrowserTabs,
    ) {
        val screen = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val density = minOf(screen.widthPixels / phone.width.value, screen.heightPixels / phone.height.value)
        val configuration = Configuration(LocalConfiguration.current).apply { setLocales(LocaleList(Locale.forLanguageTag(language))) }
        val translated = LocalContext.current.createConfigurationContext(configuration)
        CompositionLocalProvider(
            LocalContext provides translated,
            LocalResources provides translated.resources,
            LocalConfiguration provides configuration,
            LocalDensity provides Density(density, fontScale),
        ) {
            DualSubTheme {
                Box(Modifier.size(phone).testTag(PHONE_TAG)) {
                    AppNavigation(onPractice = {}, onSettings = {}, tabs = tabs) { menu -> menu() }
                }
            }
        }
    }

    private fun picture(name: String) {
        compose.waitForIdle()
        saveUiEvidence(name, compose.onNodeWithTag(PHONE_TAG).captureToImage())
    }

    @Test fun namesOnAUsualPhone() {
        val tabs = openTabs(3)
        compose.setContent { MenuOn(USUAL_PHONE, fontScale = 1f, language = "en", tabs = tabs) }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        picture("menu-names-usual-phone")
        compose.onNodeWithTag("open_tabs").performClick()
        picture("menu-names-usual-phone-tabs-open")
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, "light").commit()
        picture("menu-names-usual-phone-light")
    }

    @Test fun namesOnANarrowPhoneWithLargeText() {
        val tabs = openTabs(MAX_BROWSER_TABS)
        compose.setContent { MenuOn(NARROW_PHONE, fontScale = 2f, language = "pt-BR", tabs = tabs) }
        compose.onNodeWithTag("navigation_menu_button").performClick()
        picture("menu-names-narrow-phone-large-text")
    }

    private companion object {
        const val PHONE_TAG = "test_phone"
        val USUAL_PHONE = DpSize(360.dp, 792.dp)
        val NARROW_PHONE = DpSize(320.dp, 640.dp)
    }
}
