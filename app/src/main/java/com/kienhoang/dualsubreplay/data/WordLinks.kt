package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * Which words of a translation line carry each original word's meaning (spec
 * 2026-12-07-better-word-colors): the original words translated one by one, or the AI's answer
 * while Match words with AI is on. The translation line's word colors come from these.
 */
class WordLinks(
    private val byWord: Map<String, List<String>>,
) {
    /** The phrases linked to [originalWord], the AI's first. */
    fun phrasesFor(originalWord: String): List<String> = byWord[wordKey(originalWord)].orEmpty()

    /** [phrases] added after this one's own, for each original word. */
    internal fun plus(
        phrases: Map<String, String>,
        first: Boolean,
    ): WordLinks {
        val merged = LinkedHashMap(byWord)
        phrases.forEach { (word, phrase) ->
            val key = wordKey(word)
            val known = merged[key].orEmpty()
            if (known.any { it.equals(phrase, ignoreCase = true) }) return@forEach
            merged[key] = if (first) listOf(phrase) + known else known + phrase
        }
        return WordLinks(merged)
    }

    internal val size: Int get() = byWord.size
}

private fun wordKey(word: String): String =
    java.text.Normalizer
        .normalize(word.trim(), java.text.Normalizer.Form.NFC)
        .lowercase(Locale.ROOT)

/** How many translation lines' links are kept; a long transcript window holds a few hundred rows. */
private const val LINKED_LINES = 600

/**
 * The [WordLinks] of recent translation lines, by the line's text. [revision] grows with every change,
 * so the subtitle rows color their words again (see `tokenizerRevision`).
 */
object WordLinkStore {
    private val lines =
        object : LinkedHashMap<String, WordLinks>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, WordLinks>?): Boolean = size > LINKED_LINES
        }

    private val changes = MutableStateFlow(0)
    val revision: StateFlow<Int> = changes.asStateFlow()

    /** The links of [translation], or null while none were found for it. */
    fun links(translation: String): WordLinks? = synchronized(lines) { lines[translation.trim()] }

    /**
     * Adds [phrases] (original word → the words of the translation that render it) to each line of
     * [translations]. [fromAi] links go ahead of the word-by-word translations. An empty map still
     * marks the lines as looked up, so their unmatched words turn gray.
     */
    fun add(
        translations: Collection<String>,
        phrases: Map<String, String>,
        fromAi: Boolean = false,
    ) {
        if (translations.isEmpty()) return
        synchronized(lines) {
            translations.map(String::trim).filter(String::isNotEmpty).forEach { line ->
                lines[line] = (lines[line] ?: WordLinks(emptyMap())).plus(phrases, first = fromAi)
            }
        }
        changes.update { it + 1 }
        TokenizerRevisions.notifyChanged()
    }

    /** Whether [translation] was looked up already. */
    fun has(translation: String): Boolean = links(translation) != null

    /** Forgets every line; for tests. */
    internal fun clear() {
        synchronized(lines) { lines.clear() }
        changes.update { it + 1 }
        TokenizerRevisions.notifyChanged()
    }
}
