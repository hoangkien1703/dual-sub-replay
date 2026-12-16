package com.kienhoang.dualsubreplay.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.ui.theme.BRAND_SAPPHIRE
import com.kienhoang.dualsubreplay.ui.theme.LocalBrandCorner
import com.kienhoang.dualsubreplay.ui.theme.dualSubColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Screenshots of the yearly holiday effects (HolidayEffects.kt) on a stand-in app screen, for review: one moment of each
 * effect with its greeting banner, the still banner of "Remove animations", and the Settings switch. The `frames-*`
 * tests also save the whole effect as WebP frames (not PNG, so the screenshots comment stays short) for short videos.
 */
class HolidayEffectsUiTest {
    @get:Rule val compose = createComposeRule()

    private val newYearBig = HolidayShow(HolidayDay.NEW_YEAR, big = true, year = 2027)
    private val newYearSmall = HolidayShow(HolidayDay.NEW_YEAR, big = false, year = 2027)
    private val christmas = HolidayShow(HolidayDay.CHRISTMAS, big = true, year = 2026)
    private val lightSnow = HolidayShow(HolidayDay.CHRISTMAS, big = false, year = 2026)
    private val tet = HolidayShow(HolidayDay.LUNAR_NEW_YEAR, big = true, year = 2027, culture = "vi")

    @Test fun newYearBigEffectOnDarkTheme() = moment(newYearBig, 1_900L, DARK, "holiday-new-year-big-dark")

    @Test fun newYearBigEffectOnLightTheme() = moment(newYearBig, 1_900L, LIGHT, "holiday-new-year-big-light")

    @Test fun newYearSimpleFireworksOnLaterOpens() = moment(newYearSmall, 1_100L, DARK, "holiday-new-year-simple-dark", banner = false)

    @Test fun christmasBigEffectOnDarkTheme() = moment(christmas, 3_000L, DARK, "holiday-christmas-big-dark")

    @Test fun christmasBigEffectOnLightTheme() = moment(christmas, 3_000L, LIGHT, "holiday-christmas-big-light")

    @Test fun christmasLightSnowOnLaterOpens() = moment(lightSnow, 1_400L, DARK, "holiday-christmas-light-snow-dark", banner = false)

    @Test fun lunarNewYearBigEffect() = moment(tet, 2_000L, DARK, "holiday-lunar-new-year-big-dark")

    /** "Remove animations" on: no effect over the app, and the greeting stays still in the top bar. */
    @Test fun removeAnimationsShowsAStillBanner() {
        compose.setContent {
            Themed(DARK) { StandInScreen(newYearBig, overlayAtMs = null, bannerScrolls = false) }
        }
        compose.onNodeWithTag("holiday_banner").assertIsDisplayed()
        compose.onNodeWithTag("holiday_effect").assertDoesNotExist()
        compose.waitForIdle()
        saveUiEvidence("holiday-banner-still-dark", compose.onRoot().captureToImage())
    }

