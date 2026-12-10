package com.kienhoang.dualsubreplay.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** A stored count above this is a broken file, not a real count. */
private const val MAX_LOOKUP_COUNT = 99_999

/** A `<language>.tsv` file's text: one `word<TAB>count` per line. */
internal fun parseLookupCounts(text: String): Map<String, Int> =
    text
        .lineSequence()
        .mapNotNull { line ->
            val key = knownWordKey(line.substringBefore('\t')) ?: return@mapNotNull null
            val count = line.substringAfter('\t', "").toIntOrNull()?.takeIf { it in 1..MAX_LOOKUP_COUNT } ?: return@mapNotNull null
            key to count
        }.toMap()

internal fun lookupCountsText(counts: Map<String, Int>): String =
    counts.entries
        .sortedBy { it.key }
        .joinToString("\n") { "${it.key}\t${it.value}" }

/** [counts] after one more look at [key]'s meaning. */
internal fun countedLookup(
    counts: Map<String, Int>,
    key: String,
): Map<String, Int> = counts + (key to ((counts[key] ?: 0) + 1).coerceAtMost(MAX_LOOKUP_COUNT))

/**
 * Word learning → Mark looked-up words (Discussion #81, lion737, owner pick 2026-12-10): how many
 * times each word's meaning was looked up in the tap bar, one file per language in
 * `files/looked-up-words/<language>.tsv`. Kept apart from the known words, so Clear known words
 * keeps these counts, and Reset all settings keeps them like saved words.
 */
internal class LookedUpWordsRepository internal constructor(
    private val directory: File,
) {
    private val lists = ConcurrentHashMap<String, MutableStateFlow<Map<String, Int>>>()
    private val loaded = ConcurrentHashMap.newKeySet<String>()
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** How many times each word of [language] (a [knownWordLanguage] code) was looked up; empty until read. */
    fun counts(language: String): StateFlow<Map<String, Int>> {
        lists[language]?.let { return it.asStateFlow() }
        val created = MutableStateFlow<Map<String, Int>>(emptyMap())
        val flow = lists.putIfAbsent(language, created) ?: created
        if (flow === created) scope.launch { mutex.withLock { list(language) } }
        return flow.asStateFlow()
    }

    /** Counts one more look at [word]'s meaning and writes the list at once (a tap, so rare). */
    suspend fun count(
        language: String,
        word: String,
    ) = withContext(Dispatchers.IO) {
        val key = knownWordKey(word) ?: return@withContext
        if (knownWordLanguage(language) != language) return@withContext
        mutex.withLock {
            val flow = list(language)
            val updated = countedLookup(flow.value, key)
            write(language, updated)
            flow.value = updated
        }
    }

    private fun file(language: String) = File(directory, "$language.tsv")

    /** [language]'s counts, read from its file the first time (callers hold [mutex]). */
    private fun list(language: String): MutableStateFlow<Map<String, Int>> {
        val flow = lists.getOrPut(language) { MutableStateFlow(emptyMap()) }
        if (loaded.add(language)) {
            val stored = runCatching { file(language).takeIf(File::isFile)?.readText(Charsets.UTF_8) }.getOrNull()
            flow.value = parseLookupCounts(stored.orEmpty()) + flow.value
        }
        return flow
    }

    private fun write(
        language: String,
        counts: Map<String, Int>,
    ) {
        directory.mkdirs()
        val target = file(language)
        val temporary = File(directory, "${target.name}.tmp")
        temporary.writeText(lookupCountsText(counts), Charsets.UTF_8)
        if (!temporary.renameTo(target)) {
            target.delete()
            temporary.renameTo(target)
        }
    }

    companion object {
        @Volatile private var instance: LookedUpWordsRepository? = null

        fun get(context: Context): LookedUpWordsRepository =
            instance ?: synchronized(this) {
                instance ?: LookedUpWordsRepository(File(context.applicationContext.filesDir, "looked-up-words")).also { instance = it }
            }
    }
}
