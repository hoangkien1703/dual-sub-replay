package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.SentenceSlice
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleStore
import com.kienhoang.dualsubreplay.translation.GOOGLE_RECHECK_INTERVAL_MS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class CaptionPlaybackRequest(
    val timeMs: Long = 0,
    val paused: Boolean = true,
    val enabled: Boolean = false,
    val seekGeneration: Long = 0,
    /** Raised by "Retry translation". After a failure, translation waits for this to change. */
    val translationAttempt: Long = 0,
)

/**
 * A short reason for the translation bar; translator errors can be empty or very technical, so
 * those show [fallback] (the localized "Translation is unavailable right now…" text) instead.
 */
internal fun translationFailureMessage(
    error: Exception,
    fallback: String,
): String =
    error.message?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_TRANSLATION_ERROR_LENGTH }
        ?: fallback

private const val MAX_TRANSLATION_ERROR_LENGTH = 160

/** The stored captions are showing and only their translation stopped, so a retry need not reload them. */
internal fun onlyTranslationFailed(state: DualSubUiState): Boolean =
    state.translationError != null && state.errorMessage == null && !state.liveFallback && state.segments.isNotEmpty()

/**
 * Better translations that arrive after rows already show one (Translate with AI: the AI's lines
 * replace Google's, owner request 2026-10-28). [version] changes whenever some arrive; [lookup]
 * returns the one for a text, or null.
 */
internal class TranslationUpgrades(
    val version: StateFlow<Long>,
    val aligned: ((SentenceSlice, String) -> List<String>?)? = null,
    val corrected: (String) -> Boolean = { false },
    val allowReference: Boolean = false,
    val lookup: (String) -> String?,
)

/**
 * [rows] with every sentence (or lone row) that [lookup] has a translation for showing it, cut into
 * its rows as [translateRow] does: by the row prefixes' translations when all are there. A sentence
 * already showing that translation keeps its rows as they are.
 */
internal fun withUpgrades(
    rows: List<SubtitleSegment>,
    aligned: ((SentenceSlice, String) -> List<String>?)? = null,
    allowReference: Boolean = true,
    corrected: (String) -> Boolean = { false },
    lookup: (String) -> String?,
): List<SubtitleSegment> {
    val sentences = HashSet<List<String>>()
    return rows.indices.fold(rows) { current, index ->
        val row = current[index]
        val texts = rowTranslationTexts(row)
        if (row.sentence != null && !sentences.add(texts)) return@fold current
        val translated = lookup(texts.first())?.trim() ?: return@fold current
        val manual = row.sentence?.semantic == true && corrected(texts.first())
        val verified = row.sentence?.takeIf { it.semantic && !manual }?.let { aligned?.invoke(it, translated) }
        if (verified != null) return@fold withTranslation(current, index, translated, verifiedRows = verified)
        val prefixes =
            row.sentence?.takeUnless { it.semantic && translated.hasHan() }?.let {
                texts
                    .drop(1)
                    .map(lookup)
                    .takeIf { found -> found.all { it != null } }
                    ?.filterNotNull()
            }
        if (!manual && prefixes == null && alreadyShows(current, row, translated)) return@fold current
        withTranslation(current, index, translated, prefixes, allowReference = allowReference, manual = manual)
    }
}

/** Whether every row of [row]'s sentence in [rows] is translated and together they read as part of [translated]. */
private fun alreadyShows(
    rows: List<SubtitleSegment>,
    row: SubtitleSegment,
    translated: String,
): Boolean {
    val sentence = row.sentence
    val parts =
        if (sentence == null) {
            listOf(row)
        } else {
            rows.filter { other -> other.sentence.let { it != null && it.text == sentence.text && it.cuts == sentence.cuts } }
        }
    if (parts.any { it.translatedText == null }) return false
    if (parts.any { it.sentenceReference }) return parts.all { it.sentenceReference && it.translatedText == translated }
    val shown = parts.joinToString("") { it.translatedText.orEmpty() }.filterNot(Char::isWhitespace)
    return shown.isNotEmpty() && shown in translated.filterNot(Char::isWhitespace)
}

/**
 * Event driven: sleeps when the window is ready or the app is backgrounded. A paused video still
 * gets its window translated (the current row, then the next minute), so lines show before play.
 *
 * Original rows keep following playback when translation fails: [onTranslationFailure] reports the
 * error once, and no further row is translated until [CaptionPlaybackRequest.translationAttempt]
 * changes, so a failing model is not retried in a loop.
 *
 * [prefetch], when given, receives the texts of the next row and of the next minute's sentences first,
 * so an online engine can translate them in one request and [translate] then finds them cached.
 * [upgrades], when given, replace shown translations as they arrive, also while paused.
 *
 * [known], when given, fills rows entering the window with a translation kept from earlier windows,
 * so moving back never asks for them again. [retryAfterFailureMs], when given, tries again after
 * that long or at the next seek instead of waiting for "Retry translation".
 */
