package com.kienhoang.dualsubreplay.mods

import com.kienhoang.dualsubreplay.data.RawCaptionCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mod browser's locks: which pages open, which origins get scripts, and what a page may send. */
class ModPageScriptsTest {
    private val hosts = listOf("example.org")

    @Test
    fun onlyHttpsPagesOnAnAllowedHostOpen() {
        assertTrue(isAllowedModPage("https://example.org/watch?v=1", hosts))
        assertFalse(isAllowedModPage("http://example.org/", hosts))
        assertFalse(isAllowedModPage("https://example.org:8443/", hosts))
        assertFalse(isAllowedModPage("https://user@example.org/", hosts))
        assertFalse(isAllowedModPage("https://www.example.org/", hosts))
        assertFalse(isAllowedModPage("https://example.org.evil.example/", hosts))
        assertFalse(isAllowedModPage("https://accounts.google.com/", listOf("accounts.google.com")))
        assertFalse(isAllowedModPage("javascript:alert(1)", hosts))
    }

    @Test
    fun scriptsGetExactHttpsOriginsAndNeverABlockedOne() {
        assertEquals(setOf("https://example.org"), modPageOrigins(listOf("example.org", "m.youtube.com", "*.x.org")))
    }

    @Test
    fun theAdapterCarriesItsValuesAsJsonDataNotCode() {
        val script = modSiteAdapterScript(ModSiteAdapter(hosts, captionSelector = "div[title=\"a'b\"]"))
        assertTrue(script.contains("const cfg = {"))
        assertTrue(script.contains("""div[title=\"a'b\"]"""))
        assertFalse(script.contains("__CONFIG__"))
    }

    @Test
    fun aPageMaySendOnlyCaptionsSubtitlesAndTime() {
        assertEquals(ModPageEvent.Caption("Hello"), parseModPageMessage("""{"type": "caption", "text": " Hello "}"""))
        assertEquals(ModPageEvent.Time(1500), parseModPageMessage("""{"type": "time", "ms": 1500}"""))
        val vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:02.500\nFirst line\n"
        val subtitles =
            parseModPageMessage(
                org.json
                    .JSONObject()
                    .put("type", "subtitles")
                    .put("text", vtt)
                    .toString(),
            )
        assertEquals("First line", (subtitles as ModPageEvent.Subtitles).cues.single().text)
        assertNull(parseModPageMessage("""{"type": "setting", "key": "apiKey"}"""))
        assertNull(parseModPageMessage("""{"type": "time", "ms": -1}"""))
        assertNull(parseModPageMessage("not json"))
        val long = "x".repeat(MAX_PAGE_CAPTION + 50)
        assertEquals(
            MAX_PAGE_CAPTION,
            (parseModPageMessage("""{"type": "caption", "text": "$long"}""") as ModPageEvent.Caption).text.length,
        )
    }

    @Test
    fun theLineFollowsTheVideoWhenThePageSentAFile() {
        val cues = listOf(RawCaptionCue(1_000, 2_000, "one"), RawCaptionCue(2_000, 3_000, "two"))
        assertEquals("caption", modPageLine("caption", emptyList(), 0))
        assertEquals("two", modPageLine("caption", cues, 2_500))
        assertEquals("", modPageLine("caption", cues, 5_000))
    }

    @Test
    fun aBusyPageIsLimited() {
        var now = 10_000L
        val limit = ModPageRateLimit { now }
        assertEquals(PAGE_MESSAGES_PER_SECOND, (1..50).count { limit.allow() })
        now += 1_000
        assertTrue(limit.allow())
    }
}
