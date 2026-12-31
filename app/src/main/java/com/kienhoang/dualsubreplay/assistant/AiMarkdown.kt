package com.kienhoang.dualsubreplay.assistant

internal enum class AiSpanStyle { BOLD, ITALIC, CODE }

internal data class AiSpan(
    val start: Int,
    val end: Int,
    val style: AiSpanStyle,
)

/** Reply text without Markdown markers, and where its bold, italic and code parts are. */
internal data class AiFormattedText(
    val text: String,
    val spans: List<AiSpan>,
)

private val BULLET = Regex("^\\s*[-*•]\\s+")
private val HEADING = Regex("^\\s*#{1,6}\\s+")
private val FENCE = Regex("^\\s*```.*$")

/**
 * The small part of Markdown that chat models use most: `**bold**`, `*italic*`, `` `code` ``, `#`
 * headings (shown bold), `-`/`*` bullets (shown as •) and ``` fences (dropped, their lines kept as code).
 * Everything else stays as written, so nothing a model sends can turn into a link or a web page.
 */
internal fun formatAiReply(markdown: String): AiFormattedText {
    val out = StringBuilder()
    val spans = mutableListOf<AiSpan>()
    var inFence = false
    markdown.replace("\r\n", "\n").trim().lines().forEachIndexed { index, rawLine ->
        if (FENCE.matches(rawLine)) {
            inFence = !inFence
            return@forEachIndexed
        }
        if (index > 0 && out.isNotEmpty()) out.append('\n')
        val lineStart = out.length
        when {
            inFence -> {
                out.append(rawLine)
                spans += AiSpan(lineStart, out.length, AiSpanStyle.CODE)
            }
            HEADING.containsMatchIn(rawLine) -> {
                appendInline(out, spans, rawLine.replace(HEADING, ""))
                spans += AiSpan(lineStart, out.length, AiSpanStyle.BOLD)
            }
            BULLET.containsMatchIn(rawLine) -> {
                out.append("• ")
                appendInline(out, spans, rawLine.replace(BULLET, ""))
            }
            else -> appendInline(out, spans, rawLine)
        }
    }
    return AiFormattedText(out.toString(), spans.filter { it.end > it.start })
}

/** Appends [line] without its `**`, `*` and `` ` `` markers; an unclosed marker stays as plain text. */
private fun appendInline(
    out: StringBuilder,
    spans: MutableList<AiSpan>,
    line: String,
) {
    var index = 0
    while (index < line.length) {
        val part = markedPartAt(line, index)
        if (part == null) {
            out.append(line[index])
            index++
            continue
        }
        val start = out.length
        val inside = line.substring(index + part.marker.length, part.close)
        // Code is shown as written; bold and italic may hold each other.
        if (part.style == AiSpanStyle.CODE) out.append(inside) else appendInline(out, spans, inside)
        spans += AiSpan(start, out.length, part.style)
        index = part.close + part.marker.length
    }
}

/** A part between two [marker]s: the second one is at [close]. */
private class MarkedPart(
    val marker: String,
    val close: Int,
    val style: AiSpanStyle,
)

private fun markedPartAt(
    line: String,
    index: Int,
): MarkedPart? =
    when {
        line.startsWith("**", index) -> boldClose(line, index)?.let { MarkedPart("**", it, AiSpanStyle.BOLD) }
        line[index] == '*' -> italicClose(line, index)?.let { MarkedPart("*", it, AiSpanStyle.ITALIC) }
        line[index] == '`' -> codeClose(line, index)?.let { MarkedPart("`", it, AiSpanStyle.CODE) }
        else -> null
    }

private fun codeClose(
    line: String,
    open: Int,
): Int? = line.indexOf('`', open + 1).takeIf { it > open + 1 }

/** In "**a *b***" the first of the three last stars ends the italic part inside. */
private fun boldClose(
    line: String,
    open: Int,
): Int? {
    var close = line.indexOf("**", open + 2)
    if (close <= open + 2) return null
    while (line.startsWith("*", close + 2)) close++
    return close
}

/**
 * Where the italic part that starts at [open] ends, or null when that star is only a star: in "2 * 3 * 4" and "2*3*4"
 * they multiply. Japanese and Chinese have no spaces around words, so only a Latin letter or a digit right before the
 * first star or right after the last one rules italic out.
 */
private fun italicClose(
    line: String,
    open: Int,
): Int? {
    val first = line.getOrNull(open + 1)
    if (first == null || first.isWhitespace() || first == '*' || line.getOrNull(open - 1).isAsciiWord()) return null
    return (open + 2 until line.length).firstOrNull { index ->
        line[index] == '*' &&
            !line[index - 1].isWhitespace() &&
            line[index - 1] != '*' &&
            line.getOrNull(index + 1).let { it != '*' && !it.isAsciiWord() }
    }
}

private fun Char?.isAsciiWord(): Boolean = this != null && (this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9')
