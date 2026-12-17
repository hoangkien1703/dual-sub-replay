package com.kienhoang.dualsubreplay.data

enum class BreakStage { MANUAL, LANGUAGE, SHORT, PUNCTUATED, NO_MODEL, CACHED, RUNNING, STOPPED, FINISHED, RELOADING }

enum class BreakFailure { NO_REPLY, MALFORMED, WORD_MISMATCH, NO_STOP, TIMEOUT, SERVICE, CACHE }

/** Numbers, never video identifiers, credentials, caption text or raw provider errors. */
data class BreakProgress(
    val stage: BreakStage,
    val total: Int = 0,
    val cached: Int = 0,
    val part: Int = 0,
    val accepted: Int = 0,
    val failed: Int = 0,
    val failure: BreakFailure? = null,
)

/** On explicit reprocessing, keep the last accepted version until its replacement passes validation. */
internal fun preserveVerifiedBreaks(
    replacements: List<String?>,
    previous: List<String?>,
): List<String?> {
    require(replacements.size == previous.size)
    return replacements.mapIndexed { index, row -> row ?: previous[index] }
}

internal fun rejectionReason(
    reply: String?,
    parsed: List<String>?,
    original: List<String>,
): BreakFailure =
    when {
        reply.isNullOrBlank() -> BreakFailure.NO_REPLY
        parsed.isNullOrEmpty() -> BreakFailure.MALFORMED
        punctuatedRows(original, parsed) == null -> BreakFailure.WORD_MISMATCH
        else -> BreakFailure.NO_STOP
    }

/** The current interval wins, including a gap just before the next cue. Recheck after every request. */
internal fun nearestChunk(
    cues: List<RawCaptionCue>,
    chunks: List<IntRange>,
    pending: List<Int>,
    positionMs: Long,
): Int =
    pending.minBy { index ->
        val start = cues[chunks[index].first].startMs
        val next = chunks.getOrNull(index + 1)?.let { cues[it.first].startMs }
        when {
            positionMs < start -> start - positionMs
            next != null && positionMs >= next -> positionMs - next + 1
            else -> 0L
        }
    }
