package com.kienhoang.dualsubreplay.data

import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Base64
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * Reading the text burned into a video without captions (owner OK 2026-12-08,
 * docs/specs/2026-12-08-read-text-on-the-video.md). The page draws the bottom of the video into a
 * canvas (ui/ScreenTextScripts.kt), ML Kit reads it on the phone (ui/ScreenTextReader.kt), and these
 * pure helpers decide which of the read lines are the subtitle, which language it is, and when it changed.
 */

/** ML Kit's text recognizers: each reads its own script plus Latin. */
internal enum class ScreenTextScript { LATIN, CHINESE, JAPANESE, KOREAN, DEVANAGARI }

/** One line ML Kit read, in the band's pixels. [confidence] is 0 when ML Kit gave none. */
internal data class OcrLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float = 0f,
    /** ML Kit's guess at the line's language (BCP-47), "und" or null when it has none. */
    val language: String? = null,
)

/** The subtitle picked from a band: its text and the language to translate it from. */
internal data class ScreenTextLine(
    val text: String,
    val language: String,
)

/** A band the page drew, or [same] when nothing changed since the last one. */
internal class ScreenTextFrame(
    val same: Boolean,
    val jpeg: ByteArray?,
    val width: Int,
    val height: Int,
    val timeMs: Long,
    /** The page couldn't read the video picture (a locked canvas): nothing will ever come. */
    val unreadable: Boolean = false,
)

private const val SCREEN_TEXT_JPEG_DATA_URL = "data:image/jpeg;base64,"
private const val SCREEN_TEXT_MAX_DATA_URL_CHARS = 2_000_000
private const val MIN_CONFIDENCE = 0.45f
private const val CENTER_MIN = 0.2
private const val CENTER_MAX = 0.8
private const val MIN_LINE_HEIGHT = 0.05
private const val GROUP_GAP_LINES = 1.0

/**
 * A line under this share of the group's tallest line is furigana, a small gloss or a credit over the
 * subtitle, not part of it (owner's phone test 2026-12-08: "さいしょ beginning" read in front of the line).
 */
private const val SMALL_LINE_SHARE = 0.7
private const val GROUP_CENTER_DRIFT = 0.25
private const val MAX_SUBTITLE_LINES = 3
internal const val SCREEN_TEXT_SAME_LINE_SIMILARITY = 0.7

internal fun isHan(ch: Char): Boolean = ch in '一'..'鿿' || ch in '㐀'..'䶿' || ch in '豈'..'﫿'

internal fun isKana(ch: Char): Boolean = ch in '぀'..'ヿ' || ch in 'ㇰ'..'ㇿ'

internal fun isHangul(ch: Char): Boolean = ch in '가'..'힯' || ch in 'ᄀ'..'ᇿ' || ch in '㄰'..'㆏'

internal fun isDevanagari(ch: Char): Boolean = ch in 'ऀ'..'ॿ'

private fun isCjk(ch: Char): Boolean = isHan(ch) || isKana(ch) || isHangul(ch)

/**
 * Which recognizer to use: the learner's chosen video language when it names a script of its own,
 * then the title's script. Anything else gets the Chinese recognizer, which reads Latin too, because
 * videos with burned-in Chinese subtitles often have English titles.
 */
internal fun screenTextScriptFor(
    title: String,
    sourcePreference: String,
): ScreenTextScript {
    when (sourcePreference.substringBefore('-').lowercase()) {
        "ja" -> return ScreenTextScript.JAPANESE
        "ko" -> return ScreenTextScript.KOREAN
        "zh" -> return ScreenTextScript.CHINESE
        "hi", "mr", "ne" -> return ScreenTextScript.DEVANAGARI
    }
    return when {
        title.any(::isHangul) -> ScreenTextScript.KOREAN
        title.any(::isKana) -> ScreenTextScript.JAPANESE
        title.any(::isHan) -> ScreenTextScript.CHINESE
        title.any(::isDevanagari) -> ScreenTextScript.DEVANAGARI
        else -> ScreenTextScript.CHINESE
    }
}

