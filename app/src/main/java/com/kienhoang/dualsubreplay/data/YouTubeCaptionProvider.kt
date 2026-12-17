package com.kienhoang.dualsubreplay.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.nio.charset.StandardCharsets

internal const val MAX_YOUTUBE_RESPONSE_BYTES = 8 * 1024 * 1024

internal class ResponseLimitExceededException(
    message: String,
) : Exception(message)

/**
 * OkHttp 4 tries resolved addresses sequentially. A short whole-call timeout can therefore expire
 * on a broken IPv6 route before the IPv4 route is attempted, while Chromium/WebView succeeds via
 * its own connection racing. Prefer IPv4 when both families are available, but retain IPv6 as a
 * fallback so IPv6-only/NAT64 networks still work.
 */
internal fun preferIpv4Addresses(addresses: List<InetAddress>): List<InetAddress> =
    addresses.sortedBy { address -> if (address is Inet4Address) 0 else 1 }

internal fun trustedYouTubeCaptionUrl(url: String): HttpUrl? {
    val parsed = url.toHttpUrlOrNull() ?: return null
    val trustedHost = parsed.host == "youtube.com" || parsed.host.endsWith(".youtube.com")
    return parsed.takeIf {
        it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() && trustedHost
    }
}

internal fun isGeneratedTrack(track: JSONObject): Boolean =
    track.optString("kind") == "asr" || track.optString("vssId").startsWith("a.")

/** YouTube's id of [track] (`vssId`); a track without one gets the id YouTube would give it. */
internal fun captionTrackId(track: JSONObject): String =
    track.optString("vssId").ifBlank {
        val code = track.optString("languageCode")
        if (code.isBlank()) "" else (if (isGeneratedTrack(track)) "a." else ".") + code
    }

private fun baseLanguage(track: JSONObject): String =
    track.optString("languageCode").substringBefore('-').lowercase()

/**
 * A romanized track, such as `ja-Latn` ("Japanese (Latin) - Romaji"): same base language as the
 * real captions, but written in Latin letters, so it is never the one to study or translate.
 */
internal fun isRomanizedTrack(track: JSONObject): Boolean =
    track.optString("languageCode").split('-').drop(1).any { it.equals("Latn", ignoreCase = true) }

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull(::optJSONObject)

/**
 * The user's explicit source languages (empty for Auto), the language they study, if known, and
 * the track they picked for this video, if any.
 */
internal data class CaptionLanguageChoice(
    val preferred: List<String>,
    val learning: String?,
    val track: String? = null,
)

/**
 * Writing systems that point to a language, with the languages to try in order. Latin letters are
 * left out on purpose: many Japanese-learning channels title their videos in English.
 */
private val SCRIPT_LANGUAGES: Map<Character.UnicodeScript, List<String>> =
    mapOf(
        Character.UnicodeScript.HIRAGANA to listOf("ja"),
        Character.UnicodeScript.KATAKANA to listOf("ja"),
        Character.UnicodeScript.HANGUL to listOf("ko"),
        Character.UnicodeScript.HAN to listOf("zh", "ja"),
        Character.UnicodeScript.THAI to listOf("th"),
        Character.UnicodeScript.ARABIC to listOf("ar", "fa", "ur"),
        Character.UnicodeScript.HEBREW to listOf("he", "iw"),
        Character.UnicodeScript.DEVANAGARI to listOf("hi", "mr", "ne"),
        Character.UnicodeScript.CYRILLIC to listOf("ru", "uk", "bg", "sr"),
        Character.UnicodeScript.GREEK to listOf("el"),
    )

/**
 * The languages a title or description is written in, likeliest first, judged only from
 * non-Latin scripts. Any kana means Japanese (a Japanese title often mixes in kanji and English);
 * otherwise the script with the most letters wins. With [mustDominate], those letters also have
 * to outnumber Latin ones, which suits descriptions that mix languages.
 */
internal fun textScriptLanguages(
    text: String,
    mustDominate: Boolean = false,
): List<String> {
    val counts = mutableMapOf<Character.UnicodeScript, Int>()
    text.codePoints().filter(Character::isLetter).forEach { codePoint ->
        val script = Character.UnicodeScript.of(codePoint)
        counts[script] = (counts[script] ?: 0) + 1
    }
    val latin = counts[Character.UnicodeScript.LATIN] ?: 0
    val kana = (counts[Character.UnicodeScript.HIRAGANA] ?: 0) + (counts[Character.UnicodeScript.KATAKANA] ?: 0)
    val (script, letters) =
        if (kana >= MIN_SCRIPT_LETTERS) {
            Character.UnicodeScript.HIRAGANA to kana
        } else {
            counts.filterKeys(SCRIPT_LANGUAGES::containsKey).maxByOrNull { it.value }?.toPair() ?: return emptyList()
        }
    if (letters < MIN_SCRIPT_LETTERS || (mustDominate && letters <= latin)) return emptyList()
    return SCRIPT_LANGUAGES.getValue(script)
}

private const val MIN_SCRIPT_LETTERS = 2

/** The first language the title (or, failing that, a mostly non-Latin description) points to that has a track. */
private fun titleCaptionLanguage(
    videoDetails: JSONObject?,
    trackLanguages: Set<String>,
): String? {
    val title = videoDetails?.optString("title").orEmpty()
    val description = videoDetails?.optString("shortDescription").orEmpty()
    val candidates = textScriptLanguages(title).ifEmpty { textScriptLanguages(description, mustDominate = true) }
    return candidates.firstOrNull { it in trackLanguages }
}

