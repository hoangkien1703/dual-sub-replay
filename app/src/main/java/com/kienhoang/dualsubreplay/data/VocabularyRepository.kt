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

/**
 * Separate from preferences: resetting appearance/settings never erases learning history.
 *
 * Each word row keeps `updated_at` (ms, 0 = saved before change times were kept) and every removed word leaves a
 * `deleted_words` record, so a later account sync can tell the newer copy apart and keep a deleted word deleted
 * (docs/specs/2026-12-07-saved-words-sync-prep.md).
 */
internal class VocabularyRepository internal constructor(
    context: Context,
    internal val databaseName: String = VOCABULARY_DATABASE,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val database =
        object : SQLiteOpenHelper(context, databaseName, null, VOCABULARY_DB_VERSION) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE words (id TEXT PRIMARY KEY, payload TEXT NOT NULL, updated_at INTEGER NOT NULL DEFAULT 0)")
                db.execSQL(CREATE_DELETED_WORDS)
            }

            override fun onUpgrade(
                db: SQLiteDatabase,
                oldVersion: Int,
                newVersion: Int,
            ) {
                if (oldVersion < 2) {
                    db.execSQL("ALTER TABLE words ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
                    db.execSQL(CREATE_DELETED_WORDS)
                }
            }
        }
    private val mutex = Mutex()
    private val _words = MutableStateFlow<List<SavedWord>>(emptyList())
    val words = _words.asStateFlow()
    private val _malformedRecords = MutableStateFlow(0)

    /** How many stored records could not be read and were skipped (kept in storage); the UI words the warning. */
    val malformedRecords = _malformedRecords.asStateFlow()

    internal fun close() = database.close()

    internal suspend fun cloudSnapshot(): Map<String, Pair<Long, SavedWord?>> =
        withContext(Dispatchers.IO) { mutex.withLock { library() } }

    private fun library(): Map<String, Pair<Long, SavedWord?>> {
        val times = readTimes("SELECT id, updated_at FROM words")
        val removed = readTimes("SELECT id, deleted_at FROM deleted_words")
        return removed.mapValues { it.value to null } +
            readAll().associate { it.id to (times.getValue(it.id) to it) }
    }

    /** Abort if a save or review happened while the server was responding. */
    internal suspend fun applyCloud(
        before: Map<String, Pair<Long, SavedWord?>>,
        updates: Map<String, Pair<Long, SavedWord?>>,
    ) = withContext(Dispatchers.IO) {
        mutex.withLock {
            check(before == library())
            val db = database.writableDatabase
            db.beginTransaction()
            try {
                updates.forEach { (id, entry) ->
                    val (time, word) = entry
                    if (word == null) {
                        db.delete("words", "id = ?", arrayOf(id))
                        db.execSQL("INSERT OR REPLACE INTO deleted_words VALUES (?, ?)", arrayOf<Any>(id, time))
                    } else {
                        check(word.id == id)
                        forgetDeletion(id)
                        db.execSQL(
                            "INSERT OR REPLACE INTO words (id, payload, updated_at) VALUES (?, ?, ?)",
                            arrayOf<Any>(id, encodeWord(word).toString(), time),
                        )
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            publish()
        }
    }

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
                                put("updated_at", now())
                            },
                        )
                    check(rowId != -1L) { "Could not save word" }
                    forgetDeletion(updated.id)
                } else {
                    val rows =
                        database.writableDatabase.update(
                            "words",
                            ContentValues().apply {
                                put("payload", encodeWord(updated).toString())
                                put("updated_at", now())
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
                            put("updated_at", now())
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
                    val changedAt = now()
                    readAll().filter(matches).forEach { old ->
                        val values =
                            ContentValues().apply {
                                put("payload", encodeWord(change(old)).toString())
                                put("updated_at", changedAt)
                            }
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
                val db = database.writableDatabase
                db.beginTransaction()
                try {
                    if (db.delete("words", "id = ?", arrayOf(id)) > 0) {
                        db.insertWithOnConflict(
                            "deleted_words",
                            null,
                            ContentValues().apply {
                                put("id", id)
                                put("deleted_at", now())
                            },
                            SQLiteDatabase.CONFLICT_REPLACE,
                        )
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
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
                val changedAt = now()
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
                                    put("updated_at", changedAt)
                                },
                            )
                            forgetDeletion(word.id)
                            changed++
                        } else if (replace) {
                            // A file without notes or a video title (an older backup, a TSV without those
                            // columns) never erases the ones already saved.
                            val kept =
                                word
                                    .copy(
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
                                        put("updated_at", changedAt)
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

    /** A word saved again after it was removed is no longer deleted. */
    private fun forgetDeletion(id: String) {
        database.writableDatabase.delete("deleted_words", "id = ?", arrayOf(id))
    }

    /** When each saved word last changed (ms; 0 = before change times were kept). For sync and its tests. */
    internal suspend fun changeTimes(): Map<String, Long> =
        withContext(Dispatchers.IO) {
            mutex.withLock { readTimes("SELECT id, updated_at FROM words") }
        }

    /** When each removed word was removed (ms). For sync and its tests. */
    internal suspend fun deletions(): Map<String, Long> =
        withContext(Dispatchers.IO) {
            mutex.withLock { readTimes("SELECT id, deleted_at FROM deleted_words") }
        }

    private fun readTimes(sql: String): Map<String, Long> =
        database.readableDatabase.rawQuery(sql, null).use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getLong(1)) }
        }

    companion object {
        @Volatile private var instance: VocabularyRepository? = null

        fun get(context: Context): VocabularyRepository =
            instance ?: synchronized(this) {
                instance ?: context.applicationContext
                    .let { VocabularyRepository(it, libraryDatabase(it, VOCABULARY_DATABASE)) }
                    .also { instance = it }
            }
    }
}

internal const val VOCABULARY_DATABASE = "vocabulary.db"

internal const val VOCABULARY_DB_VERSION = 2

private const val CREATE_DELETED_WORDS = "CREATE TABLE deleted_words (id TEXT PRIMARY KEY, deleted_at INTEGER NOT NULL)"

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
        w.baseForm?.let { put("baseForm", it) }
    }

private fun JSONObject.optFiniteDouble(name: String): Double? =
    if (!has(name) || isNull(name)) null else optDouble(name, Double.NaN).takeIf(Double::isFinite)

internal fun decodeWord(j: JSONObject): SavedWord {
    val word = j.getString("word")
    return SavedWord(
        id = j.getString("id"),
        word = word,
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
        baseForm = cleanBaseForm(j.optString("baseForm"), word),
    ).withThirdLine(j.optString("thirdSentence"), j.optString("thirdLanguage"))
}
