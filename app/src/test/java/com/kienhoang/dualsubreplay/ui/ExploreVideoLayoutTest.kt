package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExploreVideoLayoutTest {
    @Test
    fun dimensionsCanArriveAfterPreparation() {
        val waiting = ExploreVideoSize().updated(0, 1920)
        assertNull(waiting.scale(360, 448, 0))
        assertEquals(202.5f, waiting.playerHeight(0f, 800, 360), .01f)
        val portrait = waiting.updated(1080, 1920)
        assertTrue(portrait.portrait)
        assertEquals(448f, portrait.playerHeight(0f, 800, 360), .01f)
        assertEquals(280f, portrait.playerHeight(280f, 800, 360), .01f)
        assertEquals(portrait, portrait.updated(0, 0))
        assertEquals(202.5f, portrait.updated(1920, 1080).playerHeight(0f, 800, 360), .01f)
    }

    @Test
    fun fitKeepsTheWholePictureInTheSpaceAboveCaptions() {
        val size = ExploreVideoSize(1080, 1920)
        assertEquals(198f, size.width * size.scale(360, 352, 0)!!, .01f)
        assertEquals(640f, size.height * size.scale(360, 704, 0)!!, .01f)
        assertEquals(360f, size.width * size.scale(360, 352, 1)!!, .01f)
        assertEquals(1f, size.scale(360, 352, 2)!!, .01f)
        assertEquals(360f, 1920 * ExploreVideoSize(1920, 1080).scale(360, 203, 0)!!, .01f)
    }
}
