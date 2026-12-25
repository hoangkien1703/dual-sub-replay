package com.kienhoang.dualsubreplay.data

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.ContentValues
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class VocabularyRepositoryTest {
    private fun makeWord(id: String, word: String = "word", meaning: String = "từ", online: Boolean = true): SavedWord =
        SavedWord(
            id = id, word = word, reading = null, wordLanguage = "en", meaningLanguage = "vi",
            meaning = meaning, sentence = "sentence with $word", translatedSentence = "câu với $meaning",
            videoId = "dQw4w9WgXcQ", startMs = 1000, endMs = 3000, translated = false, online = online,
            dueAt = 0, intervalMs = 0,
        )

    @Test
    fun cloudMergePreservesTimestampsAndRejectsConcurrentChanges() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val name = "vocabulary-test-${UUID.randomUUID()}.db"
            val repo = VocabularyRepository(context, name)
            try {
                val word = makeWord("sample")
                repo.applyCloud(emptyMap(), mapOf(word.id to (42L to word)))
                val before = repo.cloudSnapshot()
                assertEquals(42L, before.getValue(word.id).first)
                repo.update(word.id) { it.copy(notes = "new") }
                val deleted = mapOf(word.id to (200L to null))
                assertTrue(runCatching { repo.applyCloud(before, deleted) }.isFailure)
                val updated = repo.words.value.single()
                assertEquals("new", updated.notes)
                repo.applyCloud(repo.cloudSnapshot(), deleted)
                assertTrue(repo.words.value.isEmpty())
                assertEquals(200L, repo.deletions().getValue(word.id))
            } finally {
                repo.close()
                context.deleteDatabase(name)
            }
        }

    @Test
    fun savedWordsAndWatchedTimeKeepTheirFiles() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            assertEquals("vocabulary.db", VocabularyRepository.get(context).databaseName)
            assertEquals("immersion.db", ImmersionRepository.get(context).databaseName)
            assertEquals(emptyList<SavedWord>(), setAsideWords(context))
        }

    @Test fun duplicateSaveAndReopenPreserveReviewsAndOrder() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-test-${UUID.randomUUID()}.db"
        var repository = VocabularyRepository(context, name)
        val word = makeWord("word-1")
        try {
            repository.save(word)
            repository.update(word.id) { reviewWord(it, ReviewRating.GOOD, 1000) }
            repository.save(word.copy(meaning = "edited", online = false))
            assertEquals(1, repository.words.value.size)
            assertEquals(1000 + 3 * DAY_MS, repository.words.value.single().dueAt)
            repository.close()

            repository = VocabularyRepository(context, name)
            repository.refresh()
            assertEquals("edited", repository.words.value.single().meaning)
            assertFalse(repository.words.value.single().online)
            assertEquals(1000 + 3 * DAY_MS, repository.words.value.single().dueAt)

            repository.remove(word.id)
            assertNull(repository.update(word.id) { it.copy(meaning = "ghost") })
            assertTrue(repository.words.value.isEmpty())
        } finally { repository.close(); context.deleteDatabase(name) }
    }

    @Test
    fun fsrsStatePersistsAcrossReopenAndLegacyRowsUpgradeSmoothly() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val name = "vocabulary-fsrs-${UUID.randomUUID()}.db"
            var repository = VocabularyRepository(context, name)
            val t0 = 1_700_000_000_000L
            try {
                // Insert a legacy JSON row with no FSRS keys, as an older app version wrote.
                repository.save(makeWord("seed"))
                val db = context.openOrCreateDatabase(name, 0, null)
                val legacyJson = encodeWord(makeWord("legacy-1").copy(dueAt = t0, intervalMs = 10 * DAY_MS))
                legacyJson.remove("fsrsStability")
                legacyJson.remove("fsrsDifficulty")
                legacyJson.remove("fsrsReps")
                legacyJson.remove("fsrsLapses")
                legacyJson.remove("fsrsLastReviewAt")
                val values =
                    ContentValues().apply {
                        put("id", "legacy-1")
                        put("payload", legacyJson.toString())
                    }
                db.insert("words", null, values)
                db.close()

                repository.refresh()
                val loadedLegacy = repository.words.value.first { it.id == "legacy-1" }
                assertNull(loadedLegacy.fsrsStability)
                assertEquals(10 * DAY_MS, loadedLegacy.intervalMs)

                // Reviewing upgrades the legacy row seamlessly into FSRS state and persists across reopen.
                repository.update("legacy-1") { reviewWord(it, ReviewRating.GOOD, t0) }
                val upgraded = repository.words.value.first { it.id == "legacy-1" }
                assertEquals(33 * DAY_MS, upgraded.intervalMs)
                assertNotNull(upgraded.fsrsStability)
                assertEquals(2, upgraded.fsrsReps)
                repository.close()

                repository = VocabularyRepository(context, name)
                repository.refresh()
                val reopened = repository.words.value.first { it.id == "legacy-1" }
                assertEquals(upgraded.intervalMs, reopened.intervalMs)
                assertEquals(upgraded.fsrsStability!!, reopened.fsrsStability!!, 1e-6)
                assertEquals(upgraded.fsrsDifficulty!!, reopened.fsrsDifficulty!!, 1e-6)
                assertEquals(upgraded.fsrsReps, reopened.fsrsReps)
                assertEquals(upgraded.fsrsLapses, reopened.fsrsLapses)
                assertEquals(upgraded.fsrsLastReviewAt, reopened.fsrsLastReviewAt)
            } finally {
                repository.close()
                context.deleteDatabase(name)
            }
        }

    @Test fun orderPreservedAcrossUpdates() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-order-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        try {
            val word1 = makeWord("word-1", word = "First")
            val word2 = makeWord("word-2", word = "Second")
            repository.save(word1)
            repository.save(word2)
            // Initially, word2 is at index 0 (rowid DESC) and word1 is at index 1
            assertEquals(listOf("word-2", "word-1"), repository.words.value.map { it.id })

            // Updating word1 should NOT bump it to the top because UPDATE preserves rowid!
            repository.update(word1.id) { it.copy(meaning = "Updated First") }
            assertEquals(listOf("word-2", "word-1"), repository.words.value.map { it.id })
            assertEquals("Updated First", repository.words.value[1].meaning)
        } finally { repository.close(); context.deleteDatabase(name) }
    }

    @Test fun malformedRowDoesNotBreakValidRowsAndEmitsWarning() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-malformed-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        try {
            val validWord = makeWord("valid-1")
            repository.save(validWord)

            // Inject corrupted payload directly into SQLite
            val db = context.openOrCreateDatabase(name, 0, null)
            val cv = ContentValues().apply {
                put("id", "corrupted-row")
                put("payload", "{ not-valid-json }")
            }
            db.insert("words", null, cv)
            db.close()

            repository.refresh()
            assertEquals(1, repository.words.value.size)
            assertEquals("valid-1", repository.words.value.single().id)
            assertEquals(1, repository.malformedRecords.value)
        } finally { repository.close(); context.deleteDatabase(name) }
    }

    @Test fun concurrentUpdatesAreSerializedWithoutDataLoss() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-concurrent-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        try {
            val word = makeWord("concurrent-word", meaning = "start")
            repository.save(word)

            coroutineScope {
                (1..50).map { index ->
                    async {
                        repository.update(word.id) { it.copy(intervalMs = it.intervalMs + 1) }
                    }
                }.awaitAll()
            }

            assertEquals(50L, repository.words.value.single().intervalMs)
        } finally { repository.close(); context.deleteDatabase(name) }
    }

    @Test fun largeCollectionScaling() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "vocabulary-large-${UUID.randomUUID()}.db"
        val repository = VocabularyRepository(context, name)
        try {
            for (i in 1..1000) {
                repository.save(makeWord("id-$i", word = "word-$i"))
            }
            assertEquals(1000, repository.words.value.size)
            assertEquals("id-1000", repository.words.value.first().id)
            assertEquals("id-1", repository.words.value.last().id)
        } finally { repository.close(); context.deleteDatabase(name) }
    }

    @Test
    fun changeTimesAndDeletionsAreKeptForSync() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val name = "vocabulary-sync-${UUID.randomUUID()}.db"
            var clock = 1_000L
            val repository = VocabularyRepository(context, name) { clock }
            try {
                repository.save(makeWord("a"))
                repository.save(makeWord("b"))
                assertEquals(mapOf("a" to 1_000L, "b" to 1_000L), repository.changeTimes())

                clock = 2_000L
                repository.update("a") { reviewWord(it, ReviewRating.GOOD, clock) }
                clock = 3_000L
                repository.updateWhere({ it.id == "b" }) { it.copy(deck = "Deck") }
                clock = 4_000L
                repository.save(makeWord("a", meaning = "edited"))
                assertEquals(mapOf("a" to 4_000L, "b" to 3_000L), repository.changeTimes())

                clock = 5_000L
                repository.remove("b")
                repository.remove("missing")
                assertEquals(mapOf("b" to 5_000L), repository.deletions())
                assertEquals(setOf("a"), repository.changeTimes().keys)

                // Saving a removed word again brings it back and clears its deletion record.
                clock = 6_000L
                repository.save(makeWord("b"))
                assertTrue(repository.deletions().isEmpty())
                assertEquals(6_000L, repository.changeTimes()["b"])

                clock = 7_000L
                repository.remove("b")
                repository.importWords(listOf(makeWord("b"), makeWord("a", meaning = "imported")), replace = true)
                assertTrue(repository.deletions().isEmpty())
                assertEquals(mapOf("a" to 7_000L, "b" to 7_000L), repository.changeTimes())
            } finally {
                repository.close()
                context.deleteDatabase(name)
            }
        }

    @Test
    fun versionOneDatabaseUpgradesWithWordsKept() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val name = "vocabulary-v1-${UUID.randomUUID()}.db"
            // The table exactly as app versions before change times created it.
            val old = context.openOrCreateDatabase(name, 0, null)
            old.execSQL("CREATE TABLE words (id TEXT PRIMARY KEY, payload TEXT NOT NULL)")
            val legacyRow =
                ContentValues().apply {
                    put("id", "old-1")
                    put("payload", encodeWord(makeWord("old-1", word = "kept")).toString())
                }
            old.insert("words", null, legacyRow)
            old.version = 1
            old.close()

            val repository = VocabularyRepository(context, name) { 9_000L }
            try {
                repository.refresh()
                assertEquals(listOf("kept"), repository.words.value.map { it.word })
                assertEquals(mapOf("old-1" to 0L), repository.changeTimes())
                assertTrue(repository.deletions().isEmpty())
                repository.remove("old-1")
                assertEquals(mapOf("old-1" to 9_000L), repository.deletions())
            } finally {
                repository.close()
                context.deleteDatabase(name)
            }
        }

    @Test fun legacyDownloadJobsAreRetired() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler != null) {
            val fakeJob = JobInfo.Builder(99999, ComponentName(context, "androidx.work.impl.background.systemjob.SystemJobService"))
                .setOverrideDeadline(10000)
                .build()
            try {
                scheduler.schedule(fakeJob)
            } catch (_: Exception) {
                // If the class is not in manifest or scheduling is restricted, ignore
            }
            retireLegacyDownloadJobs(context)
            val remaining = scheduler.allPendingJobs.filter {
                it.service.className.contains("androidx.work")
            }
            assertTrue(remaining.isEmpty())
        }
    }
}
