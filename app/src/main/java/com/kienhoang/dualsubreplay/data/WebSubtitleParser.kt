package com.kienhoang.dualsubreplay.data

import java.util.Locale

private const val MAX_WEB_SUBTITLE_CHARS = 512 * 1024
private const val MAX_WEB_SUBTITLE_CUES = 5_000
private const val DEFAULT_CUE_DURATION_MS = 3_000L

private val VTT_OR_SRT_TIME_LINE =
    Regex("""^\s*((?:\d{1,2}:)?\d{1,2}:\d{1,2}(?:[.,]\d{1,3})?)\s*-->\s*((?:\d{1,2}:)?\d{1,2}:\d{1,2}(?:[.,]\d{1,3})?)""")
private val VTT_STREAM_CLOCK = Regex("""^X-TIMESTAMP-MAP=(.+)$""", RegexOption.MULTILINE)
private val STREAM_CLOCK_TICKS = Regex("""MPEGTS:(\d{1,12})""")
private val STREAM_CLOCK_LOCAL = Regex("""LOCAL:([\d:.]+)""")
private const val STREAM_TICKS_PER_MS = 90L
private val TTML_PARAGRAPH_REGEX =
    Regex("""<p\b([^>]*)>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val TTML_BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
private val WHITESPACE_REGEX = Regex("""\s+""")
private val SUBTITLE_URL_EXTENSIONS = listOf(".vtt", ".srt", ".ttml", ".dfxp", ".ass", ".ssa")
private val ASS_CONTENT_TYPES = setOf("text/ssa", "text/ass", "text/x-ssa", "text/x-ass", "application/x-ssa", "application/x-ass")
private val PREVIEW_CUE = Regex("""\S+#xywh=(?:pixel:)?\d+,\d+,\d+,\d+""", RegexOption.IGNORE_CASE)
private val ASS_TIME = Regex("""\d{1,2}:[0-5]\d:[0-5]\d\.\d{1,3}""")
private val ASS_BREAK = Regex("""\\[Nnh]""")
private val ASS_DRAWING = Regex("""\{[^{}]*\\p[1-9]""")

/** True when [url] or [contentType] looks like a WebVTT, SRT, ASS/SSA or TTML/DFXP subtitle track. */
internal fun isSubtitleResource(
    url: String,
    contentType: String? = null,
): Boolean {
    val type = contentType?.lowercase(Locale.US).orEmpty()
    if (
        type.contains("text/vtt") ||
        type.contains("application/ttml") ||
        type.contains("application/x-subrip") ||
        type.contains("text/srt") ||
        type.substringBefore(';').trim() in ASS_CONTENT_TYPES
    ) {
        return true
    }
    val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
    return SUBTITLE_URL_EXTENSIONS.any { path.endsWith(it) }
}

/**
 * Parses WebVTT (`.vtt`), SRT (`.srt`), ASS/SSA or TTML/DFXP (`.ttml`/`.xml`) subtitle payloads
 * intercepted from HTML5 web video players into sorted [RawCaptionCue] entries.
 */
internal fun parseWebSubtitleDocument(content: String): List<RawCaptionCue> {
    val clean =
        content
            .take(MAX_WEB_SUBTITLE_CHARS)
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
    if (clean.isEmpty()) return emptyList()
    val cues =
        when {
            clean.startsWith("[Script Info]", ignoreCase = true) || clean.startsWith("[Events]", ignoreCase = true) -> parseAssCues(clean)
            isTtmlDocument(clean) -> parseTtmlCues(clean)
            else -> parseVttOrSrtCues(clean.lines())
        }
    return cues
        .filter { it.text.isNotBlank() && it.startMs >= 0L }
        .sortedBy { it.startMs }
        .take(MAX_WEB_SUBTITLE_CUES)
}

/**
 * Where the times of a WebVTT part begin on the clock of its stream (HLS `X-TIMESTAMP-MAP`, RFC 8216 section 3.5),
 * or null without one. Parts whose own times start again from zero differ here, by how far apart they are.
 */
internal fun webVttClockMs(content: String): Long? {
    val map = VTT_STREAM_CLOCK.find(content.take(1_024).replace('\r', '\n'))?.groupValues?.get(1) ?: return null
    val ticks =
        STREAM_CLOCK_TICKS
            .find(map)
            ?.groupValues
            ?.get(1)
            ?.toLongOrNull() ?: return null
    val local =
        STREAM_CLOCK_LOCAL
            .find(map)
            ?.groupValues
            ?.get(1)
            ?.let(::subtitleTimeMs) ?: return null
    return ticks / STREAM_TICKS_PER_MS - local
}

private fun isTtmlDocument(text: String): Boolean {
    val head = text.take(512).lowercase(Locale.US)
    return head.contains("<tt") || head.contains("ttml") || (head.startsWith("<") && head.contains("<p "))
}

private fun parseVttOrSrtCues(lines: List<String>): List<RawCaptionCue> {
    val cues = ArrayList<RawCaptionCue>()
    var index = 0
    while (index < lines.size) {
        val match = VTT_OR_SRT_TIME_LINE.find(lines[index])
        index++
        if (match == null) continue
        val start = subtitleTimeMs(match.groupValues[1]) ?: continue
        val end = subtitleTimeMs(match.groupValues[2])
        val body = StringBuilder()
        while (index < lines.size && lines[index].isNotBlank() && !VTT_OR_SRT_TIME_LINE.containsMatchIn(lines[index])) {
            if (body.isNotEmpty()) body.append(' ')
            body.append(lines[index])
            index++
        }
        val text = cleanSubtitleText(body.toString())
        if (text.isEmpty() || PREVIEW_CUE.matches(text)) continue
        val safeEnd = end?.takeIf { it > start } ?: (start + DEFAULT_CUE_DURATION_MS)
        cues += RawCaptionCue(start, safeEnd, text)
    }
    return cues
}

// Both ASS and SSA put free-form text last. Limit the split so dialogue keeps its commas.
private fun parseAssCues(script: String): List<RawCaptionCue> {
    val cues = mutableListOf<RawCaptionCue>()
    var inEvents = false
    var columns = AssColumns(start = 1, end = 2, count = 10)
    for (raw in script.lineSequence()) {
        val line = raw.trim()
        when {
            line.startsWith('[') -> inEvents = line.equals("[Events]", ignoreCase = true)
            !inEvents -> continue
            line.startsWith("Format:", ignoreCase = true) -> {
                val fields = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                if (fields.last() != "text" || "start" !in fields || "end" !in fields) return emptyList()
                columns = AssColumns(fields.indexOf("start"), fields.indexOf("end"), fields.size)
            }
            line.startsWith("Dialogue:", ignoreCase = true) -> {
                val fields = line.substringAfter(':').split(',', limit = columns.count)
                if (fields.size != columns.count) continue
                val start = assTimeMs(fields[columns.start]) ?: continue
                val end = assTimeMs(fields[columns.end]) ?: continue
                if (end <= start || ASS_DRAWING.containsMatchIn(fields.last())) continue
                val text = cleanSubtitleText(fields.last().replace(ASS_BREAK, " "))
                if (text.isNotEmpty()) cues += RawCaptionCue(start, end, text)
            }
        }
    }
    return cues
}

private data class AssColumns(
    val start: Int,
    val end: Int,
    val count: Int,
)

private fun assTimeMs(raw: String): Long? = raw.trim().takeIf(ASS_TIME::matches)?.let(::subtitleTimeMs)

private fun parseTtmlCues(xml: String): List<RawCaptionCue> {
    val cues = ArrayList<RawCaptionCue>()
    TTML_PARAGRAPH_REGEX.findAll(xml).forEach { match ->
        val attrs = match.groupValues[1]
        val start = parseTtmlTimeMs(xmlAttribute(attrs, "begin")) ?: return@forEach
        val end =
            parseTtmlTimeMs(xmlAttribute(attrs, "end"))
                ?: parseTtmlTimeMs(xmlAttribute(attrs, "dur"))?.let { start + it }
                ?: (start + DEFAULT_CUE_DURATION_MS)
        val inner = match.groupValues[2].replace(TTML_BR_REGEX, " ")
        val text = cleanSubtitleText(inner)
        if (text.isNotEmpty()) {
            cues += RawCaptionCue(start, end.coerceAtLeast(start + 200L), text)
        }
    }
    return cues
}

/** Parses TTML time expressions: `HH:MM:SS.mmm`, `HH:MM:SS:ff`, `12.5s`, `12500ms`, or `10000000t`. */
internal fun parseTtmlTimeMs(raw: String?): Long? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        value.endsWith("ms", ignoreCase = true) -> value.dropLast(2).toDoubleOrNull()?.toLong()
        value.endsWith("s", ignoreCase = true) -> scaledTtmlTimeMs(value, 1_000.0)
        value.endsWith("m", ignoreCase = true) -> scaledTtmlTimeMs(value, 60_000.0)
        value.endsWith("h", ignoreCase = true) -> scaledTtmlTimeMs(value, 3_600_000.0)
        value.endsWith("t", ignoreCase = true) -> value.dropLast(1).toLongOrNull()?.div(10_000L)
        value.count { it == ':' } == 3 -> parseFrameClockTimeMs(value)
        else -> subtitleTimeMs(value)
    }
}

private fun scaledTtmlTimeMs(
    value: String,
    scale: Double,
): Long? = value.dropLast(1).toDoubleOrNull()?.let { (it * scale).toLong() }

private fun parseFrameClockTimeMs(value: String): Long? {
    val parts = value.split(':')
    if (parts.size != 4) return null
    val hours = parts[0].toLongOrNull() ?: return null
    val minutes = parts[1].toLongOrNull() ?: return null
    val seconds = parts[2].toLongOrNull() ?: return null
    val frames = parts[3].toLongOrNull() ?: return null
    return ((hours * 3_600L + minutes * 60L + seconds) * 1_000L) + (frames * 1_000L / 30L)
}

private fun xmlAttribute(
    attributes: String,
    name: String,
): String? =
    Regex("""\b${Regex.escape(name)}\s*=\s*["']([^"']*)["']""")
        .find(attributes)
        ?.groupValues
        ?.getOrNull(1)

internal fun cleanSubtitleText(raw: String): String =
    raw
        .replace(SUBTITLE_STYLE_CODE, "")
        .replace(HTML_TAG_REGEX, "")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&nbsp;", " ")
        .replace(WHITESPACE_REGEX, " ")
        .trim()
