package com.kienhoang.dualsubreplay.data

import android.app.job.JobScheduler
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Separate from preferences: resetting appearance/settings never erases learning history. */
internal class VocabularyRepository internal constructor(
    context: Context,
    databaseName: String = "vocabulary.db",
) {
    private val database =
        object : SQLiteOpenHelper(context, databaseName, null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE words (id TEXT PRIMARY KEY, payload TEXT NOT NULL)")
            }

            override fun onUpgrade(
                db: SQLiteDatabase,
                oldVersion: Int,
                newVersion: Int,
            ) = Unit
        }
    private val mutex = Mutex()
    private val _words = MutableStateFlow<List<SavedWord>>(emptyList())
    val words = _words.asStateFlow()
    private val _malformedRecords = MutableStateFlow(0)

    /** How many stored records could not be read and were skipped (kept in storage); the UI words the warning. */
    val malformedRecords = _malformedRecords.asStateFlow()

    internal fun close() = database.close()

    suspend fun refresh() = withContext(Dispatchers.IO) { mutex.withLock { publish() } }

    private fun getById(id: String): SavedWord? =
        database.readableDatabase
            .query(
                "words",
                arrayOf("payload"),
                "id = ?",
                arrayOf(id),
                null,
                null,
                null,
            ).use { cursor ->
                if (cursor.moveToNext()) {
                    runCatching { decodeWord(JSONObject(cursor.getString(0))) }.getOrNull()
                } else {
                    null
                }
            }

    private fun readAll(): List<SavedWord> {
        val list = mutableListOf<SavedWord>()
        var malformedCount = 0
        database.readableDatabase
            .query(
                "words",
                arrayOf("payload"),
                null,
                null,
                null,
                null,
                "rowid DESC",
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val payload = cursor.getString(0)
                    try {
                        list.add(decodeWord(JSONObject(payload)))
                    } catch (_: Exception) {
                        malformedCount++
                    }
                }
            }
        _malformedRecords.value = malformedCount
        return list
    }

    private fun publish() {
        _words.value = readAll()
    }

    suspend fun save(word: SavedWord): SavedWord =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val old = getById(word.id)
                val updated =
                    if (old == null) {
                        word
                    } else {
                        mergeResaved(old, word)
                    }
                if (old == null) {
                    val rowId =
                        database.writableDatabase.insert(
                            "words",
                            null,
                            ContentValues().apply {
                                put("id", updated.id)
                                put("payload", encodeWord(updated).toString())
                            },
                        )
                    check(rowId != -1L) { "Could not save word" }
                } else {
                    val rows =
                        database.writableDatabase.update(
                            "words",
                            ContentValues().apply {
                                put("payload", encodeWord(updated).toString())
                            },
                            "id = ?",
                            arrayOf(updated.id),
                        )
                    check(rows > 0) { "Could not update word" }
                }
                publish()
                updated
            }
        }

    suspend fun update(
        id: String,
        change: (SavedWord) -> SavedWord,
    ): SavedWord? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val old = getById(id) ?: return@withLock null
                val updated = change(old)
                val rows =
                    database.writableDatabase.update(
                        "words",
                        ContentValues().apply {
                            put("payload", encodeWord(updated).toString())
                        },
                        "id = ?",
                        arrayOf(id),
                    )
                check(rows > 0) { "Could not update word" }
                publish()
                updated
            }
        }

    /** Changes every word [matches] picks in one transaction (moving words between decks), publishing once. */
    suspend fun updateWhere(
        matches: (SavedWord) -> Boolean,
        change: (SavedWord) -> SavedWord,
    ): Int =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val db = database.writableDatabase
                var changed = 0
                db.beginTransaction()
                try {
                    readAll().filter(matches).forEach { old ->
                        val values = ContentValues().apply { put("payload", encodeWord(change(old)).toString()) }
                        check(db.update("words", values, "id = ?", arrayOf(old.id)) == 1) { "Could not update word" }
                        changed++
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                publish()
                changed
            }
        }

    suspend fun remove(id: String) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                database.writableDatabase.delete("words", "id = ?", arrayOf(id))
                publish()
            }
        }

    /** Import is atomic, cancellable, and publishes once, after commit. */
    suspend fun importWords(
        words: List<SavedWord>,
        replace: Boolean,
        preserveReviewHistory: Boolean = false,
    ): Int =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val db = database.writableDatabase
                var changed = 0
                db.beginTransaction()
                try {
                    words.forEach { word ->
                        currentCoroutineContext().ensureActive()
                        validateTransferWord(word)
                        val existing = getById(word.id)
                        if (existing == null) {
                            db.insertOrThrow(
                                "words",
                                null,
                                ContentValues().apply {
                                    put("id", word.id)
                                    put("payload", encodeWord(word).toString())
                                },
                            )
                            changed++
                        } else if (replace) {
                            // A file without notes or a video title (an older backup, a TSV without those
                            // columns) never erases the ones already saved.
                            val kept =
                                word.copy(
                                    sourceTitle = word.sourceTitle ?: existing.sourceTitle,
                                    notes = word.notes.ifBlank { existing.notes },
                                ).withThirdLineOf(existing)
                            val replacement =
                                if (preserveReviewHistory) {
                                    kept.copy(
                                        dueAt = existing.dueAt,
                                        intervalMs = existing.intervalMs,
                                        fsrsStability = existing.fsrsStability,
                                        fsrsDifficulty = existing.fsrsDifficulty,
                                        fsrsReps = existing.fsrsReps,
                                        fsrsLapses = existing.fsrsLapses,
                                        fsrsLastReviewAt = existing.fsrsLastReviewAt,
                                    )
                                } else {
                                    kept
                                }
                            check(
                                db.update(
                                    "words",
                                    ContentValues().apply {
                                        put("payload", encodeWord(replacement).toString())
                                    },
                                    "id = ?",
                                    arrayOf(word.id),
                                ) == 1,
                            )
                            changed++
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                publish()
                changed
            }
        }

    companion object {
        @Volatile private var instance: VocabularyRepository? = null

        fun get(context: Context): VocabularyRepository =
            instance ?: synchronized(this) {
                instance ?: VocabularyRepository(context.applicationContext).also { instance = it }
            }
    }
}

