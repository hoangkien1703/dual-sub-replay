package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer

/**
 * Spoken-word highlight for creator-written captions (owner pick 2026-12-06, see
 * docs/specs/2026-12-06-auto-caption-word-times.md). Creator tracks carry no word times, so the
 * highlight used to spread a line's time by letter count and fell behind or ran ahead whenever a
 * speaker sped up or slowed down. YouTube's auto-generated track of the same language times each
 * word from the audio; its words land within about 40 to 80 ms of the speech on real videos. The
 * creator's words are matched to those letter by letter and take their start times. A line that
 * matches too little keeps the old letter-count estimate.
 */
internal class AutoCaptionWordTimes(
    private val delegate: CaptionProvider,
    private val timeoutMs: Long = AUTO_WORD_TIMES_TIMEOUT_MS,
    private val enabled: () -> Boolean = { !RemoteSwitchState.switches.value.autoCaptionWordTimesOff },
) : CaptionProvider {
    override suspend fun fetch(
        videoId: String,
        preferredLanguages: List<String>,
        learningLanguage: String?,
        preferredTrack: String?,
    ): CaptionTrackResult {
        val track = delegate.fetch(videoId, preferredLanguages, learningLanguage, preferredTrack)
        val autoTrackId = companionAutoTrackId(track) ?: return track
        if (!enabled()) return track
        // The creator's lines never wait long for this: without the auto track they show as before.
        val auto =
            withTimeoutOrNull(timeoutMs) {
                try {
                    delegate.fetch(videoId, listOf(track.languageCode), learningLanguage, autoTrackId)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
            }
        if (auto == null || !auto.isGenerated || auto.trackId != autoTrackId) return track
        return track.copy(cues = borrowWordTimes(track.cues, auto.cues))
    }
}

/** How long a creator track waits for its auto-generated twin before showing without it. */
internal const val AUTO_WORD_TIMES_TIMEOUT_MS = 6_000L

/**
 * The id of the auto-generated track in [track]'s language when [track] is a creator-written
 * YouTube track without word times; null when there is nothing to borrow from or nothing to fix.
 */
internal fun companionAutoTrackId(track: CaptionTrackResult): String? {
    if (track.isGenerated || track.lyrics || track.trackId == AI_SUBTITLE_TRACK_ID || track.trackId == SONG_LYRICS_TRACK_ID) {
        return null
    }
    if (track.cues.isEmpty() || track.cues.any { it.words.isNotEmpty() }) return null
    val language = baseLanguageCode(track.languageCode)
    return track.availableLanguages
        .firstOrNull { it.generated && it.trackId.isNotBlank() && baseLanguageCode(it.code) == language }
        ?.trackId
}

private fun baseLanguageCode(code: String): String = code.substringBefore('-').lowercase()

/** How far around a creator line its spoken words are looked for in the auto track. */
internal const val BORROW_WINDOW_MS = 2_500L

/** A line takes the borrowed times only when at least this share of its words found one. */
internal const val MIN_BORROWED_WORD_SHARE = 0.5

/** Matched letters count only in runs of at least this many, so a stray shared letter is no anchor. */
private const val MIN_MATCH_RUN = 2

/** The time a letter takes at most when an auto-caption word's letters share its time. */
private const val MAX_LETTER_MS = 250L

/** Borrowed word starts stay at least this far apart, so every word gets a moment of highlight. */
private const val MIN_WORD_STEP_MS = 40L

/** One comparable letter: its normalized form and its time or position. */
private data class Sound(
    val letter: Char,
    val at: Long,
)

/**
 * [manual] with word times taken from [auto] (YouTube's auto-generated track of the same video and
 * language). Only cues without word times change; each keeps its own text, and its words are the
 * same ones [estimateWordTimings] would make, so the merger accepts them as the cue's timing.
 */
internal fun borrowWordTimes(
    manual: List<RawCaptionCue>,
    auto: List<RawCaptionCue>,
): List<RawCaptionCue> {
    val sounds = autoCaptionSounds(auto)
    if (sounds.isEmpty()) return manual
    val heard = HeardSounds(sounds)
    val ordered = manual.sortedBy(RawCaptionCue::startMs)
    val speechEnds = SubtitleMerger.cueSpeechEnds(ordered)
    val timed =
        ordered.mapIndexed { index, cue ->
            if (cue.words.isNotEmpty() || cue.endMs <= cue.startMs) return@mapIndexed cue
            val words = borrowedCueWords(cue, speechEnds[index], heard)
            if (words.isEmpty()) cue else cue.copy(words = words)
        }
    // The merger sorts again; keep the caller's order for anything that relies on it.
    return if (ordered == manual) timed else manual.map { cue -> timed[ordered.indexOf(cue)] }
}

/**
 * The letters of every auto-caption word that YouTube timed one by one, in time order. A line YouTube
 * sent as one phrase has no word times (the parser leaves its words empty), so it lends nothing.
 */
private fun autoCaptionSounds(auto: List<RawCaptionCue>): List<Sound> =
    auto
        .flatMap { it.words }
        .sortedBy(SubtitleWord::startMs)
        .flatMap { word ->
            val letters = comparableLetters(word.text).map { it.first }
            val step = if (letters.isEmpty()) 0L else ((word.endMs - word.startMs) / letters.size).coerceIn(0L, MAX_LETTER_MS)
            letters.mapIndexed { index, letter -> Sound(letter, word.startMs + step * index) }
        }

/**
 * Finds the letters heard in a stretch of time without reading the whole video's letters again for every
 * line, which took over a second on a three-hour video. Letters of overlapping words can be slightly out
 * of time order, so the search uses the latest time so far and the earliest time still to come, both of
 * which only ever rise.
 */
private class HeardSounds(
    private val sounds: List<Sound>,
) {
    private val latestSoFar = LongArray(sounds.size)
    private val earliestToCome = LongArray(sounds.size)

    init {
        var latest = Long.MIN_VALUE
        for (index in sounds.indices) {
            latest = maxOf(latest, sounds[index].at)
            latestSoFar[index] = latest
        }
        var earliest = Long.MAX_VALUE
        for (index in sounds.indices.reversed()) {
            earliest = minOf(earliest, sounds[index].at)
            earliestToCome[index] = earliest
        }
    }

    fun between(
        fromMs: Long,
        toMs: Long,
    ): List<Sound> {
        val first = firstAtLeast(latestSoFar, fromMs)
        val end = firstAtLeast(earliestToCome, toMs + 1)
        return if (first >= end) emptyList() else sounds.subList(first, end).filter { it.at in fromMs..toMs }
    }

    /** The first index whose value is [target] or later, or the array's size. */
    private fun firstAtLeast(
        rising: LongArray,
        target: Long,
    ): Int {
        var low = 0
        var high = rising.size
        while (low < high) {
            val middle = (low + high).ushr(1)
            if (rising[middle] < target) low = middle + 1 else high = middle
        }
        return low
    }
}

/** The cue's words with borrowed start times, or empty when too few of them matched. */
private fun borrowedCueWords(
    cue: RawCaptionCue,
    speechEndMs: Long,
    heard: HeardSounds,
): List<SubtitleWord> {
    val text =
        cue.text
            .replace(TAG, "")
            .replace(SPACES, " ")
            .trim()
    val tokens = timingTokens(text)
    if (tokens.isEmpty() || speechEndMs <= cue.startMs) return emptyList()
    val written = comparableLetters(text).map { (letter, index) -> Sound(letter, index.toLong()) }
    val window = heard.between(cue.startMs - BORROW_WINDOW_MS, speechEndMs + BORROW_WINDOW_MS)
    val letterTimes = matchLetters(written, window)
    // Each token's place in the text, as the merger finds it.
    var searchFrom = 0
    val starts =
        tokens.map { token ->
            val at = text.indexOf(token, searchFrom).takeIf { it >= 0 } ?: return emptyList()
            searchFrom = at + token.length
            (at until at + token.length).firstNotNullOfOrNull(letterTimes::get)
        }
    val spoken = tokens.count { token -> token.any(Char::isLetterOrDigit) }
    val borrowed = starts.count { it != null }
    if (spoken == 0 || borrowed < spoken * MIN_BORROWED_WORD_SHARE) return emptyList()
    return wordsFromStarts(tokens, fillGaps(starts, cue.startMs, speechEndMs), cue.startMs, speechEndMs)
}

/**
 * The time of each written letter (by its index in the text) that matched a heard letter: the
 * longest common subsequence of the two, keeping only runs of [MIN_MATCH_RUN] or more.
 */
private fun matchLetters(
    written: List<Sound>,
    heard: List<Sound>,
): Map<Int, Long> {
    val rows = written.size
    val columns = heard.size
    if (rows == 0 || columns == 0) return emptyMap()
    val lengths = Array(rows + 1) { IntArray(columns + 1) }
    for (row in rows - 1 downTo 0) {
        for (column in columns - 1 downTo 0) {
            lengths[row][column] =
                if (written[row].letter == heard[column].letter) {
                    lengths[row + 1][column + 1] + 1
                } else {
                    maxOf(lengths[row + 1][column], lengths[row][column + 1])
                }
        }
    }
    val pairs = mutableListOf<Pair<Int, Int>>()
    var row = 0
    var column = 0
    while (row < rows && column < columns) {
        when {
            written[row].letter == heard[column].letter -> pairs += (row++ to column++)
            lengths[row + 1][column] >= lengths[row][column + 1] -> row++
            else -> column++
        }
    }
    val times = mutableMapOf<Int, Long>()
    var runStart = 0
    for (index in 0..pairs.size) {
        val continues =
            index < pairs.size && index > runStart &&
                pairs[index].first == pairs[index - 1].first + 1 && pairs[index].second == pairs[index - 1].second + 1
        if (continues) continue
        if (index - runStart >= MIN_MATCH_RUN) {
            for (kept in runStart until index) {
                val (writtenIndex, heardIndex) = pairs[kept]
                times[written[writtenIndex].at.toInt()] = heard[heardIndex].at
            }
        }
        runStart = index
    }
    return times
}

/** Missing starts are spread evenly between their borrowed neighbours (the cue's ends at the edges). */
private fun fillGaps(
    starts: List<Long?>,
    cueStartMs: Long,
    speechEndMs: Long,
): List<Long> {
    val filled = LongArray(starts.size)
    var index = 0
    while (index < starts.size) {
        val known = starts[index]
        if (known != null) {
            filled[index] = known
            index++
            continue
        }
        val gapEnd = (index until starts.size).firstOrNull { starts[it] != null } ?: starts.size
        val before = if (index == 0) cueStartMs else filled[index - 1]
        val after = if (gapEnd < starts.size) checkNotNull(starts[gapEnd]) else speechEndMs
        val slots = gapEnd - index + 1
        for (gap in index until gapEnd) filled[gap] = before + (after - before) * (gap - index + 1) / slots
        index = gapEnd
    }
    return filled.toList()
}

/**
 * Words that never go back in time, start inside the cue and leave each word [MIN_WORD_STEP_MS];
 * empty when the cue is too short for that, so the line keeps its estimate.
 */
private fun wordsFromStarts(
    tokens: List<String>,
    starts: List<Long>,
    cueStartMs: Long,
    speechEndMs: Long,
): List<SubtitleWord> {
    val fixed = LongArray(starts.size)
    starts.forEachIndexed { index, start ->
        val earliest = if (index == 0) cueStartMs else fixed[index - 1] + MIN_WORD_STEP_MS
        fixed[index] = maxOf(start, earliest)
    }
    // Words pushed past the line's speech end are pulled back, keeping the same spacing from the end.
    for (index in fixed.indices.reversed()) {
        val latest = if (index == fixed.lastIndex) speechEndMs - MIN_WORD_STEP_MS else fixed[index + 1] - MIN_WORD_STEP_MS
        fixed[index] = minOf(fixed[index], latest)
    }
    if (fixed.first() < cueStartMs) return emptyList()
    return tokens.mapIndexed { index, token ->
        val end = if (index == tokens.lastIndex) speechEndMs else fixed[index + 1]
        SubtitleWord(token, fixed[index], end)
    }
}

/**
 * The letters and digits of [text] in a form both tracks share (full-width to plain, lower case,
 * katakana as hiragana), each with the index of the character it came from.
 */
internal fun comparableLetters(text: String): List<Pair<Char, Int>> {
    val letters = mutableListOf<Pair<Char, Int>>()
    text.forEachIndexed { index, character ->
        Normalizer.normalize(character.toString(), Normalizer.Form.NFKC).lowercase().forEach { normalized ->
            if (normalized.isLetterOrDigit()) {
                val letter = if (normalized in 'ァ'..'ヶ') normalized - KATAKANA_TO_HIRAGANA else normalized
                letters += letter to index
            }
        }
    }
    return letters
}

private const val KATAKANA_TO_HIRAGANA = 0x60
private val TAG = Regex("<[^>]+>")
private val SPACES = Regex("\\s+")