/**
 * The language actually spoken in the video, from the strongest signal to the weakest:
 * 1. YouTube's speech recognizer builds the auto-generated track from the audio, so that track wins
 *    even when the creator labelled the audio wrongly (a Japanese video tagged "English (US)" still
 *    has `a.ja`).
 * 2. The script of the title (or description), when a track exists in that language: a Japanese
 *    title with Japanese and English creator tracks means Japanese speech.
 * 3. The default audio track's declared language (`ja.4`).
 * 4. The language the user is learning ([learningLanguage]), when the video has a track in it.
 * 5. The creator's default caption, last: on learning channels it is usually the English translation.
 */
internal fun spokenCaptionLanguage(
    renderer: JSONObject,
    videoDetails: JSONObject? = null,
    learningLanguage: String? = null,
): String? {
    val tracks = renderer.optJSONArray("captionTracks")?.objects().orEmpty()
    val trackLanguages = tracks.map(::baseLanguage).filter(String::isNotBlank).toSet()
    val audioTracks = renderer.optJSONArray("audioTracks")
    val defaultAudio = audioTracks?.optJSONObject(renderer.optInt("defaultAudioTrackIndex", 0))
    val defaultAudioCaptions =
        defaultAudio?.optJSONArray("captionTrackIndices")?.let { indices ->
            (0 until indices.length()).mapNotNull { tracks.getOrNull(indices.optInt(it, -1)) }
        }.orEmpty()
    val generated = defaultAudioCaptions.firstOrNull(::isGeneratedTrack) ?: tracks.firstOrNull(::isGeneratedTrack)
    val audioLanguage =
        defaultAudio
            ?.optString("audioTrackId")
            ?.substringBefore('.')
            ?.substringBefore('-')
            ?.lowercase()
            ?.takeIf(String::isNotBlank)
    val learning = learningLanguage?.substringBefore('-')?.lowercase()?.takeIf { it in trackLanguages }
    return generated?.let(::baseLanguage)?.takeIf(String::isNotBlank)
        ?: titleCaptionLanguage(videoDetails, trackLanguages)
        ?: audioLanguage
        ?: learning
        ?: defaultAudio?.optInt("defaultCaptionTrackIndex", -1)?.let(tracks::getOrNull)?.let(::baseLanguage)?.takeIf(String::isNotBlank)
}

/**
 * The track the user picked ([preferredTrack]) wins while the video has it. Otherwise an explicit
 * source-language choice wins, then the spoken language, then any other track. Within a language
 * a creator-written track beats the auto-generated one, and a romanized track comes last: a
 * Japanese video with only auto-generated Japanese and a creator's Romaji track gets the Japanese one.
 */
internal fun selectCaptionTrack(
    renderer: JSONObject,
    preferredLanguages: List<String>,
    videoDetails: JSONObject? = null,
    learningLanguage: String? = null,
    preferredTrack: String? = null,
): JSONObject? {
    val tracks = renderer.optJSONArray("captionTracks")?.objects().orEmpty()
    preferredTrack?.takeIf(String::isNotBlank)?.let { id -> tracks.firstOrNull { captionTrackId(it) == id }?.let { return it } }
    val normalized = preferredLanguages.map { it.substringBefore('-').lowercase() }
    val spoken = spokenCaptionLanguage(renderer, videoDetails, learningLanguage)
    return tracks.maxByOrNull { track ->
        val language = baseLanguage(track)
        val preferenceIndex = normalized.indexOf(language)
        val preferenceScore = if (preferenceIndex >= 0) 1_000 - preferenceIndex * 100 else 0
        val spokenScore = if (language == spoken) 500 else 0
        val manualScore = if (isGeneratedTrack(track)) 0 else 20
        val romanizedScore = if (isRomanizedTrack(track)) -40 else 0
        preferenceScore + spokenScore + manualScore + romanizedScore
    }
}

/**
 * Every caption track of [tracks], named as YouTube names them, so the user can pick any of them
 * (creator-written or auto-generated, Simplified or Traditional Chinese, each English version). A
 * romanized track (Romaji, pinyin) is left out while its language has another track: Google
 * Translate returns romanized lines unchanged, so it would give no translation.
 */
internal fun availableLanguages(tracks: JSONArray): List<CaptionLanguage> {
    val all = (0 until tracks.length()).mapNotNull(tracks::optJSONObject).filter { it.optString("languageCode").isNotBlank() }
    val written = all.filterNot(::isRomanizedTrack).map(::baseLanguage).toSet()
    return all
        .filterNot { isRomanizedTrack(it) && baseLanguage(it) in written }
        .map { track ->
            val code = track.optString("languageCode")
            CaptionLanguage(
                code = code,
                name =
                    track
                        .optJSONObject("name")
                        ?.let(::captionName)
                        .orEmpty()
                        .ifBlank { code.uppercase() },
                trackId = captionTrackId(track),
                generated = isGeneratedTrack(track),
            )
        }.distinctBy { it.trackId }
}

private fun captionName(name: JSONObject): String {
    name.optString("simpleText").takeIf(String::isNotBlank)?.let { return it }
    val runs = name.optJSONArray("runs") ?: return ""
    return (0 until runs.length())
        .mapNotNull(runs::optJSONObject)
        .joinToString(separator = "") { it.optString("text") }
}

internal fun readUtf8WithLimit(
    input: InputStream,
    maxBytes: Int = MAX_YOUTUBE_RESPONSE_BYTES,
): String {
    require(maxBytes >= 0)
    val output = ByteArrayOutputStream(minOf(maxBytes, 8 * 1024))
    val buffer = ByteArray(8 * 1024)
    var totalBytes = 0
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        if (count == 0) continue
        if (count > maxBytes - totalBytes) {
            throw ResponseLimitExceededException(
                "YouTube returned a response larger than the 8 MiB safety limit.",
            )
        }
        output.write(buffer, 0, count)
        totalBytes += count
    }
    return output.toString(StandardCharsets.UTF_8.name())
}
