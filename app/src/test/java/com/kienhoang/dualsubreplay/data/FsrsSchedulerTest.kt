package com.kienhoang.dualsubreplay.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies FSRS-5 scheduling, legacy migration, backup v1 round-trips, and parity with browser-extension/data/vocabulary.js. */
class FsrsSchedulerTest {
    private val t0 = 1_700_000_000_000L

    private fun freshCard(): SavedWord =
        SavedWord(
            id = "word-1",
            word = "Learn",
            reading = null,
            wordLanguage = "en",
            meaningLanguage = "vi",
            meaning = "học",
            sentence = "Learn a word",
            translatedSentence = "Học một từ",
            videoId = "dQw4w9WgXcQ",
            startMs = 1_000L,
            endMs = 3_000L,
            translated = false,
            online = true,
        )

    @Test
    fun newCardSchedulesExactFsrs5InitialIntervals() {
        val card = freshCard()
        val again = reviewWord(card, ReviewRating.AGAIN, t0)
        val hard = reviewWord(card, ReviewRating.HARD, t0)
        val good = reviewWord(card, ReviewRating.GOOD, t0)
        val easy = reviewWord(card, ReviewRating.EASY, t0)

        assertEquals(600_000L, again.intervalMs)
        assertEquals(DAY_MS, hard.intervalMs)
        assertEquals(3 * DAY_MS, good.intervalMs)
        assertEquals(16 * DAY_MS, easy.intervalMs)

        assertEquals(0.40255, again.fsrsStability!!, 1e-5)
        assertEquals(7.1949, again.fsrsDifficulty!!, 1e-5)
        assertEquals(1, again.fsrsReps)
        assertEquals(1, again.fsrsLapses)
        assertEquals(t0, again.fsrsLastReviewAt)

        assertEquals(3.173, good.fsrsStability!!, 1e-5)
        assertEquals(5.282434, good.fsrsDifficulty!!, 1e-5)
        assertEquals(1, good.fsrsReps)
        assertEquals(0, good.fsrsLapses)
    }

    @Test
    fun repeatReviewsAndLapsesMatchExtensionGoldenVectors() {
        val r1 = reviewWord(freshCard(), ReviewRating.GOOD, t0)
        val r2 = reviewWord(r1, ReviewRating.GOOD, t0 + 3 * DAY_MS)
        assertEquals(11 * DAY_MS, r2.intervalMs)
        assertEquals(10.738926, r2.fsrsStability!!, 1e-5)
        assertEquals(5.272968, r2.fsrsDifficulty!!, 1e-5)
        assertEquals(2, r2.fsrsReps)
        assertEquals(0, r2.fsrsLapses)

        val r3 = reviewWord(r2, ReviewRating.EASY, r2.fsrsLastReviewAt + r2.intervalMs)
        assertEquals(82 * DAY_MS, r3.intervalMs)
        assertEquals(82.011864, r3.fsrsStability!!, 1e-5)
        assertEquals(3, r3.fsrsReps)

        val lapsed = reviewWord(r2, ReviewRating.AGAIN, r2.fsrsLastReviewAt + r2.intervalMs)
        assertEquals(600_000L, lapsed.intervalMs)
        assertEquals(2.185775, lapsed.fsrsStability!!, 1e-5)
        assertEquals(6.790568, lapsed.fsrsDifficulty!!, 1e-5)
        assertEquals(3, lapsed.fsrsReps)
        assertEquals(1, lapsed.fsrsLapses)

        // Same-day relearning review 10 minutes after lapse uses FSRS-5 short-term stability.
        val recovered = reviewWord(lapsed, ReviewRating.GOOD, lapsed.fsrsLastReviewAt + 600_000L)
        assertEquals(3 * DAY_MS, recovered.intervalMs)
        assertEquals(3.077071, recovered.fsrsStability!!, 1e-5)
        assertEquals(4, recovered.fsrsReps)
        assertEquals(1, recovered.fsrsLapses)
    }