/** True when [text] holds the recognizer's own script (not only Latin). */
private fun hasOwnScript(
    text: String,
    script: ScreenTextScript,
): Boolean =
    when (script) {
        ScreenTextScript.CHINESE -> text.any(::isHan)
        ScreenTextScript.JAPANESE -> text.any { isHan(it) || isKana(it) }
        ScreenTextScript.KOREAN -> text.any(::isHangul)
        ScreenTextScript.DEVANAGARI -> text.any(::isDevanagari)
        ScreenTextScript.LATIN -> false
    }

/** Enough real writing to be a subtitle: one CJK character, or two letters. */
private fun meaningful(text: String): Boolean = text.any(::isCjk) || text.count(Char::isLetter) >= 2

/**
 * The subtitle among the lines ML Kit read in a band [width] × [height]: the bottom-most centred,
 * confident line and the lines just above it (a two- or three-line subtitle). Corner logos, tiny text
 * and one-letter noise are left out. When some lines are in the recognizer's own script and others are
 * not (a Chinese subtitle with its English line under it), only the own-script lines count.
 */
internal fun pickSubtitleLines(
    lines: List<OcrLine>,
    width: Int,
    height: Int,
    script: ScreenTextScript,
): List<OcrLine> {
    if (width <= 0 || height <= 0) return emptyList()
    val candidates =
        lines.filter { line ->
            val center = (line.left + line.right) / 2.0 / width
            line.text.isNotBlank() &&
                (line.confidence <= 0f || line.confidence >= MIN_CONFIDENCE) &&
                center in CENTER_MIN..CENTER_MAX &&
                (line.bottom - line.top).toDouble() / height >= MIN_LINE_HEIGHT &&
                meaningful(line.text)
        }
    val own = candidates.filter { hasOwnScript(it.text, script) }
    val pool = own.ifEmpty { candidates }.sortedByDescending { it.bottom }
    val anchor = pool.firstOrNull() ?: return emptyList()
    val anchorCenter = (anchor.left + anchor.right) / 2.0
    val group = mutableListOf(anchor)
    for (line in pool.drop(1)) {
        if (group.size >= MAX_SUBTITLE_LINES) break
        val upper = group.last()
        val gap = upper.top - line.bottom
        // Small furigana over a line must not shrink the gap that lets the line above it join.
        val lineHeight = max(1, max(upper.bottom - upper.top, anchor.bottom - anchor.top))
        val center = (line.left + line.right) / 2.0
        if (gap > GROUP_GAP_LINES * lineHeight) break
        if (abs(center - anchorCenter) / width > GROUP_CENTER_DRIFT) continue
        group += line
    }
    val tallest = group.maxOf { it.bottom - it.top }
    return group.filter { it.bottom - it.top >= SMALL_LINE_SHARE * tallest }.sortedBy { it.top }
}

/** The picked lines as one subtitle: CJK lines join without a space. */
internal fun joinSubtitleLines(lines: List<OcrLine>): String =
    lines.map { it.text.replace(Regex("\\s+"), " ").trim() }.filter(String::isNotEmpty).fold("") { joined, next ->
        when {
            joined.isEmpty() -> next
            isCjk(joined.last()) && isCjk(next.first()) -> joined + next
            else -> "$joined $next"
        }
    }

/**
 * The language to translate [text] from: its script when that names one, ML Kit's [guess] for Latin
 * text, then [fallback] (the learner's chosen video language, or English).
 */
internal fun screenTextLanguage(
    text: String,
    script: ScreenTextScript,
    guess: String?,
    fallback: String,
): String =
    when {
        text.any(::isHangul) -> "ko"
        text.any(::isKana) -> "ja"
        text.any(::isHan) -> if (script == ScreenTextScript.JAPANESE) "ja" else "zh"
        text.any(::isDevanagari) -> "hi"
        else ->
            guess
                ?.substringBefore('-')
                ?.lowercase()
                ?.takeIf { it.matches(Regex("[a-z]{2,3}")) && it != "und" }
                ?: fallback
    }

