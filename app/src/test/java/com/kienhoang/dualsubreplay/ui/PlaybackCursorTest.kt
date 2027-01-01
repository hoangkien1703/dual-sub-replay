package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SubtitleSegment
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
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
                captionGapEndMs = 90_000,
            )

        assertEquals(
            PlaybackCursor(
                currentIndex = 3,
                activeWordIndex = 2,
                liveOriginal = "Hi",
                liveTranslated = "Xin chào",
                captionGapEndMs = 90_000,
            ),
            state.playbackCursor(),
        )
    }

    @Test
    fun mapStateExposesLiveValueAndDeduplicatesEmissions() =
        runTest {
            val source = MutableStateFlow(PlaybackCursor(currentIndex = 4, activeWordIndex = 0))
            val indexFlow = source.mapState { it.currentIndex }

            assertEquals(4, indexFlow.value)
            assertEquals(listOf(4), indexFlow.replayCache)

            val collected = mutableListOf<Int>()
            val job =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    indexFlow.take(2).toList(collected)
                }

            // Word-only tick keeps currentIndex == 4 and must not emit again.
            source.value = PlaybackCursor(currentIndex = 4, activeWordIndex = 1)
            source.value = PlaybackCursor(currentIndex = 5, activeWordIndex = 0)
            job.join()

            assertEquals(listOf(4, 5), collected)
            assertEquals(5, indexFlow.value)
        }

    @Test
    fun noMainCodeReadsCursorFieldsFromRawViewModelState() {
        val staleRead = Regex("""\bviewModel\.state\.value\.(currentIndex|activeWordIndex|liveOriginal|liveTranslated)\b""")
        val hits =
            File("src/main/java")
                .walkTopDown()
                .filter { it.extension == "kt" }
                .flatMap { file ->
                    staleRead.findAll(file.readText()).map { "${file.path}: ${it.value}" }
                }.toList()

        assertEquals("Read cursor fields via playbackCursor or currentStateSnapshot()", emptyList<String>(), hits)
    }
}
