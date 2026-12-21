package com.kienhoang.dualsubreplay.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

// Look up a tapped word on a dictionary website (jhonecard, Discussion #81, 2026-12-11; spec
// 2026-12-12-controller-guide-and-dictionary-links.md). A few well-known dictionaries come built in
// for each language, so it works without setup, and a learner can add their own for a language.

/** Where a dictionary's address takes the word. */
internal const val WORD_PLACEHOLDER = "{word}"

/** Settings key of the learner's own dictionaries (a JSON list, kept in backups only). */
internal const val OWN_DICTIONARIES_PREFERENCE = "own_dictionaries"

/** Settings key of built-in dictionaries the learner removed (JSON list of {language, name}, backups only). */
internal const val HIDDEN_DICTIONARIES_PREFERENCE = "hidden_dictionaries"

/** A dictionary website: [address] holds [WORD_PLACEHOLDER]; [language] is null for the built-in ones. */
internal data class Dictionary(
    val name: String,
    val address: String,
    val language: String? = null,
) {
    /** The learner added it rather than coming built in. */
    val own: Boolean get() = language != null
}

/** A built-in dictionary the learner removed for one [language], identified by its [name]. */
internal data class HiddenDictionary(
    val language: String,
    val name: String,
)

/** One that works for every language: English Wiktionary explains words of almost every language. */
private val WIKTIONARY = Dictionary("Wiktionary", "https://en.wiktionary.org/w/index.php?search=$WORD_PLACEHOLDER")

/** The built-in dictionaries for a language, by base language code, checked by hand 2026-12-12. */
private val BUILT_IN_DICTIONARIES: Map<String, List<Dictionary>> =
    mapOf(
        "en" to
            listOf(
                Dictionary("Cambridge", "https://dictionary.cambridge.org/search/direct/?datasetsearch=english&q=$WORD_PLACEHOLDER"),
            ),
        "ja" to listOf(Dictionary("Jisho", "https://jisho.org/search/$WORD_PLACEHOLDER")),
        "zh" to listOf(Dictionary("MDBG", "https://www.mdbg.net/chinese/dictionary?wdqb=$WORD_PLACEHOLDER")),
        "ko" to listOf(Dictionary("Naver", "https://en.dict.naver.com/#/search?query=$WORD_PLACEHOLDER")),
        "es" to listOf(Dictionary("SpanishDict", "https://www.spanishdict.com/translate/$WORD_PLACEHOLDER")),
        "fr" to listOf(Dictionary("WordReference", "https://www.wordreference.com/fren/$WORD_PLACEHOLDER")),
        "de" to listOf(Dictionary("DWDS", "https://www.dwds.de/wb/$WORD_PLACEHOLDER")),
        "it" to listOf(Dictionary("WordReference", "https://www.wordreference.com/iten/$WORD_PLACEHOLDER")),
        "pt" to listOf(Dictionary("Priberam", "https://dicionario.priberam.org/$WORD_PLACEHOLDER")),
        "ru" to listOf(Dictionary("OpenRussian", "https://en.openrussian.org/ru/$WORD_PLACEHOLDER")),
        "he" to listOf(Dictionary("Pealim", "https://www.pealim.com/search/?q=$WORD_PLACEHOLDER")),
    )

/** Old codes YouTube and Google still send for some languages. */
private val OLD_LANGUAGE_CODES = mapOf("iw" to "he", "in" to "id", "ji" to "yi", "jw" to "jv")

/** The language part of a code ("zh-Hans" → "zh", "iw" → "he"), or null for none. */
internal fun dictionaryLanguage(code: String?): String? {
    val base =
        code
            ?.substringBefore('-')
            ?.substringBefore('_')
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() && it.all(Char::isLetter) } ?: return null
    return OLD_LANGUAGE_CODES[base] ?: base
}

/** What the chooser lists for [language]: its non-hidden built-in dictionaries, Wiktionary, then the learner's own. */
internal fun dictionariesFor(
    language: String?,
    own: List<Dictionary>,
    hidden: Set<HiddenDictionary> = emptySet(),
): List<Dictionary> {
    val base = dictionaryLanguage(language)
    val builtIn =
        builtInDictionariesFor(base).filter { base == null || HiddenDictionary(base, it.name) !in hidden }
    return builtIn + own.filter { base != null && it.language == base }
}

/** Whether the learner has removed at least one built-in dictionary for [language]. */
internal fun hasHiddenBuiltIns(
    language: String?,
    hidden: Set<HiddenDictionary>,
): Boolean {
    val base = dictionaryLanguage(language) ?: return false
    return builtInDictionariesFor(base).any { HiddenDictionary(base, it.name) in hidden }
}

private fun builtInDictionariesFor(base: String?): List<Dictionary> = base?.let { BUILT_IN_DICTIONARIES[it] }.orEmpty() + WIKTIONARY

