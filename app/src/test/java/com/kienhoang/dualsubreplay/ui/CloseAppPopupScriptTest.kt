package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the script does on a page is tested in `CloseAppPopupWebViewTest`; this pins its limits. */
class CloseAppPopupScriptTest {
    @Test
    fun theScriptRunsOnlyOnYouTubeAndOnlyOnce() {
        assertTrue(WEB_CLOSE_APP_POPUP_SCRIPT.contains("window.location.protocol !== 'https:'"))
        assertTrue(WEB_CLOSE_APP_POPUP_SCRIPT.contains("host.endsWith('.youtube.com')"))
        assertTrue(WEB_CLOSE_APP_POPUP_SCRIPT.contains("if (window.__dualSubAppPopup) return true;"))
    }

    @Test
    fun thePageIsNeverHiddenRemovedOrBlocked() {
        listOf("fetch(", "XMLHttpRequest", "preventDefault", ".remove()", "display", ".style", ".pause()", ".play()").forEach {
            assertFalse(it, WEB_CLOSE_APP_POPUP_SCRIPT.contains(it))
        }
    }

    @Test
    fun thePopupIsKnownByWhereItsButtonsGoNotByItsWords() {
        YOUTUBE_APP_LINKS.forEach { assertTrue(it, WEB_CLOSE_APP_POPUP_SCRIPT.contains(it)) }
        assertTrue(WEB_CLOSE_APP_POPUP_SCRIPT.contains("choices.every("))
        listOf("Watch in", "best experience", "innerText", "textContent", "aria-label").forEach {
            assertFalse(it, WEB_CLOSE_APP_POPUP_SCRIPT.contains(it))
        }
    }
}
