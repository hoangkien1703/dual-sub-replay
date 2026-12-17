package com.kienhoang.dualsubreplay.data

import java.util.Locale

/**
 * Grammatical roles for Word Learning Mode (Issue #42 V1-V5).
 */
enum class PartOfSpeech(val label: String, val colorHex: Long) {
    // Every pair stays at least ΔE2000 ≈ 18 apart on the dark cards (spec 2026-12-07-better-word-colors).
    NOUN("Noun", 0xFF4FC3F7),           // Sky blue
    VERB("Verb", 0xFF81C784),           // Green
    ADJECTIVE("Adjective", 0xFFFFB74D), // Amber
    ADVERB("Adverb", 0xFFBA68C8),       // Purple
    PRONOUN("Pronoun", 0xFFFFF176),     // Lemon yellow (was cyan, too close to Noun)
    CONJUNCTION("Conjunction", 0xFF4DB6AC), // Teal (was coral, too close to Particle)
    PREPOSITION("Preposition", 0xFFF06292), // Pink
    PARTICLE("Particle / Grammar", 0xFFFF8A65), // Coral (was rose, too close to Preposition)
    UNALIGNED("Unaligned / Idiom", 0xFF78909C), // Slate gray: a translated word no original word matches
    OTHER("Other", 0xFFCFD8DC);        // Not colored

    /** Whether words of this kind take a color of their own from an original word. */
    val colored: Boolean get() = this != OTHER && this != UNALIGNED

    companion object {
        fun fromKey(key: String): PartOfSpeech = entries.firstOrNull {
            it.name.equals(key, ignoreCase = true)
        } ?: OTHER
    }
}

/**
 * An individual token extracted from subtitle text with timing and grammatical metadata.
 */
data class AnalyzedToken(
    val text: String,
    val startIndex: Int,
    val endIndex: Int,
    val partOfSpeech: PartOfSpeech,
    val reading: String? = null,
    val baseForm: String? = null,
    /** What to translate for the word's meaning when [text] alone reads as another word; null means [text]. */
    val meaningQuery: String? = null,
)

/**
 * Morphological and language-aware tokenizer for Japanese, CJK, and European/Latin texts.
 * Enables accurate word-level timings in non-spaced languages (Issue #44) and
 * POS-colored word learning (Issue #42).
 */
object LanguageAwareTokenizer {

    private val CJK_REGEX = Regex("[\\u3040-\\u309F\\u30A0-\\u30FF\\u4E00-\\u9FFF]")
    private val KANJI_REGEX = Regex("[\\u4E00-\\u9FAF]")
    private val HIRAGANA_REGEX = Regex("[\\u3040-\\u309F]")
    private val KATAKANA_REGEX = Regex("[\\u30A0-\\u30FF]")
    private val KANA_REGEX = Regex("[\\u3040-\\u30FF]")

    /**
     * A word is letters, marks and digits, joined by apostrophes (straight or curly), hyphens or
     * the zero-width non-joiner, Persian's half-space inside words such as می‌خواهم. No `\b`:
     * Android's ICU engine finds no word boundary before an invisible format character such as a
     * zero-width space, so `\b[\w'-]+\b` silently dropped the word in front of one
     * and that word could not be colored or tapped.
     */
    private val SPACED_WORD_REGEX = Regex("[\\p{L}\\p{M}\\p{N}_]+(?:['\u2019\u200C-]+[\\p{L}\\p{M}\\p{N}_]+)*")

    // Common Japanese particles and auxiliary grammar words
    private val JAPANESE_PARTICLES = setOf(
        "は", "が", "を", "に", "で", "へ", "と", "も", "から", "まで",
        "より", "の", "ね", "よ", "か", "な", "ぞ", "ぜ", "わ", "て", "ば"
    )

    // Common Japanese auxiliary verbs and verb endings
    private val JAPANESE_VERB_ENDINGS = listOf(
        "ている", "ていた", "てある", "ておく", "ていく", "てくる",
        "ます", "ました", "ません", "たい", "たくない", "たかった",
        "られる", "させる", "ない", "なかった",
        "る", "く", "ぐ", "す", "つ", "ぬ", "ぶ", "む", "う"
    )

