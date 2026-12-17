package com.kienhoang.dualsubreplay.ui

private val replayConnectors = setOf("and", "but", "or", "so", "because", "although", "while", "when", "if", "then")

/** Allow WebView seek latency only on a long final anchor before another clause. Keep every word time. */
internal fun StudyTick.replayLead(line: Int): Long {
    if (!englishSenseGroups) return STUDY_PAUSE_LEAD_MS
    val segment = segments[line]
    val sentence = segment.sentence ?: return STUDY_PAUSE_LEAD_MS
    val cut = sentence.cuts.getOrNull(sentence.index) ?: return STUDY_PAUSE_LEAD_MS
    val last = segment.words.lastOrNull() ?: return STUDY_PAUSE_LEAD_MS
    if (segment.endMs - last.startMs < 900 || last.text.trim().length > 6) return STUDY_PAUSE_LEAD_MS
    val tail = sentence.text.drop(cut).trimStart()
    return when (tail.substringBefore(' ').lowercase()) {
        "where", "which", "who" -> 350L
        in replayConnectors -> 270L
        else -> STUDY_PAUSE_LEAD_MS
    }
}