internal suspend fun translatePlaybackWindow(
    store: SubtitleStore,
    requests: StateFlow<CaptionPlaybackRequest>,
    translate: suspend (String) -> String,
    onTranslationFailure: (Exception) -> Unit = {},
    prefetch: (suspend (List<String>) -> Unit)? = null,
    upgrades: TranslationUpgrades? = null,
    known: ((Long) -> String?)? = null,
    retryAfterFailureMs: Long? = null,
    onWindow: (List<SubtitleSegment>, Boolean) -> Unit,
) {
    var indices = IntRange.EMPTY
    var rows = emptyList<SubtitleSegment>()
    var failedAttempt: Long? = null
    var upgradedAt: Long? = null
    while (true) {
        currentCoroutineContext().ensureActive()
        val request = requests.value
        if (!request.enabled) {
            requests.first { it != request }
            continue
        }
        val nextIndices = store.windowIndices(request.timeMs)
        if (nextIndices != indices) {
            val previous = rows.associateBy { it.id }
            rows =
                withContext(Dispatchers.IO) { store.read(nextIndices) }.map { row ->
                    row.copy(
                        translatedText = previous[row.id]?.translatedText ?: known?.invoke(row.id),
                        sentenceReference = previous[row.id]?.sentenceReference == true,
                    )
                }
            indices = nextIndices
            upgradedAt = null
        }
        // Reading disk can suspend across a seek. Never show the old position afterwards.
        if (requests.value != request) continue
        if (upgrades != null && upgrades.version.value != upgradedAt) {
            upgradedAt = upgrades.version.value
            rows = withUpgrades(rows, upgrades.aligned, upgrades.allowReference, upgrades.corrected, upgrades.lookup)
        }
        val next = nextWindowTranslation(rows, request).takeIf { failedAttempt != request.translationAttempt }
        onWindow(rows, next != null)
        if (next == null) {
            if (upgrades == null) {
                requests.first { it != request }
            } else {
                combine(requests, upgrades.version) { now, version -> now != request || version != upgradedAt }.first { it }
            }
            continue
        }
        rows =
            try {
                prefetch?.invoke(upcomingTranslationTexts(rows, next))
                translateRow(rows, next, translate, upgrades)
            } catch (error: Exception) {
                // Cancelling this loop still ends it; a translator error only stops translating.
                currentCoroutineContext().ensureActive()
                onTranslationFailure(error)
                if (retryAfterFailureMs == null) {
                    failedAttempt = request.translationAttempt
                } else {
                    onWindow(rows, false)
                    waitToRetry(requests, request, retryAfterFailureMs)
                }
                continue
            }
        // An in-flight task may finish after a seek/pause. Cache it, but never publish at the wrong position.
        if (requests.value.enabled && requests.value.seekGeneration == request.seekGeneration) {
            onWindow(rows, nextWindowTranslation(rows, requests.value) != null)
        }
    }
}

/** Waits [ms], or less when the video seeks, translation is retried or turned off, after a failed row. */
private suspend fun waitToRetry(
    requests: StateFlow<CaptionPlaybackRequest>,
    failed: CaptionPlaybackRequest,
    ms: Long,
) {
    withTimeoutOrNull(ms) {
        requests.first {
            !it.enabled || it.seekGeneration != failed.seekGeneration || it.translationAttempt != failed.translationAttempt
        }
    }
}

/** Translates row [index] through its whole sentence. A failed prefix only loses the finer row split. */
private suspend fun translateRow(
    rows: List<SubtitleSegment>,
    index: Int,
    translate: suspend (String) -> String,
    upgrades: TranslationUpgrades?,
): List<SubtitleSegment> {
    val sentence = rows[index].sentence
    val texts = rowTranslationTexts(rows[index])
    val initial = upgrades?.lookup?.invoke(texts.first()) ?: translate(texts.first()).trim()
    // The user may have completed a translation while the base engine was suspended.
    val translated = if (upgrades?.corrected?.invoke(texts.first()) == true) upgrades.lookup(texts.first()) ?: initial else initial
    if (sentence?.semantic == true && translated.hasHan()) {
        val verified = upgrades?.aligned?.invoke(sentence, translated)
        return withTranslation(
            rows,
            index,
            translated,
            verifiedRows = verified,
            allowReference = upgrades?.allowReference == true,
            manual = upgrades?.corrected?.invoke(sentence.text) == true,
        )
    }
    // Translating each row's sentence prefix locates where that row ends in the full translation.
    val prefixes =
        try {
            sentence?.let { texts.drop(1).map { prefix -> translate(prefix) } }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            null // Split the sentence's translation proportionally instead.
        }
    currentCoroutineContext().ensureActive()
    return withTranslation(rows, index, translated, prefixes)
}