internal fun retireLegacyDownloadJobs(context: Context) {
    val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
    try {
        for (job in scheduler.allPendingJobs) {
            val serviceName = job.service.className
            if (serviceName.contains("androidx.work") || serviceName.contains("SystemJobService")) {
                scheduler.cancel(job.id)
            }
        }
    } catch (_: Throwable) {
        // Framework JobScheduler query failures should never interrupt normal startup.
    }
}

internal fun encodeWord(w: SavedWord): JSONObject =
    JSONObject().apply {
        put("id", w.id)
        put("word", w.word)
        put("reading", w.reading)
        put("wordLanguage", w.wordLanguage)
        put("meaningLanguage", w.meaningLanguage)
        put("meaning", w.meaning)
        put("sentence", w.sentence)
        put("translatedSentence", w.translatedSentence)
        put("videoId", w.videoId)
        put("startMs", w.startMs)
        put("endMs", w.endMs)
        put("translated", w.translated)
        put("online", w.online)
        put("dueAt", w.dueAt)
        put("intervalMs", w.intervalMs)
        put("deck", w.deck)
        put("sourceTitle", w.sourceTitle)
        if (w.notes.isNotEmpty()) put("notes", w.notes)
        w.thirdSentence?.let { put("thirdSentence", it) }
        w.thirdLanguage?.let { put("thirdLanguage", it) }
        w.fsrsStability?.let { put("fsrsStability", it) }
        w.fsrsDifficulty?.let { put("fsrsDifficulty", it) }
        if (w.fsrsReps > 0) put("fsrsReps", w.fsrsReps)
        if (w.fsrsLapses > 0) put("fsrsLapses", w.fsrsLapses)
        if (w.fsrsLastReviewAt > 0L) put("fsrsLastReviewAt", w.fsrsLastReviewAt)
    }

private fun JSONObject.optFiniteDouble(name: String): Double? =
    if (!has(name) || isNull(name)) null else optDouble(name, Double.NaN).takeIf(Double::isFinite)

internal fun decodeWord(j: JSONObject): SavedWord =
    SavedWord(
        id = j.getString("id"),
        word = j.getString("word"),
        reading = if (j.isNull("reading")) null else j.getString("reading"),
        wordLanguage = j.getString("wordLanguage"),
        meaningLanguage = j.getString("meaningLanguage"),
        meaning = j.getString("meaning"),
        sentence = j.getString("sentence"),
        translatedSentence = if (j.isNull("translatedSentence")) null else j.getString("translatedSentence"),
        videoId = j.optString("videoId").takeIf { it.isNotBlank() },
        startMs = j.getLong("startMs"),
        endMs = j.getLong("endMs"),
        translated = j.getBoolean("translated"),
        online = j.optBoolean("online", false),
        dueAt = j.optLong("dueAt"),
        intervalMs = j.optLong("intervalMs"),
        deck = if (j.isNull("deck")) null else cleanDeckName(j.getString("deck")),
        sourceTitle = cleanSourceTitle(j.optString("sourceTitle")),
        // "personalNotes" is the name in Triple Sub Replay's backups (mrAlishah's fork), so they import here too.
        notes = j.optString("notes").ifEmpty { j.optString("personalNotes") }.take(MAX_WORD_NOTES_LENGTH),
        fsrsStability = j.optFiniteDouble("fsrsStability")?.takeIf { it > 0.0 },
        fsrsDifficulty =
            j.optFiniteDouble("fsrsDifficulty")?.takeIf { it in FsrsScheduler.MIN_DIFFICULTY..FsrsScheduler.MAX_DIFFICULTY },
        fsrsReps = j.optInt("fsrsReps", 0).coerceAtLeast(0),
        fsrsLapses = j.optInt("fsrsLapses", 0).coerceAtLeast(0),
        fsrsLastReviewAt = j.optLong("fsrsLastReviewAt", 0L).coerceAtLeast(0L),
    ).withThirdLine(j.optString("thirdSentence"), j.optString("thirdLanguage"))