/** The page to open for [word], or null when [address] is not a web address with [WORD_PLACEHOLDER]. */
internal fun dictionaryPage(
    address: String,
    word: String,
): String? {
    if (!isDictionaryAddress(address) || word.isBlank()) return null
    // Spaces as %20, not +: some dictionaries put the word in the path, where + stays a plus.
    val encoded = URLEncoder.encode(word.trim(), "UTF-8").replace("+", "%20")
    return address.trim().replace(WORD_PLACEHOLDER, encoded)
}

/** Longest name and address a learner can save. */
internal const val MAX_DICTIONARY_NAME = 40
internal const val MAX_DICTIONARY_ADDRESS = 300

/** At most this many characters stored, so the list always fits in a backup (its text limit is 4,000). */
private const val MAX_STORED_DICTIONARIES = 3_900

/** Only http(s) pages with one place for the word: never intent:, javascript: or file: addresses. */
internal fun isDictionaryAddress(address: String): Boolean {
    val trimmed = address.trim()
    val scheme = trimmed.substringBefore("://", "").lowercase()
    val host =
        trimmed
            .substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
    return (scheme == "https" || scheme == "http") &&
        host.isNotBlank() &&
        WORD_PLACEHOLDER !in host &&
        trimmed.length <= MAX_DICTIONARY_ADDRESS &&
        trimmed.none(Char::isWhitespace) &&
        WORD_PLACEHOLDER in trimmed
}

/** The website's name as the chooser shows it under a dictionary ("www.pealim.com"). */
internal fun dictionarySite(address: String): String =
    address
        .trim()
        .substringAfter("://")
        .substringBefore('/')
        .substringBefore('?')

/** Why a new dictionary can't be saved, or null when it can. */
internal enum class NewDictionaryProblem { NO_NAME, NOT_AN_ADDRESS, NO_WORD_PLACE, WORD_NOT_FOUND, NO_ROOM }

/**
 * The address to save for a new dictionary: [address] as pasted, with [word] (the word the learner
 * searched on that site) swapped for [WORD_PLACEHOLDER] when the address has no {word} yet, and
 * letters outside ASCII written as %XX so the saved address is plain ASCII (jhonecard, Discussion #81,
 * 2026-12-21). Null when [word] is given but not found in the address.
 */
internal fun dictionaryAddressToSave(
    address: String,
    word: String = "",
): String? {
    val readable = readableDictionaryAddress(address.trim())
    val placed =
        when {
            WORD_PLACEHOLDER in readable || word.isBlank() -> readable
            else -> placeWordInAddress(readable, word) ?: return null
        }
    return asciiDictionaryAddress(placed)
}

internal fun newDictionaryProblem(
    name: String,
    address: String,
    language: String,
    own: List<Dictionary>,
    word: String = "",
): NewDictionaryProblem? {
    val trimmed = dictionaryAddressToSave(address, word)
    return when {
        name.isBlank() -> NewDictionaryProblem.NO_NAME
        trimmed == null ->
            if (isDictionaryAddress(asciiDictionaryAddress(address.trim()) + WORD_PLACEHOLDER)) {
                NewDictionaryProblem.WORD_NOT_FOUND
            } else {
                NewDictionaryProblem.NOT_AN_ADDRESS
            }
        WORD_PLACEHOLDER !in trimmed && isDictionaryAddress("$trimmed$WORD_PLACEHOLDER") -> NewDictionaryProblem.NO_WORD_PLACE
        !isDictionaryAddress(trimmed) -> NewDictionaryProblem.NOT_AN_ADDRESS
        encodeOwnDictionaries(own + Dictionary(name.trim(), trimmed, language)).length > MAX_STORED_DICTIONARIES ->
            NewDictionaryProblem.NO_ROOM
        else -> null
    }
}

/** Where the path starts: everything before it (scheme and host) is left as it is. */
private fun pathStart(address: String): Int {
    val afterScheme = address.indexOf("://").let { if (it < 0) 0 else it + 3 }
    val end = address.indexOfAny(charArrayOf('/', '?', '#'), afterScheme)
    return if (end < 0) address.length else end
}

private val PERCENT_RUN = Regex("(?:%[0-9A-Fa-f]{2})+")

/**
 * [address] with %XX codes for letters outside ASCII shown as the letters ("%E3%81%82" → "あ").
 * ASCII codes such as %20 or %2F stay as codes, and so does anything that would decode to a space,
 * an invisible character or broken UTF-8, so the address keeps its meaning.
 */
internal fun readableDictionaryAddress(address: String): String {
    val start = pathStart(address)
    val path =
        PERCENT_RUN.replace(address.substring(start)) { run ->
            val codes = run.value.chunked(3)
            val out = StringBuilder()
            var index = 0
            while (index < codes.size) {
                if (codes[index].substring(1).toInt(16) < 0x80) {
                    out.append(codes[index++])
                    continue
                }
                val first = index
                while (index < codes.size && codes[index].substring(1).toInt(16) >= 0x80) index++
                val group = codes.subList(first, index)
                out.append(decodeUtf8(group) ?: group.joinToString(""))
            }
            out.toString()
        }
    return address.substring(0, start) + path
}

