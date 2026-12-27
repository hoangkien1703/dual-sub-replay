package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchListOnTopTest {
    @Test
    fun onlyAnOpenSearchIsRaisedAndNothingIsHidden() {
        assertEquals(
            "ytm-mobile-topbar-renderer:has(.mobile-topbar-header[data-mode='searching']) { z-index: 21 !important; }",
            YOUTUBE_SEARCH_ON_TOP_CSS,
        )
    }

    @Test
    fun theScriptRunsOnlyOnYouTubeAndAddsItsStyleOnce() {
        assertTrue(WEB_SEARCH_ON_TOP_SCRIPT.contains("window.location.protocol !== 'https:'"))
        assertTrue(WEB_SEARCH_ON_TOP_SCRIPT.contains("host.endsWith('.youtube.com')"))
        assertTrue(
            WEB_SEARCH_ON_TOP_SCRIPT.contains(
                "if (document.getElementById('$YOUTUBE_SEARCH_ON_TOP_STYLE_ID')) return true;",
            ),
        )
        listOf("fetch(", "XMLHttpRequest", "preventDefault", ".remove()", ".click()").forEach {
            assertFalse(it, WEB_SEARCH_ON_TOP_SCRIPT.contains(it))
        }
    }
}
