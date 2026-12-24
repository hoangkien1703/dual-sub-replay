package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import android.os.LocaleList
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.data.ImmersionDay
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The month on the Progress screen, with made-up watched time. */
class StudyCalendarUiTest {
    @get:Rule val compose = createComposeRule()

    private val preferences
        get() = studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext)
    private var savedTheme: String? = null

    // Thursday.
    private var today by mutableStateOf(LocalDate.of(2026, 12, 24))
    private val firstDay = LocalDate.of(2026, 10, 14)

    /** From October 14 on: some days off, some short, most past the goal, now and then with a second language. */
    private val history =
        (0L..ChronoUnit.DAYS.between(firstDay, LocalDate.of(2026, 12, 24))).flatMap { offset ->
            val date = firstDay.plusDays(offset)
            val minutes = MINUTES[offset.toInt() % MINUTES.size]
            listOfNotNull(
                ImmersionDay(date, "ja", minutes * 60_000L, 1 + minutes / 15).takeIf { minutes > 0 },
                ImmersionDay(date, "en", 9 * 60_000L, 1).takeIf { minutes > 0 && offset % 4 == 0L },
            )
        }

    @Before fun startOnTheUsualTheme() {
        savedTheme = preferences.getString(APP_COLOR_THEME_PREFERENCE, null)
        theme(DEFAULT_APP_COLOR_THEME_KEY)
    }

    @After fun putBack() {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, savedTheme).commit()
    }

    private fun theme(key: String) {
        preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, key).commit()
    }

    /** The Progress screen on a phone of this size, drawn as large as the test screen allows. */
    @Composable
    private fun ProgressOn(
        days: List<ImmersionDay>,
        phone: DpSize = USUAL_PHONE,
        fontScale: Float = 1f,
        language: String = "en-US",
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    ) {
        val screen =
            InstrumentationRegistry
                .getInstrumentation()
                .targetContext.resources.displayMetrics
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
                    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                        ProgressContent(
                            days = days,
                            savedWordsByLanguage = mapOf("ja" to 86, "en" to 12),
                            goalMinutes = 20,
                            today = today,
                            firstDayOfWeek = firstDayOfWeek,
                            onGoalChange = {},
                            onDismiss = {},
                        )
                    }
                }
            }
        }
    }

    private fun picture(name: String) {
        compose.waitForIdle()
        saveUiEvidence(name, compose.onNodeWithTag(PHONE_TAG).captureToImage())
    }

    private fun day(date: LocalDate) = compose.onNodeWithTag("study_day_$date")

    private fun summary() = compose.onNodeWithTag("study_calendar_summary")

    @Test fun aMonthOfStudyInADarkAndTheLightTheme() {
        compose.setContent { ProgressOn(history) }
        // The month is what the screen opens on.
        compose.onNodeWithTag("study_calendar_title").assertTextEquals("December 2026")
        picture("study-calendar-screen-opens")
        compose.onNodeWithTag("progress_language_en").performScrollTo()
        picture("study-calendar-dark")
        theme(AppColorThemeOption.LIGHT.key)
        picture("study-calendar-light")
        theme(AppColorThemeOption.BLACK.key)
        picture("study-calendar-black")
    }

    @Test fun aTapShowsThatDayAndAnotherTapTheMonthAgain() {
        compose.setContent { ProgressOn(history) }
        val picked = LocalDate.of(2026, 12, 9)
        day(picked).performScrollTo().assertIsNotSelected().assertContentDescriptionEquals("Wednesday, December 9, 2026: 54 min")
        val month = "20 days · 9 h 13 min"
        summary().assertTextEquals(month)
        day(picked).performClick().assertIsSelected()
        summary().assertTextEquals("Wednesday, December 9, 2026: 54 min")
        compose.onNodeWithTag("progress_language_en").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("9 min").assertExists()
        // The saved words are counted over all time, so a single day leaves them out.
        compose.onNodeWithText("4 videos").assertExists()
        compose.onNodeWithText("4 videos · 86 saved words").assertDoesNotExist()
        picture("study-calendar-picked-day")
        day(picked).performScrollTo().performClick().assertIsNotSelected()
        summary().assertTextEquals(month)

        // A day off says so plainly, with no languages under it.
        day(LocalDate.of(2026, 12, 11)).performClick()
        summary().assertTextEquals("Friday, December 11, 2026: 0 min")
        compose.onNodeWithTag("progress_language_ja").assertDoesNotExist()
        compose.onNodeWithText("No time in this period yet.").assertDoesNotExist()
    }

    @Test fun monthsGoBackToTheFirstSavedDayAndNoFurther() {
        compose.setContent { ProgressOn(history) }
        val previous = compose.onNodeWithTag("study_calendar_previous")
        val next = compose.onNodeWithTag("study_calendar_next")
        previous.performScrollTo().assertIsEnabled()
        next.assertIsNotEnabled()
        day(today).performClick()
        previous.performClick()
        compose.onNodeWithTag("study_calendar_title").assertTextEquals("November 2026")
        previous.performClick().assertIsNotEnabled()
        compose.onNodeWithTag("study_calendar_title").assertTextEquals("October 2026")
        // Days the app knows nothing about can't be tapped and aren't read out as days without study.
        day(firstDay).assertExists()
        day(firstDay.minusDays(1)).assertDoesNotExist()
        compose.onNodeWithTag("progress_language_ja").performScrollTo()
        picture("study-calendar-first-month")
        next
            .performScrollTo()
            .performClick()
            .performClick()
            .assertIsNotEnabled()
        compose.onNodeWithTag("study_calendar_title").assertTextEquals("December 2026")
        day(today).assertIsNotSelected()
        day(today.plusDays(1)).assertDoesNotExist()
    }

    @Test fun theCalendarMovesOnWithTheMonthAndTheYear() {
        today = LocalDate.of(2026, 12, 31)
        compose.setContent { ProgressOn(history) }
        compose.onNodeWithTag("study_calendar_title").assertTextEquals("December 2026")
        today = LocalDate.of(2027, 1, 1)
        compose.onNodeWithTag("study_calendar_title").assertTextEquals("January 2027")
        day(today).assertExists()
        summary().assertDoesNotExist()
        compose.onNodeWithTag("study_calendar_previous").performScrollTo().performClick()
        day(LocalDate.of(2026, 12, 24)).assertExists()
    }

    @Test fun almostNoData() {
        compose.setContent {
            ProgressOn(listOf(ImmersionDay(today.minusDays(1), "ja", 6 * 60_000L, 1), ImmersionDay(today, "ja", 14 * 60_000L, 2)))
        }
        compose.onNodeWithTag("study_calendar_previous").performScrollTo().assertIsNotEnabled()
        summary().assertTextEquals("2 days · 20 min")
        day(today.minusDays(2)).assertDoesNotExist()
        compose.onNodeWithTag("progress_language_ja").performScrollTo()
        picture("study-calendar-almost-no-data")
    }

    @Test fun largeTextOnANarrowPhoneInAnotherLanguage() {
        compose.setContent { ProgressOn(history, NARROW_PHONE, fontScale = 2f, language = "vi", firstDayOfWeek = DayOfWeek.SUNDAY) }
        compose.onNodeWithTag("progress_period_all").performScrollTo().assertIsDisplayed()
        picture("study-calendar-narrow-phone-large-text-periods")
        summary().performScrollTo()
        picture("study-calendar-narrow-phone-large-text")
        compose.onNodeWithTag("study_calendar_title").performScrollTo().assertIsDisplayed()
        day(today).performScrollTo().performClick()
        picture("study-calendar-narrow-phone-large-text-picked-day")
    }

    private companion object {
        const val PHONE_TAG = "test_phone"
        val USUAL_PHONE = DpSize(384.dp, 832.dp)
        val NARROW_PHONE = DpSize(320.dp, 640.dp)
        val MINUTES = listOf(24, 31, 0, 8, 22, 45, 12, 0, 26, 20, 5, 34, 0, 21, 50, 16, 28)
    }
}
