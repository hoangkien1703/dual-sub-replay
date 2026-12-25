package com.kienhoang.dualsubreplay.ui

import android.view.MotionEvent
import com.kienhoang.dualsubreplay.data.problemCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StuckRowSwipeTest {
    private val swipe = SidewaysSwipe(moves = 12, taken = false)

    @Test
    fun onlyTheGitHubBuildMovesYouTubesRows() {
        assertTrue(movesStuckRows(playStore = false))
        assertFalse(movesStuckRows(playStore = true))
    }

    @Test
    fun theScriptRunsOnlyOnYouTubeAndNeverHoldsATouchBack() {
        assertTrue(WEB_STUCK_ROW_SCRIPT.contains("window.location.protocol !== 'https:'"))
        assertTrue(WEB_STUCK_ROW_SCRIPT.contains("host.endsWith('.youtube.com')"))
        assertTrue("Added once", WEB_STUCK_ROW_SCRIPT.contains("if (window.__dualSubStuckRow) return true;"))
        assertTrue(WEB_STUCK_ROW_SCRIPT.contains("{ capture: true, passive: true }"))
        listOf("fetch(", "XMLHttpRequest", "preventDefault", "stopPropagation", "stopImmediate", ".click()", ".href").forEach {
            assertFalse(it, WEB_STUCK_ROW_SCRIPT.contains(it))
        }
    }

    @Test
    fun aSidewaysSwipeIsToldFromOtherTouches() {
        assertEquals(SidewaysSwipe(moves = 2, taken = false), touch(100f to 5f))
        assertNull("Too short", touch(20f to 0f))
        assertNull("Scrolling the page", touch(40f to 200f))
        assertNull("More down than across", touch(100f to 90f))
        assertEquals(SidewaysSwipe(moves = 2, taken = true), touch(-12f to 1f, MotionEvent.ACTION_CANCEL))
        assertNull("A second finger", touch(100f to 0f, secondFinger = true))
    }

    @Test
    fun aRowThatMovesByItselfIsNotNoted() {
        assertNull(stuckRowProblem(swipe, answer("page", moved = true)))
        assertNull(stuckRowProblem(swipe, answer("", moved = true)))
        assertNull("At its end", stuckRowProblem(swipe, answer("", moved = false, room = false)))
        assertNull("Not sideways", stuckRowProblem(swipe, """{"seen":true,"sideways":false,"feed":true}"""))
        assertNull("Script not there", stuckRowProblem(swipe, "null"))
        assertNull(stuckRowProblem(swipe, null))
        assertNull(stuckRowProblem(swipe, "not json"))
        // Sideways swipes that meet no row are normal off the feeds, such as on the video itself.
        assertNull(stuckRowProblem(swipe, """{"seen":true,"sideways":true,"feed":false,"moves":9,"held":"free"}"""))
        assertNull(stuckRowProblem(swipe, """{"seen":false,"sideways":false,"feed":false}"""))
    }

    @Test
    fun aStuckRowSaysWhatHelpedAndWhatHeldIt() {
        val row = "yt-horizontal-list-layout.ytHorizontal hidden 1200/384"
        assertEquals("moved by our slide; moves 12/9; $row; held free", stuckRowProblem(swipe, answer("slide", moved = true)))
        assertEquals("stuck after our scroll; moves 12/9; $row; held free", stuckRowProblem(swipe, answer("scroll", moved = false)))
        assertEquals("stuck; moves 12/9; $row; held free", stuckRowProblem(swipe, answer("", moved = false)))
        assertEquals(
            "page got no touch; moves 1/0, taken by Android",
            stuckRowProblem(SidewaysSwipe(1, taken = true), """{"seen":false,"sideways":false,"feed":true}"""),
        )
        assertEquals(
            "no row found; moves 12/9, stopped by page; held pan-y at div.shelf",
            stuckRowProblem(
                swipe,
                """{"seen":true,"sideways":true,"feed":true,"moves":9,"stopped":true,"moved":false,"held":"pan-y at div.shelf"}""",
            ),
        )
        val line = stuckRowProblem(swipe, answer("slide", moved = true))!!
        assertEquals("The log keeps every character", line, problemCode(line))
    }

    private fun answer(
        how: String,
        moved: Boolean,
        room: Boolean = true,
    ): String {
        val touch = "'seen':true,'sideways':true,'feed':true,'how':'$how','moves':9,'moved':$moved,'held':'free'"
        val row = "'row':'yt-horizontal-list-layout.ytHorizontal','room':$room,'overflow':'hidden','wide':1200,'shown':384"
        return "{$touch,$row}".replace('\'', '"')
    }

    private fun touch(
        by: Pair<Float, Float>,
        end: Int = MotionEvent.ACTION_UP,
        secondFinger: Boolean = false,
    ): SidewaysSwipe? {
        val watch = SidewaysSwipeWatch(swipePx = 36f, takenSwipePx = 8f)
        assertNull(watch.onTouch(MotionEvent.ACTION_DOWN, 200f, 300f))
        assertNull(watch.onTouch(MotionEvent.ACTION_MOVE, 200f + by.first / 2, 300f + by.second / 2))
        if (secondFinger) watch.onTouch(MotionEvent.ACTION_POINTER_DOWN, 200f, 300f)
        assertNull(watch.onTouch(MotionEvent.ACTION_MOVE, 200f + by.first, 300f + by.second))
        return watch.onTouch(end, 200f + by.first, 300f + by.second)
    }
}
