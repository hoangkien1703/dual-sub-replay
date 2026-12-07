package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.kienhoang.dualsubreplay.data.ReviewRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Spec docs/specs/2026-12-07-motion-and-practice-polish.md. */
class MotionPolishTest {
    @Test fun pageShrinksToNinetyPercentWithTheBackSwipe() {
        assertEquals(1f, pageBackScale(0f), 0.0001f)
        assertEquals(0.95f, pageBackScale(0.5f), 0.0001f)
        assertEquals(0.9f, pageBackScale(1f), 0.0001f)
        assertEquals(0.9f, pageBackScale(3f), 0.0001f)
    }

    @Test fun pageLeansAwayFromTheSwipeEdgeAndStopsShortOfTheSide() {
        // 1000 px wide: the 10 % shrink leaves 50 px each side; the margin keeps 8 px of it.
        assertEquals(42f, pageBackShift(1f, 1000f, 8f, fromLeftEdge = true), 0.0001f)
        assertEquals(-42f, pageBackShift(1f, 1000f, 8f, fromLeftEdge = false), 0.0001f)
        assertEquals(21f, pageBackShift(0.5f, 1000f, 8f, fromLeftEdge = true), 0.0001f)
        assertEquals(0f, pageBackShift(1f, 100f, 8f, fromLeftEdge = true), 0.0001f)
    }

    @Test fun cornersRoundWithinTheFirstQuarterOfTheSwipe() {
        assertEquals(0f, pageBackCornerShare(0f), 0.0001f)
        assertEquals(0.5f, pageBackCornerShare(0.125f), 0.0001f)
        assertEquals(1f, pageBackCornerShare(0.25f), 0.0001f)
        assertEquals(1f, pageBackCornerShare(1f), 0.0001f)
    }

    @Test fun progressBarFillsWithAnswers() {
        assertEquals(0f, practiceProgressFraction(0, 0), 0.0001f)
        assertEquals(0f, practiceProgressFraction(0, 12), 0.0001f)
        assertEquals(0.25f, practiceProgressFraction(3, 12), 0.0001f)
        assertEquals(1f, practiceProgressFraction(14, 12), 0.0001f)
    }

    @Test fun tallyCountsAgainAndRemembered() {
        val tally =
            PracticeTally(total = 4)
                .answered(ReviewRating.AGAIN)
                .answered(ReviewRating.GOOD)
                .answered(ReviewRating.HARD)
                .answered(ReviewRating.EASY)
        assertEquals(1, tally.again)
        assertEquals(3, tally.remembered)
        assertEquals(0, PracticeTally(total = 1, again = 3).remembered)
    }

    @Test fun againGetsTheSofterHaptic() {
        assertEquals(HapticFeedbackType.Reject, answerHaptic(ReviewRating.AGAIN))
        ReviewRating.entries.filter { it != ReviewRating.AGAIN }.forEach { assertEquals(HapticFeedbackType.Confirm, answerHaptic(it)) }
    }

    @Test fun setupStepsComeInOrder() {
        assertEquals(SetupStep.LANGUAGES, setupStep(false, false, false))
        assertEquals(SetupStep.LANGUAGES, setupStep(false, true, true))
        assertEquals(SetupStep.GUIDE, setupStep(true, false, false))
        assertEquals(SetupStep.DAILY_GOAL, setupStep(true, true, false))
        assertNull(setupStep(true, true, true))
    }
}
