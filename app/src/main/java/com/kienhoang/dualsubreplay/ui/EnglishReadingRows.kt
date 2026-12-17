package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SPLIT_SENTENCE_MAX_CHARACTERS
import com.kienhoang.dualsubreplay.data.SubtitleMerger
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.wordCore

private val token = Regex("\\S+")
private val openWords =
    setOf(
        "a",
        "an",
        "the",
        "this",
        "my",
        "his",
        "her",
        "our",
        "your",
        "their",
        "its",
        "to",
        "of",
        "at",
        "on",
        "by",
        "for",
        "with",
        "in",
        "from",
        "into",
        "alongside",
        "through",
        "without",
        "is",
        "was",
        "are",
        "were",
        "has",
        "have",
        "will",
        "can",
        "would",
        "i",
        "im",
        "we",
        "they",
    )
private val connectors = setOf("and", "but", "or", "so", "because", "although", "while", "when", "if", "which", "then")
private val phrases = setOf("with", "from", "into", "before", "after", "without", "through", "until", "alongside")

/** Plan every cut together so that saving a word on the first row can rescue a stranded last row. */
internal fun englishReadingRows(
    sentence: SubtitleSegment,
    format: CaptionFormat,
): List<SubtitleSegment> {
    val text = sentence.originalText
    val whole = format == CaptionFormat.WHOLE_SENTENCE
    val target = if (whole) MAX_UNIT_CHARACTERS * 2 / 3 else SPLIT_SENTENCE_MAX_CHARACTERS
    if (text.length <= (if (whole) MAX_UNIT_CHARACTERS else target)) return listOf(sentence)
    val tokens = token.findAll(text).toList()
    if (tokens.size < 2) return listOf(sentence)
    val timed =
        sentence.words.takeIf { words ->
            words.size == tokens.size && words.indices.all { wordCore(words[it].text) == wordCore(tokens[it].value) }
        }
    val costs = IntArray(tokens.size + 1)
    val next = IntArray(tokens.size)
    for (i in tokens.indices.reversed()) {
        val pause = if (timed != null && i > 0) timed[i].startMs - timed[i - 1].endMs else 0L
        val edge = if (i == 0) 0 else cutCost(tokens[i - 1].value, tokens[i].value, pause)
        costs[i] = Int.MAX_VALUE
        for (j in i until tokens.size) {
            val width = tokens[j].range.last - tokens[i].range.first + 1
            if (width > target * 5 / 4 && j > i) break
            val slack = (target - width) * 10 / target
            val orphan = if (i == j) 120 else 0
            val cost = costs[j + 1] + edge + orphan + slack * slack + (width - target).coerceAtLeast(0) * 4
            if (cost < costs[i]) {
                costs[i] = cost
                next[i] = j + 1
            }
        }
    }
    val chunks = mutableListOf<String>()
    var i = 0
    while (i < tokens.size) {
        chunks += text.substring(tokens[i].range.first, tokens[next[i] - 1].range.last + 1)
        i = next[i]
    }
    // A timestamp may cover several words. Never invent a highlight inside such an anchor.
    return SubtitleMerger.buildSplitSegments(sentence, chunks)
}

private fun cutCost(
    previous: String,
    current: String,
    pause: Long,
): Int {
    val left = wordCore(previous)
    val right = wordCore(current)
    return when {
        previous.last() in ",;:—" -> 0
        left in openWords || left in connectors -> 180
        previous.endsWith("'s") || previous.endsWith("’s") -> 145
        right in connectors -> 8
        pause >= 300 -> 15
        right in phrases -> 22
        else -> 55
    }
}
