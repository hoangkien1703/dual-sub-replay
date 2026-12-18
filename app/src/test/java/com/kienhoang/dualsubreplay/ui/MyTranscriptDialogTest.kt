package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class MyTranscriptDialogTest {
    @Test
    fun theTimingShiftShowsSecondsWithASignAndOneDecimal() {
        assertEquals("0", shiftSecondsText(0, Locale.ENGLISH))
        assertEquals("+0.5", shiftSecondsText(500, Locale.ENGLISH))
        assertEquals("\u22121.2", shiftSecondsText(-1_200, Locale.ENGLISH))
        // In the learner's own language, with its decimal mark.
        assertEquals("+2,0", shiftSecondsText(2_000, Locale.forLanguageTag("vi")))
    }
}
