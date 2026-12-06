package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale

internal const val DEFAULT_KEY_WORDS_LIMIT = 40
internal const val KEY_WORD_SCAN_ROWS = 250
internal const val MAX_TRACKED_KEY_WORDS = 8_000

/** A learner difficulty level attached to a word (e.g. CEFR "B2" or "HSK 4"). */
internal data class LearnerWordLevel(
    val label: String,
    val weight: Int,
)

/** One high-value unknown word extracted from a video's full transcript for pre-watch study. */
internal data class VideoKeyWord(
    /** Dictionary form when available, otherwise the representative surface word. */
    val word: String,
    /** Normalized [knownWordKey] used for deduplication and Known words matching. */
    val key: String,
    val partOfSpeech: PartOfSpeech,
    /** Number of occurrences across the video transcript. */
    val count: Int,
    /** Optional learner level badge (CEFR / HSK) when bundled data knows this word. */
    val level: String? = null,
    val levelWeight: Int = 0,
    /** First subtitle segment where this word appears, used for word-card context and seeking. */
    val sampleSegment: SubtitleSegment,
    /** Analyzed token within [sampleSegment] for opening the word card directly. */
    val sampleToken: AnalyzedToken,
)

private val EXCLUDED_POS =
    setOf(
        PartOfSpeech.PARTICLE,
        PartOfSpeech.PREPOSITION,
        PartOfSpeech.CONJUNCTION,
        PartOfSpeech.PRONOUN,
        PartOfSpeech.UNALIGNED,
    )

/** High-frequency function/auxiliary/filler words excluded from key-word previews. */
private val STOP_WORDS: Set<String> =
    (
        "be am is are was were been being have has had having do does did doing done " +
            "will would can could should shall may might must not no yes yeah yep nah oh uh um ok okay " +
            "just very too really also so well now then here there up out all more most some any one " +
            "get got go going like know think make see come take want say said " +
            "don't doesn't didn't won't wouldn't can't couldn't shouldn't " +
            "isn't aren't wasn't weren't haven't hasn't hadn't " +
            "i'm you're he's she's it's we're they're that's there's what's let's " +
            "i've you've we've they've i'll you'll we'll they'll i'd you'd we'd they'd " +
            "der die das den dem des ein eine einen einem einer eines " +
            "und oder aber nicht kein keine ist sind war waren sein haben hat hatte " +
            "ich du er sie es wir ihr ja nein auch noch schon nur sehr " +
            "el la los las un una unos unas de del al en que es son " +
            "ser estar hay por para con sin pero como más muy ya sí"
    ).split(' ').toSet()

/**
 * Streams [store] page-by-page without loading all segments into memory, returning up to [limit]
 * top unknown key words ranked by frequency and bundled learner level.
 */
internal suspend fun extractVideoKeyWords(
    store: SubtitleStore,
    languageCode: String?,
    knownWords: Set<String> = emptySet(),
    limit: Int = DEFAULT_KEY_WORDS_LIMIT,
    tokenize: (String, String?) -> List<AnalyzedToken> = LanguageAwareTokenizer::tokenize,
    levelOf: (AnalyzedToken, String?) -> LearnerWordLevel? = ::defaultLearnerWordLevel,
): List<VideoKeyWord> =
    withContext(Dispatchers.IO) {
        val accumulator = KeyWordsAccumulator(languageCode, knownWords, tokenize, levelOf)
        var first = 0
        while (first < store.size) {
            currentCoroutineContext().ensureActive()
            val last = minOf(store.size - 1, first + KEY_WORD_SCAN_ROWS - 1)
            val rows = store.read(first..last)
            accumulator.addBatch(rows)
            first = last + 1
        }
        accumulator.top(limit)
    }

/**
 * Bounded accumulator that processes subtitle rows in batches and ranks the top key words.
 * Unique keys are capped at [maxTracked] so a multi-hour video stays strictly memory-bounded.
 */
