package com.kienhoang.dualsubreplay.data

object SubtitleMerger {
    private const val MAX_GAP_MS = 1_200L
    private const val MAX_DURATION_MS = 6_000L
    private const val MAX_CHARACTERS = 96
    private const val MAX_AI_SENTENCE_CHARACTERS = 260
    private const val MAX_AI_SENTENCE_MS = 18_000L
    private const val MAX_AI_SEGMENT_WORDS = 60
    private const val MIN_TIMED_WORD_TEXT_COVERAGE = 0.85f
    private val sentenceEnding = Regex("[.!?。！？…][\\\"'’”)]*$")

    private val clauseConjunctions =
        Regex(
            "^(and|but|so|because|although|however|then|if|when|while|therefore|or)\\b",
            RegexOption.IGNORE_CASE,
        )

    /**
     * A verified span can cross a heuristic cut only if a real sentence end is ahead.
     * A cache hole or a long pause ends the span. Never extend an unfinished tail indefinitely.
     */
    private fun aiContinuations(ordered: List<RawCaptionCue>): BooleanArray {
        val joins = BooleanArray(ordered.size)
        var hasEnd = false
        for (i in ordered.lastIndex downTo 1) {
            val cue = ordered[i]
            val previous = ordered[i - 1]
            if (!cue.aiPunctuated || !previous.aiPunctuated || cue.startMs - previous.endMs > MAX_GAP_MS) {
                hasEnd = false
                continue
            }
            val line = clean(cue.text)
            hasEnd = hasEnd || sentenceEnding.containsMatchIn(line) || sentenceBreak.containsMatchIn(line)
            joins[i] = hasEnd
        }
        return joins
    }

    // Count the incoming cue too. Only its first sentence continues the current tail,
    // but all of its words share the same timing fallback until the segment is split.
    private fun exceedsAiLimits(
        text: String,
        next: String,
        durationMs: Long,
    ): Boolean {
        if (durationMs > MAX_AI_SENTENCE_MS) return true
        if (text.count { it == ' ' } + next.count { it == ' ' } + 2 > MAX_AI_SEGMENT_WORDS) return true
        val lastBreak = sentenceBreak.findAll(text).lastOrNull()
        val tailStart = lastBreak?.let { it.range.last + 1 } ?: 0
        val headLength = sentenceBreak.find(next)?.range?.first ?: next.length
        return text.length - tailStart + 1 + headLength > MAX_AI_SENTENCE_CHARACTERS
    }

    private fun shouldCutNormally(
        text: String,
        next: String,
        gapMs: Long,
        durationMs: Long,
        natural: Boolean,
    ): Boolean {
        if (durationMs >= MAX_DURATION_MS || text.length >= MAX_CHARACTERS) return true
        return natural && text.length >= 32 && (gapMs >= 350L || durationMs >= 3_000L) && clauseConjunctions.containsMatchIn(next)
    }

