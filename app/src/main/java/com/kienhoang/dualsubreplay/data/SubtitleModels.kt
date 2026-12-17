package com.kienhoang.dualsubreplay.data

data class RawCaptionCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<SubtitleWord> = emptyList(),
    /** Transient coverage of a validated punctuation reply, including unchanged interior cues. */
    val aiPunctuated: Boolean = false,
)

data class SubtitleSegment(
    val id: Long,
    val startMs: Long,
    val endMs: Long,
    val originalText: String,
    val translatedText: String? = null,
    val words: List<SubtitleWord> = emptyList(),
    val sentence: SentenceSlice? = null,
    /** Display-only. The translation belongs to the parent, even when only a middle row is loaded. */
    val sentenceReference: Boolean = false,
    /** On the raw track only, valid anchors hidden by the legacy capitalization fallback. */
    val sourceAnchors: List<SubtitleWord> = emptyList(),
)

/**
 * The complete sentence a short display row belongs to. [cuts] are the character offsets where the
 * sentence's rows start (after the first) and [index] is this row. The sentence is translated once
 * so ML Kit sees full context; every row derives the same split of that translation.
 */
data class SentenceSlice(
    val text: String,
    val cuts: List<Int>,
    val index: Int,
    val semantic: Boolean = false,
)

/** A single spoken word/chunk with its absolute timing inside the video. */
data class SubtitleWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

data class CaptionTrackResult(
    val languageCode: String,
    val isGenerated: Boolean,
    val cues: List<RawCaptionCue>,
    val availableLanguages: List<CaptionLanguage> = emptyList(),
    /** YouTube's id of the track the cues came from (`vssId`, such as `a.ja`), or blank when unknown. */
    val trackId: String = "",
    /** The cues are a song's synced lyrics from LRCLIB (an [AI_SUBTITLE_TRACK_ID] track not written by Gemini). */
    val lyrics: Boolean = false,
)

/** One caption track of a video, as the "Original caption language" list offers it. */
data class CaptionLanguage(
    val code: String,
    val name: String,
    /** YouTube's id of this track (`vssId`); blank for a language without a known track. */
    val trackId: String = "",
    val generated: Boolean = false,
)