    @Test
    fun legacyCardWithoutFsrsFieldsSeedsSmoothlyFromIntervalMs() {
        val legacy = freshCard().copy(dueAt = t0, intervalMs = 10 * DAY_MS)
        assertNull(legacy.fsrsStability)

        val again = reviewWord(legacy, ReviewRating.AGAIN, t0)
        val hard = reviewWord(legacy, ReviewRating.HARD, t0)
        val good = reviewWord(legacy, ReviewRating.GOOD, t0)
        val easy = reviewWord(legacy, ReviewRating.EASY, t0)

        assertEquals(600_000L, again.intervalMs)
        assertEquals(15 * DAY_MS, hard.intervalMs)
        assertEquals(33 * DAY_MS, good.intervalMs)
        assertEquals(79 * DAY_MS, easy.intervalMs)
        assertEquals(2, good.fsrsReps)
        assertEquals(0, good.fsrsLapses)
        assertEquals(t0, good.fsrsLastReviewAt)
    }

    @Test
    fun intervalsAreCappedAtTenYears() {
        assertEquals(3650 * DAY_MS, reviewInterval(3000 * DAY_MS, ReviewRating.EASY))
        val huge = freshCard().copy(fsrsStability = 5000.0, fsrsDifficulty = 2.0, fsrsReps = 10, fsrsLastReviewAt = t0)
        val next = reviewWord(huge, ReviewRating.EASY, t0 + 3650 * DAY_MS)
        assertEquals(3650 * DAY_MS, next.intervalMs)
    }

    @Test
    fun overdueReviewGrowsStabilityMoreThanEarlyReview() {
        val r1 = reviewWord(freshCard(), ReviewRating.GOOD, t0)
        val early = reviewWord(r1, ReviewRating.GOOD, t0 + DAY_MS)
        val onTime = reviewWord(r1, ReviewRating.GOOD, t0 + 3 * DAY_MS)
        val overdue = reviewWord(r1, ReviewRating.GOOD, t0 + 10 * DAY_MS)
        assertTrue(early.fsrsStability!! < onTime.fsrsStability!!)
        assertTrue(onTime.fsrsStability < overdue.fsrsStability!!)
    }

    @Test
    fun backupV1RoundTripsFsrsStateAndAcceptsOlderBackups() {
        val reviewed = reviewWord(freshCard(), ReviewRating.GOOD, t0)
        val exported = exportBackup(listOf(reviewed))
        val parsed = parseTransfer(exported)
        assertEquals(0, parsed.invalid)
        val restored = parsed.backup!!.single()
        assertEquals(reviewed, restored)

        // Older backup v1 without FSRS keys decodes cleanly and omits FSRS keys when unreviewed.
        val legacyJson = encodeWord(freshCard().copy(dueAt = t0, intervalMs = 5 * DAY_MS))
        assertTrue(!legacyJson.has("fsrsStability"))
        val legacyBackup =
            JSONObject()
                .apply {
                    put("format", "DualSubReplay")
                    put("version", 1)
                    put("words", org.json.JSONArray().put(legacyJson))
                }.toString()
        val parsedLegacy = parseTransfer(legacyBackup)
        assertEquals(0, parsedLegacy.invalid)
        val legacyWord = parsedLegacy.backup!!.single()
        assertNull(legacyWord.fsrsStability)
        assertEquals(5 * DAY_MS, legacyWord.intervalMs)
    }

    @Test
    fun mergeResavedKeepsFsrsSchedule() {
        val reviewed = reviewWord(freshCard(), ReviewRating.GOOD, t0)
        val resaved = mergeResaved(reviewed, freshCard().copy(meaning = "edited"))
        assertEquals("edited", resaved.meaning)
        assertEquals(reviewed.dueAt, resaved.dueAt)
        assertEquals(reviewed.intervalMs, resaved.intervalMs)
        assertEquals(reviewed.fsrsStability, resaved.fsrsStability)
        assertEquals(reviewed.fsrsDifficulty, resaved.fsrsDifficulty)
        assertEquals(reviewed.fsrsReps, resaved.fsrsReps)
        assertEquals(reviewed.fsrsLapses, resaved.fsrsLapses)
        assertEquals(reviewed.fsrsLastReviewAt, resaved.fsrsLastReviewAt)
        assertNotNull(resaved.fsrsStability)
    }
}
