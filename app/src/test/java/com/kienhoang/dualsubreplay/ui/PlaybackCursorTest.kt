package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackCursorTest {
    @Test
    fun withCursorMergesCursorFieldsWithoutChangingSettings() {
        val base =
            DualSubUiState(
                activeVideoId = "abc12345678",
                targetLanguage = "ja",
                fontScale = 1.4f,
                segments = listOf(SubtitleSegment(0, 0, 2_000, "Hello", "こんにちは")),
            )
        val cursor =
            PlaybackCursor(
                currentIndex = 0,
                activeWordIndex = 1,
                liveOriginal = "Live line",
                liveTranslated = "ライブ",
            )

        val merged = base.withCursor(cursor)

        assertEquals(0, merged.currentIndex)
        assertEquals(1, merged.activeWordIndex)
        assertEquals("Live line", merged.liveOriginal)
        assertEquals("ライブ", merged.liveTranslated)
        assertEquals("ja", merged.targetLanguage)
        assertEquals(1.4f, merged.fontScale)
        assertEquals(-1, base.currentIndex)
        assertEquals(-1, base.activeWordIndex)
        assertNull(base.liveOriginal)
    }

    @Test
    fun playbackCursorExtractsCursorFieldsFromState() {
        val state =
            DualSubUiState(
                currentIndex = 3,
                activeWordIndex = 2,
                liveOriginal = "Hi",
                liveTranslated = "Xin chào",
            )

        assertEquals(
            PlaybackCursor(
                currentIndex = 3,
                activeWordIndex = 2,
                liveOriginal = "Hi",
                liveTranslated = "Xin chào",
            ),
            state.playbackCursor(),
        )
    }
}
