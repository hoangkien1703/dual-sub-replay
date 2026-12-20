package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudCardTest {
    private val word = SavedWord("sample", "read", null, "en", "vi", "đọc", "I read.", null, null, 0L, 0L, false)

    @Test
    fun deletionWinsTiesAndOlderEdits() {
        val removed = 10L to null
        assertEquals(removed, mergeCard(10L to word, removed))
        assertEquals(removed, mergeCard(removed, 9L to word))
        assertEquals(11L to word, mergeCard(11L to word, removed))
    }

    @Test
    fun newestNotesAndLatestReviewSurviveTogether() {
        val edited = word.copy(notes = "My note")
        val reviewed = word.copy(fsrsLastReviewAt = 50L, fsrsReps = 3, dueAt = 500L)
        val expected = 100L to reviewed.copy(notes = "My note")
        assertEquals(expected, mergeCard(100L to edited, 60L to reviewed))
        assertEquals(expected, mergeCard(60L to reviewed, 100L to edited))
        assertEquals(expected, mergeCard(null, expected))
    }

    @Test
    fun conflictRetryReMergesAgainstFreshServerHead() =
        runBlocking {
            val seenHeads = mutableListOf<Long>()
            val merged =
                syncWithConflictRetry(initialHead = 1L) { head ->
                    seenHeads += head
                    if (head == 1L) null to 2L else "ok-$head" to null
                }
            assertEquals("ok-2", merged)
            assertEquals(listOf(1L, 2L), seenHeads)
        }

    @Test
    fun conflictRetryFailsAfterMaxAttempts() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                syncWithConflictRetry<Long, String>(initialHead = 1L, maxAttempts = 2) { head ->
                    null to (head + 1L)
                }
            }
        }
    }
}
