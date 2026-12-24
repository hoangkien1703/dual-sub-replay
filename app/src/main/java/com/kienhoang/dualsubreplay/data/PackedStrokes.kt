package com.kienhoang.dualsubreplay.data

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/** One stroke: its SVG path, and the points of its centre line (Chinese only, empty for kanji). */
internal data class PackedStroke(
    val path: String,
    val median: List<Pair<Int, Int>>,
)

/**
 * Stroke paths of thousands of characters in a small file (`zh-hanzi-strokes.bin`, `ja-kanji-strokes.bin`),
 * read one character at a time. The build packs them from the readable `*-strokes.txt` lists in
 * `src/main/learner-data/`; the format is described in `app/learner-data-packing.gradle.kts`, which must
 * change together with this class (StrokePackingTest compares every stroke with the lists).
 */
internal class PackedStrokes(
    private val open: () -> InputStream,
) {
    /** Where each character's strokes are; [codePoints] is sorted, and character i ends at [ends]\[i]. */
    private class Index(
        val decimals: Int,
        val shift: Int,
        val codePoints: IntArray,
        val ends: IntArray,
        val codes: Array<SymbolCode?>,
    )

    private val index: Index by lazy { DataInputStream(open().buffered()).use(::readIndex) }

    /** Every character in the file. */
    val characters: List<String> get() = index.codePoints.map { String(Character.toChars(it)) }

    /** The strokes of [literal] in stroke order, or null when the file does not have it. */
    fun strokes(literal: String): List<PackedStroke>? {
        if (literal.isEmpty() || literal.length != Character.charCount(literal.codePointAt(0))) return null
        val at = index.codePoints.binarySearch(literal.codePointAt(0))
        if (at < 0) return null
        val start = if (at == 0) 0 else index.ends[at - 1]
        val record = ByteArray(index.ends[at] - start)
        DataInputStream(open().buffered()).use { data ->
            // The index is read again only to be stepped over: the strokes follow it.
            data.skipExactly(data.readInt() + start)
            data.readFully(record)
        }
        return StrokeReader(BitReader(record), index.codes, index.decimals, index.shift).character()
    }

    private fun readIndex(data: DataInputStream): Index {
        data.readInt()
        val decimals = data.readUnsignedByte()
        val shift = data.readUnsignedByte()
        val count = data.readInt()
        val codePoints = IntArray(count) { data.readInt() }
        var end = 0
        val ends =
            IntArray(count) {
                end += data.readUnsignedShort()
                end
            }
        val codes =
            Array(StrokeContexts.COUNT) {
                val size = data.readUnsignedShort()
                if (size == 0) return@Array null
                var symbol = data.readShort().toInt()
                val symbols = IntArray(size) { i -> if (i == 0) symbol else (symbol + data.readUnsignedShort()).also { symbol = it } }
                SymbolCode(symbols, ByteArray(size).also(data::readFully))
            }
        return Index(decimals, shift, codePoints, ends, codes)
    }

    private fun DataInputStream.skipExactly(bytes: Int) {
        var left = bytes
        while (left > 0) {
            val skipped = skipBytes(left)
            if (skipped > 0) {
                left -= skipped
            } else {
                readByte()
                left--
            }
        }
    }
}

/** What the next number means decides which code it is written in: each kind of number has its own likely values. */
private object StrokeContexts {
    const val STROKES = 0
    const val POINTS = 1
    private const val COMMAND = 2
    private const val NUMBER = 14
    private const val MEDIAN = 716
    const val COUNT = 794

    const val COMMANDS = "MmlqsScCz"
    val arguments = intArrayOf(2, 2, 2, 4, 4, 4, 6, 6, 0)
    const val REPEAT = 9
    const val END = 10
    const val START = 11

    private const val SIZES = 13
    private const val MAX_ARGUMENTS = 6
    private const val LARGEST = 6

    /** The next path command after [previous]. */
    fun command(previous: Int) = COMMAND + previous

    /** Argument [argument] of [command], likely to be about as large as [like]. */
    fun number(
        command: Int,
        argument: Int,
        like: Int,
        shift: Int,
    ) = NUMBER + (command * MAX_ARGUMENTS + argument) * SIZES + size(like, shift)

    /** Step [step] of a centre line along [axis], likely to go on as [like] did. */
    fun median(
        step: Int,
        axis: Int,
        like: Int,
        shift: Int,
    ) = MEDIAN + (minOf(step, 2) * 2 + axis) * SIZES + if (step == 0) LARGEST else size(like, shift)

