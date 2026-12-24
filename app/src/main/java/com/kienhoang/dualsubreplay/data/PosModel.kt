package com.kienhoang.dualsubreplay.data

import java.io.DataInputStream
import java.io.InputStream

/**
 * The weights of an OpenNLP part-of-speech model in flat arrays, from the app's own small file (`en-pos.zip`,
 * `es-pos.zip`, `de-pos.zip`). The build packs it from Apache OpenNLP's model package; the format is described
 * in `app/learner-data-packing.gradle.kts`, which must change together with this class. Not a zip file any more:
 * it kept the name of the package it replaces.
 *
 * Weights are 16-bit whole numbers (the original times 2,048). Only the highest sum matters, so sums need
 * no exponentials; PosModelTest compares the tags with those of the original model.
 */
internal class PosModel private constructor(
    val outcomes: Array<String>,
    /** The feature names one after the other; feature i is `starts[i] until starts[i + 1]`. */
    private val names: CharArray,
    private val starts: IntArray,
    /** Which outcomes a feature has weights for, one bit each. */
    private val outcomeMasks: LongArray,
    private val weightStarts: IntArray,
    private val weights: ShortArray,
) {
    /** Open-addressing hash table of feature numbers + 1, so a lookup compares one name or two. */
    private val table = IntArray(Integer.highestOneBit(starts.size) shl 2)

    init {
        for (feature in 0 until starts.size - 1) {
            var hash = 0
            for (i in starts[feature] until starts[feature + 1]) hash = HASH_FACTOR * hash + names[i].code
            var slot = slot(hash)
            while (table[slot] != 0) slot = (slot + 1) and (table.size - 1)
            table[slot] = feature + 1
        }
    }

    /** Adds the weights of [feature] to [sums], one sum for each of [outcomes]; an unknown feature adds nothing. */
    fun add(
        feature: String,
        sums: IntArray,
    ) {
        val found = find(feature)
        if (found < 0) return
        var weight = weightStarts[found]
        var mask = outcomeMasks[found]
        while (mask != 0L) {
            sums[java.lang.Long.numberOfTrailingZeros(mask)] += weights[weight++].toInt()
            mask = mask and (mask - 1)
        }
    }

    /** `String.hashCode` is specified, so the names above hash the same way without becoming strings. */
    private fun find(feature: String): Int {
        var slot = slot(feature.hashCode())
        while (table[slot] != 0) {
            val candidate = table[slot] - 1
            if (isNamed(candidate, feature)) return candidate
            slot = (slot + 1) and (table.size - 1)
        }
        return -1
    }

    private fun isNamed(
        candidate: Int,
        feature: String,
    ): Boolean {
        val start = starts[candidate]
        if (starts[candidate + 1] - start != feature.length) return false
        for (i in feature.indices) if (names[start + i] != feature[i]) return false
        return true
    }

    private fun slot(hash: Int): Int = (hash xor (hash ushr HASH_SPREAD)) and (table.size - 1)

    companion object {
        private const val HASH_FACTOR = 31
        private const val HASH_SPREAD = 15
        private const val BYTE = 0xFF

        fun load(input: InputStream): PosModel =
            DataInputStream(input.buffered()).use { data ->
                val outcomes = Array(data.readInt()) { data.readUTF() }
                val patterns = LongArray(data.readInt()) { data.readLong() }
                val count = data.readInt()
                val nameLength = data.readInt()
                val shared = data.bytes(count)
                val endings = String(data.bytes(data.readInt()), Charsets.UTF_8)
                val starts = IntArray(count + 1)
                val names = joinNames(shared, endings, starts, CharArray(nameLength))
                val patternHigh = data.bytes(count)
                val patternLow = data.bytes(count)
                val masks = LongArray(count) { patterns[(patternHigh[it].toInt() and BYTE shl 8) or (patternLow[it].toInt() and BYTE)] }
                val weightStarts = IntArray(count)
                var weightCount = 0
                for (i in 0 until count) {
                    weightStarts[i] = weightCount
                    weightCount += java.lang.Long.bitCount(masks[i])
                }
                val high = data.bytes(weightCount)
                val low = data.bytes(weightCount)
                val weights = ShortArray(weightCount) { ((high[it].toInt() shl 8) or (low[it].toInt() and BYTE)).toShort() }
                PosModel(outcomes, names, starts, masks, weightStarts, weights)
            }

        /** Names are sorted, and each is stored as how much of the name before it repeats, then its own ending. */
        private fun joinNames(
            shared: ByteArray,
            endings: String,
            starts: IntArray,
            names: CharArray,
        ): CharArray {
            var ending = 0
            var end = 0
            for (i in shared.indices) {
                val repeated = shared[i].toInt() and BYTE
                if (i > 0) names.copyInto(names, end, starts[i - 1], starts[i - 1] + repeated)
                starts[i] = end
                end += repeated
                while (endings[ending] != '\n') names[end++] = endings[ending++]
                ending++
            }
            starts[shared.size] = end
            return names
        }

        private fun DataInputStream.bytes(count: Int) = ByteArray(count).also(::readFully)
    }
}