    fun merge(
        cues: List<RawCaptionCue>,
        enhancedNaturalFlow: Boolean = false,
    ): List<SubtitleSegment> {
        val ordered =
            cues
                .filter { it.text.isNotBlank() && it.endMs > it.startMs }
                .sortedBy { it.startMs }
        if (ordered.isEmpty()) return emptyList()

        val aiJoins = if (enhancedNaturalFlow && ordered.any { it.aiPunctuated }) aiContinuations(ordered) else null
        val speechEnds = cueSpeechEnds(ordered)
        val output = mutableListOf<SubtitleSegment>()
        var start = ordered.first().startMs
        var tailStartMs = start
        var end = ordered.first().endMs
        var speechEnd = speechEnds.first()
        var firstCue = 0
        var text = clean(ordered.first().text)
        var pendingWords = preparedCueWords(ordered.first(), speechEnds.first())

        fun flush() {
            if (text.isNotBlank()) {
                // A verified continuation can still start a new segment because of a pause.
                // Preserve the source case if the translation unit joins it back later.
                val verified = firstCue > 0 && ordered[firstCue - 1].aiPunctuated && ordered[firstCue].aiPunctuated
                val continuesSentence =
                    output.isNotEmpty() && !sentenceEnding.containsMatchIn(output.last().originalText) &&
                        (verified || startsWithSentenceTail(text))
                val formattedText =
                    if (enhancedNaturalFlow && !continuesSentence) {
                        text.trim().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                    } else {
                        text.trim()
                    }
                output +=
                    SubtitleSegment(
                        id = output.size.toLong(),
                        startMs = start,
                        endMs = end,
                        originalText = formattedText,
                        words =
                            timedOrEstimatedWords(
                                segmentText = formattedText,
                                startMs = start,
                                endMs = end,
                                speechEndMs = speechEnd,
                                collectedWords = pendingWords,
                            ),
                    )
            }
            pendingWords = emptyList()
        }

        ordered.forEachIndexed { index, cue ->
            if (index == 0) return@forEachIndexed
            val nextText = clean(cue.text)
            val gap = cue.startMs - end
            val cut =
                if (aiJoins?.get(index) == true) {
                    exceedsAiLimits(text, nextText, speechEnds[index] - tailStartMs)
                } else {
                    shouldCutNormally(text, nextText, gap, end - start, enhancedNaturalFlow)
                }
            val shouldStartNew = gap > MAX_GAP_MS || sentenceEnding.containsMatchIn(text) || cut

            if (shouldStartNew) {
                flush()
                firstCue = index
                start = cue.startMs
                tailStartMs = start
                end = cue.endMs
                speechEnd = speechEnds[index]
                text = nextText
                pendingWords = preparedCueWords(cue, speechEnds[index])
            } else {
                // The new tail starts inside this cue. Its start time is a conservative bound.
                if (aiJoins != null && sentenceBreak.containsMatchIn(nextText)) tailStartMs = cue.startMs
                text += separator(text.lastOrNull(), nextText.firstOrNull()) + nextText
                end = maxOf(end, cue.endMs)
                speechEnd = maxOf(speechEnd, speechEnds[index])
                pendingWords += preparedCueWords(cue, speechEnds[index])
            }
        }
        flush()
        return output
    }

    /**
     * A merged line can stop mid-sentence ("…misleading in"), so the next one starts with that
     * sentence's end ("a way. The reality…"). That end keeps its lowercase start, which tells the
     * translation units it belongs to the sentence before it.
     */
    private fun startsWithSentenceTail(text: String): Boolean {
        val first = text.trim().split(sentenceBreak, limit = 2)
        return first.size == 2 && first[0].length <= SENTENCE_TAIL_MAX_CHARACTERS && sentenceEnding.containsMatchIn(first[0])
    }

    fun formatNaturalTranslation(text: String): String {
        if (text.isBlank()) return text
        val trimmed = text.trim()
        val capitalized = trimmed.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val sentencePunctuation = setOf('.', '?', '!', '。', '！', '？')
        return if (capitalized.isNotEmpty() && capitalized.last() !in sentencePunctuation) {
            "$capitalized."
        } else {
            capitalized
        }
    }

    /**
     * Auto-caption cues stay on screen after the next cue starts, so a cue's display end is
     * later than the end of its speech. Word estimates must use the speech end: spreading a
     * cue's words over its display time makes them start seconds late and interleave with the
     * next cue's words, which also breaks every later row start in the merged line.
     */
    internal fun cueSpeechEnds(ordered: List<RawCaptionCue>): List<Long> {
        val ends = LongArray(ordered.size)
        var nextStart: Long? = null
        for (index in ordered.indices.reversed()) {
            val cue = ordered[index]
            ends[index] = CaptionDocumentParser.speechEndMs(cue.startMs, cue.endMs, nextStart)
            // Cues sharing a start time all end where the next later cue begins.
            if (index == 0 || ordered[index - 1].startMs != cue.startMs) nextStart = cue.startMs
        }
        return ends.toList()
    }

