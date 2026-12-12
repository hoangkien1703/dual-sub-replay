package com.kienhoang.dualsubreplay.ui

import java.util.Locale

/** A roll-up line unchanged this long counts as finished even without a full stop. */
internal const val ROLL_UP_PAUSE_MS = 2_500L

/** A sentence this long without a full stop is shown anyway, so a fast speaker is not hidden. */
internal const val ROLL_UP_MAX_SENTENCE_WORDS = 30

/** Words of rolled-up text kept to join the next caption window onto. */
private const val ROLL_UP_KEPT_WORDS = 200

/** TV-style captions mark a new speaker with `>>` (and a new story with `>>>`). */
private val SPEAKER_MARK = Regex(">{2,}")
private val SENTENCE_END = Regex("[.?!…。？！][\"'”’)\\]]*$")
private val ENGLISH_I = Regex("\\bi(?=$|\\s|'|’)")

/**
 * Live streams with TV-style captions (ABC News Live, for example) send them inside the video, and
 * YouTube's player draws them as a roll-up window: two or three lines that scroll up word by word,
 * often in capitals, with no caption track the app could download. This shows the rolling words
 * immediately (softly dimmed as tentative text) while assembling finished sentences in sentence case
 * so each finished sentence is translated once and kept in the live transcript list.
 *
 * Samples that are not roll-up captions pass through unchanged.
 */
internal class RollUpCaptionAssembler {
    private var videoId: String? = null
    private val words = ArrayList<String>()

    /** Number of [words] already handed on as sentences. */
    private var handedOn = 0
    private var window: List<String> = emptyList()
    private var windowChangedAtMs = 0L
    private var shown: String? = null
    private val completed = ArrayList<String>()

    fun reset() {
        videoId = null
        words.clear()
        handedOn = 0
        window = emptyList()
        windowChangedAtMs = 0L
        shown = null
        completed.clear()
    }

    /** Finished sentences assembled since the last call, oldest first, for translation and live transcript history. */
    fun drainFinishedSentences(): List<String> {
        if (completed.isEmpty()) return emptyList()
        val drained = completed.toList()
        completed.clear()
        return drained
    }

    /**
     * The sample to show in real time: rolling words as they arrive (with `tentativeStart = 0`), or the
     * latest finished sentence once the speaker pauses/completes it. Finished sentences are queued for
     * [drainFinishedSentences]. Non-roll-up samples pass through unchanged.
     */
    fun transform(
        sample: LiveCaptionSample?,
        nowMs: Long,
        seek: Boolean = false,
    ): LiveCaptionSample? {
        if (sample == null || !sample.rollUp) {
            if (videoId != null) reset()
            return sample
        }
        if (seek || sample.videoId != videoId) {
            reset()
            videoId = sample.videoId
        }
        val next = if (sample.present) sample.text.split(' ').filter(String::isNotBlank) else emptyList()
        if (next != window) {
            // The last word may still be typing ("QUICK W" becomes "QUICK WIT."), so it joins later.
            join(next.dropLast(1))
            window = next
            windowChangedAtMs = nowMs
        } else if (next.isNotEmpty() && nowMs - windowChangedAtMs >= ROLL_UP_PAUSE_MS) {
            // The speaker paused: the whole window is finished, full stop or not.
            join(next)
            handOn(words.size, sample.languageCode)
        }
        drainCompletedBoundaries(sample.languageCode)
        if (words.size - handedOn >= ROLL_UP_MAX_SENTENCE_WORDS) handOn(words.size, sample.languageCode)
        val pending = rollingDisplay(sample.languageCode)
        val display = pending ?: shown ?: return sample.copy(text = "", present = false)
        val tentativeStart = if (pending != null) 0 else null
        return sample.copy(text = display, present = true, tentativeStart = tentativeStart)
    }

    /** Hands on every completed sentence boundary (`. ? !` or `>>`) in order so none is skipped. */
    private fun drainCompletedBoundaries(language: String?) {
        while (true) {
            val end = nextSentenceEnd() ?: break
            handOn(end, language)
        }
    }

    /** Current in-progress rolling words (including the typing tail word) in sentence case, or null when idle. */
    private fun rollingDisplay(language: String?): String? {
        val committedTail = if (handedOn < words.size) words.subList(handedOn, words.size) else emptyList()
        val typingWord = window.lastOrNull()?.takeUnless { committedTail.lastOrNull() == it || words.lastOrNull() == it }
        val combined =
            buildList {
                addAll(committedTail)
                if (typingWord != null && !SPEAKER_MARK.matches(typingWord)) add(typingWord)
            }
        if (combined.isEmpty()) return null
        val windowAllCaps = mostlyCapitals(window.joinToString(" "))
        return rollUpSentenceText(combined.joinToString(" "), language, forceSentenceCase = windowAllCaps).takeIf(String::isNotEmpty)
    }

    /** Adds the words of [next] that the running text does not end with already. */
    private fun join(next: List<String>) {
        if (next.isEmpty()) return
        val overlap =
            (minOf(words.size, next.size) downTo 1).firstOrNull { size ->
                (0 until size).all { i -> words[words.size - size + i] == next[i] }
            } ?: 0
        words.addAll(next.drop(overlap))
        if (words.size > ROLL_UP_KEPT_WORDS) {
            val drop = words.size - ROLL_UP_KEPT_WORDS
            words.subList(0, drop).clear()
            handedOn = (handedOn - drop).coerceAtLeast(0)
        }
    }

    /** One past the first word of the running text after [handedOn] that ends a sentence. */
    private fun nextSentenceEnd(): Int? {
        for (index in handedOn until words.size) {
            val word = words[index]
            if (SENTENCE_END.containsMatchIn(word)) return index + 1
            // A speaker mark ends the sentence before it.
            if (SPEAKER_MARK.matches(word)) return if (index > handedOn) index else index + 1
        }
        return null
    }

    private fun handOn(
        end: Int,
        language: String?,
    ) {
        if (end <= handedOn) return
        val sentence = rollUpSentenceText(words.subList(handedOn, end).joinToString(" "), language)
        handedOn = end
        if (sentence.isNotEmpty()) {
            shown = sentence
            completed += sentence
        }
    }
}

/** Removes speaker marks and turns all-capital caption text into sentence case. */
internal fun rollUpSentenceText(
    text: String,
    language: String? = null,
    forceSentenceCase: Boolean = false,
): String {
    val plain = text.replace(SPEAKER_MARK, " ").replace(Regex("\\s+"), " ").trim()
    val useSentenceCase = forceSentenceCase || mostlyCapitals(plain)
    return if (useSentenceCase) sentenceCase(plain, english = language?.substringBefore('-') == "en") else plain
}

private fun mostlyCapitals(text: String): Boolean {
    val cased = text.filter { it.isLetter() && (it.isUpperCase() || it.isLowerCase()) }
    return cased.length >= 4 && cased.count(Char::isUpperCase) >= cased.length * 0.8
}

private fun sentenceCase(
    text: String,
    english: Boolean,
): String {
    val lower = text.lowercase(Locale.ROOT).let { if (english) it.replace(ENGLISH_I, "I") else it }
    val result = StringBuilder(lower.length)
    var capitalize = true
    for (char in lower) {
        if (capitalize && char.isLetter()) {
            result.append(char.uppercaseChar())
            capitalize = false
        } else {
            result.append(char)
        }
        if (char == '.' || char == '?' || char == '!') capitalize = true
    }
    return result.toString()
}