    // Common Japanese adjectives (ending in い or な)
    private val JAPANESE_ADJECTIVES = setOf(
        "いい", "よい", "すごい", "楽しい", "嬉しい", "美しい", "美味しい", "おいしい",
        "大きい", "小さい", "新しい", "古い", "高い", "安い", "難しい", "やさしい", "優しい",
        "好き", "嫌い", "綺麗", "きれい", "静か", "元気", "大切", "大丈夫"
    )

    // English closed-class words for POS heuristics
    private val ENGLISH_ARTICLES = setOf("the", "a", "an")

    private val ENGLISH_CONJUNCTIONS = setOf(
        "and", "or", "but", "because", "both", "if", "so", "than", "until", "while", "as",
        "though", "although", "either", "neither", "since", "unless"
    )

    private val ENGLISH_PREPOSITIONS = setOf(
        "in", "on", "at", "by", "for", "with", "about", "against", "between",
        "into", "through", "during", "before", "after", "above", "below", "to",
        "from", "up", "down", "out", "off", "over", "under", "of", "via", "onto"
    )

    private val ENGLISH_PRONOUNS = setOf(
        "i", "you", "he", "she", "it", "we", "they", "me", "him", "her", "us",
        "them", "my", "your", "his", "her", "its", "our", "their", "mine", "yours",
        "hers", "ours", "theirs", "this", "that", "these", "those", "what", "which",
        "who", "whom", "whose", "myself", "yourself", "himself", "herself", "itself"
    )

    private val ENGLISH_COMMON_ADVERBS = setOf(
        "actually", "really", "very", "too", "quickly", "possibly", "now", "then",
        "here", "there", "again", "once", "just", "always", "never", "often", "sometimes",
        "soon", "almost", "quite", "already", "well", "away", "back", "still", "also"
    )

    // Vietnamese lexical sets for cross-language alignment and POS tagging (Issue #42 V4 & V5)
    private val VIETNAMESE_CONJUNCTIONS = setOf(
        "và", "hoặc", "nhưng", "bởi vì", "vì", "nếu", "mà", "thì", "tuy", "cho nên",
        "cũng như", "vì vậy", "tuy nhiên", "nhưng mà"
    )

    private val VIETNAMESE_PREPOSITIONS = setOf(
        "trong", "trên", "tại", "ở", "với", "cho", "từ", "đến", "về", "để", "theo", "giữa"
    )

    private val VIETNAMESE_PRONOUNS = setOf(
        "tôi", "bạn", "chúng tôi", "chúng ta", "nó", "họ", "anh", "chị", "em", "ông", "bà", "mình",
        "này", "đó", "kia", "ai", "gì", "nào"
    )

    private val VIETNAMESE_COMMON_VERBS = setOf(
        "bao gồm", "gồm", "nói", "làm", "biết", "đi", "có", "lấy", "hiểu", "thấy", "nghĩ", "thử",
        "xem", "đến", "muốn", "tìm", "hỏi", "đặt", "giữ", "yêu", "thích"
    )

    private val VIETNAMESE_COMMON_ADJECTIVES = setOf(
        "thật", "hỗn loạn", "quan trọng", "nhiều", "ít", "tốt", "mới", "cũ", "lớn", "nhỏ",
        "nhanh", "chậm", "khó", "dễ", "đẹp", "cao", "thấp", "đúng", "sai"
    )

    // Words that are grammatical filler, auxiliary particles, or do not have a 1:1 direct word translation (Dark Gray)
    private val VIETNAMESE_UNALIGNED_MARKERS = setOf(
        "đã", "đang", "sẽ", "được", "bị", "các", "những", "cái", "chiếc", "rất", "quá", "lắm",
        "ạ", "nhé", "nha", "đâu", "chứ"
    )

    private val ENGLISH_COMMON_VERBS = setOf(
        "is", "am", "are", "was", "were", "be", "been", "being",
        "have", "has", "had", "having",
        "do", "does", "did", "doing",
        "say", "says", "said", "saying",
        "get", "gets", "got", "getting",
        "make", "makes", "made", "making",
        "go", "goes", "went", "going", "gone",
        "know", "knows", "knew", "knowing", "known",
        "take", "takes", "took", "taking", "taken",
        "see", "sees", "saw", "seeing", "seen",
        "come", "comes", "came", "coming",
        "think", "thinks", "thought", "thinking",
        "look", "looks", "looked", "looking",
        "want", "wants", "wanted", "wanting",
        "give", "gives", "gave", "giving", "given",
        "use", "uses", "used", "using",
        "find", "finds", "found", "finding",
        "tell", "tells", "told", "telling",
        "ask", "asks", "asked", "asking",
        "work", "works", "worked", "working",
        "seem", "seems", "seemed", "seeming",
        "feel", "feels", "felt", "feeling",
        "try", "tries", "tried", "trying",
        "leave", "leaves", "left", "leaving",
        "call", "calls", "called", "calling"
    )