    /**
     * Keep YouTube's real word timing for each cue whenever it is coherent. If
     * one noisy auto-caption cue is missing/stale, estimate only that cue instead
     * of discarding accurate timing from every neighboring cue in the merged line.
     * Timed words may reach into the display overlap; only their ends are trimmed to
     * [speechEndMs], so real start anchors are never moved.
     */
    private fun preparedCueWords(
        cue: RawCaptionCue,
        speechEndMs: Long,
    ): List<SubtitleWord> {
        val cueText = clean(cue.text)
        val sorted =
            cue.words
                .filter { word -> word.text.isNotBlank() }
                .sortedBy(SubtitleWord::startMs)
        val hasUsableTimedWords =
            sorted.isNotEmpty() &&
                sorted.all { word ->
                    word.startMs >= cue.startMs &&
                        word.startMs < speechEndMs &&
                        word.endMs > word.startMs &&
                        word.endMs <= cue.endMs
                } && wordsAlignWithText(cueText, sorted)
        return if (hasUsableTimedWords) {
            sorted.map { word -> if (word.endMs > speechEndMs) word.copy(endMs = speechEndMs) else word }
        } else {
            estimateWordTimings(cueText, cue.startMs, speechEndMs)
        }
    }

    /**
     * Keeps the collected real/locally-estimated timings when they remain valid
     * after merging. A final whole-line estimate is only a safety fallback for
     * malformed overlapping data that cannot be aligned to the visible text.
     */
    private fun timedOrEstimatedWords(
        segmentText: String,
        startMs: Long,
        endMs: Long,
        speechEndMs: Long,
        collectedWords: List<SubtitleWord>,
    ): List<SubtitleWord> {
        val sorted = collectedWords.sortedBy(SubtitleWord::startMs)
        val hasValidTimedWords =
            sorted.isNotEmpty() &&
                sorted.all { word ->
                    word.startMs >= startMs &&
                        word.startMs < endMs &&
                        word.endMs > word.startMs &&
                        word.endMs <= endMs
                } && wordsAlignWithText(segmentText, sorted)
        return if (hasValidTimedWords) {
            sorted
        } else {
            estimateWordTimings(segmentText, startMs, speechEndMs)
        }
    }

    /**
     * True when timed caption chunks can be found in display order and cover
     * enough of the visible text to provide useful karaoke highlighting.
     * Broken partial ASR payloads fall back to local estimates so visible words
     * do not stay permanently unhighlighted.
     */
    private fun wordsAlignWithText(
        text: String,
        words: List<SubtitleWord>,
    ): Boolean {
        if (text.isBlank() || words.isEmpty()) return false
        var searchFrom = 0
        var matchedCharacters = 0
        words.forEach { word ->
            val token = word.text.replace(Regex("\\s+"), " ").trim()
            if (token.isEmpty()) return@forEach
            // A capitalized first occurrence may precede an exact lower-case repeat.
            val start = text.indexOf(token, searchFrom, ignoreCase = true)
            if (start < 0) return false
            matchedCharacters += token.count { !it.isWhitespace() }
            searchFrom = start + token.length
        }
        val visibleCharacters = text.count { !it.isWhitespace() }.coerceAtLeast(1)
        return matchedCharacters.toFloat() / visibleCharacters >= MIN_TIMED_WORD_TEXT_COVERAGE
    }

