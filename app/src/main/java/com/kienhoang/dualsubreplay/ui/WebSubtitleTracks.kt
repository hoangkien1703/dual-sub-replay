package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.subtitleFileLanguage
import com.kienhoang.dualsubreplay.translation.TranslationLanguages

// A player may load every language at once. Keep only timed text, never signed URLs.
private const val MAX_WEB_TRACKS = 20
private const val MAX_TRACK_LINES = 5_000

/** A line cut in two at the end of a part goes on after at most this long. */
private const val CUT_LINE_GAP_MS = 50L
private const val LINES_AT_ONCE = 4
private val FILE_NUMBERS = Regex("""\d+""")
private val LANGUAGE_PARAM = Regex("""[?&](?:lang|language|srclang|locale)=([a-zA-Z_-]{2,16})(?:&|$)""", RegexOption.IGNORE_CASE)

internal fun webTrackLanguage(
    label: String,
    url: String = "",
): String? {
    languageToken(label)?.let { return it }
    val path = url.substringBefore('#')
    LANGUAGE_PARAM
        .find(path)
        ?.groupValues
        ?.get(1)
        ?.let(::languageToken)
        ?.let { return it }
    val file = path.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')
    // Common names include "movie.en-US.vtt" and "track_eng_3.ass".
    val parts = file.takeLast(160).split('.', '_', ' ').asReversed()
    return parts.firstNotNullOfOrNull(::languageToken)
        ?: file
            .takeLast(80)
            .split('-')
            .asReversed()
            .firstNotNullOfOrNull(::languageToken)
}

private fun languageToken(raw: String): String? {
    val tag = raw.trim().replace('_', '-')
    if (tag.length !in 2..40) return null
    return subtitleFileLanguage("track.$tag.vtt")?.let(TranslationLanguages::normalize)
        ?: TranslationLanguages.findByName(tag)?.code
}

/** Where a subtitle file came from: its address without the query and the file's own numbers, alike for all parts of a track. */
internal fun webTrackSource(url: String): String {
    val path = url.substringBefore('#').substringBefore('?')
    return path.substringBeforeLast('/', "") + "/" + path.substringAfterLast('/').replace(FILE_NUMBERS, "#")
}

/**
 * Puts a new part of a track beside the parts already here, so a player that sends its subtitles minute by
 * minute builds up one list. When most of [part] says something else at the same times it is another track
 * (the next episode, another version) and replaces [known]. Returns [known] itself when nothing changed.
 */
internal fun joinTrackParts(
    known: List<RawCaptionCue>,
    part: List<RawCaptionCue>,
): List<RawCaptionCue> {
    val fresh = foldRepeats(part)
    if (known.isEmpty() || fresh.isEmpty()) return fresh.ifEmpty { known }
    val sharing = linesSharingTime(known, fresh)
    // Two people may speak at once, so a line the other part has too clashes with nothing.
    val repeated = mutableSetOf<RawCaptionCue>()
    known.forEachIndexed { index, old -> sharing[index].filterTo(repeated) { it.text == old.text } }
    val clashing = sharing.flatten().toSet() - repeated
    if (clashing.size * 2 > fresh.size) return fresh
    val kept = known.filterIndexed { index, old -> sharing[index].none { it in clashing && it.text != old.text } }
    val joined = foldRepeats(kept + fresh).takeLast(MAX_TRACK_LINES)
    return if (joined == known) known else joined
}

/** For each line of [known], the lines of [fresh] said at the same time. Both are in order. */
private fun linesSharingTime(
    known: List<RawCaptionCue>,
    fresh: List<RawCaptionCue>,
): List<List<RawCaptionCue>> {
    var from = 0
    return known.map { old ->
        while (from < fresh.size && fresh[from].endMs <= old.startMs) from++
        (from until fresh.size)
            .asSequence()
            .map(fresh::get)
            .takeWhile { it.startMs < old.endMs }
            .filter { it.sharesTimeWith(old) }
            .toList()
    }
}