    private val ENGLISH_COMMON_ADJECTIVES = setOf(
        "good", "new", "first", "last", "long", "great", "little", "own", "other", "old",
        "right", "big", "high", "different", "small", "large", "next", "early", "young",
        "important", "few", "public", "bad", "same", "able", "quick", "brown", "lazy",
        "hot", "cold", "fast", "slow", "easy", "hard", "simple", "complex", "bright", "dark"
    )

    fun isCjk(text: String): Boolean = CJK_REGEX.containsMatchIn(text)

    /**
     * Tokenizes [text] into analyzed tokens with start/end indices and PartOfSpeech tags.
     */
    fun tokenize(text: String, languageCode: String? = null): List<AnalyzedToken> {
        if (text.isBlank()) return emptyList()
        // A row scrolled back into view, or split again by another screen, comes from the cache.
        val key = TokenCacheKey(text, languageCode, analyzerRevision())
        synchronized(tokenCache) { tokenCache[key] }?.let { return it }
        val tokens = tokenizeUncached(text, languageCode)
        synchronized(tokenCache) { tokenCache[key] = tokens }
        return tokens
    }

    private data class TokenCacheKey(
        val text: String,
        val languageCode: String?,
        val revision: Int,
    )

    private const val TOKEN_CACHE_ENTRIES = 512