    private fun size(
        value: Int,
        shift: Int,
    ): Int {
        val bits = minOf(Int.SIZE_BITS - Integer.numberOfLeadingZeros(kotlin.math.abs(value) shr shift), LARGEST)
        return LARGEST + if (value > 0) bits else -bits
    }
}

/** A canonical Huffman code: [symbols] in ascending order with the length of each one's code. */
private class SymbolCode(
    symbols: IntArray,
    lengths: ByteArray,
) {
    private val only = symbols.singleOrNull()
    private val counts = IntArray(MAX_LENGTH + 1)
    private val byCode = IntArray(symbols.size)

    init {
        lengths.forEach { counts[it.toInt()]++ }
        val next = IntArray(MAX_LENGTH + 1)
        for (length in 1..MAX_LENGTH) next[length] = next[length - 1] + counts[length - 1]
        for (i in symbols.indices) byCode[next[lengths[i].toInt()]++] = symbols[i]
    }

    fun read(bits: BitReader): Int {
        only?.let { return it }
        var code = 0
        var first = 0
        var index = 0
        for (length in 1..MAX_LENGTH) {
            code = code or bits.next()
            val count = counts[length]
            if (code - first < count) return byCode[index + code - first]
            index += count
            first = (first + count) shl 1
            code = code shl 1
        }
        throw EOFException("Not a stroke code")
    }

    private companion object {
        const val MAX_LENGTH = 24
    }
}

private class BitReader(
    private val bytes: ByteArray,
) {
    private var position = 0

    fun next(): Int {
        val bit = (bytes[position shr 3].toInt() shr (7 - (position and 7))) and 1
        position++
        return bit
    }
}

private class StrokeReader(
    private val bits: BitReader,
    private val codes: Array<SymbolCode?>,
    private val decimals: Int,
    private val shift: Int,
) {
    private fun read(context: Int): Int = (codes[context] ?: throw EOFException("Unknown stroke context $context")).read(bits)

    fun character(): List<PackedStroke> = List(read(StrokeContexts.STROKES)) { PackedStroke(path(), median()) }

    private fun path(): String {
        val path = StringBuilder()
        val arguments = IntArray(6)
        var directionX = 0
        var directionY = 0
        var command = StrokeContexts.START
        while (true) {
            val next = read(StrokeContexts.command(command))
            if (next == StrokeContexts.END) return path.toString()
            if (next != StrokeContexts.REPEAT) {
                command = next
                path.append(StrokeContexts.COMMANDS[command])
            }
            val count = StrokeContexts.arguments[command]
            for (i in 0 until count) {
                val like =
                    when (i) {
                        0 -> directionX
                        1 -> directionY
                        else -> arguments[i - 2]
                    }
                arguments[i] = read(StrokeContexts.number(command, i, like, shift))
                if (arguments[i] >= 0 && (i > 0 || next == StrokeContexts.REPEAT)) path.append(' ')
                path.appendNumber(arguments[i])
            }
            if (count > 0) {
                // The way the pen moves at the end of this piece: the next one usually goes on like that.
                directionX = arguments[count - 2] - if (count > 2) arguments[count - 4] else 0
                directionY = arguments[count - 1] - if (count > 2) arguments[count - 3] else 0
            }
        }
    }

    /** [value] in whole units, or in hundredths (5425 → 54.25). */
    private fun StringBuilder.appendNumber(value: Int) {
        if (decimals == 0) {
            append(value)
            return
        }
        if (value < 0) append('-')
        val size = kotlin.math.abs(value)
        append(size / HUNDRED)
        val fraction = size % HUNDRED
        if (fraction == 0) return
        append('.').append(fraction / TEN)
        if (fraction % TEN != 0) append(fraction % TEN)
    }

    private fun median(): List<Pair<Int, Int>> {
        if (codes[StrokeContexts.POINTS] == null) return emptyList()
        var x = 0
        var y = 0
        var stepX = 0
        var stepY = 0
        return List(read(StrokeContexts.POINTS)) { i ->
            stepX = read(StrokeContexts.median(i, 0, stepX, shift))
            stepY = read(StrokeContexts.median(i, 1, stepY, shift))
            x += stepX
            y += stepY
            x to y
        }
    }

    private companion object {
        const val HUNDRED = 100
        const val TEN = 10
    }
}
