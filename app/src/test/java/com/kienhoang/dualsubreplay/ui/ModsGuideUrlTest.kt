package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class ModsGuideUrlTest {
    private val guide = "https://hoangkien1703.github.io/dual-sub-replay/mods/"

    @Test
    fun theGuideOpensInTheAppsLanguage() {
        assertEquals("$guide?lang=en", modsGuideUrl(Locale.US))
        assertEquals("$guide?lang=pt-br", modsGuideUrl(Locale.forLanguageTag("pt-BR")))
        assertEquals("$guide?lang=id", modsGuideUrl(Locale.forLanguageTag("in-ID")))
        assertEquals("a language the app lacks is left to the browser", guide, modsGuideUrl(Locale.GERMANY))
    }

    @Test
    fun theGuideHasEveryAppLanguage() {
        val page = File("../site/mods/index.html").readText()
        APP_LANGUAGES.forEach { assertTrue(it.tag, "<option value=\"${it.tag.lowercase(Locale.ROOT)}\">" in page) }
    }
}
