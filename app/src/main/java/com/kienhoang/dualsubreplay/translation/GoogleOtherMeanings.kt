package com.kienhoang.dualsubreplay.translation

import org.json.JSONArray
import org.json.JSONException

/*
 * Google's other meanings of one word, as its own app lists them under the translation (lion737, #81,
 * 2026-12-28, docs/specs/2026-12-28-other-meanings-in-word-popup.md). GoogleWebTranslator sends the request.
 */

/** Dictionary words Google scores lower are often odd; many languages have no scores at all. */
private const val MIN_DICTIONARY_SCORE = 0.015

/** Where Google's reply holds the dictionary (`dt=bd`) and the alternative translations (`dt=at`). */
private const val DICTIONARY_INDEX = 1
private const val ALTERNATIVES_INDEX = 5
private const val ALTERNATIVE_TERMS_INDEX = 2
private const val DICTIONARY_TERMS_INDEX = 2
private const val DICTIONARY_SCORE_INDEX = 3

/**
 * The meanings in [body], best first: the alternative translations, then the dictionary words Google
 * scores well. The word's usual translation is among them; empty when the reply holds none.
 */
internal fun parseGoogleOtherMeanings(body: String): List<String> {
    val root =
        try {
            JSONArray(body.trimStart())
        } catch (_: JSONException) {
            return emptyList()
        }
    return root.meanings()
}

private val dictionaryWord = Regex("""[\p{L}\p{M}]+""")

internal fun isDictionaryWord(text: String): Boolean = dictionaryWord.matches(text)

internal data class GoogleWordResult(
    val main: String,
    val meanings: List<String>,
)

internal fun parseGoogleWord(
    body: String,
    word: String,
): GoogleWordResult? {
    val root = googleReplyArray(body)
    val primary = root.translationText() ?: return null
    val alternatives = root.alternatives()
    val main = root.strongDictionaryMatch(word)?.takeIf { it in alternatives } ?: primary
    return GoogleWordResult(main, root.meanings(alternatives))
}

/** Be stricter than the optional list. Require a single sense for this exact form and a strong score. */
private fun JSONArray.strongDictionaryMatch(word: String): String? {
    val group = arrays(DICTIONARY_INDEX).singleOrNull() ?: return null
    if (group.opt(3) != word) return null
    val entry = group.arrays(DICTIONARY_TERMS_INDEX).singleOrNull() ?: return null
    return entry.term().takeIf { it.isNotBlank() && entry.optDouble(DICTIONARY_SCORE_INDEX, 0.0) in 0.5..1.0 }
}

private fun JSONArray.alternatives(): List<String> =
    arrays(ALTERNATIVES_INDEX).flatMap { it.arrays(ALTERNATIVE_TERMS_INDEX) }.map { it.term() }

private fun JSONArray.meanings(alternatives: List<String> = alternatives()): List<String> {
    val dictionary =
        arrays(DICTIONARY_INDEX)
            .flatMap { it.arrays(DICTIONARY_TERMS_INDEX) }
            .map { it.term() to it.optDouble(DICTIONARY_SCORE_INDEX, 0.0) }
            .filter { (_, score) -> score >= MIN_DICTIONARY_SCORE }
            .sortedByDescending { (_, score) -> score }
            .map { (term, _) -> term }
    return (alternatives + dictionary).map(String::trim).filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
}

/** The meaning an entry starts with; `optString` would read a JSON null as the word "null" on Android. */
private fun JSONArray.term(): String = opt(0) as? String ?: ""

/** The arrays inside the array at [index]; none when it holds something else. */
private fun JSONArray.arrays(index: Int): List<JSONArray> {
    val inner = optJSONArray(index) ?: return emptyList()
    return (0 until inner.length()).mapNotNull(inner::optJSONArray)
}