/** What translating [row] sends: its whole sentence, then each row's sentence prefix (or just the row's text). */
internal fun rowTranslationTexts(row: SubtitleSegment): List<String> {
    val sentence = row.sentence ?: return listOf(row.originalText)
    return listOf(sentence.text) + sentence.cuts.map { cut -> sentence.text.substring(0, cut).trim() }
}

/** How far past the row being translated an online engine translates in the same request. */
internal const val PREFETCH_AHEAD_MS = 60_000L

/**
 * The texts of row [index] and of every later untranslated sentence that starts within [aheadMs] of
 * it (in practice the next minute of the window), each sentence once.
 */
internal fun upcomingTranslationTexts(
    rows: List<SubtitleSegment>,
    index: Int,
    aheadMs: Long = PREFETCH_AHEAD_MS,
): List<String> {
    val horizon = rows[index].startMs + aheadMs
    val upcoming = (index..rows.lastIndex).map(rows::get).takeWhile { it.startMs <= horizon }
    return translationTexts(upcoming.filterIndexed { position, row -> position == 0 || row.translatedText == null })
}

/** Everything translating [rows] sends: each sentence (or lone row) once, with its row prefixes. */
internal fun translationTexts(rows: List<SubtitleSegment>): List<String> =
    rows.distinctBy { it.sentence?.text ?: it.originalText }.flatMap(::rowTranslationTexts).distinct()

/** How far ahead the online engine translates in the background, past the [PREFETCH_AHEAD_MS] the window asks for. */
internal const val BACKGROUND_PREFETCH_AHEAD_MS = 5 * 60_000L

/** The wait before each background request, so filling minutes 2 to 5 never sends a burst. */
internal const val BACKGROUND_PREFETCH_PAUSE_MS = 3_000L

/** Once everything ahead is translated, the background waits for this much playback (or a seek) before looking again. */
internal const val BACKGROUND_PREFETCH_STEP_MS = 30_000L

/** While Google keeps refusing, the background pause doubles up to this (owner request 2026-10-30). */
internal const val MAX_BACKGROUND_PREFETCH_PAUSE_MS = 60_000L

/** A background step that keeps failing rests twice as long each time, up to this. */
internal const val MAX_BACKGROUND_REST_MS = 16 * 60_000L

/**
 * The pause before a background request: [baseMs] (3 s, or a remote switch's slower pace), doubled
 * for each request in a row Google refused somewhere, so a busy shared address is not pressed harder.
 */
internal fun backgroundPrefetchPauseMs(
    baseMs: Long,
    refusalStreak: Int,
): Long = (baseMs shl refusalStreak.coerceIn(0, 10)).coerceAtMost(maxOf(MAX_BACKGROUND_PREFETCH_PAUSE_MS, baseMs))

/** The rest after the [failures]th failed background step in a row: [restMs], then 2, 4 and 8 times it. */
internal fun backgroundRestMs(
    restMs: Long,
    failures: Int,
): Long = (restMs shl (failures - 1).coerceIn(0, 10)).coerceAtMost(maxOf(MAX_BACKGROUND_REST_MS, restMs))

/** Five minutes of speech is far fewer rows; this only bounds one read. */
private const val MAX_BACKGROUND_PREFETCH_ROWS = 400

/**
 * While the video plays, hands the sentences starting 1 to 5 minutes ahead to [fetch], one step at a
 * time with [pauseMs] before each. [fetch] sends one request for the texts not translated yet and
 * returns the texts it sent (none when all were translated); a text is handed over at most once, so a
 * line Google leaves blank is not asked again here. A failed step waits [restMs], doubling for each
 * failure in a row (see [backgroundRestMs]): the playing minute, not this prefetch, decides when
 * Google has stopped working. [pauseMs] is asked before each step, so it follows Google's refusals.
 */