/** In order of time, with a line that both parts have, or that was cut in two where a part ends, once. */
private fun foldRepeats(cues: List<RawCaptionCue>): List<RawCaptionCue> {
    val lines = ArrayList<RawCaptionCue>(cues.size)
    for (cue in cues.sortedBy { it.startMs }) {
        val nearby = lines.lastIndex downTo (lines.size - LINES_AT_ONCE).coerceAtLeast(0)
        val index = nearby.firstOrNull { lines[it].text == cue.text && cue.startMs <= lines[it].endMs + CUT_LINE_GAP_MS }
        when {
            index == null -> lines += cue
            cue.endMs > lines[index].endMs -> lines[index] = lines[index].copy(endMs = cue.endMs)
        }
    }
    return lines
}

private fun RawCaptionCue.sharesTimeWith(other: RawCaptionCue): Boolean {
    val shared = minOf(endMs, other.endMs) - maxOf(startMs, other.startMs)
    return shared * 2 >= minOf(endMs - startMs, other.endMs - other.startMs)
}

/** Whether [part], from another place, is this track too: where both have lines, they say the same. */
private fun List<RawCaptionCue>.agreesWith(part: List<RawCaptionCue>): Boolean {
    if (isEmpty() || part.isEmpty()) return false
    val endMs = maxOf { it.endMs }
    val inside = part.filter { it.startMs < endMs && it.endMs > first().startMs }
    val matched = linesSharingTime(this, inside).flatMapIndexed { index, lines -> lines.filter { it.text == this[index].text } }
    return matched.toSet().containsAll(inside)
}

private fun List<RawCaptionCue>.movedBy(ms: Long): List<RawCaptionCue> =
    if (ms == 0L) this else map { it.copy(startMs = it.startMs + ms, endMs = it.endMs + ms) }

/** The timed lines of a page's videos. One language can have several tracks, such as one with sounds written out. */
internal class WebSubtitleTracks {
    private class Track(
        val language: String?,
        source: String,
    ) {
        val sources = mutableSetOf(source)
        var cues = emptyList<RawCaptionCue>()

        /** The earliest stream clock of its parts: where the stream, and so the video, begins. */
        var startClockMs: Long? = null

        /** [part] with times of the whole video, when its own count from the start of the part. */
        fun onVideoTime(
            part: List<RawCaptionCue>,
            clockMs: Long?,
        ): List<RawCaptionCue> {
            if (clockMs == null) return part
            val start = startClockMs ?: clockMs
            if (clockMs < start) cues = cues.movedBy(start - clockMs)
            startClockMs = minOf(start, clockMs)
            return part.movedBy((clockMs - start).coerceAtLeast(0L))
        }
    }

    private val tracks = mutableListOf<Track>()

    fun clear() = tracks.clear()

    /**
     * Adds [cues], a whole track or a part of one. [source] tells apart tracks of one [language], and
     * [clockMs] is the part's place in its stream (see `webVttClockMs`), also of a part without lines.
     */
    fun put(
        language: String?,
        cues: List<RawCaptionCue>,
        preferred: String?,
        source: String = "",
        clockMs: Long? = null,
    ) {
        val sameLanguage = tracks.filter { it.language == language }
        val track =
            sameLanguage.lastOrNull { source in it.sources }
                ?: sameLanguage.lastOrNull { it.cues.agreesWith(cues) }?.also { it.sources += source }
                ?: Track(language, source).also { begin(it, preferred) }
        val part = track.onVideoTime(cues, clockMs)
        track.cues = joinTrackParts(track.cues, part)
    }

    private fun begin(
        track: Track,
        preferred: String?,
    ) {
        if (tracks.size >= MAX_WEB_TRACKS) tracks.remove(tracks.firstOrNull { it.language != preferred } ?: tracks.first())
        tracks += track
    }

    /** Of the tracks in one language, the one that came last: a player's own list, or the next video's, follows older files. */
    fun select(
        preferred: String?,
        target: String,
    ): Pair<String?, List<RawCaptionCue>>? {
        val ready = tracks.filter { it.cues.isNotEmpty() }
        val chosen =
            if (preferred != null) {
                ready.firstOrNull { it.language == preferred }
            } else {
                ready.firstOrNull { it.language != null && it.language != TranslationLanguages.normalize(target) } ?: ready.firstOrNull()
            } ?: return null
        return chosen.language to ready.last { it.language == chosen.language }.cues
    }
}
