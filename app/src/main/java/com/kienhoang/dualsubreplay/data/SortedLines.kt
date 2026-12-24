package com.kienhoang.dualsubreplay.data

/**
 * A learner data file of `key<separator>value` lines, sorted by key (UTF-8 order), looked up in the file's own
 * bytes: a word costs its text and 4 bytes, where a map's strings and entries cost five times that. Empty lines,
 * `#` comments and lines without a key or a value are left out.
 */
internal class SortedLines(
    private val bytes: ByteArray,
    separator: Char,
) {
    private val separator = separator.code.toByte()
    private val starts: IntArray

    init {
        val found = IntArray(bytes.count { it == NEW_LINE } + 1)
        var count = 0
        var start = 0
        while (start < bytes.size) {
            val end = lineEnd(start)
            val split = split(start, end)
            if (bytes[start] != COMMENT && split > start && split < end - 1) found[count++] = start
            start = end + 1
        }
        starts = found.copyOf(count)
    }

    /** How many keys the file has. */
    val size: Int get() = starts.size

    operator fun get(key: String): String? {
        val wanted = key.toByteArray(Charsets.UTF_8)
        var low = 0
        var high = starts.size - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val end = lineEnd(starts[middle])
            val split = split(starts[middle], end)
            val order = compare(starts[middle], split, wanted)
            when {
                order < 0 -> low = middle + 1
                order > 0 -> high = middle - 1
                else -> return String(bytes, split + 1, end - split - 1, Charsets.UTF_8)
            }
        }
        return null
    }

    private fun lineEnd(start: Int): Int {
        var end = start
        while (end < bytes.size && bytes[end] != NEW_LINE) end++
        return end
    }

    /** Where the first separator of the line is, or [end] when it has none. */
    private fun split(
        start: Int,
        end: Int,
    ): Int {
        var at = start
        while (at < end && bytes[at] != separator) at++
        return at
    }

    private fun compare(
        start: Int,
        end: Int,
        wanted: ByteArray,
    ): Int {
        for (i in 0 until minOf(end - start, wanted.size)) {
            val difference = (bytes[start + i].toInt() and BYTE_MASK) - (wanted[i].toInt() and BYTE_MASK)
            if (difference != 0) return difference
        }
        return end - start - wanted.size
    }

    private companion object {
        const val NEW_LINE = '\n'.code.toByte()
        const val COMMENT = '#'.code.toByte()
        const val BYTE_MASK = 0xFF
    }
}