    /** The greeting halfway across: one line, coming out from under the right button and going in under the left one. */
    @Test fun scrollingBannerRunsUnderTheButtons() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Themed(DARK) { StandInScreen(tet, overlayAtMs = null, bannerScrolls = true) }
        }
        compose.mainClock.advanceTimeBy(SCROLL_SHOT_MS)
        compose.onNodeWithTag("holiday_banner").assertIsDisplayed()
        saveUiEvidence("holiday-banner-scrolling-dark", compose.onRoot().captureToImage())
    }

    @Test fun lunarNewYearGreetingsInEachLanguage() {
        compose.setContent {
            Themed(DARK) {
                Column(Modifier.width(360.dp).background(MaterialTheme.colorScheme.surface).padding(8.dp)) {
                    listOf("vi", "zh", "ko").forEach { culture ->
                        Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                            HolidayBanner(tet.copy(culture = culture), scrolling = false, buttonWidth = 0.dp)
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                        HolidayBanner(christmas, scrolling = false, buttonWidth = 0.dp)
                    }
                }
            }
        }
        compose.waitForIdle()
        saveUiEvidence("holiday-greetings", compose.onRoot().captureToImage())
    }

    @Test fun holidayEffectsSwitchIsOnInUpdatesAndMessages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("dual_sub_preferences", 0)
        preferences.edit().remove(HOLIDAY_EFFECTS_PREFERENCE).commit()
        compose.setContent {
            Themed(DARK) {
                Surface {
                    Column(Modifier.width(380.dp).padding(16.dp)) { AppUpdateSettingsSection(playStore = true) }
                }
            }
        }
        compose.onNodeWithTag("holiday_effects_switch").assertIsOn()
        compose.waitForIdle()
        saveUiEvidence("holiday-effects-setting", compose.onRoot().captureToImage())
    }

    /**
     * Effects show only on the YouTube home page (owner rule 2026-12-16): one due while another page shows, big or
     * simple, waits for the home page and does not count as shown until then.
     */
    @Test fun effectsWaitUntilTheHomePage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        holidayShownStore(context).edit().clear().commit()
        try {
            val christmasDay = LocalDate.of(2026, 12, 25)
            val effects = HolidayEffects()
            effects.onOpen(context, christmasDay, lunarCulture = null, onHomePage = false)
            assertNull(effects.show)
            effects.onReachedHomePage(context)
            assertEquals(christmas, effects.show)
            effects.clear()
            // It counts as shown now: a later open that day brings the simple effect, which waits for the home page too.
            effects.onOpen(context, christmasDay, lunarCulture = null, onHomePage = false, skipGap = true)
            assertNull(effects.show)
            effects.onReachedHomePage(context)
            assertNotNull(effects.show)
            assertTrue(effects.show?.big != true)
        } finally {
            holidayShownStore(context).edit().clear().commit()
        }
    }

    /**
     * Picking a test date shows the big effect on the next open, but later opens keep the 30-minute gap, so the small
     * effect shows at most twice an hour (owner report, 2026-12-15: it replayed on every return to the app).
     */
    @Test fun testDateKeepsTheGapBetweenSmallEffects() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        holidayShownStore(context).edit().clear().commit()
        try {
            val christmasDay = LocalDate.of(2026, 12, 25)
            val effects = HolidayEffects()
            effects.onOpen(context, christmasDay, lunarCulture = null, onHomePage = true)
            assertEquals(christmas, effects.show)
            effects.clear()
            effects.onOpen(context, christmasDay, lunarCulture = null, onHomePage = true)
            assertNull(effects.show)
            // Picking a date again forgets what was shown: the big effect comes back once, then the gap holds again.
            holidayShownStore(context).edit().also(::forgetShownHolidayEffects).commit()
            effects.onOpen(context, christmasDay, lunarCulture = null, onHomePage = true)
            assertEquals(christmas, effects.show)
            effects.clear()
            effects.onOpen(context, christmasDay, lunarCulture = null, onHomePage = true)
            assertNull(effects.show)
        } finally {
            holidayShownStore(context).edit().clear().commit()
        }
    }

    @Test fun framesNewYearBig() = frames(newYearBig, "new-year-big")

    @Test fun framesNewYearSimple() = frames(newYearSmall, "new-year-simple", banner = false)

    @Test fun framesChristmasBig() = frames(christmas, "christmas-big")

    @Test fun framesChristmasLightSnow() = frames(lightSnow, "christmas-light-snow", banner = false)

    @Test fun framesLunarNewYearBig() = frames(tet, "lunar-new-year-big")

    private fun moment(
        show: HolidayShow,
        atMs: Long,
        themeKey: String,
        name: String,
        banner: Boolean = true,
    ) {
        compose.setContent {
            Themed(themeKey) { StandInScreen(show, overlayAtMs = atMs, bannerScrolls = false, banner = banner) }
        }
        compose.onNodeWithTag("holiday_effect").assertIsDisplayed()
        if (banner) compose.onNodeWithTag("holiday_banner").assertIsDisplayed()
        compose.waitForIdle()
        saveUiEvidence(name, compose.onRoot().captureToImage())
    }

    /** Plays the effect on the test clock and saves a frame every [FRAME_MS], as WebP, for a short video. */
    private fun frames(
        show: HolidayShow,
        name: String,
        banner: Boolean = true,
    ) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val directory = File(output).apply { mkdirs() }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Themed(DARK) { StandInScreen(show, overlayAtMs = PLAY, bannerScrolls = true, banner = banner) }
        }
        val count = (holidayEffectDurationMs(show) + TAIL_MS) / FRAME_MS
        for (frame in 0..count) {
            compose.mainClock.advanceTimeBy(FRAME_MS)
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            File(directory, "frames-holiday-$name-%03d.webp".format(frame)).outputStream().use {
                @Suppress("DEPRECATION")
                image.compress(Bitmap.CompressFormat.WEBP, 80, it)
            }
        }
    }

    /** A stand-in for the app: the top bar with its two buttons and the greeting, and a page of videos below. */
    @Composable
    private fun StandInScreen(
        show: HolidayShow,
        overlayAtMs: Long?,
        bannerScrolls: Boolean,
        banner: Boolean = true,
    ) {
        var overlayOn by remember { mutableStateOf(overlayAtMs != null) }
        Column(Modifier.size(width = 360.dp, height = 640.dp).background(MaterialTheme.colorScheme.background)) {
            Surface {
                // As in the app: the greeting runs across the whole bar, under the two buttons.
                Box(Modifier.fillMaxWidth().height(TOP_BAR_BUTTON_HEIGHT), contentAlignment = Alignment.Center) {
                    if (banner) HolidayBanner(show, bannerScrolls, buttonWidth = 48.dp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Menu, null) }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Info, null) }
                }
            }
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(3) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                    }
                }
                if (overlayOn) {
                    HolidayEffectOverlay(
                        show = show,
                        onDone = { overlayOn = false },
                        frozenAtMs = overlayAtMs?.takeIf { it != PLAY },
                    )
                }
            }
        }
    }

    @Composable
    private fun Themed(
        themeKey: String,
        content: @Composable () -> Unit,
    ) {
        CompositionLocalProvider(
            LocalHolidayLogoDate provides LocalDate.of(2027, 1, 1),
            LocalBrandCorner provides BRAND_SAPPHIRE,
        ) {
            MaterialTheme(colorScheme = dualSubColorScheme(DEFAULT_APP_THEME_ACCENT_KEY, themeKey), content = content)
        }
    }

    private companion object {
        val DARK = AppColorThemeOption.DEEP_TEAL.key
        val LIGHT = AppColorThemeOption.LIGHT.key

        /** overlayAtMs meaning "play it on the clock" rather than one frozen moment. */
        const val PLAY = -1L
        const val SCROLL_SHOT_MS = 10_000L
        const val FRAME_MS = 100L
        const val TAIL_MS = 600L
    }
}
