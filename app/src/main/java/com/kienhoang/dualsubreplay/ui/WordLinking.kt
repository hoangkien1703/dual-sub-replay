package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordLinkStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

/** Rows whose words go in one word-translation request: about one request per six lines played. */
internal const val WORD_LINK_ROWS = 6

/** At most this many words in one request; a long row keeps its first ones. */
private const val MAX_WORD_LINK_WORDS = 60

/** How many translation lines already sent are remembered, so they are not sent again. */
private const val SENT_LINES = 1_000

/** The words of [tokens] worth matching in the translation: colored words with a letter, each once. */
internal fun wordLinkWords(tokens: List<AnalyzedToken>): List<String> =
    tokens
        .filter { it.partOfSpeech != PartOfSpeech.OTHER && it.partOfSpeech != PartOfSpeech.UNALIGNED }
        .map { it.text.trim() }
        .filter { word -> word.any(Char::isLetter) }
        .distinctBy { it.lowercase(Locale.ROOT) }

/**
 * Whether the translation line of [segment] gets its word colors from links: the original line has
 * parts of speech and the translation's language has no tagger of its own.
 */
internal fun needsWordLinks(
    segment: SubtitleSegment,
    originalTokens: List<AnalyzedToken>,
    targetLanguage: String,
): Boolean {
    if (segment.sentenceReference) return false
    val translation = segment.translatedText?.trim().orEmpty()
    return translation.isNotEmpty() &&
        !LanguageAwareTokenizer.hasWordTagger(translation, targetLanguage) &&
        originalTokens.any { it.partOfSpeech != PartOfSpeech.OTHER && it.partOfSpeech != PartOfSpeech.UNALIGNED }
}

/**
 * Finds the translation line's words for each original word (spec 2026-12-07-better-word-colors):
 * the original words of the next [WORD_LINK_ROWS] rows are translated one by one in a single request,
 * through the translator the learner picked and its caches, and each row's translation keeps the
 * results in [WordLinkStore]. A failed request leaves the rows plain and lets a later line ask again.
 *
 * [tokens] splits a row's original line; [translateWords] returns one translation per word (null
 * for a word it left blank), or null when it could not translate at all. Main thread only.
 */
internal class WordLinkPreparer(
    private val scope: CoroutineScope,
    private val tokens: (text: String, language: String) -> List<AnalyzedToken>,
    private val translateWords: suspend (source: String, target: String, words: List<String>) -> List<String?>?,
) {
    private val sent =
        object : LinkedHashMap<String, Unit>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > SENT_LINES
        }

    /** Asks for the rows from [index] on, unless the row at [index] was asked about already. */
    fun prepare(
        segments: List<SubtitleSegment>,
        index: Int,
        source: String,
        target: String,
    ) {
        val first = segments.getOrNull(index)?.translatedText?.trim() ?: return
        if (first in sent || WordLinkStore.has(first)) return
        val rows =
            segments
                .drop(index)
                .take(WORD_LINK_ROWS)
                .mapNotNull { row -> tokens(row.originalText, source).takeIf { needsWordLinks(row, it, target) }?.let { row to it } }
                .filter { (row, _) -> row.translatedText!!.trim().let { it !in sent && !WordLinkStore.has(it) } }
        if (rows.isEmpty()) return
        val translations = rows.map { (row, _) -> row.translatedText!!.trim() }
        val words =
            rows
                .flatMap { (_, rowTokens) ->
                    wordLinkWords(rowTokens)
                }.distinctBy { it.lowercase(Locale.ROOT) }
                .take(MAX_WORD_LINK_WORDS)
        if (words.isEmpty()) return
        translations.forEach { sent[it] = Unit }
        scope.launch {
            val found = translateWords(source, target, words)
            if (found == null) {
                translations.forEach(sent::remove)
                return@launch
            }
            val byWord =
                words
                    .zip(found)
                    .mapNotNull { (word, meaning) ->
                        meaning?.trim()?.takeIf(String::isNotEmpty)?.let { word to it }
                    }.toMap()
            WordLinkStore.add(translations, byWord)
        }
    }
}

/**
 * The translation lines a line-meanings request is about, by the sentence's translation: a sentence
 * split over rows shows its translation in parts, and each part keeps the AI's links. Main thread only.
 */
internal class SentenceRowTranslations {
    private val rows =
        object : LinkedHashMap<String, List<String>>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) = size > SENT_LINES
        }

    fun remember(
        sentenceTranslation: String,
        rowTranslations: List<String>,
    ) {
        rows[sentenceTranslation.trim()] = rowTranslations.map(String::trim).filter(String::isNotEmpty)
    }

    /**
     * Keeps one AI answer as a link: [key] is a [contextMeaningKey] (word language, meaning language,
     * word, sentence, translation), [meaning] the words of the translation the AI gave for the word.
     */
    fun linkMeaning(
        key: String,
        meaning: String,
    ) {
        val parts = key.split('\u0000')
        val word = parts.getOrNull(2)?.trim().orEmpty()
        val translation = parts.getOrNull(4)?.trim().orEmpty()
        if (word.isEmpty() || translation.isEmpty() || meaning.isBlank()) return
        WordLinkStore.add(rows[translation] ?: listOf(translation), mapOf(word to meaning.trim()), fromAi = true)
    }
}
