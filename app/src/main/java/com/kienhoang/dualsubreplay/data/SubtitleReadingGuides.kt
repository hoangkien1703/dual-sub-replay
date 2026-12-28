package com.kienhoang.dualsubreplay.data

/** A ruby reading guide drawn above [startIndex] until [endIndex] of a subtitle line. */
internal data class RubyGuide(
    val startIndex: Int,
    val endIndex: Int,
    val reading: String,
)

/**
 * Extracts inline Furigana (Japanese kanji-only okurigana alignment via Kuromoji) and tone-marked
 * Pinyin (Chinese via bundled HanLP data) for original subtitle lines. Bounded cache is freed in
 * the background via [BackgroundMemory].
 */
internal object SubtitleReadingGuides : Releasable {
    private const val MAX_CACHE_ENTRIES = 256
    private val cacheLock = Any()
    private val cache =
        object : LinkedHashMap<CacheKey, List<RubyGuide>>(MAX_CACHE_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, List<RubyGuide>>?): Boolean = size > MAX_CACHE_ENTRIES
        }

    init {
        BackgroundMemory.register(this)
    }

    override fun releaseMemory() {
        synchronized(cacheLock) { cache.clear() }
    }

    /** Reading guides for [text] in [languageCode], or empty when unsupported or while loading. */
    fun guides(
        text: String,
        languageCode: String?,
    ): List<RubyGuide> {
        if (text.isBlank()) return emptyList()
        val lang = normalizeLanguage(text, languageCode) ?: return emptyList()
        val revision =
            if (lang == LANG_JAPANESE) JapaneseMorphology.revision.value else ChineseMorphology.revision.value
        val key = CacheKey(lang, revision, text)
        synchronized(cacheLock) { cache[key] }?.let { return it }

        val computed =
            when (lang) {
                LANG_JAPANESE -> {
                    val morphemes = JapaneseMorphology.morphemes(text) ?: return emptyList()
                    japaneseRubyGuides(withContextReadings(morphemes))
                }
                LANG_CHINESE -> {
                    val tokens = ChineseMorphology.analyze(text) ?: return emptyList()
                    chineseRubyGuides(text, tokens)
                }
                else -> emptyList()
            }
        synchronized(cacheLock) { cache[key] = computed }
        return computed
    }

    private fun normalizeLanguage(
        text: String,
        languageCode: String?,
    ): String? {
        val base = languageCode?.substringBefore('-')?.substringBefore('_')?.lowercase()
        return when {
            base == LANG_JAPANESE -> LANG_JAPANESE
            base == LANG_CHINESE -> LANG_CHINESE
            base != null && base != "auto" -> null
            LanguageAwareTokenizer.isJapanese(text, null) -> LANG_JAPANESE
            text.any(::isHanChar) -> LANG_CHINESE
            else -> null
        }
    }

    private data class CacheKey(
        val language: String,
        val revision: Int,
        val text: String,
    )
}

/** Builds kanji-aligned Furigana guides from Kuromoji [morphemes]. */
internal fun japaneseRubyGuides(morphemes: List<Morpheme>): List<RubyGuide> {
    val result = mutableListOf<RubyGuide>()
    for (morpheme in morphemes) {
        val surface = morpheme.surface
        if (surface.isBlank() || !surface.any(::isRubyKanji)) continue
        val rawReading = morpheme.reading.takeIf { it != "*" && it.isNotBlank() } ?: continue
        val reading = katakanaToHiragana(rawReading)
        if (reading == surface) continue
        result += alignJapaneseRuby(surface, reading, morpheme.start)
    }
    return result
}

/**
 * Aligns a single Japanese morpheme [surface] with its hiragana [reading] so okurigana stays clean:
 * `行った` / `いった` -> `[行|い]った`, `食べ物` / `たべもの` -> `[食|た]べ[物|もの]`, `お茶` / `おちゃ` -> `お[茶|ちゃ]`.
 */
