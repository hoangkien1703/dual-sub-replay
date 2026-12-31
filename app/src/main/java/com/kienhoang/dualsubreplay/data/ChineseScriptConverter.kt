package com.kienhoang.dualsubreplay.data

import java.io.InputStream

/**
 * Converts Simplified Chinese to Traditional Chinese (Taiwan) using HanLP's bundled tables
 * (`zh-s2t.txt` and `zh-t2tw.txt`, Apache-2.0). Loads lazily on first use and releases its
 * tables through [BackgroundMemory] when Android backgrounds the app.
 */
internal object ChineseScriptConverter {
    private val converter =
        BackgroundLoaded("chinese-traditional") {
            PhraseScriptTable.load(
                s2t = LearnerData.open("zh-s2t.txt"),
                t2tw = LearnerData.open("zh-t2tw.txt"),
            )
        }

    /** Loads the conversion tables if needed and converts [text] from Simplified to Taiwan Traditional Chinese. */
    fun toTraditionalTaiwan(text: String): String {
        if (text.isEmpty()) return text
        val loaded =
            converter.get() ?: run {
                converter.awaitReady()
                converter.get()
            }
        return loaded?.convert(text) ?: text
    }
}

/**
 * Two-stage longest-match phrase converter (Simplified → Traditional, then Traditional → Taiwan
 * standard forms). Each pass scans left-to-right and prefers the longest key starting at the
 * current character, so context-sensitive phrases like `头发 → 頭髮` and `干杯 → 乾杯` convert
 * accurately instead of falling back to a single character guess.
 */
internal class PhraseScriptTable private constructor(
    private val simplifiedToTraditional: LookupTable,
    private val traditionalToTaiwan: LookupTable,
) {
    fun convert(text: String): String = traditionalToTaiwan.apply(simplifiedToTraditional.apply(text))

    private class LookupTable(
        private val mappings: Map<String, String>,
        private val maxLengthByFirstChar: Map<Char, Int>,
    ) {
        fun apply(text: String): String {
            if (text.isEmpty() || mappings.isEmpty()) return text
            val output = StringBuilder(text.length)
            var index = 0
            while (index < text.length) {
                val maxLen = maxLengthByFirstChar[text[index]]
                if (maxLen == null) {
                    output.append(text[index])
                    index++
                    continue
                }
                val limit = minOf(maxLen, text.length - index)
                var matched: String? = null
                var matchedLength = 1
                for (length in limit downTo 1) {
                    val replacement = mappings[text.substring(index, index + length)]
                    if (replacement != null) {
                        matched = replacement
                        matchedLength = length
                        break
                    }
                }
                if (matched != null) {
                    output.append(matched)
                    index += matchedLength
                } else {
                    output.append(text[index])
                    index++
                }
            }
            return output.toString()
        }
    }

    companion object {
        fun load(
            s2t: InputStream,
            t2tw: InputStream,
        ): PhraseScriptTable =
            PhraseScriptTable(
                simplifiedToTraditional = readTable(s2t),
                traditionalToTaiwan = readTable(t2tw),
            )

        private fun readTable(input: InputStream): LookupTable {
            val mappings = HashMap<String, String>()
            val maxLengths = HashMap<Char, Int>()
            input.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { raw ->
                    val split = raw.indexOf('=')
                    if (split <= 0) return@forEach
                    val from = raw.substring(0, split)
                    val to = raw.substring(split + 1).trim()
                    if (from.isEmpty() || to.isEmpty()) return@forEach
                    mappings[from] = to
                    val first = from[0]
                    val currentMax = maxLengths[first] ?: 0
                    if (from.length > currentMax) maxLengths[first] = from.length
                }
            }
            return LookupTable(mappings, maxLengths)
        }
    }
}
