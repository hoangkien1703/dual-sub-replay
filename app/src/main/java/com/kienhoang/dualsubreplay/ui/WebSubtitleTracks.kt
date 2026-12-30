package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.subtitleFileLanguage
import com.kienhoang.dualsubreplay.translation.TranslationLanguages

// A player may load every language at once. Keep only timed text, never signed URLs.
private const val MAX_WEB_TRACKS = 20
private val LANGUAGE_PARAM = Regex("""[?&](?:lang|language|srclang|locale)=([a-zA-Z_-]{2,16})(?:&|$)""", RegexOption.IGNORE_CASE)

internal fun webTrackLanguage(
    label: String,
    url: String = "",
): String? {
    languageToken(label)?.let { return it }
    val path = url.substringBefore('#')
    LANGUAGE_PARAM
        .find(path)
        ?.groupValues
        ?.get(1)
        ?.let(::languageToken)
        ?.let { return it }
    val file = path.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')
    // Common names include "movie.en-US.vtt" and "track_eng_3.ass".
    val parts = file.takeLast(160).split('.', '_', ' ').asReversed()
    return parts.firstNotNullOfOrNull(::languageToken)
        ?: file
            .takeLast(80)
            .split('-')
            .asReversed()
            .firstNotNullOfOrNull(::languageToken)
}

private fun languageToken(raw: String): String? {
    val tag = raw.trim().replace('_', '-')
    if (tag.length !in 2..40) return null
    return subtitleFileLanguage("track.$tag.vtt")?.let(TranslationLanguages::normalize)
        ?: TranslationLanguages.findByName(tag)?.code
}

internal class WebSubtitleTracks {
    private val tracks = linkedMapOf<String?, List<RawCaptionCue>>()

    fun clear() = tracks.clear()

    fun put(
        language: String?,
        cues: List<RawCaptionCue>,
        preferred: String?,
    ) {
        if (language !in tracks && tracks.size >= MAX_WEB_TRACKS) {
            tracks.remove(tracks.keys.first { it != preferred })
        }
        tracks[language] = cues
    }

    fun select(
        preferred: String?,
        target: String,
    ): Pair<String?, List<RawCaptionCue>>? {
        val code =
            if (preferred != null) {
                preferred.takeIf { it in tracks }
            } else {
                tracks.keys.firstOrNull { it != null && it != TranslationLanguages.normalize(target) }
                    ?: tracks.keys.firstOrNull()
            }
        return tracks[code]?.let { code to it }
    }
}
