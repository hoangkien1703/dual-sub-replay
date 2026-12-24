package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class PanelTitleTest {
    @Test
    fun thePanelTitleNamesOnlyTheLanguage() {
        assertEquals("English", panelSourceName("en", "English (auto-generated)", Locale.ENGLISH))
        assertEquals("English", panelSourceName("en-GB", "English (United Kingdom)", Locale.ENGLISH))
        assertEquals("Tiếng Anh", panelSourceName("en", "English (auto-generated)", Locale.forLanguageTag("vi")))
        assertEquals("Japanese", panelSourceName("ja", null, Locale.ENGLISH))
        // The two ways to write Chinese stay apart.
        assertEquals("Chinese (Traditional)", panelSourceName("zh-TW", "Chinese (Taiwan)", Locale.ENGLISH))
        // A language without a name in the app keeps YouTube's.
        assertEquals("Klingon", panelSourceName("tlh", "Klingon (auto-generated)", Locale.ENGLISH))
    }
}
