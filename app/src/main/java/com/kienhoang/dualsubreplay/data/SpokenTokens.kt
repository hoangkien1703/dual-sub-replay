package com.kienhoang.dualsubreplay.data

/**
 * The words of [text] for comparing spoken lines: lower case, letters and digits only, each Chinese,
 * Japanese or Thai character on its own since those are written without spaces.
 */
internal fun spokenTokens(text: String): List<String> {
    val tokens = mutableListOf<String>()
    val word = StringBuilder()

    fun flush() {
        if (word.isNotEmpty()) tokens += word.toString()
        word.clear()
    }
    for (char in text.lowercase()) {
        when {
            char.isWhitespace() -> flush()
            writtenWithoutSpaces(char) -> {
                flush()
                tokens += char.toString()
            }
            char.isLetterOrDigit() -> word.append(char)
        }
    }
    flush()
    return tokens
}

/** How many tokens the longest run that [first] and [second] share, in the same order and side by side, has. */
internal fun longestCommonRun(
    first: List<String>,
    second: List<String>,
): Int {
    if (first.isEmpty() || second.isEmpty()) return 0
    var best = 0
    var previous = IntArray(second.size + 1)
    for (a in first) {
        val current = IntArray(second.size + 1)
        for (j in second.indices) {
            if (a == second[j]) {
                current[j + 1] = previous[j] + 1
                if (current[j + 1] > best) best = current[j + 1]
            }
        }
        previous = current
    }
    return best
}

internal fun writtenWithoutSpaces(char: Char): Boolean =
    when (Character.UnicodeScript.of(char.code)) {
        Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.THAI,
        -> true
        else -> false
    }
