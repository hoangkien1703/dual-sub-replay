package com.kienhoang.dualsubreplay.update

import com.kienhoang.dualsubreplay.data.UPDATE_REMINDER_AGAIN_MS
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The Google Play build's in-app updates (docs/specs/2026-12-06-play-in-app-updates.md). */
class PlayUpdatePromptTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    @After
    fun forget() {
        // Leaves no Not now behind for other tests.
        PlayUpdateRestart.offerAgain {}
        PlayUpdateRestart.clear()
    }

    @Test
    fun playIsGivenThreeDaysToUpdateByItselfFirst() {
        assertFalse(playUpdateOfferDue(stalenessDays = null, lastOfferedMs = 0, nowMs = now))
        assertFalse(playUpdateOfferDue(stalenessDays = 0, lastOfferedMs = 0, nowMs = now))
        assertFalse(playUpdateOfferDue(stalenessDays = PLAY_UPDATE_WAIT_DAYS - 1, lastOfferedMs = 0, nowMs = now))
        assertTrue(playUpdateOfferDue(stalenessDays = PLAY_UPDATE_WAIT_DAYS, lastOfferedMs = 0, nowMs = now))
        assertTrue(playUpdateOfferDue(stalenessDays = 40, lastOfferedMs = 0, nowMs = now))
    }

    @Test
    fun theOfferComesAtMostOnceAWeek() {
        assertEquals(7 * day, UPDATE_REMINDER_AGAIN_MS)
        assertFalse(playUpdateOfferDue(stalenessDays = 5, lastOfferedMs = now - day, nowMs = now))
        assertFalse(playUpdateOfferDue(stalenessDays = 5, lastOfferedMs = now - 7 * day + 1, nowMs = now))
        assertTrue(playUpdateOfferDue(stalenessDays = 5, lastOfferedMs = now - 7 * day, nowMs = now))
        // A clock set back never hides it for long.
        assertTrue(playUpdateOfferDue(stalenessDays = 5, lastOfferedMs = now + day, nowMs = now))
    }

    @Test
    fun restartInstallsTheDownloadedUpdateAndNotNowWaitsForTheNextCheck() {
        var restarts = 0
        PlayUpdateRestart.offer { restarts++ }
        assertTrue(PlayUpdateRestart.ready.value)
        PlayUpdateRestart.notNow()
        assertFalse(PlayUpdateRestart.ready.value)
        // Coming back to the app does not bring it back after Not now...
        PlayUpdateRestart.offer { restarts++ }
        assertFalse(PlayUpdateRestart.ready.value)
        // ...but Check for updates does.
        PlayUpdateRestart.offerAgain { restarts++ }
        assertTrue(PlayUpdateRestart.ready.value)
        PlayUpdateRestart.restart()
        assertFalse(PlayUpdateRestart.ready.value)
        assertEquals(1, restarts)
    }

    @Test
    fun onlyThePlayBuildCarriesThePlayUpdateLibrary() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue(gradle, "\"playImplementation\"(\"com.google.android.play:app-update:" in gradle)
        assertFalse(Regex("""(?m)^\s*implementation\("com\.google\.android\.play:""").containsMatchIn(gradle))
        // The GitHub build's updater never asks Play.
        val github = File("src/github/java/com/kienhoang/dualsubreplay/update/AppUpdater.kt").readText()
        assertFalse("com.google.android.play" in github)
        assertTrue("AppUpdateManagerFactory" in File("src/play/java/com/kienhoang/dualsubreplay/update/AppUpdater.kt").readText())
    }
}
