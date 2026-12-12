package com.kienhoang.dualsubreplay.ui

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Add to Anki's icon joins the tap bar after 3 picks from the ▾ list in one day (owner pick 2026-11-20);
 * Open in Google Translate and Dictionaries too (owner pick 2026-12-12).
 */
class TapBarAnkiPicksTest {
    private val preferences =
        InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("tap-bar-anki-picks-test", 0)

    @Before
    fun clear() {
        preferences.edit().clear().commit()
    }

    @Test
    fun theThirdPickInADayPutsTheIconInTheBar() {
        assertFalse(TapBarButton.ANKI in readTapBarButtons(preferences))
        assertFalse(countPickedFromList(preferences, TapBarButton.ANKI, today = 100))
        assertFalse(countPickedFromList(preferences, TapBarButton.ANKI, today = 100))
        assertTrue(countPickedFromList(preferences, TapBarButton.ANKI, today = 100))
        assertTrue(TapBarButton.ANKI in readTapBarButtons(preferences))
        assertFalse(preferences.contains(TapBarButton.ANKI.picksPreference))
    }

    @Test
    fun picksOnDifferentDaysDoNotAddUp() {
        countPickedFromList(preferences, TapBarButton.ANKI, today = 100)
        countPickedFromList(preferences, TapBarButton.ANKI, today = 100)
        assertFalse(countPickedFromList(preferences, TapBarButton.ANKI, today = 101))
        assertEquals("101:1", preferences.getString(TapBarButton.ANKI.picksPreference, null))
        assertFalse(TapBarButton.ANKI in readTapBarButtons(preferences))
    }

    @Test
    fun aChipTheLearnerSetIsNeverChangedByPicks() {
        preferences.edit().putBoolean(TapBarButton.ANKI.preference, false).commit()
        repeat(5) { assertFalse(countPickedFromList(preferences, TapBarButton.ANKI, today = 100)) }
        assertFalse(TapBarButton.ANKI in readTapBarButtons(preferences))
        assertFalse(preferences.contains(TapBarButton.ANKI.picksPreference))
    }

    @Test
    fun dictionariesJoinsTheBarByItsOwnCount() {
        countPickedFromList(preferences, TapBarButton.ANKI, today = 100)
        assertFalse(countPickedFromList(preferences, TapBarButton.DICTIONARIES, today = 100))
        assertFalse(countPickedFromList(preferences, TapBarButton.DICTIONARIES, today = 100))
        assertTrue(countPickedFromList(preferences, TapBarButton.DICTIONARIES, today = 100))
        assertTrue(TapBarButton.DICTIONARIES in readTapBarButtons(preferences))
        assertFalse(TapBarButton.ANKI in readTapBarButtons(preferences))
    }

    @Test
    fun actionsInTheBarByDefaultAreNeverCounted() {
        repeat(5) { assertFalse(countPickedFromList(preferences, TapBarButton.COPY, today = 100)) }
        assertFalse(preferences.contains(TapBarButton.COPY.picksPreference))
    }
}
