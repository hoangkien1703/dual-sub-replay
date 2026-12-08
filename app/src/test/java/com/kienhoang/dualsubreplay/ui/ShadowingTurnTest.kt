package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShadowingTurnTest {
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
