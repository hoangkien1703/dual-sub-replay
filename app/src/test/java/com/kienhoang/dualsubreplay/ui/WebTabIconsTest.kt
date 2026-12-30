package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebTabIconsTest {
    @Test
    fun webTabIconKeyNormalizesHostsAndRejectsUnsafeSchemes() {
        assertEquals("google.com", webTabIconKey("https://www.google.com/search?q=japanese"))
        assertEquals("google.com", webTabIconKey("https://GOOGLE.COM./"))
        assertEquals("docs.google.com", webTabIconKey("https://docs.google.com/document/d/1"))
        assertEquals("www.com", webTabIconKey("https://www.com/"))
        assertEquals("127.0.0.1", webTabIconKey("http://127.0.0.1:8080/page"))
        assertNull(webTabIconKey(null))
        assertNull(webTabIconKey(""))
        assertNull(webTabIconKey("file:///etc/passwd"))
        assertNull(webTabIconKey("javascript:alert(1)"))
        assertNull(webTabIconKey("data:text/html,hello"))
    }

    @Test
    fun activeWebTabIconKeysIncludesOnlyExploreWebTabs() {
        val tabs =
            BrowserTabs()
                .opened("https://m.youtube.com/watch?v=dQw4w9WgXcQ")!!
                .opened("https://www.google.com/search?q=kanji", webBrowser = true)!!
                .opened("https://example.org/episode-1", webBrowser = true)!!
        assertEquals(setOf("google.com", "example.org"), activeWebTabIconKeys(tabs))
    }

    @Test
    fun webTabIconFileNameIsHashedPngWithoutPlaintextHost() {
        val google = webTabIconFileName("google.com")
        val other = webTabIconFileName("example.org")
        assertTrue(google.endsWith(".png"))
        assertFalse(google.contains("google"))
        assertEquals(google, webTabIconFileName("google.com"))
        assertNotEquals(google, other)
    }

    @Test
    fun classifyWebIconContrastDetectsDarkAndLightTransparentLogosWithoutPenalizingColors() {
        val transparent = 0x00000000
        val black = 0xFF141414.toInt()
        val white = 0xFFFAFAFA.toInt()
        val googleBlue = 0xFF4285F4.toInt()
        val googleRed = 0xFFEA4335.toInt()
        val googleYellow = 0xFFFBBC05.toInt()
        val googleGreen = 0xFF34A853.toInt()
        val vividRed = 0xFFE50914.toInt()

        // Opaque solid square needs no extra backing on either theme.
        val opaqueBlack = IntArray(16) { black }
        assertEquals(WebIconContrast.OPAQUE, classifyWebIconContrast(opaqueBlack))
        assertFalse(webIconNeedsBacking(WebIconContrast.OPAQUE, lightTheme = false))
        assertFalse(webIconNeedsBacking(WebIconContrast.OPAQUE, lightTheme = true))

        // Multicolor transparent icon (like Google's G) sits directly on both themes.
        val googleLike =
            intArrayOf(
                transparent,
                transparent,
                googleBlue,
                googleRed,
                transparent,
                transparent,
                googleYellow,
                googleGreen,
            )
        assertEquals(WebIconContrast.NEUTRAL, classifyWebIconContrast(googleLike))
        assertFalse(webIconNeedsBacking(WebIconContrast.NEUTRAL, lightTheme = false))
        assertFalse(webIconNeedsBacking(WebIconContrast.NEUTRAL, lightTheme = true))

        // Vivid saturated red on transparent stays neutral instead of being treated as dark.
        val redLogo = intArrayOf(transparent, transparent, vividRed, vividRed)
        assertEquals(WebIconContrast.NEUTRAL, classifyWebIconContrast(redLogo))

        // Dark icon on transparent needs light backing only on dark themes.
        val darkLogo = intArrayOf(transparent, transparent, black, black)
        assertEquals(WebIconContrast.DARK_ON_TRANSPARENT, classifyWebIconContrast(darkLogo))
        assertTrue(webIconNeedsBacking(WebIconContrast.DARK_ON_TRANSPARENT, lightTheme = false))
        assertFalse(webIconNeedsBacking(WebIconContrast.DARK_ON_TRANSPARENT, lightTheme = true))

        // White icon on transparent needs dark backing only on light themes.
        val lightLogo = intArrayOf(transparent, transparent, white, white)
        assertEquals(WebIconContrast.LIGHT_ON_TRANSPARENT, classifyWebIconContrast(lightLogo))
        assertFalse(webIconNeedsBacking(WebIconContrast.LIGHT_ON_TRANSPARENT, lightTheme = false))
        assertTrue(webIconNeedsBacking(WebIconContrast.LIGHT_ON_TRANSPARENT, lightTheme = true))

        // Empty or fully transparent inputs stay neutral.
        assertEquals(WebIconContrast.NEUTRAL, classifyWebIconContrast(IntArray(0)))
        assertEquals(WebIconContrast.NEUTRAL, classifyWebIconContrast(IntArray(4) { transparent }))
    }

    @Test
    fun scaledWebIconSizeCapsLargeBitmapsWhileKeepingAspectRatio() {
        assertEquals(32 to 32, scaledWebIconSize(32, 32, maxSide = 96))
        assertEquals(96 to 96, scaledWebIconSize(96, 96, maxSide = 96))
        assertEquals(96 to 96, scaledWebIconSize(192, 192, maxSide = 96))
        assertEquals(96 to 48, scaledWebIconSize(200, 100, maxSide = 96))
        assertEquals(48 to 96, scaledWebIconSize(100, 200, maxSide = 96))
        assertEquals(96 to 1, scaledWebIconSize(400, 1, maxSide = 96))
    }
}
