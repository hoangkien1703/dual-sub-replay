package com.kienhoang.dualsubreplay.ui

import android.os.ParcelFileDescriptor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.BRAND_SAPPHIRE
import com.kienhoang.dualsubreplay.ui.theme.LocalBrandCorner
import com.kienhoang.dualsubreplay.ui.theme.dualSubColorScheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.TimeZone

/** The date the logo follows changes while the app stays open, with no restart (owner report, 2027-01-01). */
class PhoneDateUiTest {
    @get:Rule val compose = createComposeRule()

    @Volatile private var time: LocalDateTime = BEFORE_MIDNIGHT
    private val clock: (ZoneId) -> ZonedDateTime = { zone -> time.atZone(zone) }

    /** The menu is open across midnight: the logo in its header changes by itself. */
    @Test fun openMenuLogoChangesAtMidnight() {
        var layers = 0
        compose.setContent {
            Themed {
                val logo = rememberHolidayLogoLayers(withSnowflakes = true)
                SideEffect { layers = logo?.layers?.size ?: 0 }
                AppNavigation(onPractice = {}, onSettings = {}) { menu -> menu() }
            }
        }
        compose.onNodeWithContentDescription("Open navigation menu").performClick()
        compose.onNodeWithText("Practice").assertIsDisplayed()
        compose.waitForIdle()
        assertEquals(CHRISTMAS_LAYERS, layers)
        saveUiEvidence("phone-date-menu-before-midnight")
        time = AFTER_MIDNIGHT
        compose.waitUntil(TIMEOUT_MS) { layers == NEW_YEAR_LAYERS }
        compose.waitForIdle()
        saveUiEvidence("phone-date-menu-after-midnight")
    }

    /** Midnight passed in the background: nothing runs there, and the date is right on return. */
    @Test fun dateIsRightAfterComingBackToTheApp() {
        time = BEFORE_MIDNIGHT.minusHours(2)
        val owner = AppInFront()
        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) { Themed { DateText() } }
        }
        compose.onNodeWithText("2026-12-31").assertIsDisplayed()
        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.CREATED }
        time = AFTER_MIDNIGHT
        compose.waitForIdle()
        compose.onNodeWithText("2026-12-31").assertIsDisplayed()
        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
        waitForDate(LocalDate.of(2027, 1, 1))
    }

    /** The phone's real time zone moves between two places that never share a date (25 hours apart). */
    @Test fun dateFollowsTheTimeZone() {
        val before = TimeZone.getDefault().id
        try {
            setTimeZone(FAR_WEST)
            compose.setContent { DateText() }
            waitForDate { LocalDate.now(ZoneId.of(FAR_WEST)) }
            setTimeZone(FAR_EAST)
            waitForDate { LocalDate.now(ZoneId.of(FAR_EAST)) }
        } finally {
            setTimeZone(before)
        }
    }

    private var shown: LocalDate? = null

    @Composable
    private fun DateText() {
        val date = rememberPhoneDate()
        SideEffect { shown = date }
        Text(date.toString())
    }

    private fun waitForDate(expected: LocalDate) = waitForDate { expected }

    private fun waitForDate(expected: () -> LocalDate) = compose.waitUntil(TIMEOUT_MS) { shown == expected() }

    private fun setTimeZone(id: String) {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cmd alarm set-timezone $id")
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    @Composable
    private fun Themed(content: @Composable () -> Unit) {
        CompositionLocalProvider(
            LocalPhoneClock provides clock,
            LocalHolidayLogoCulture provides "vi",
            LocalBrandCorner provides BRAND_SAPPHIRE,
        ) {
            val colors = dualSubColorScheme(DEFAULT_APP_THEME_ACCENT_KEY, AppColorThemeOption.DEEP_TEAL.key)
            MaterialTheme(colorScheme = colors, content = content)
        }
    }

    private class AppInFront : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    private companion object {
        /** The clock stands still here until the test moves it, so a slow emulator can't pass midnight early. */
        val BEFORE_MIDNIGHT: LocalDateTime = LocalDateTime.of(2026, 12, 31, 23, 59, 59)
        val AFTER_MIDNIGHT: LocalDateTime = LocalDateTime.of(2027, 1, 1, 0, 0, 0)

        /** On the dark theme: snowflakes, snow and hat; then sparkles and fireworks. */
        const val CHRISTMAS_LAYERS = 3
        const val NEW_YEAR_LAYERS = 2
        const val TIMEOUT_MS = 10_000L
        const val FAR_WEST = "Pacific/Midway"
        const val FAR_EAST = "Pacific/Kiritimati"
    }
}
