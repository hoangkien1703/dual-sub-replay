package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShadowingTurnTest {
    @Test
    fun practiceHoldsTheExactLineUntilDoneOrCancellation() {
        val turn = ShadowingTurn()
        var ends = 0
        turn.start("line one") { ends++ }
        turn.openPractice()
        turn.timeout()
        assertTrue(turn.waiting)
        assertEquals("line one", turn.target)
        turn.cancel()
        assertFalse(turn.practice)
        assertEquals(0, ends)
        turn.start("line two") { ends++ }
        turn.timeout()
        assertEquals(1, ends)
    }

    @Test
    fun theWaitIsTheLineAndAHalfPlusASecondWithinTwoToFifteenSeconds() {
        assertEquals(4_000L, shadowingWaitMs(2_000))
        assertEquals(2_000L, shadowingWaitMs(400))
        assertEquals(15_000L, shadowingWaitMs(30_000))
    }

    @Test
    fun doneEndsTheTurnAndPlaysOnOnce() {
        val turn = ShadowingTurn()
        var ends = 0
        turn.start { ends++ }
        assertTrue(turn.waiting)
        turn.finish()
        turn.finish()
        assertFalse(turn.waiting)
        assertEquals(1, ends)
    }

    @Test
    fun aCancelledTurnNeverPlaysOn() {
        val turn = ShadowingTurn()
        var ends = 0
        turn.start { ends++ }
        turn.cancel()
        turn.finish()
        assertFalse(turn.waiting)
        assertEquals(0, ends)
    }
}
