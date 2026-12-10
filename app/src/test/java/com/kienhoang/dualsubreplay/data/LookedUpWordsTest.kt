package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LookedUpWordsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test fun countsGoUpByOneForEachLook() {
        var counts = emptyMap<String, Int>()
        counts = countedLookup(counts, "understand")
        counts = countedLookup(counts, "understand")
        counts = countedLookup(counts, "idea")
        assertEquals(mapOf("understand" to 2, "idea" to 1), counts)
    }

    @Test fun fileTextRoundTripsAndSkipsBrokenLines() {
        val text = lookupCountsText(mapOf("idea" to 2, "understand" to 3))
        assertEquals("idea\t2\nunderstand\t3", text)
        assertEquals(mapOf("idea" to 2, "understand" to 3), parseLookupCounts(text))
        assertEquals(mapOf("ok" to 1), parseLookupCounts("ok\t1\nzero\t0\nnone\nbad\tx\n123\t4"))
    }

    @Test fun repositoryKeepsCountsPerLanguageAcrossRestarts() =
        runBlocking {
            val directory = File(folder.root, "looked-up-words")
            val first = LookedUpWordsRepository(directory)
            first.count("en", "Understand")
            first.count("en", "understand")
            first.count("az", "anlamaq")
            first.count("en-US", "ignored")
            assertEquals(mapOf("understand" to 2), first.counts("en").value)

            val again = LookedUpWordsRepository(directory)
            again.count("en", "idea")
            assertEquals(mapOf("understand" to 2, "idea" to 1), again.counts("en").value)
            assertTrue(File(directory, "az.tsv").isFile)
        }
}