/** The text of percent [codes] when they are whole UTF-8 letters with nothing invisible, else null. */
private fun decodeUtf8(codes: List<String>): String? {
    val bytes = ByteArray(codes.size) { codes[it].substring(1).toInt(16).toByte() }
    val text =
        try {
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            return null
        }
    val hidden =
        text.any {
            it.isWhitespace() ||
                Character.isSpaceChar(it) ||
                it.isISOControl() ||
                Character.getType(it) == Character.FORMAT.toInt()
        }
    return text.takeUnless { hidden }
}

/** [address] with every letter outside ASCII after the host written as uppercase UTF-8 %XX codes. */
internal fun asciiDictionaryAddress(address: String): String {
    val start = pathStart(address)
    val path = address.substring(start)
    val encoded = StringBuilder()
    var index = 0
    while (index < path.length) {
        val codePoint = path.codePointAt(index)
        val length = Character.charCount(codePoint)
        if (codePoint < 0x80) {
            encoded.append(path[index])
        } else {
            String(Character.toChars(codePoint)).toByteArray(Charsets.UTF_8).forEach { byte ->
                encoded.append('%').append("%02X".format(byte.toInt() and 0xFF))
            }
        }
        index += length
    }
    return address.substring(0, start) + encoded
}

/**
 * [address] with [word] swapped for [WORD_PLACEHOLDER] wherever it fills a whole part of the path
 * or query ("…/search?q=word", "…/translate/word"), its spaces written as +, %20 or a space; null
 * when it isn't there. Case is ignored; the host is never changed.
 */
internal fun placeWordInAddress(
    address: String,
    word: String,
): String? {
    val trimmed = word.trim()
    if (trimmed.isEmpty()) return null
    val start = pathStart(address)
    var path = address.substring(start)
    var found = false
    listOf(trimmed, trimmed.replace(" ", "+"), trimmed.replace(" ", "%20")).distinct().forEach { form ->
        val pattern = Regex("(?<=[/?=&#])" + Regex.escape(form) + "(?=\$|[/?&#.])", RegexOption.IGNORE_CASE)
        if (pattern.containsMatchIn(path)) {
            found = true
            path = pattern.replace(path, Regex.escapeReplacement(WORD_PLACEHOLDER))
        }
    }
    return if (found) address.substring(0, start) + path else null
}

/** The learner's own dictionaries from [stored]; anything broken or unsafe in it is left out. */
internal fun parseOwnDictionaries(stored: String?): List<Dictionary> {
    if (stored.isNullOrBlank()) return emptyList()
    val list =
        try {
            JSONArray(stored)
        } catch (_: JSONException) {
            return emptyList()
        }
    return (0 until list.length()).mapNotNull { index ->
        val item = list.optJSONObject(index) ?: return@mapNotNull null
        val name = item.optString("name").trim().take(MAX_DICTIONARY_NAME)
        val address = item.optString("address").trim()
        val language = dictionaryLanguage(item.optString("language"))
        if (name.isEmpty() || language == null || !isDictionaryAddress(address)) null else Dictionary(name, address, language)
    }
}

internal fun encodeOwnDictionaries(own: List<Dictionary>): String =
    JSONArray()
        .apply {
            own.forEach { dictionary ->
                put(
                    JSONObject()
                        .put("name", dictionary.name.trim().take(MAX_DICTIONARY_NAME))
                        .put("address", dictionary.address.trim())
                        .put("language", dictionary.language),
                )
            }
        }.toString()

/** The built-in dictionaries the learner hid from [stored]; anything broken in it is left out. */
internal fun parseHiddenDictionaries(stored: String?): Set<HiddenDictionary> {
    if (stored.isNullOrBlank()) return emptySet()
    val list =
        try {
            JSONArray(stored)
        } catch (_: JSONException) {
            return emptySet()
        }
    return (0 until list.length())
        .mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val language = dictionaryLanguage(item.optString("language"))
            val name = item.optString("name").trim().take(MAX_DICTIONARY_NAME)
            if (language == null || name.isEmpty()) null else HiddenDictionary(language, name)
        }.toCollection(LinkedHashSet())
}

internal fun encodeHiddenDictionaries(hidden: Set<HiddenDictionary>): String =
    JSONArray()
        .apply {
            hidden
                .sortedWith(compareBy<HiddenDictionary> { it.language }.thenBy { it.name })
                .forEach { entry ->
                    put(
                        JSONObject()
                            .put("language", entry.language)
                            .put("name", entry.name.trim().take(MAX_DICTIONARY_NAME)),
                    )
                }
        }.toString()
