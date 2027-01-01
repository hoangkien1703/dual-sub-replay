package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.IOException
import java.nio.file.Files

class SubtitleStoreTest {
    @Test
    fun denseCaptionsHaveAHardEntryCapAndIncludePlaybackAfterLargeSeeks() =
        runBlocking {
            val rows = List(100_000) { SubtitleSegment(it.toLong(), it * 10L, (it + 1) * 10L, "行 $it") }
            withStore(rows) { store ->
                listOf(0L, 500_000L, 999_990L).forEach { time ->
                    val window = store.read(store.windowIndices(time))
                    check(window.size <= MAX_WINDOW_SEGMENTS)
                    check(window.any { time >= it.startMs && time < it.endMs })
                    check(window.map { it.id }.distinct().size == window.size)
                }
            }
        }

    @Test
    fun diskRoundTripPreservesWordsIdsAndUnicode() =
        runBlocking {
            val rows = listOf(SubtitleSegment(42, 100, 900, "皆を守る 🛡️", words = listOf(SubtitleWord("皆", 100, 250))))
            withStore(rows) { store -> check(store.read(0..0) == rows) }
        }

    @Test
    fun diskRoundTripPreservesSentenceContext() =
        runBlocking {
            val sentence = SentenceSlice("The French Revolution temporarily stalled relocation efforts.", listOf(34), 1)
            val rows = listOf(SubtitleSegment(7, 0, 900, "stalled relocation efforts.", sentence = sentence))
            withStore(rows) { store -> check(store.read(0..0) == rows) }
        }

    @Test
    fun emptyTrackAndSilenceAreSafe() =
        runBlocking {
            withStore(emptyList()) { store -> check(store.read(store.windowIndices(0)).isEmpty()) }
            val rows = listOf(SubtitleSegment(0, 100_000, 101_000, "Later"))
            withStore(rows) { store -> check(store.read(store.windowIndices(0)) == rows) }
        }

    @Test
    fun aLongGapNamesItsEndEvenWhenTheNextCaptionIsOutsideTheWindow() =
        runBlocking {
            val rows =
                listOf(
                    SubtitleSegment(0, 40_000, 42_000, "First"),
                    SubtitleSegment(1, 50_000, 52_000, "Before the song"),
                    SubtitleSegment(2, 167_000, 169_000, "After the song"),
                )
            withStore(rows) { store ->
                check(store.longGapEndAfter(0) == 40_000L)
                check(store.longGapEndAfter(45_000) == null)
                check(store.read(store.windowIndices(60_000)).none { it.id == 2L })
                check(store.longGapEndAfter(60_000) == 167_000L)
                check(store.longGapEndAfter(166_999) == 167_000L)
                check(store.longGapEndAfter(167_000) == null)
                check(store.longGapEndAfter(200_000) == null)
            }
            withStore(emptyList()) { store -> check(store.longGapEndAfter(0) == null) }
        }

    @Test
    fun overlappingSplitCueOrderDoesNotCrashTheLookupIndex() =
        runBlocking {
            val rows =
                listOf(
                    SubtitleSegment(0, 0, 1_000, "first"),
                    SubtitleSegment(1, 4_000, 5_000, "later chunk from the first cue"),
                    SubtitleSegment(2, 1_000, 2_000, "overlapping next cue"),
                )
            withStore(rows) { store ->
                check(store.read(0..2) == rows)
                check(store.read(store.windowIndices(1_500)).any { it.originalText == "overlapping next cue" })
            }
        }

    @Test
    fun rowsBetweenTwoTimesStartAfterTheFirstAndAreCapped() =
        runBlocking {
            val rows = List(10) { SubtitleSegment(it.toLong(), it * 1_000L, (it + 1) * 1_000L, "Row $it") }
            withStore(rows) { store ->
                // Rows starting after 2 s, up to and including 5 s.
                check(store.indicesBetween(2_000, 5_000, maxRows = 100) == 3..5)
                check(store.indicesBetween(2_000, 5_000, maxRows = 2) == 3..4)
                check(store.indicesBetween(9_000, 60_000, maxRows = 100).isEmpty())
                check(store.indicesBetween(2_500, 2_900, maxRows = 100).isEmpty())
            }
            withStore(emptyList()) { store -> check(store.indicesBetween(0, 60_000, maxRows = 100).isEmpty()) }
        }

    @Test
    fun closingAStoreDeletesItsTranscriptFile() =
        runBlocking {
            val directory = Files.createTempDirectory("subtitle-close-test").toFile()
            try {
                val store = SubtitleStore.create(directory, listOf(SubtitleSegment(0, 0, 10, "Hi")))
                check(directory.listFiles()!!.size == 1)
                store.close()
                check(directory.listFiles()!!.isEmpty())
            } finally {
                directory.deleteRecursively()
            }
        }

    /** Android empties the app's cache when the phone is low on storage, even while a video plays. */
    @Test
    fun subtitlesStayReadableWhenTheCacheIsClearedDuringAVideo() =
        runBlocking {
            val directory = Files.createTempDirectory("subtitle-cache-cleared-test").toFile()
            try {
                val rows = List(500) { SubtitleSegment(it.toLong(), it * 1_000L, (it + 1) * 1_000L, "Row $it") }
                SubtitleStore.create(directory, rows).use { store ->
                    check(store.read(0..9) == rows.subList(0, 10))
                    // Windows refuses to delete a file that is open; Android and Linux do not.
                    assumeTrue(directory.deleteRecursively())
                    check(store.read(0..9) == rows.subList(0, 10))
                    check(store.read(490..499) == rows.subList(490, 500))
                }
                // The next video makes the folder again.
                SubtitleStore.create(directory, rows).use { store -> check(store.read(5..5) == rows.subList(5, 6)) }
            } finally {
                directory.deleteRecursively()
            }
        }

    @Test
    fun overlappingReadsKeepTheirOwnPlace() =
        runBlocking {
            val rows = List(4_000) { SubtitleSegment(it.toLong(), it * 10L, (it + 1) * 10L, "Row $it ".repeat(20)) }
            withStore(rows) { store ->
                List(40) { it * 100 }
                    .map { first ->
                        async(Dispatchers.IO) { check(store.read(first..first + 99) == rows.subList(first, first + 100)) }
                    }.awaitAll()
            }
        }

    @Test
    fun readingAClosedStoreFailsLikeAMissingFile() =
        runBlocking {
            val directory = Files.createTempDirectory("subtitle-closed-read-test").toFile()
            try {
                val store = SubtitleStore.create(directory, listOf(SubtitleSegment(0, 0, 10, "Hi")))
                store.close()
                check(runCatching { store.read(0..0) }.exceptionOrNull() is IOException)
            } finally {
                directory.deleteRecursively()
            }
        }

    private suspend fun withStore(
        rows: List<SubtitleSegment>,
        block: suspend (SubtitleStore) -> Unit,
    ) {
        val directory = Files.createTempDirectory("subtitle-store-test").toFile()
        try {
            SubtitleStore.create(directory, rows).use { block(it) }
        } finally {
            directory.deleteRecursively()
        }
    }
}