    private val tokenCache =
        object : LinkedHashMap<TokenCacheKey, List<AnalyzedToken>>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TokenCacheKey, List<AnalyzedToken>>?): Boolean =
                size > TOKEN_CACHE_ENTRIES
        }

    /** Grows whenever an analyzer finishes loading, so lines split by the heuristic before are split again. */
    private fun analyzerRevision(): Int =
        JapaneseMorphology.revision.value + EnglishMorphology.revision.value + ChineseMorphology.revision.value +
            GermanMorphology.revision.value + GermanMorphology.lexiconRevision.value + SpanishMorphology.revision.value

    private fun tokenizeUncached(
        text: String,
        languageCode: String?,
    ): List<AnalyzedToken> {
        val isJapaneseOrCjk = (languageCode != null && (languageCode.startsWith("ja") || languageCode.startsWith("zh")))
            || isCjk(text)

        return when {
            isJapaneseOrCjk -> tokenizeCjk(text, languageCode)
            isEnglishCode(languageCode) -> EnglishMorphology.analyze(text) ?: tokenizeSpacedLanguage(text)
            isSpanishCode(languageCode) -> SpanishMorphology.analyze(text) ?: tokenizeSpacedLanguage(text)
            isGermanCode(languageCode) ->
                GermanMorphology.analyze(text)
                    ?: tokenizeSpacedLanguage(text).map { it.copy(partOfSpeech = PartOfSpeech.OTHER) }
            // No language: the English word lists, as before. A language without a tagger (French, Korean,
            // Vietnamese…) gets words without a part of speech rather than English guesses (spec 2026-12-07).
            languageCode.isNullOrBlank() -> tokenizeSpacedLanguage(text)
            else -> tokenizeSpacedLanguage(text).map { it.copy(partOfSpeech = PartOfSpeech.OTHER) }
        }
    }

    /**
     * Whether [text] in [languageCode] goes through a real part-of-speech tagger: English, Spanish and
     * German (OpenNLP models), Japanese (Kuromoji) and Chinese (jieba). Only these lines get word colors
     * of their own; any other language would only be guessed.
     */
    fun hasWordTagger(
        text: String,
        languageCode: String?,
    ): Boolean =
        isJapanese(text, languageCode) || isChineseCode(languageCode) || isEnglishCode(languageCode) ||
            isSpanishCode(languageCode) || isGermanCode(languageCode)

    /**
     * Japanese and Chinese go through their analyzers once loaded, so a tap selects the whole word
     * (with its endings, or its pinyin). While an analyzer loads, the script-boundary heuristic
     * below splits the line.
     */
    private fun tokenizeCjk(
        text: String,
        languageCode: String?,
    ): List<AnalyzedToken> =
        when {
            isJapanese(text, languageCode) -> JapaneseMorphology.analyze(text)
            isChineseCode(languageCode) -> ChineseMorphology.analyze(text)
            else -> null
        } ?: tokenizeJapanese(text)

    internal fun isEnglishCode(languageCode: String?): Boolean =
        languageCode?.lowercase(Locale.ROOT)?.let { it == "en" || it.startsWith("en-") || it.startsWith("en_") } == true

    internal fun isSpanishCode(languageCode: String?): Boolean =
        languageCode?.lowercase(Locale.ROOT)?.let { it == "es" || it.startsWith("es-") || it.startsWith("es_") } == true

    internal fun isGermanCode(languageCode: String?): Boolean =
        languageCode?.lowercase(Locale.ROOT)?.let { it == "de" || it.startsWith("de-") || it.startsWith("de_") } == true

    internal fun isChineseCode(languageCode: String?): Boolean =
        languageCode?.lowercase(Locale.ROOT)?.let { it == "zh" || it.startsWith("zh-") || it.startsWith("zh_") } == true

    /** Japanese by its language code, or by kana in text whose language is unknown or not Chinese. */
    internal fun isJapanese(
        text: String,
        languageCode: String?,
    ): Boolean {
        val code = languageCode?.lowercase(Locale.ROOT).orEmpty()
        return code.startsWith("ja") || (!code.startsWith("zh") && KANA_REGEX.containsMatchIn(text))
    }

    /**
     * Splits Japanese text into morphemic chunks by script boundaries
     * (Kanji compounds, Katakana loanwords, Hiragana verb inflections & particles).
     */
    private fun tokenizeJapanese(text: String): List<AnalyzedToken> {
        val tokens = mutableListOf<AnalyzedToken>()
        var cursor = 0
        val length = text.length

        while (cursor < length) {
            val ch = text[cursor]

            // Skip whitespace & Western punctuation
            if (ch.isWhitespace() || ch in " \t\r\n.,!?;:\"'()[]{}") {
                cursor++
                continue
            }

            // Japanese punctuation
            if (ch in "、。！？「」…・ー〜") {
                tokens += AnalyzedToken(
                    text = ch.toString(),
                    startIndex = cursor,
                    endIndex = cursor + 1,
                    partOfSpeech = PartOfSpeech.OTHER,
                )
                cursor++
                continue
            }

            // Katakana loanwords (typically nouns)
            if (isKatakana(ch)) {
                val start = cursor
                while (cursor < length && (isKatakana(text[cursor]) || text[cursor] == 'ー')) {
                    cursor++
                }
                tokens += AnalyzedToken(
                    text = text.substring(start, cursor),
                    startIndex = start,
                    endIndex = cursor,
                    partOfSpeech = PartOfSpeech.NOUN,
                )
                continue
            }

            // Kanji words or Kanji+Hiragana verb/adjective compounds
            if (isKanji(ch)) {
                val start = cursor
                while (cursor < length && isKanji(text[cursor])) {
                    cursor++
                }
                // Check if followed by Hiragana okurigana (e.g. 食べる, 行きます, 楽しい)
                val firstChar = if (cursor < length) text[cursor].toString() else ""
                val firstTwoChars = if (cursor + 2 <= length) text.substring(cursor, cursor + 2) else ""
                val startsWithParticle = firstTwoChars in JAPANESE_PARTICLES || firstChar in JAPANESE_PARTICLES
                if (!startsWithParticle) {
                    val hiraganaStart = cursor
                    while (cursor < length && isHiragana(text[cursor])) {
                        if (cursor > hiraganaStart && JAPANESE_PARTICLES.contains(text[cursor].toString())) {
                            break
                        }
                        cursor++
                    }
                }
                val wordText = text.substring(start, cursor)
                val pos = classifyJapaneseWord(wordText)
                tokens += AnalyzedToken(
                    text = wordText,
                    startIndex = start,
                    endIndex = cursor,
                    partOfSpeech = pos,
                )
                continue
            }

            // Hiragana segments (particles, auxiliaries, standalone words)
            if (isHiragana(ch)) {
                val start = cursor
                // Check if it matches a 2-char particle (から, まで, より)
                if (cursor + 2 <= length && text.substring(start, start + 2) in JAPANESE_PARTICLES) {
                    cursor += 2
                    tokens += AnalyzedToken(
                        text = text.substring(start, cursor),
                        startIndex = start,
                        endIndex = cursor,
                        partOfSpeech = PartOfSpeech.PARTICLE,
                    )
                    continue
                }
                // 1-char particle
                if (ch.toString() in JAPANESE_PARTICLES) {
                    cursor++
                    tokens += AnalyzedToken(
                        text = ch.toString(),
                        startIndex = start,
                        endIndex = cursor,
                        partOfSpeech = PartOfSpeech.PARTICLE,
                    )
                    continue
                }

                // Hiragana word/adverb/verb segment
                while (cursor < length && isHiragana(text[cursor])) {
                    if (cursor > start && text[cursor].toString() in JAPANESE_PARTICLES) break
                    cursor++
                }
                val hText = text.substring(start, cursor)
                tokens += AnalyzedToken(
                    text = hText,
                    startIndex = start,
                    endIndex = cursor,
                    partOfSpeech = classifyJapaneseWord(hText),
                )
                continue
            }

            // Fallback for Latin / numbers inside Japanese text
            val start = cursor
            while (cursor < length && !isCjkChar(text[cursor]) && !text[cursor].isWhitespace() && text[cursor] !in "、。！？") {
                cursor++
            }
            // A character no branch above takes must still be consumed, or the loop never ends.
            if (cursor == start) cursor += Character.charCount(text.codePointAt(cursor))
            tokens += AnalyzedToken(
                text = text.substring(start, cursor),
                startIndex = start,
                endIndex = cursor,
                partOfSpeech = PartOfSpeech.NOUN,
            )
        }

        return tokens
    }

    // Same ranges as CJK_REGEX, so every character it counts as CJK has a branch that consumes it.
    private fun isCjkChar(ch: Char): Boolean = isKana(ch) || isKanji(ch)

    private fun isKanji(ch: Char): Boolean = ch.code in 0x4E00..0x9FFF

    private fun isKana(ch: Char): Boolean = ch.code in 0x3040..0x30FF
    private fun isHiragana(ch: Char): Boolean = ch.code in 0x3040..0x309F
    private fun isKatakana(ch: Char): Boolean = ch.code in 0x30A0..0x30FF

    private fun classifyJapaneseWord(word: String): PartOfSpeech {
        if (word in JAPANESE_PARTICLES) return PartOfSpeech.PARTICLE
        if (word in JAPANESE_ADJECTIVES) return PartOfSpeech.ADJECTIVE
        if (word.endsWith("い") && word.length > 1) return PartOfSpeech.ADJECTIVE
        if (JAPANESE_VERB_ENDINGS.any { word.endsWith(it) }) return PartOfSpeech.VERB
        return PartOfSpeech.NOUN
    }

    /**
     * Splits spaced/European languages into words while tracking exact string indices and POS.
     */
    private fun tokenizeSpacedLanguage(text: String): List<AnalyzedToken> {
        val tokens = mutableListOf<AnalyzedToken>()
        SPACED_WORD_REGEX.findAll(text).forEach { match ->
            val word = match.value
            val cleanWord = word.lowercase(Locale.ROOT).replace('\u2019', '\'')
            val pos = classifyEnglishWord(cleanWord, word)
            tokens += AnalyzedToken(
                text = word,
                startIndex = match.range.first,
                endIndex = match.range.last + 1,
                partOfSpeech = pos,
            )
        }
        return tokens
    }

    private fun classifyEnglishWord(lower: String, original: String): PartOfSpeech {
        if (lower in ENGLISH_ARTICLES) return PartOfSpeech.PARTICLE
        if (lower in ENGLISH_CONJUNCTIONS) return PartOfSpeech.CONJUNCTION
        if (lower in ENGLISH_PREPOSITIONS) return PartOfSpeech.PREPOSITION
        if (lower in ENGLISH_PRONOUNS) return PartOfSpeech.PRONOUN
        if (lower in ENGLISH_COMMON_ADVERBS) return PartOfSpeech.ADVERB
        if (lower in ENGLISH_COMMON_ADJECTIVES) return PartOfSpeech.ADJECTIVE
        if (lower in ENGLISH_COMMON_VERBS) return PartOfSpeech.VERB

        // Suffix heuristics
        if (lower.endsWith("ly") && lower.length > 3) return PartOfSpeech.ADVERB
        if (lower.endsWith("ing") || lower.endsWith("ed") || lower.endsWith("ize") || lower.endsWith("ify")) {
            return PartOfSpeech.VERB
        }
        if (lower.endsWith("ful") || lower.endsWith("less") || lower.endsWith("able") ||
            lower.endsWith("ive") || lower.endsWith("ous") || lower.endsWith("al")) {
            return PartOfSpeech.ADJECTIVE
        }
        if (lower.endsWith("tion") || lower.endsWith("ment") || lower.endsWith("ness") ||
            lower.endsWith("ity") || lower.endsWith("er") || lower.endsWith("or")) {
            return PartOfSpeech.NOUN
        }

        return PartOfSpeech.NOUN
    }

    /**
     * Splits spaced text into word tokens with accurate character bounds.
     */
    fun tokenizeWordsWithOffsets(text: String): List<AnalyzedToken> {
        val tokens = mutableListOf<AnalyzedToken>()
        // The zero-width non-joiner keeps Persian half-space words whole.
        val regex = Regex("[\\p{L}\\p{M}\\p{N}'\u200C-]+")
        regex.findAll(text).forEach { match ->
            tokens += AnalyzedToken(
                text = match.value,
                startIndex = match.range.first,
                endIndex = match.range.last + 1,
                partOfSpeech = PartOfSpeech.OTHER,
            )
        }
        return tokens
    }

    /**
     * Colors the words of a translation line (spec 2026-12-07-better-word-colors). A translation in a
     * language with its own tagger ([hasWordTagger]) is colored by it. Otherwise a word takes the color
     * of the original word it was matched to: through [links] (the original words translated one by
     * one, or the AI's word matching), or by being the same word (names, numbers). Vietnamese grammar
     * words come from short word lists. A word nothing places stays plain ([PartOfSpeech.OTHER]) until
     * the line's [links] arrive, then gray ([PartOfSpeech.UNALIGNED]). Nothing is guessed from a word's
     * position, and an original line without parts of speech colors nothing.
     */
    fun alignAndTokenizeTranslation(
        translationText: String,
        originalTokens: List<AnalyzedToken>,
        translationLanguage: String? = null,
        links: WordLinks? = WordLinkStore.links(translationText),
    ): List<AnalyzedToken> {
        if (translationText.isBlank()) return emptyList()
        val isCjk =
            isCjk(translationText) ||
                (translationLanguage != null && (translationLanguage.startsWith("ja") || translationLanguage.startsWith("zh")))
        if (hasWordTagger(translationText, translationLanguage)) {
            return tokenize(translationText, translationLanguage)
        }
        val rawTokens =
            if (isCjk) tokenizeCjk(translationText, translationLanguage) else tokenizeWordsWithOffsets(translationText)
        val colored = originalTokens.filter { it.partOfSpeech.colored }
        if (colored.isEmpty()) return rawTokens.map { it.copy(partOfSpeech = PartOfSpeech.OTHER) }

        val parts = arrayOfNulls<PartOfSpeech>(rawTokens.size)
        // 1. Matched by meaning: the longest phrases first, so "xu hướng" is one noun, not two halves.
        linkedPhrases(colored, links).forEach { (phrase, partOfSpeech) ->
            phraseSpans(translationText, rawTokens, phrase)
                .firstOrNull { span -> span.none { parts[it] != null } }
                ?.forEach { parts[it] = partOfSpeech }
        }
        // 2. The same word on both lines: names, numbers, loanwords. Whole words only, never one letter.
        rawTokens.forEachIndexed { index, token ->
            if (parts[index] != null || !sameWordCandidate(token.text)) return@forEachIndexed
            val same = colored.firstOrNull { it.text.equals(token.text, ignoreCase = true) }
            if (same != null) parts[index] = same.partOfSpeech
        }
        // 3. Vietnamese grammar words, two-word ones first.
        if (isVietnameseCode(translationLanguage)) vietnameseWordParts(rawTokens, parts)
        val unplaced = if (links != null) PartOfSpeech.UNALIGNED else PartOfSpeech.OTHER
        return rawTokens.mapIndexed { index, token -> token.copy(partOfSpeech = parts[index] ?: unplaced) }
    }

    private fun isVietnameseCode(languageCode: String?): Boolean =
        languageCode?.lowercase(Locale.ROOT)?.let { it == "vi" || it.startsWith("vi-") || it.startsWith("vi_") } == true

    /** A word long enough to be the same word in both lines: two letters or more, or a number. */
    private fun sameWordCandidate(word: String): Boolean = word.length >= 2 || word.any(Char::isDigit)

    /** Each original word's linked phrases with its part of speech, longest phrase first. */
    private fun linkedPhrases(
        colored: List<AnalyzedToken>,
        links: WordLinks?,
    ): List<Pair<String, PartOfSpeech>> {
        if (links == null) return emptyList()
        return colored
            .flatMap { token -> links.phrasesFor(token.text).map { it to token.partOfSpeech } }
            .distinctBy { it.first.lowercase(Locale.ROOT) }
            .sortedByDescending { it.first.length }
    }

    /**
     * Where [phrase] appears in [text] as whole words of [tokens]: each match is the indices of the
     * tokens it covers. Case and accents written as separate marks do not matter.
     */
    internal fun phraseSpans(
        text: String,
        tokens: List<AnalyzedToken>,
        phrase: String,
    ): List<List<Int>> {
        val wanted = normalizedPhrase(phrase) ?: return emptyList()
        val composed = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC)
        if (composed.length != text.length) return emptyList()
        val spans = mutableListOf<List<Int>>()
        tokens.forEachIndexed { first, token ->
            val starts = composed.regionMatches(token.startIndex, wanted, 0, wanted.length, ignoreCase = true)
            if (!starts) return@forEachIndexed
            val end = token.startIndex + wanted.length
            val last = (first until tokens.size).firstOrNull { tokens[it].endIndex >= end } ?: return@forEachIndexed
            if (tokens[last].endIndex == end) spans += (first..last).toList()
        }
        return spans
    }

    /** [phrase] without outer punctuation or doubled spaces; null when nothing word-like is left. */
    private fun normalizedPhrase(phrase: String): String? =
        java.text.Normalizer
            .normalize(phrase, java.text.Normalizer.Form.NFC)
            .trim { !it.isLetterOrDigit() }
            .replace(Regex("\\s+"), " ")
            .takeIf { it.any(Char::isLetterOrDigit) }

    /** Fills the Vietnamese grammar words of [tokens] still without a part in [parts]. */
    private fun vietnameseWordParts(
        tokens: List<AnalyzedToken>,
        parts: Array<PartOfSpeech?>,
    ) {
        for (index in 0 until tokens.size - 1) {
            if (parts[index] != null || parts[index + 1] != null) continue
            val pair = tokens[index].text.lowercase(Locale.ROOT) + " " + tokens[index + 1].text.lowercase(Locale.ROOT)
            classifyVietnameseWord(pair)?.let {
                parts[index] = it
                parts[index + 1] = it
            }
        }
        tokens.forEachIndexed { index, token ->
            if (parts[index] != null) return@forEachIndexed
            val lower = token.text.lowercase(Locale.ROOT)
            parts[index] =
                if (lower in VIETNAMESE_UNALIGNED_MARKERS) PartOfSpeech.UNALIGNED else classifyVietnameseWord(lower)
        }
    }

    private fun classifyVietnameseWord(lower: String): PartOfSpeech? {
        if (lower in VIETNAMESE_CONJUNCTIONS) return PartOfSpeech.CONJUNCTION
        if (lower in VIETNAMESE_PREPOSITIONS) return PartOfSpeech.PREPOSITION
        if (lower in VIETNAMESE_PRONOUNS) return PartOfSpeech.PRONOUN
        if (lower in VIETNAMESE_COMMON_VERBS) return PartOfSpeech.VERB
        if (lower in VIETNAMESE_COMMON_ADJECTIVES) return PartOfSpeech.ADJECTIVE
        return null
    }
}
