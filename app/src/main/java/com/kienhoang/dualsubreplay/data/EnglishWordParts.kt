package com.kienhoang.dualsubreplay.data

import java.io.InputStream
import java.util.Locale

/**
 * The prefixes, suffixes and roots of a common English word, shown on the word card offline
 * (25kiuo's request, Kien's task 2026-12-21; spec docs/specs/2026-12-21-word-parts-on-word-card.md).
 * The parts and their meanings are the project's own list `en-affixes.txt`; which words split into
 * which parts is `en-word-parts.txt`, made from that list by `tools/english/build_english_word_parts.py`.
 * A word the table lacks shows no parts.
 */
internal object EnglishWordParts {
    private val table =
        BackgroundLoaded("english-word-parts") {
            val affixes = LearnerData.open("en-affixes.txt").use(::readEnglishAffixes)
            LearnerData.open("en-word-parts.txt").use { readEnglishWordParts(it, affixes) }
        }

    /** Changes once the table has loaded, so a card shown before then can look again. */
    val revision get() = table.revision

    fun index() = table.get()

    fun awaitReady(timeoutMs: Long = 60_000): Boolean = table.awaitReady(timeoutMs)

    /** The parts of [word] (else of its dictionary form [baseForm]), or null when unknown or still loading. */
    fun of(
        word: String,
        baseForm: String? = null,
    ): List<WordPart>? = table.get()?.let { englishWordParts(it, word, baseForm) }
}

internal enum class WordPartKind { PREFIX, SUFFIX, ROOT, WORD }

/** One line of `en-affixes.txt`: a prefix, suffix or root with its meaning in English and Vietnamese. */
internal data class EnglishAffix(
    val kind: WordPartKind,
    val id: String,
    val forms: List<String>,
    val meaningEnglish: String,
    val meaningVietnamese: String,
    val example: String,
)

/**
 * One part of a word as the card shows it: [text] is spelled as in the word ("im" in "impossible",
 * "ation" in "education"), [affix] is null for a base word.
 */
internal data class WordPart(
    val kind: WordPartKind,
    val text: String,
    val affix: EnglishAffix? = null,
) {
    /** "un-", "-ness", "spect" or "happy". */
    val label: String
        get() =
            when (kind) {
                WordPartKind.PREFIX -> "$text-"
                WordPartKind.SUFFIX -> "-$text"
                WordPartKind.ROOT, WordPartKind.WORD -> text
            }

    /** The meaning in [language] ("vi" for Vietnamese, else English); null for a base word. */
    fun meaning(language: String): String? = affix?.let { if (language == "vi") it.meaningVietnamese else it.meaningEnglish }
}

/** The loaded tables: every part by its key ("p:un.not") and every listed word with its parts. */
internal class EnglishWordPartsTable(
    val affixes: Map<String, EnglishAffix>,
    val words: Map<String, List<WordPart>>,
) {
    // Build once on the loader thread. Alternate spellings share an id, distinct senses do not.
    private val families =
        buildMap<EnglishAffix, MutableList<String>> {
            for ((word, parts) in words.toSortedMap()) {
                for (affix in parts.mapNotNull { it.affix }.distinct()) {
                    // These refer to a share, not the Latin root for carrying.
                    if (affix.id == "port" && word in setOf("portion", "proportion")) continue
                    getOrPut(affix) { mutableListOf() }.add(word)
                }
            }
        }

    fun family(affix: EnglishAffix): List<String> = (listOf(affix.example) + families[affix].orEmpty()).distinct()
}

/** Reads `en-affixes.txt`: "kind id forms pos use meaning_en meaning_vi example" tab-separated lines, "#" comments. */
internal fun readEnglishAffixes(input: InputStream): Map<String, EnglishAffix> {
    val affixes = HashMap<String, EnglishAffix>()
    input.bufferedReader(Charsets.UTF_8).forEachLine { line ->
        if (line.isEmpty() || line.startsWith("#")) return@forEachLine
        val fields = line.split('\t')
        if (fields.size != AFFIX_FIELDS) return@forEachLine
        val kind =
            when (fields[0]) {
                "prefix" -> WordPartKind.PREFIX
                "suffix" -> WordPartKind.SUFFIX
                "root" -> WordPartKind.ROOT
                else -> return@forEachLine
            }
        val affix = EnglishAffix(kind, fields[1], fields[2].split(','), fields[5], fields[6], fields[7])
        affixes[affixKey(kind, affix.id)] = affix
    }
    return affixes
}

/** Reads `en-word-parts.txt` ("word<TAB>p:id[:spelling] w:word s:id[:spelling] r:id:spelling"); lines naming an unknown part are skipped. */
internal fun readEnglishWordParts(
    input: InputStream,
    affixes: Map<String, EnglishAffix>,
): EnglishWordPartsTable {
    val words = HashMap<String, List<WordPart>>(INITIAL_CAPACITY)
    input.bufferedReader(Charsets.UTF_8).forEachLine { line ->
        if (line.isEmpty() || line.startsWith("#")) return@forEachLine
        val tab = line.indexOf('\t')
        if (tab <= 0) return@forEachLine
        val parts = line.substring(tab + 1).split(' ').map { parseWordPart(it, affixes) ?: return@forEachLine }
        if (parts.size >= 2) words[line.substring(0, tab)] = parts
    }
    return EnglishWordPartsTable(affixes, words)
}

private fun parseWordPart(
    text: String,
    affixes: Map<String, EnglishAffix>,
): WordPart? {
    val fields = text.split(':')
    if (fields.size < 2 || fields.any { it.isEmpty() }) return null
    val kind =
        when (fields[0]) {
            "p" -> WordPartKind.PREFIX
            "s" -> WordPartKind.SUFFIX
            "r" -> WordPartKind.ROOT
            "w" -> return WordPart(WordPartKind.WORD, fields[1]).takeIf { fields.size == 2 }
            else -> return null
        }
    val affix = affixes[affixKey(kind, fields[1])] ?: return null
    return WordPart(kind, fields.getOrNull(2) ?: affix.forms.first(), affix)
}

private fun affixKey(
    kind: WordPartKind,
    id: String,
): String = "${kind.name}:$id"

/** [word]'s parts from [table], else its dictionary form's; null when neither is listed. */
internal fun englishWordParts(
    table: EnglishWordPartsTable,
    word: String,
    baseForm: String? = null,
): List<WordPart>? =
    listOfNotNull(word, baseForm)
        .map { it.trim().lowercase(Locale.ROOT) }
        .firstNotNullOfOrNull { table.words[it] }

private const val AFFIX_FIELDS = 8
private const val INITIAL_CAPACITY = 8_192
