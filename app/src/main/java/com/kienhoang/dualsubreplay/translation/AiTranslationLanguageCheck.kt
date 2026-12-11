package com.kienhoang.dualsubreplay.translation

import java.lang.Character.UnicodeScript

/*
 * Owner report 2026-12-11 (Japanese auto-generated captions → Vietnamese): some AI "translations" came
 * back in Japanese, either a copy of the line ("[笑い]はい。", "あの、") or the messy speech-recognition
 * line cleaned up ("あの、普段そのあまり寝られないからはい。" → "普段そんなに寝られないから、はい。"). Short
 * copies slipped past the echo check (too short to count) and a rewrite is not a copy at all, so the
 * app showed them. A row is now checked by its script: still written in the source's script, where
 * the target language never uses it, means the model did not translate it.
 */

/**
 * The scripts a language to translate to is written in, besides Latin (names, brands and code are
 * kept as they are, in Latin, in every language), or null for a code the app does not list, which is
 * not checked. Latin-script languages need nothing more.
 */
internal fun targetLanguageScripts(targetCode: String): Set<UnicodeScript>? {
    val code = TranslationLanguages.targetCode(targetCode)
    if (TranslationLanguages.find(code) == null) return null
    return NON_LATIN_SCRIPTS[code].orEmpty()
}

private val NON_LATIN_SCRIPTS: Map<String, Set<UnicodeScript>> =
    buildMap {
        put("am", setOf(UnicodeScript.ETHIOPIC))
        listOf("ar", "fa", "ps", "ur", "sd", "ku").forEach { put(it, setOf(UnicodeScript.ARABIC)) }
        put("ug", setOf(UnicodeScript.ARABIC, UnicodeScript.CYRILLIC))
        put("pa", setOf(UnicodeScript.GURMUKHI, UnicodeScript.ARABIC))
        put("hy", setOf(UnicodeScript.ARMENIAN))
        listOf("as", "bn").forEach { put(it, setOf(UnicodeScript.BENGALI)) }
        listOf("be", "bg", "kk", "ky", "mk", "ru", "sr", "tg", "tt", "uk", "uz", "az").forEach {
            put(it, setOf(UnicodeScript.CYRILLIC))
        }
        put("mn", setOf(UnicodeScript.CYRILLIC, UnicodeScript.MONGOLIAN))
        put("my", setOf(UnicodeScript.MYANMAR))
        put("zh", setOf(UnicodeScript.HAN, UnicodeScript.BOPOMOFO))
        put(TRADITIONAL_CHINESE, setOf(UnicodeScript.HAN, UnicodeScript.BOPOMOFO))
        put("ja", setOf(UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA))
        put("ko", setOf(UnicodeScript.HANGUL, UnicodeScript.HAN))
        put("ka", setOf(UnicodeScript.GEORGIAN))
        put("el", setOf(UnicodeScript.GREEK))
        put("gu", setOf(UnicodeScript.GUJARATI))
        listOf("he", "yi").forEach { put(it, setOf(UnicodeScript.HEBREW)) }
        listOf("hi", "mr", "ne").forEach { put(it, setOf(UnicodeScript.DEVANAGARI)) }
        put("kn", setOf(UnicodeScript.KANNADA))
        put("km", setOf(UnicodeScript.KHMER))
        put("lo", setOf(UnicodeScript.LAO))
        put("ml", setOf(UnicodeScript.MALAYALAM))
        put("or", setOf(UnicodeScript.ORIYA))
        put("si", setOf(UnicodeScript.SINHALA))
        put("ta", setOf(UnicodeScript.TAMIL))
        put("te", setOf(UnicodeScript.TELUGU))
        put("th", setOf(UnicodeScript.THAI))
    }

/**
 * Whether [row] is still in the language of [source] rather than translated to [targetCode]: more than
 * half of its letters, and at least two, are in a script that [source] uses and the target language
 * never does. "Đúng vậy." and "Tôi luôn cảm thấy hạnh phúc." pass; "[笑い]はい。", "あの、" and a
 * Japanese rewrite of the line fail for Vietnamese. A kept name ("Anh 田中 nói") does not fail.
 */
internal fun isRowInSourceLanguage(
    row: String,
    source: String,
    targetCode: String,
): Boolean {
    val allowed = targetLanguageScripts(targetCode) ?: return false
    val sourceOnly = letterScripts(source) - UnicodeScript.LATIN - allowed
    if (sourceOnly.isEmpty()) return false
    var letters = 0
    var foreign = 0
    row.codePoints().forEach { codePoint ->
        if (!Character.isLetter(codePoint)) return@forEach
        letters++
        if (UnicodeScript.of(codePoint) in sourceOnly) foreign++
    }
    return foreign >= 2 && foreign * 2 > letters
}

/** Whether any row of [rows] (the AI's answer for [source]) is still in the source language. */
internal fun isAnswerInSourceLanguage(
    rows: List<String>,
    source: String,
    targetCode: String,
): Boolean = rows.any { isRowInSourceLanguage(it, source, targetCode) }

private fun letterScripts(text: String): Set<UnicodeScript> {
    val scripts = HashSet<UnicodeScript>()
    text.codePoints().forEach { if (Character.isLetter(it)) scripts += UnicodeScript.of(it) }
    return scripts
}
