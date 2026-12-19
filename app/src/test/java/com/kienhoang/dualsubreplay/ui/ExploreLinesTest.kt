package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which Explore line plays, subtitle sync helpers, and what a failed Gemini clip says. */
class ExploreLinesTest {
    private val lines =
        listOf(
            SubtitleSegment(0L, 1_000L, 2_000L, "One"),
            SubtitleSegment(1L, 5_000L, 6_000L, "Two"),
        )

    @Test
    fun theLinePlayingIsTheLastOneThatStarted() {
        assertEquals(-1, activeLine(lines, 500L))
        assertEquals(0, activeLine(lines, 1_500L))
        assertEquals(1, activeLine(lines, 5_500L))
        assertEquals(-1, activeLine(emptyList(), 1_000L))
    }

    @Test
    fun aLineStaysAMomentAfterItEndsThenTheScreenClears() {
        assertEquals(0, activeLine(lines, 2_300L))
        assertEquals(-1, activeLine(lines, 3_000L))
    }

    @Test
    fun subtitleSyncShiftClampsAtZeroAndFormatsSignedSeconds() {
        assertEquals(0L, shiftedPositionMs(300L, -500L))
        assertEquals(1_500L, shiftedPositionMs(1_000L, 500L))
        assertEquals("0.0s", formatSubtitleOffset(0L))
        assertEquals("+0.5s", formatSubtitleOffset(500L))
        assertEquals("-1.5s", formatSubtitleOffset(-1_500L))
    }

    @Test
    fun aMissingKeyAsksForOneAndAnUnknownProblemSaysItFailed() {
        assertEquals(R.string.ai_subtitles_needs_key, exploreAiProblemText(AiSubtitleProblem.NO_KEY))
        assertEquals(R.string.ai_subtitles_problem_limit, exploreAiProblemText(AiSubtitleProblem.LIMIT))
        assertEquals(R.string.ai_subtitles_problem_failed, exploreAiProblemText(AiSubtitleProblem.VIDEO_UNAVAILABLE))
    }
}
