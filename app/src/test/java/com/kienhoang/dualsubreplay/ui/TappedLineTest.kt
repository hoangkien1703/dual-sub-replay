package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TappedLineTest {
    private val lines = (10L..14L).map { SubtitleSegment(it, it * 1_000, it * 1_000 + 900, "Line $it", null) }
    private val state = DualSubUiState(activeVideoId = "video", segments = lines)
    private val shown = ShownLine("video", lineId = 12, cursor = PlaybackCursor(currentIndex = 2, activeWordIndex = 1))

    @Test
    fun theTappedLineStaysWhenTheVideoRunsIntoTheNextOneBeforeItPauses() {
        assertEquals(shown.cursor, heldCursor(shown, state, PlaybackCursor(currentIndex = 3)))
        // The time is estimated between reports, so the correction can also land one line back.
        assertEquals(shown.cursor, heldCursor(shown, state, PlaybackCursor(currentIndex = 1)))
        // The gap between two lines.
        assertEquals(shown.cursor, heldCursor(shown, state, PlaybackCursor(currentIndex = -1)))
        // The same line keeps its spoken word up to date.
        assertEquals(PlaybackCursor(2, 4), heldCursor(shown, state, PlaybackCursor(2, 4)))
    }

    @Test
    fun theTappedLineIsFoundAgainWhenTheLoadedLinesMove() {
        val moved = state.copy(segments = lines.drop(1))
        assertEquals(1, heldCursor(shown, moved, PlaybackCursor(currentIndex = 2))?.currentIndex)
        assertNull(heldCursor(shown, state.copy(segments = lines.drop(3)), PlaybackCursor(currentIndex = 0)))
    }

    @Test
    fun aSeekOrAnotherVideoIsNeverHeldBack() {
        assertNull(heldCursor(shown, state, PlaybackCursor(currentIndex = 4)))
        assertNull(heldCursor(shown, state.copy(activeVideoId = "other"), PlaybackCursor(currentIndex = 3)))
        assertNull(heldCursor(shown, state.copy(pausedSeek = PausedSeek("session", 13_000)), PlaybackCursor(currentIndex = 3)))
    }

    @Test
    fun aLiveLineStaysAndStillGetsItsTranslation() {
        val live = state.copy(liveFallback = true, segments = emptyList())
        val line = ShownLine("video", null, PlaybackCursor(liveOriginal = "So we"))
        assertEquals(line.cursor, heldCursor(line, live, PlaybackCursor(liveOriginal = "So we went")))
        val translated = PlaybackCursor(liveOriginal = "So we", liveTranslated = "Vậy là")
        assertEquals(translated, heldCursor(line, live, translated))
    }

    @Test
    fun onlyItsOwnWordsOrAFingerHoldTheBox() {
        val hold = TappedLineHold()
        assertFalse(hold.holds(null))
        assertFalse(hold.holds(PhraseSelection(SubtitleLineOwner(null, null), 0..0)))
        assertTrue(hold.holds(PhraseSelection(SubtitleLineOwner(hold, null), 0..0)))
        hold.pressed = true
        assertTrue(hold.holds(null))
    }

    @Test
    fun aListCountsAsFollowingOnlyWhileItScrolls() =
        runTest {
            val scroll = FollowScroll()
            val first = launch { scroll.during { awaitCancellation() } }
            runCurrent()
            assertTrue(scroll.running)
            first.cancel()
            runCurrent()
            assertFalse(scroll.running)
        }

    @Test
    fun aPlayingReportFromBeforeTheTapsPauseKeepsThePopup() =
        runTest {
            var plays = 0
            val controller = PhraseSelectionController(clockMs = { currentTime })
            controller.actions = PhraseActions(play = { plays++ }, isPlaying = { false })
            controller.tap(Any(), 2)
            // The learner had just pressed play, so the page still says playing. Its pause report cancels the wait.
            val report = launch { controller.videoPlays() }
            advanceTimeBy(200)
            assertNotNull(controller.selection)
            report.cancel()
            advanceTimeBy(5_000)
            assertNotNull(controller.selection)
            // The video did play when the word was tapped, so closing the popup plays it on.
            controller.dismiss()
            assertEquals(1, plays)
        }

    @Test
    fun playingTheVideoStillClosesThePopup() =
        runTest {
            val controller = PhraseSelectionController(clockMs = { currentTime })
            // The page never paused.
            controller.tap(Any(), 2)
            controller.videoPlays()
            assertNull(controller.selection)
            // The learner reads for a while, then presses play: at once.
            controller.tap(Any(), 2)
            advanceTimeBy(5_000)
            val pressedPlay = currentTime
            controller.videoPlays()
            assertNull(controller.selection)
            assertEquals(pressedPlay, currentTime)
        }
}