internal suspend fun prefetchInBackground(
    store: SubtitleStore,
    requests: StateFlow<CaptionPlaybackRequest>,
    pauseMs: () -> Long = { BACKGROUND_PREFETCH_PAUSE_MS },
    restMs: Long = GOOGLE_RECHECK_INTERVAL_MS,
    fetch: suspend (List<String>) -> List<String>,
) {
    val sent = HashSet<String>()
    var failures = 0
    while (true) {
        delay(pauseMs())
        val request = requests.value
        if (!request.enabled || request.paused) {
            requests.first { it.enabled && !it.paused }
            continue
        }
        val fetched =
            try {
                val indices =
                    store.indicesBetween(
                        request.timeMs + PREFETCH_AHEAD_MS,
                        request.timeMs + BACKGROUND_PREFETCH_AHEAD_MS,
                        MAX_BACKGROUND_PREFETCH_ROWS,
                    )
                val rows = withContext(Dispatchers.IO) { store.read(indices) }
                fetch(translationTexts(rows).filterNot(sent::contains))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                delay(backgroundRestMs(restMs, ++failures))
                continue
            }
        failures = 0
        sent += fetched
        if (fetched.isEmpty()) {
            requests.first {
                it.seekGeneration != request.seekGeneration ||
                    it.timeMs !in request.timeMs until request.timeMs + BACKGROUND_PREFETCH_STEP_MS
            }
        }
    }
}

/**
 * A short row is translated through its whole sentence, so every row of that sentence (including
 * identical repeats in the window) receives its own slice of the one context-aware translation.
 */
internal fun withTranslation(
    rows: List<SubtitleSegment>,
    index: Int,
    translated: String,
    prefixTranslations: List<String>? = null,
    verifiedRows: List<String>? = null,
    allowReference: Boolean = true,
    manual: Boolean = false,
): List<SubtitleSegment> {
    val sentence = rows[index].sentence
    if (sentence == null) return rows.toMutableList().also { it[index] = it[index].copy(translatedText = translated) }
    val chinese = sentence.semantic && translated.hasHan()
    val location = if (allowReference && chinese && !manual) locationRows(sentence, translated) else null
    val slices =
        verifiedRows ?: location ?: if (chinese) {
            senseSlices(sentence, translated, prefixTranslations)
        } else {
            translationSlices(translated, sentence.text.length, sentence.cuts, prefixTranslations)
        }
    val reference =
        allowReference && chinese && verifiedRows == null && location == null &&
            (manual || !reliableLocalSlices(sentence, slices))
    return rows.map { row ->
        val other = row.sentence
        if (other != null && other.text == sentence.text && other.cuts == sentence.cuts) {
            row.copy(
                translatedText = if (reference) translated else slices.getOrElse(other.index) { "" },
                sentenceReference = reference,
            )
        } else {
            row
        }
    }
}

/**
 * The next row of the window to translate, also while paused (owner request 2026-10-27): the first
 * request carries the next minute, so a paused video gets that minute at once. Only the background
 * look-ahead of minutes 2 to 5 waits for playback.
 *
 * A video whose first line starts more than a minute in (a song's long intro, owner report
 * 2026-11-24) shows that line alone; it is translated too, or it says "Translating…" until playback
 * comes within a minute of it.
 */
internal fun nextWindowTranslation(
    rows: List<SubtitleSegment>,
    request: CaptionPlaybackRequest,
): Int? {
    if (!request.enabled || rows.isEmpty()) return null
    val current = nearestSegmentIndex(rows, request.timeMs)
    val ahead = request.timeMs + com.kienhoang.dualsubreplay.data.SUBTITLE_LOOK_AHEAD_MS
    val behind = request.timeMs - com.kienhoang.dualsubreplay.data.SUBTITLE_LOOK_BEHIND_MS
    // Current cue first, then upcoming speech, then rewind history. Gaps do not pull in distant cues.
    return (current..rows.lastIndex).firstOrNull {
        rows[it].translatedText == null && rows[it].startMs <= ahead && rows[it].endMs > request.timeMs
    } ?: (current downTo 0).firstOrNull {
        rows[it].translatedText == null && rows[it].endMs > behind && rows[it].startMs <= request.timeMs
    } ?: rows.indices.firstOrNull { rows.first().startMs > ahead && rows[it].translatedText == null }
}

/**
 * Rows [rows] dropped from the start of [previous] when the playback window slid forward, 0 for the
 * same window, or null when [rows] does not start inside [previous] (a seek, a reload, the first window).
 * Row ids are store indices, so equal ids are the same row in both windows.
 */
internal fun windowShift(
    previous: List<SubtitleSegment>,
    rows: List<SubtitleSegment>,
): Int? {
    val firstId = rows.firstOrNull()?.id ?: return null
    return previous.indexOfFirst { it.id == firstId }.takeIf { it >= 0 }
}