    private fun clean(text: String): String =
        text
            .replace(Regex("<[^>]+>"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun separator(
        left: Char?,
        right: Char?,
    ): String {
        if (left == null || right == null || left.isWhitespace() || right.isWhitespace()) return ""
        return if (isCjk(left) || isCjk(right)) "" else " "
    }

    private fun isCjk(char: Char): Boolean =
        when (Character.UnicodeScript.of(char.code)) {
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL,
            -> true
            else -> false
        }

    internal fun splitLongSegments(
        segments: List<SubtitleSegment>,
        maxCharacters: Int = SPLIT_SENTENCE_MAX_CHARACTERS,
    ): List<SubtitleSegment> {
        if (segments.isEmpty()) return emptyList()
        val output = mutableListOf<SubtitleSegment>()
        segments.forEach { segment ->
            val chunks = splitSentenceChunks(segment.originalText, maxCharacters)
            if (chunks.size <= 1) {
                output += segment
                return@forEach
            }
            // Misaligned word timings must not leave an unsplit long row; estimate instead.
            output += buildSplitSegments(segment, chunks).takeIf { it.size > 1 } ?: estimateSplitSegments(segment, chunks)
        }
        // The transcript list keys segments by id, so every output segment must
        // carry a unique fresh id; keeping original ids would collide once one
        // parent's chunk ids overlap another unsplit segment's id.
        return output.mapIndexed { index, segment -> segment.copy(id = index.toLong()) }
    }

    /**
     * Auto captions often end one sentence and start the next inside the same cue
     * ("…the price. Even at, look at"). Cut such segments at interior sentence ends,
     * keeping real word timings, so translation units never straddle two sentences.
     */
    internal fun splitAtSentenceEnds(segments: List<SubtitleSegment>): List<SubtitleSegment> =
        segments.flatMap { segment ->
            val sentences =
                segment.originalText
                    .split(sentenceBreak)
                    .map(String::trim)
                    .filter(String::isNotEmpty)
            if (sentences.size <= 1) listOf(segment) else buildSplitSegments(segment, sentences)
        }

    /** Splits [text] into short chunks at sentence ends, then clause marks, then word edges. */
    internal fun splitSentenceChunks(
        text: String,
        maxCharacters: Int,
    ): List<String> {
        val safeMax = maxCharacters.coerceAtLeast(16)
        if (isMostlyJapaneseOrChinese(text)) return splitCjkChunks(text, cjkMaxCharacters(safeMax))
        val pieces = mutableListOf<String>()
        text.split(sentenceBreak).forEach { sentence ->
            val trimmed = sentence.trim()
            if (trimmed.isEmpty()) return@forEach
            if (trimmed.length <= safeMax) {
                pieces += trimmed
                return@forEach
            }
            trimmed.split(clauseBreak).forEach { clause ->
                val cleanClause = clause.trim()
                if (cleanClause.isEmpty()) return@forEach
                pieces += wrapAtWordEdges(cleanClause, safeMax)
            }
        }
        return mergeTinyTrailingChunk(pieces, safeMax)
    }

    /**
     * Japanese and Chinese rows: a glyph is about twice as wide as a Latin letter, so rows hold half as
     * many characters. Cuts follow 、，。 first, then a kana-to-kanji (or katakana) change, which
     * usually starts a new word, and only then a fixed width. A very short clause ("でも、") shares a
     * row with its neighbour when they fit together; other clauses keep a row each.
     */
    private fun splitCjkChunks(
        text: String,
        max: Int,
    ): List<String> {
        // Pieces keep their spaces until the end, so every row stays an exact slice of the sentence.
        val packed = mutableListOf<String>()
        text.split(cjkClauseBreak).flatMap { cutCjkClause(it, max) }.forEach { piece ->
            val last = packed.lastOrNull()
            if (last != null && joinsCjkPiece(last, piece, max)) packed[packed.lastIndex] = last + piece else packed += piece
        }
        return packed.map(String::trim).filter(String::isNotEmpty)
    }

    /** Spaces always join; otherwise a very short clause joins its neighbour when both fit and no sentence ends between. */
    private fun joinsCjkPiece(
        last: String,
        piece: String,
        max: Int,
    ): Boolean {
        if (piece.isBlank() || last.isBlank()) return true
        val tiny = minOf(last.trim().length, piece.trim().length) < max / 3
        val fits = last.length + piece.length <= max
        return tiny && fits && last.trimEnd().last() !in CJK_SENTENCE_ENDS
    }

    private fun cutCjkClause(
        clause: String,
        max: Int,
    ): List<String> {
        if (clause.length <= max) return listOf(clause)
        val n = clause.length
        val rowCount = (n + max - 1) / max
        val target = n.toFloat() / rowCount
        val costs = IntArray(n + 1)
        val next = IntArray(n)
        for (i in n - 1 downTo 0) {
            if (Character.isLowSurrogate(clause[i])) {
                costs[i] = CJK_INVALID_CUT
                continue
            }
            val edge = if (i == 0) 0 else cjkCutCost(clause, i)
            var best = CJK_INVALID_CUT
            var bestEnd = minOf(n, i + max)
            for (end in i + 1..minOf(n, i + max)) {
                if (end < n && Character.isLowSurrogate(clause[end])) continue
                val tail = costs[end]
                if (tail >= CJK_INVALID_CUT) continue
                val width = end - i
                val diff = kotlin.math.abs(width - target)
                val tiny = if (width < max / 3) CJK_TINY_ROW_PENALTY else 0
                val score = tail + edge + CJK_ROW_COST + tiny + (diff * diff * 2).toInt()
                if (score < best) {
                    best = score
                    bestEnd = end
                }
            }
            costs[i] = best
            next[i] = bestEnd
        }
        val pieces = mutableListOf<String>()
        var start = 0
        while (start < n) {
            val end = next[start].coerceIn(start + 1, n)
            pieces += clause.substring(start, end)
            start = end
        }
        return pieces
    }

    /** Scores starting a new CJK row at [index]: clause particles beat modifier-noun and mid-word cuts. */
    private fun cjkCutCost(
        text: String,
        index: Int,
    ): Int {
        if (index <= 0 || index >= text.length) return CJK_MID_WORD_COST
        val before = text[index - 1]
        val after = text[index]
        if (before.isWhitespace() && !after.isWhitespace()) return 0
        if (after in CJK_NO_START_CHARS || after in KATAKANA_CONTINUATIONS) return CJK_FORBIDDEN_START_COST
        if (startsCjkWord(text, index)) return japaneseBoundaryCost(text, index)
        val beforeScript = Character.UnicodeScript.of(before.code)
        val afterScript = Character.UnicodeScript.of(after.code)
        val scriptSwitch =
            (beforeScript == Character.UnicodeScript.HAN && afterScript == Character.UnicodeScript.KATAKANA) ||
                (beforeScript == Character.UnicodeScript.KATAKANA && afterScript == Character.UnicodeScript.HAN)
        if (scriptSwitch) return CJK_SCRIPT_SWITCH_COST
        if (beforeScript == Character.UnicodeScript.HAN && afterScript == Character.UnicodeScript.HAN) {
            return chineseBoundaryCost(before, after)
        }
        return CJK_MID_WORD_COST
    }

    /** After a Japanese hiragana ending before kanji/katakana: clause particles score best, modifiers penalize. */
    private fun japaneseBoundaryCost(
        text: String,
        index: Int,
    ): Int {
        val prev2 = if (index >= 2) text.substring(index - 2, index) else ""
        val prev1 = text[index - 1]
        return when {
            prev2 in JAPANESE_CLAUSE_PARTICLES_2 -> 0
            prev1 in JAPANESE_CLAUSE_PARTICLES_1 -> 0
            prev1 == 'を' -> CJK_OBJECT_PARTICLE_COST
            prev1 in JAPANESE_MODIFIER_ENDINGS -> CJK_MODIFIER_BREAK_COST
            else -> CJK_WORD_START_COST
        }
    }

    /** In pure Han text without commas, lightly prefer natural clause markers and avoid breaking after 的/地/得. */
    private fun chineseBoundaryCost(
        before: Char,
        after: Char,
    ): Int =
        when {
            before in CHINESE_MODIFIER_MARKERS -> CJK_CHINESE_MODIFIER_COST
            before in CHINESE_CLAUSE_END_CHARS || after in CHINESE_CLAUSE_START_CHARS -> CJK_CHINESE_CLAUSE_COST
            else -> CJK_MID_WORD_COST
        }

    /** A kanji or katakana word after hiragana (a particle or verb ending) is a natural place to cut. */
    private fun startsCjkWord(
        text: String,
        index: Int,
    ): Boolean {
        if (index <= 0 || index >= text.length) return false
        val before = Character.UnicodeScript.of(text[index - 1].code)
        val after = text[index]
        val afterScript = Character.UnicodeScript.of(after.code)
        val katakanaWord = afterScript == Character.UnicodeScript.KATAKANA && after !in KATAKANA_CONTINUATIONS
        val wordStart = afterScript == Character.UnicodeScript.HAN || katakanaWord
        return before == Character.UnicodeScript.HIRAGANA && wordStart
    }

    /** Japanese or Chinese text (not Korean, which spaces its words and keeps the regular rules). */
    private fun isMostlyJapaneseOrChinese(text: String): Boolean {
        val letters = text.filter(Char::isLetter)
        if (letters.isEmpty()) return false
        val cjk =
            letters.count {
                when (Character.UnicodeScript.of(it.code)) {
                    Character.UnicodeScript.HAN,
                    Character.UnicodeScript.HIRAGANA,
                    Character.UnicodeScript.KATAKANA,
                    -> true
                    else -> false
                }
            }
        return cjk * 2 > letters.length
    }

    private fun mergeTinyTrailingChunk(
        pieces: List<String>,
        safeMax: Int,
    ): List<String> {
        // A lone dangling word reads worse than a slightly longer final chunk,
        // but never re-create an oversized chunk while doing so.
        if (pieces.size < 2) return pieces
        val last = pieces.last()
        if (last.length > safeMax / 4) return pieces
        val secondLast = pieces[pieces.size - 2]
        val glue = if (secondLast.lastOrNull()?.let(::isCjk) == true && last.firstOrNull()?.let(::isCjk) == true) "" else " "
        if (secondLast.length + glue.length + last.length > safeMax) return pieces
        return pieces.dropLast(2) + (secondLast + glue + last).trim()
    }

    private fun wrapAtWordEdges(
        text: String,
        safeMax: Int,
    ): List<String> {
        if (text.length <= safeMax) return listOf(text)
        val hasSpaces = text.any(Char::isWhitespace)
        if (!hasSpaces) {
            // CJK runs have no word boundaries; cut on fixed character windows.
            return text.chunked(safeMax)
        }
        val words = text.split(Regex("\\s+"))
        val wrapped = mutableListOf<String>()
        var current = StringBuilder()
        words.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            when {
                current.isNotEmpty() && candidate.length > safeMax -> {
                    wrapped += current.toString()
                    current = StringBuilder(word)
                }
                else -> current = StringBuilder(candidate)
            }
        }
        if (current.isNotEmpty()) wrapped += current.toString()
        return wrapped
    }

    /** Split on text identity so uneven speech retains its source timestamps. */
    internal fun buildSplitSegments(
        segment: SubtitleSegment,
        chunks: List<String>,
    ): List<SubtitleSegment> {
        if (segment.words.isEmpty()) return estimateSplitSegments(segment, chunks)
        val complete = completeTrailingWords(segment)
        if (complete.words.size != segment.words.size) return buildSplitSegments(complete, chunks)
        var cursor = 0
        val starts =
            segment.words.map { word ->
                val found = segment.originalText.indexOf(word.text.trim(), cursor, ignoreCase = true)
                if (found >= 0) cursor = found + word.text.trim().length
                found
            }
        if (starts.any { it < 0 }) return listOf(segment)
        var chunkCursor = 0
        val ends =
            chunks
                .dropLast(1)
                .map { chunk ->
                    val start = segment.originalText.indexOf(chunk, chunkCursor)
                    if (start >= 0) chunkCursor = start + chunk.length
                    chunkCursor
                }.filter { boundary ->
                    segment.words.indices.none { i ->
                        starts[i] < boundary && starts[i] +
                            segment.words[i]
                                .text
                                .trim()
                                .length > boundary
                    }
                }
        val boundaries = ends.filter { end -> starts.any { it >= end } }.distinct() + segment.originalText.length
        var textStart = 0
        var wordStart = 0
        val output = mutableListOf<SubtitleSegment>()
        boundaries.forEach { boundary ->
            val wordEnd = starts.indexOfFirst { it >= boundary }.let { if (it < 0) starts.size else it }
            if (wordEnd > wordStart) {
                val words = segment.words.subList(wordStart, wordEnd)
                val startMs = if (output.isEmpty()) segment.startMs else words.first().startMs
                val endMs = if (wordEnd == starts.size) segment.endMs else segment.words[wordEnd].startMs
                output +=
                    segment.copy(
                        startMs = startMs,
                        endMs = maxOf(endMs, words.last().endMs),
                        originalText = segment.originalText.substring(textStart, boundary).trim(),
                        translatedText = null,
                        words = words.toList(),
                    )
                textStart = boundary
                wordStart = wordEnd
            }
        }
        return output.ifEmpty { listOf(segment) }
    }

    private fun completeTrailingWords(segment: SubtitleSegment): SubtitleSegment {
        var end = 0
        segment.words.forEach { word ->
            val start = segment.originalText.indexOf(word.text.trim(), end, ignoreCase = true)
            if (start >= 0) end = start + word.text.trim().length
        }
        val suffix = segment.originalText.substring(end).trim()
        if (suffix.isBlank()) return segment
        return segment.copy(words = segment.words + estimateWordTimings(suffix, segment.words.last().endMs, segment.endMs))
    }

    /** Only captions without source-word timings use proportional estimates. */
    private fun estimateSplitSegments(
        segment: SubtitleSegment,
        chunks: List<String>,
    ): List<SubtitleSegment> {
        val total = chunks.sumOf { it.length }.coerceAtLeast(1)
        var consumed = 0L
        return chunks.mapIndexed { index, text ->
            val start = segment.startMs + (segment.endMs - segment.startMs) * consumed / total
            consumed += text.length
            val end =
                if (index == chunks.lastIndex) {
                    segment.endMs
                } else {
                    segment.startMs + (segment.endMs - segment.startMs) * consumed / total
                }
            segment.copy(
                startMs = start,
                endMs = end,
                originalText = text,
                translatedText = null,
                words = estimateWordTimings(text, start, end),
            )
        }
    }
}

internal const val SPLIT_SENTENCE_MAX_CHARACTERS = 48

/** Matches `MAX_SENTENCE_TAIL_CHARACTERS` in the translation units: the longest sentence end that joins the sentence before it. */
private const val SENTENCE_TAIL_MAX_CHARACTERS = 32

/** Japanese and Chinese rows hold half as many characters as [SPLIT_SENTENCE_MAX_CHARACTERS], never fewer than 12. */
internal fun cjkMaxCharacters(maxCharacters: Int): Int = (maxCharacters / 2).coerceAtLeast(12)

private const val CJK_SENTENCE_ENDS = "。！？!?"

/** Long-vowel marks and small katakana continue the previous sound, so a row never starts with one. */
private const val KATAKANA_CONTINUATIONS = "ーァィゥェォッャュョヮヵヶ"

/** Small hiragana and closing punctuation never begin a new CJK row when another cut exists. */
private const val CJK_NO_START_CHARS = "ぁぃぅぇぉっゃゅょゎ」』）)】》、，。！？!?…・"

/** Japanese two-character clause particles and conjunctions that make clean phrase endings. */
private val JAPANESE_CLAUSE_PARTICLES_2 =
    setOf("とか", "ので", "のに", "から", "けど", "まで", "より", "ても", "でも", "って", "ため")

/** Japanese single-character particles marking topic, subject, location, or time boundaries. */
private const val JAPANESE_CLAUSE_PARTICLES_1 = "はがでにともへや"

/** Hiragana endings that attach directly to the following noun (素敵な場所, 日本の観光地, 行った時). */
private const val JAPANESE_MODIFIER_ENDINGS = "のないただっんる"

/** Chinese structural particles that modify the following word and should not dangle at a row end. */
private const val CHINESE_MODIFIER_MARKERS = "的地得"

/** Chinese aspect/modal particles that commonly end a clause. */
private const val CHINESE_CLAUSE_END_CHARS = "了着过吗呢吧"

/** Chinese conjunctions and prepositions that commonly start a clause. */
private const val CHINESE_CLAUSE_START_CHARS = "但而并却就才都也还在把被给和与"

private const val CJK_INVALID_CUT = 100_000_000
private const val CJK_ROW_COST = 400
private const val CJK_TINY_ROW_PENALTY = 140
private const val CJK_OBJECT_PARTICLE_COST = 25
private const val CJK_WORD_START_COST = 35
private const val CJK_MODIFIER_BREAK_COST = 75
private const val CJK_SCRIPT_SWITCH_COST = 90
private const val CJK_CHINESE_CLAUSE_COST = 180
private const val CJK_MID_WORD_COST = 250
private const val CJK_CHINESE_MODIFIER_COST = 290
private const val CJK_FORBIDDEN_START_COST = 600

/** A row may end after 、，。 and similar marks; the mark stays with the text before it. */
private val cjkClauseBreak = Regex("(?<=[、，,；;：:。！？!?])")

// Keep Android's regex engine happy: every lookbehind has a fixed width.
// The previous `*` inside lookbehind could throw PatternSyntaxException at runtime.
// Japanese and Chinese put no space after 。！？, so the last form breaks right after the mark
// unless a closing quote or bracket follows.
private val sentenceBreak =
    Regex(
        "(?<=[.!?。！？…])\\s+|(?<=[.!?。！？…][\\\"'’”)])\\s+|(?<=[。！？])(?=[^\\s」』）)\\\"'’”。！？…])",
    )
private val clauseBreak = Regex("(?<=[,;:])\\s+")
