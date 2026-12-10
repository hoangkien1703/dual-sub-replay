package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LookedUpCountTest {
    private val tokens =
        listOf(
            AnalyzedToken("I", 0, 1, PartOfSpeech.PRONOUN),
            AnalyzedToken("Understand", 2, 12, PartOfSpeech.VERB),
            AnalyzedToken("2026", 13, 17, PartOfSpeech.OTHER),
        )

    @Test fun onlyOneOriginalWordCounts() {
        assertEquals(LookUp("understand", "en"), lookUpOf(tokens, 1..1, translated = false, lineLanguage = null, languageCode = "en"))
        assertNull(lookUpOf(tokens, 0..1, translated = false, lineLanguage = null, languageCode = "en"))
        assertNull(lookUpOf(tokens, 1..1, translated = true, lineLanguage = null, languageCode = "en"))
        assertNull(lookUpOf(tokens, 1..1, translated = false, lineLanguage = "de", languageCode = "en"))
        assertNull(lookUpOf(tokens, 2..2, translated = false, lineLanguage = null, languageCode = "en"))
    }

    @Test fun fullscreenFollowsTheNormalPlaceUntilDraggedThere() {
        val following = FullscreenOverlayPlace()
        val landscape = Configuration.ORIENTATION_LANDSCAPE
        assertEquals(0.4f, following.verticalPosition(0.4f, landscape))
        assertEquals(
            FULLSCREEN_LANDSCAPE_DEFAULT_OVERLAY_VERTICAL_POSITION,
            following.verticalPosition(DEFAULT_OVERLAY_VERTICAL_POSITION, landscape),
        )
        assertEquals(0.3f, following.horizontalPosition(0.3f))

        val dragged = following.pinned(0.4f, 0.3f, landscape).copy(vertical = 0.9f)
        assertEquals(0.9f, dragged.verticalPosition(0.1f, landscape))
        assertEquals(0.3f, dragged.horizontalPosition(0.8f))
    }
}