/** The language a fallback can use: the chosen video language unless it is "auto". */
internal fun screenTextFallbackLanguage(sourcePreference: String): String =
    sourcePreference.takeIf { it.isNotBlank() && it != "auto" }?.substringBefore('-')?.lowercase() ?: "en"

/** The subtitle and its language from the lines ML Kit read, or null when the band shows none. */
internal fun screenTextLine(
    lines: List<OcrLine>,
    width: Int,
    height: Int,
    script: ScreenTextScript,
    fallbackLanguage: String,
): ScreenTextLine? {
    val picked = pickSubtitleLines(lines, width, height, script)
    val text = joinSubtitleLines(picked).takeIf(String::isNotBlank) ?: return null
    val guess = picked.mapNotNull { it.language }.firstOrNull { it.isNotBlank() && it != "und" }
    return ScreenTextLine(text, screenTextLanguage(text, script, guess, fallbackLanguage))
}

/** How alike two read lines are, 0 to 1, ignoring spaces, punctuation and case (edit distance). */
internal fun screenTextSimilarity(
    a: String,
    b: String,
): Double {
    val x = a.filter(Char::isLetterOrDigit).lowercase()
    val y = b.filter(Char::isLetterOrDigit).lowercase()
    if (x.isEmpty() && y.isEmpty()) return 1.0
    if (x.isEmpty() || y.isEmpty()) return 0.0
    var previous = IntArray(y.length + 1) { it }
    for (i in 1..x.length) {
        val row = IntArray(y.length + 1)
        row[0] = i
        for (j in 1..y.length) {
            val cost = if (x[i - 1] == y[j - 1]) 0 else 1
            row[j] = min(min(row[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost)
        }
        previous = row
    }
    return 1.0 - previous[y.length].toDouble() / max(x.length, y.length)
}

/**
 * Keeps one subtitle steady while ML Kit reads it slightly differently from frame to frame: a read
 * at least [SCREEN_TEXT_SAME_LINE_SIMILARITY] alike keeps the line and its [revision]; another line
 * starts a new revision, and an empty band clears it.
 */
internal class ScreenTextStabilizer {
    var current: ScreenTextLine? = null
        private set
    var revision = 0L
        private set

    /** True when the shown line changed. */
    fun accept(next: ScreenTextLine?): Boolean {
        val shown = current
        if (next == null) {
            if (shown == null) return false
            current = null
            revision++
            return true
        }
        if (shown != null && screenTextSimilarity(shown.text, next.text) >= SCREEN_TEXT_SAME_LINE_SIMILARITY) return false
        current = next
        revision++
        return true
    }

    fun reset() {
        current = null
        revision++
    }
}

/** The page's answer to the band script (`webScreenTextFrameScript`), or null when it gave nothing usable. */
internal fun parseScreenTextFrame(rawValue: String?): ScreenTextFrame? {
    if (rawValue.isNullOrBlank() || rawValue == "null") return null
    return try {
        val text = JSONTokener(rawValue).nextValue() as? String ?: return null
        val json = JSONObject(text)
        when {
            json.optBoolean("unreadable") -> ScreenTextFrame(false, null, 0, 0, 0L, unreadable = true)
            json.optBoolean("same") -> ScreenTextFrame(true, null, 0, 0, 0L)
            else -> imageFrame(json)
        }
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun imageFrame(json: JSONObject): ScreenTextFrame? {
    val image = json.optString("image")
    if (!image.startsWith(SCREEN_TEXT_JPEG_DATA_URL) || image.length > SCREEN_TEXT_MAX_DATA_URL_CHARS) return null
    val width = json.optInt("w")
    val height = json.optInt("h")
    if (width <= 0 || height <= 0) return null
    val jpeg = Base64.getDecoder().decode(image.substring(SCREEN_TEXT_JPEG_DATA_URL.length))
    val timeMs = (json.optDouble("t", 0.0).takeIf { it.isFinite() } ?: 0.0).times(1_000).toLong()
    return ScreenTextFrame(false, jpeg, width, height, timeMs)
}
