package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Explore's player: its place, and the play modes on a player with no seek event (docs/specs/2026-12-23-explore-player-bugs.md). */
class ExplorePlayerBugsTest {
    private val lines =
        listOf(
            SubtitleSegment(0, 1_000, 3_000, "first"),
            SubtitleSegment(1, 3_000, 5_000, "second"),
            SubtitleSegment(2, 9_000, 11_000, "third"),
        )

    /** A video driven as Explore drives one: a tick every 200 ms, its seeks seen only as a jump in time. */
    private inner class Player(
        private val settings: StudySettings,
        var timeMs: Long,
        var loopLineId: Long? = null,
    ) {
        private val driver = StudyPlaybackDriver()
        private val spotter = SeekSpotter()
        private var nowMs = 0L
        val seeks = mutableListOf<Long>()

        fun playFor(ms: Long) {
            val until = nowMs + ms
            while (nowMs < until) {
                val session = spotter.session(timeMs, nowMs, paused = false)
                val action = driver.tick(StudyTick("explore", timeMs, session, false, lines, settings, loopLineId = loopLineId))
                driver.takeLoopMove()?.let { if (loopLineId == it.from) loopLineId = it.to }
                if (action is StudyAction.PlayFrom) {
                    seeks += action.ms
                    timeMs = action.ms
                }
                nowMs += TICK_MS
                timeMs += TICK_MS
            }
        }

        fun tapLine(line: SubtitleSegment) {
            driver.learnerSeek(line.startMs)
            timeMs = line.startMs
        }
    }

    @Test
    fun repeatEachLinePlaysEveryLineAsOftenAsAsked() {
        val player = Player(StudySettings(playMode = StudyPlayMode.REPEAT_LINE, repeatCount = 3), 1_000)
        // Two lines of 2 s, three or four plays each, then the gap after them.
        player.playFor(20_000)
        val first = player.seeks.count { it in 500L..1_500L }
        val second = player.seeks.count { it in 2_500L..3_500L }
        assertTrue("first line played again $first times: ${player.seeks}", first >= 2)
        assertEquals("both lines repeat as often: ${player.seeks}", first, second)
    }

    @Test
    fun theLoopStaysOnItsLineAndFollowsATappedOne() {
        val player = Player(StudySettings(), 3_200, loopLineId = 1)
        player.playFor(10_000)
        assertTrue("${player.seeks}", player.seeks.size >= 4)
        assertTrue("${player.seeks}", player.seeks.all { it in 2_500L..3_500L })
        player.tapLine(lines[2])
        player.playFor(6_000)
        assertEquals(2L, player.loopLineId)
        assertTrue("${player.seeks}", player.seeks.last() in 8_500L..9_500L)
    }

    @Test
    fun aJumpInTimeIsASeekAndPlayingOnIsNot() {
        val spotter = SeekSpotter()
        val start = spotter.session(10_000, 0, paused = false)
        assertEquals(start, spotter.session(10_200, 200, paused = false))
        assertEquals("double speed", start, spotter.session(10_600, 400, paused = false))
        assertEquals("a small step back", start, spotter.session(10_560, 600, paused = false))
        val back = spotter.session(9_000, 800, paused = false)
        assertNotEquals(start, back)
        assertNotEquals("a seek ahead", back, spotter.session(12_000, 1_000, paused = false))
    }

    @Test
    fun aSeekWhilePausedIsSeenHoweverLongThePause() {
        val spotter = SeekSpotter()
        spotter.session(10_000, 0, paused = false)
        val paused = spotter.session(10_100, 100, paused = true)
        assertEquals(paused, spotter.session(10_100, 60_000, paused = true))
        assertNotEquals(paused, spotter.session(12_000, 120_000, paused = true))
    }

    @Test
    fun theLoopButtonTakesTheLinePlayingOrTheNextOne() {
        val study = ExploreStudy()
        study.toggleLoop(lines, 3_500)
        assertEquals(1L, study.loop.lineId)
        study.toggleLoop(lines, 3_600)
        assertNull(study.loop.lineId)
        study.toggleLoop(lines, 7_000)
        assertEquals("between two lines, the next one", 2L, study.loop.lineId)
    }

    @Test
    fun theVideoKeepsItsPlaceWhileItsPlayerIsGone() {
        val place = LocalPlaybackPlace(startMs = 0)
        place.prepared(60_000)
        place.tick(25_000, playing = true)
        place.leaving(playing = true)
        place.released()
        // With no player its time reads 0.
        place.tick(0, playing = false)
        assertEquals(25_000L, place.placeToSave())
        place.prepared(60_000)
        assertEquals(25_000L, place.positionMs)
        assertTrue("it played when the app was left", place.plays)
    }

    @Test
    fun aPausedVideoStaysPausedOnTheWayBack() {
        val place = LocalPlaybackPlace(startMs = 0)
        place.prepared(60_000)
        place.asked(play = false)
        place.tick(25_000, playing = false)
        place.leaving(playing = false)
        place.released()
        place.prepared(60_000)
        assertFalse(place.plays)
        assertEquals(25_000L, place.positionMs)
    }

    @Test
    fun aVideoThatNeverOpenedSavesNoPlaceAndAFinishedOneStartsAgain() {
        val place = LocalPlaybackPlace(startMs = 59_900)
        assertNull(place.placeToSave())
        place.prepared(60_000)
        assertEquals(0L, place.positionMs)
    }

    private companion object {
        const val TICK_MS = 200L
    }
}
