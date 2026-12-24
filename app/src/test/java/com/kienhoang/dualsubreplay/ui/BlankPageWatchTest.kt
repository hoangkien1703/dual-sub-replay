package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.problemCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlankPageWatchTest {
    private val lines = mutableListOf<String>()
    private val watch = BlankPageWatch(lines::add)
    private val filledIn = PageShell(empty = false, loaded = true, frames = 1)
    private val stillLoading = PageShell(empty = true, loaded = false, frames = 1)
    private val empty = PageShell(empty = true, loaded = true, frames = 0)

    private fun look(
        page: PageShell?,
        atSecond: Int,
    ) = watch.onLook(page, atSecond * 1_000L, viewShown = true)

    @Test
    fun aLoadedPageThatStaysEmptyIsReloadedOnceAndNoted() {
        watch.onPageStarted(0)
        (1..4).forEach { assertEquals(BlankPageStep.LOOK_AGAIN, look(empty, it)) }
        assertEquals(BlankPageStep.RELOAD, look(empty, 5))
        assertEquals(listOf("empty page reloaded; frames 0, loaded yes, view shown yes, 5 s after opening"), lines)
        assertEquals("The log keeps every character", lines.first(), problemCode(lines.first()))

        watch.onPageStarted(6_000)
        assertEquals(BlankPageStep.LOOK_AGAIN, look(stillLoading, 7))
        assertEquals(BlankPageStep.DONE, look(filledIn, 8))
        assertEquals("page filled in after the reload", lines.last())
    }

    @Test
    fun aReloadThatDoesNotHelpIsNotRepeatedUntilAPageFillsInAgain() {
        watch.onPageStarted(0)
        look(empty, 1)
        assertEquals(BlankPageStep.RELOAD, look(empty, 5))
        watch.onPageStarted(6_000)
        look(empty, 7)
        assertEquals(BlankPageStep.DONE, look(empty, 11))
        assertTrue(lines.last().startsWith("still empty after a reload; "))
        // Other pages of the same kind (YouTube may have changed its page) are left alone too.
        watch.onPageStarted(20_000)
        assertEquals(BlankPageStep.DONE, look(empty, 30))
        assertEquals(2, lines.size)
        watch.onPageStarted(40_000)
        assertEquals(BlankPageStep.DONE, look(filledIn, 41))
        watch.onPageStarted(50_000)
        look(empty, 51)
        assertEquals(BlankPageStep.RELOAD, look(empty, 55))
    }

    @Test
    fun aHealthyOrSlowPageIsLeftAlone() {
        watch.onPageStarted(0)
        assertEquals(BlankPageStep.DONE, look(filledIn, 1))
        watch.onPageStarted(10_000)
        // The live page needed 25 s on slow mobile data.
        (11..40).forEach { assertEquals(BlankPageStep.LOOK_AGAIN, look(stillLoading, it)) }
        assertEquals(BlankPageStep.DONE, look(filledIn, 41))
        assertEquals(emptyList<String>(), lines)
        // A page whose scripts never arrive is loaded again after a longer wait.
        watch.onPageStarted(50_000)
        look(stillLoading, 51)
        assertEquals(BlankPageStep.LOOK_AGAIN, look(stillLoading, 110))
        assertEquals(BlankPageStep.RELOAD, look(stillLoading, 111))
    }

    @Test
    fun timeOffScreenDoesNotCount() {
        watch.onPageStarted(0)
        look(empty, 1)
        watch.restartWait()
        assertEquals(BlankPageStep.LOOK_AGAIN, look(empty, 300))
        assertEquals(BlankPageStep.LOOK_AGAIN, look(empty, 303))
        assertEquals(BlankPageStep.RELOAD, look(empty, 304))
    }

    @Test
    fun aPageThatIsNotYouTubeIsWatchedForAMinuteAtMost() {
        watch.onPageStarted(0)
        assertEquals(BlankPageStep.LOOK_AGAIN, look(null, 59))
        assertEquals(BlankPageStep.DONE, look(null, 61))
    }

    @Test
    fun readsThePagesAnswer() {
        assertEquals(PageShell(true, true, 0), parsePageShell("""{"empty":true,"loaded":true,"frames":0}"""))
        assertNull(parsePageShell("null"))
        assertNull(parsePageShell(null))
        assertNull(parsePageShell("""{"empty":true}"""))
    }

    @Test
    fun theScriptOnlyLooksAndOnlyOnYouTube() {
        assertTrue(WEB_PAGE_SHELL_SCRIPT.contains("window.location.protocol !== 'https:'"))
        assertTrue(WEB_PAGE_SHELL_SCRIPT.contains("host.endsWith('.youtube.com')"))
        assertTrue(WEB_PAGE_SHELL_SCRIPT.contains("document.querySelector('ytm-header .ghost-header')"))
        assertTrue(WEB_PAGE_SHELL_SCRIPT.contains("!document.querySelector('ytm-mobile-topbar-renderer')"))
    }
}