internal fun alignJapaneseRuby(
    surface: String,
    reading: String,
    baseOffset: Int,
): List<RubyGuide> {
    val normSurface = katakanaToHiragana(surface)
    var prefixLen = 0
    while (prefixLen < surface.length && prefixLen < reading.length &&
        !isRubyKanji(surface[prefixLen]) && normSurface[prefixLen] == reading[prefixLen]
    ) {
        prefixLen++
    }
    var suffixLen = 0
    while (suffixLen < surface.length - prefixLen && suffixLen < reading.length - prefixLen &&
        !isRubyKanji(surface[surface.lastIndex - suffixLen]) &&
        normSurface[normSurface.lastIndex - suffixLen] == reading[reading.lastIndex - suffixLen]
    ) {
        suffixLen++
    }
    val coreStart = prefixLen
    val coreEnd = surface.length - suffixLen
    val readingCore = reading.substring(prefixLen, reading.length - suffixLen)
    if (coreStart >= coreEnd || readingCore.isEmpty()) return emptyList()
    val coreSurface = surface.substring(coreStart, coreEnd)
    val coreNorm = normSurface.substring(coreStart, coreEnd)
    return splitInteriorOkurigana(coreSurface, coreNorm, readingCore, baseOffset + coreStart)
        ?: listOf(RubyGuide(baseOffset + coreStart, baseOffset + coreEnd, readingCore))
}

/** Splits mixed kanji-kana-kanji cores (`食べ物` -> `[食|た]べ[物|もの]`) when kana anchors match cleanly. */
private fun splitInteriorOkurigana(
    surface: String,
    normSurface: String,
    reading: String,
    baseOffset: Int,
): List<RubyGuide>? {
    val runs = mutableListOf<SurfaceRun>()
    var i = 0
    while (i < surface.length) {
        val kanji = isRubyKanji(surface[i])
        var j = i + 1
        while (j < surface.length && isRubyKanji(surface[j]) == kanji) j++
        runs += SurfaceRun(i, j, kanji, normSurface.substring(i, j))
        i = j
    }
    if (runs.size <= 1) return null
    val guides = mutableListOf<RubyGuide>()
    var readCursor = 0
    var runIndex = 0
    while (runIndex < runs.size) {
        val run = runs[runIndex]
        if (!run.kanji) {
            if (!reading.startsWith(run.normalized, readCursor)) return null
            readCursor += run.normalized.length
            runIndex++
            continue
        }
        val nextKana = runs.getOrNull(runIndex + 1)?.takeIf { !it.kanji }
        if (nextKana == null) {
            val tail = reading.substring(readCursor)
            if (tail.isEmpty()) return null
            guides += RubyGuide(baseOffset + run.start, baseOffset + run.end, tail)
            readCursor = reading.length
            runIndex++
        } else {
            // Preceding kanji needs at least 1 reading character before the kana anchor.
            val anchor = reading.indexOf(nextKana.normalized, readCursor + 1)
            if (anchor < 0) return null
            guides += RubyGuide(baseOffset + run.start, baseOffset + run.end, reading.substring(readCursor, anchor))
            readCursor = anchor + nextKana.normalized.length
            runIndex += 2
        }
    }
    return guides.takeIf { it.isNotEmpty() && readCursor == reading.length }
}

private data class SurfaceRun(
    val start: Int,
    val end: Int,
    val kanji: Boolean,
    val normalized: String,
)

/** Builds per-character (when aligned) or per-word tone-marked Pinyin guides from Chinese [tokens]. */
internal fun chineseRubyGuides(
    text: String,
    tokens: List<AnalyzedToken>,
): List<RubyGuide> {
    val result = mutableListOf<RubyGuide>()
    for (token in tokens) {
        val reading = token.reading?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        if (token.startIndex < 0 || token.endIndex > text.length || token.startIndex >= token.endIndex) continue
        val hanOffsets = (token.startIndex until token.endIndex).filter { isHanChar(text[it]) }
        if (hanOffsets.isEmpty()) continue
        val syllables = reading.split(PINYIN_SPACE).filter { it.isNotEmpty() }
        if (syllables.size == hanOffsets.size) {
            hanOffsets.forEachIndexed { idx, offset ->
                result += RubyGuide(offset, offset + 1, syllables[idx])
            }
        } else {
            result += RubyGuide(hanOffsets.first(), hanOffsets.last() + 1, reading)
        }
    }
    return result
}

private fun isHanChar(ch: Char): Boolean = ch.code in 0x4E00..0x9FFF

private fun isRubyKanji(ch: Char): Boolean = isHanChar(ch) || ch == '々'

private fun katakanaToHiragana(text: String): String =
    buildString(text.length) {
        text.forEach { ch -> append(if (ch.code in 0x30A1..0x30F6) (ch.code - 0x60).toChar() else ch) }
    }

private const val LANG_JAPANESE = "ja"
private const val LANG_CHINESE = "zh"
private val PINYIN_SPACE = Regex("\\s+")
