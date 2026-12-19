package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebBrowserUrlTest {
    @Test
    fun resolvesUrlsAndGoogleSearchQueries() {
        assertEquals("https://www.raiplay.it/programmi", resolveWebBrowserInput("https://www.raiplay.it/programmi"))
        assertEquals("https://raiplay.it", resolveWebBrowserInput("raiplay.it"))
        assertEquals("https://bbc.com/news", resolveWebBrowserInput("bbc.com/news"))
        assertEquals("https://www.google.com/search?q=italian+news+today", resolveWebBrowserInput("italian news today"))
        assertEquals(WEB_BROWSER_HOME_URL, resolveWebBrowserInput("   "))
    }

    @Test
    fun validatesHttpAndHttpsUrlsOnly() {
        assertTrue(isWebBrowserUrl("https://www.raiplay.it"))
        assertTrue(isWebBrowserUrl("http://localhost:8080/test"))
        assertFalse(isWebBrowserUrl("javascript:alert(1)"))
        assertFalse(isWebBrowserUrl("file:///etc/passwd"))
        assertFalse(isWebBrowserUrl(""))
    }

    @Test
    fun cleansWebViewTokenFromUserAgent() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
        val cleaned = webBrowserUserAgent(raw, desktopMode = false)
        assertFalse(cleaned.contains("; wv"))
        assertTrue(cleaned.contains("Chrome/131.0.0.0"))
        assertTrue(webBrowserUserAgent(raw, desktopMode = true).contains("X11; Linux x86_64"))
    }

    @Test
    fun extractsCompactDisplayHost() {
        assertEquals("raiplay.it", webBrowserDisplayHost("https://www.raiplay.it/video/123"))
        assertEquals("bbc.com", webBrowserDisplayHost("https://m.bbc.com/news"))
    }
}