internal class KeyWordsAccumulator(
    private val languageCode: String?,
    private val knownWords: Set<String> = emptySet(),
    private val tokenize: (String, String?) -> List<AnalyzedToken> = LanguageAwareTokenizer::tokenize,
    private val levelOf: (AnalyzedToken, String?) -> LearnerWordLevel? = ::defaultLearnerWordLevel,
    private val maxTracked: Int = MAX_TRACKED_KEY_WORDS,
) {
    private class Entry(
        val key: String,
        val word: String,
        val partOfSpeech: PartOfSpeech,
        val level: LearnerWordLevel?,
        val sampleSegment: SubtitleSegment,
        val sampleToken: AnalyzedToken,
        var count: Int = 1,
    )

    private val entries = HashMap<String, Entry>()

    fun addBatch(rows: List<SubtitleSegment>) {
        for (segment in rows) {
            if (segment.originalText.isBlank()) continue
            val tokens = tokenize(segment.originalText, languageCode)
            for (token in tokens) {
                addToken(segment, token)
            }
        }
    }

    private fun addToken(
        segment: SubtitleSegment,
        token: AnalyzedToken,
    ) {
        if (token.partOfSpeech in EXCLUDED_POS) return
        val key = normalizedKey(token) ?: return
        if (isExcludedKey(key, token) || key in knownWords) return
        val existing = entries[key]
        if (existing != null) {
            existing.count++
            return
        }
        if (entries.size >= maxTracked) return
        val display = displayForm(token)
        entries[key] =
            Entry(
                key = key,
                word = display,
                partOfSpeech = token.partOfSpeech,
                level = levelOf(token, languageCode),
                sampleSegment = segment,
                sampleToken = token,
            )
    }

    fun top(limit: Int = DEFAULT_KEY_WORDS_LIMIT): List<VideoKeyWord> {
        if (limit <= 0 || entries.isEmpty()) return emptyList()
        return entries.values
            .sortedWith(
                compareByDescending<Entry> { rankScore(it.count, it.level?.weight ?: 0) }
                    .thenByDescending { it.count }
                    .thenByDescending { it.level?.weight ?: 0 }
                    .thenBy { it.sampleSegment.startMs },
            ).take(limit)
            .map { entry ->
                VideoKeyWord(
                    word = entry.word,
                    key = entry.key,
                    partOfSpeech = entry.partOfSpeech,
                    count = entry.count,
                    level = entry.level?.label,
                    levelWeight = entry.level?.weight ?: 0,
                    sampleSegment = entry.sampleSegment,
                    sampleToken = entry.sampleToken,
                )
            }
    }

    private fun normalizedKey(token: AnalyzedToken): String? {
        val raw = token.baseForm?.takeIf { it.isNotBlank() && it != "*" } ?: token.text
        return knownWordKey(raw)
    }

    private fun displayForm(token: AnalyzedToken): String {
        val base = token.baseForm?.takeIf { it.isNotBlank() && it != "*" }
        return base ?: token.text.trim()
    }

    private fun isExcludedKey(
        key: String,
        token: AnalyzedToken,
    ): Boolean {
        if (key in STOP_WORDS) return true
        if (token.text.lowercase(Locale.ROOT) in STOP_WORDS) return true
        // Skip single-character Latin/ASCII fragments (e.g. "a", "s", "t"), while keeping CJK single-character words.
        if (key.length == 1 && key[0].code < 0x0250) return true
        return false
    }
}

/** Combines frequency with a gentle learner-level boost so intermediate/advanced words surface cleanly. */
internal fun rankScore(
    count: Int,
    levelWeight: Int,
): Double {
    val bonus =
        when (levelWeight) {
            0 -> 0.25
            1 -> 0.0
            2 -> 0.15
            3 -> 0.35
            4 -> 0.55
            5 -> 0.75
            else -> 0.90
        }
    return count * (1.0 + bonus)
}

/** Offline bundled learner-level lookup (CEFR-J for English, HSK 3.0 character level for Chinese). */
internal fun defaultLearnerWordLevel(
    token: AnalyzedToken,
    languageCode: String?,
): LearnerWordLevel? {
    val lang = knownWordLanguage(languageCode) ?: return null
    return when (lang) {
        "en" ->
            EnglishMorphology.wordLevel(token)?.let { cefr ->
                LearnerWordLevel(cefr.code, cefr.ordinal + 1)
            }
        "zh" -> chineseWordLevel(token)
        else -> null
    }
}

private fun chineseWordLevel(token: AnalyzedToken): LearnerWordLevel? {
    val form = token.baseForm?.takeIf { it.isNotBlank() && it != "*" } ?: token.text
    val chars = hanziIn(form)
    if (chars.isEmpty()) return null
    val highest =
        chars.maxOfOrNull { ch ->
            runCatching { HanziDictionary.info(ch)?.level ?: 0 }.getOrDefault(0)
        } ?: 0
    if (highest <= 0) return null
    val label = if (highest >= HSK_HIGHEST_BAND) "HSK 7–9" else "HSK $highest"
    return LearnerWordLevel(label, highest)
}
