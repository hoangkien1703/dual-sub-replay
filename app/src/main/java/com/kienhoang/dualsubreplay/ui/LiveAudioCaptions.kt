package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.data.longestCommonRun
import com.kienhoang.dualsubreplay.data.spokenTokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Live AI caption lines get revisions far from the page's own and from the picture text's, so none collide. */
private const val LIVE_AUDIO_REVISION_BASE = 2_000_000_000_000L

enum class LiveAudioPhase { LISTENING, PROBLEM }

/**
 * How the AI live captions hear and translate (owner ask 2026-12-12 to compare both): Gemini's live
 * transcription with the app's translation, Gemini 4 Live Translate alone, or (the panel's Start button)
 * Live Translate with the transcription when the key can't use it.
 */
enum class LiveAudioWay { TRANSCRIBE, LIVE_TRANSLATE, LIVE_TRANSLATE_OR_TRANSCRIBE }

/**
 * Caption [videoId]'s sound with Gemini Live Translate into [target] (owner pick 2026-12-12), or with
 * its live transcription and the app's translation when [target] is null or, with [fallback], when the
 * key can't use Live Translate. [language] is the Original language picked, or null for Auto.
 */
internal data class LiveAudioRequest(
    val videoId: String,
    val language: String? = null,
    val target: String? = null,
    val fallback: Boolean = true,
)

/**
 * "AI live real-time (Gemini)": captions written by Gemini from the video's sound (GitHub build only,
 * owner OK 2026-12-12, docs/specs/2026-12-11-live-ai-captions-from-page-sound.md): listening, or why it
 * stopped ([detail] is the service's own words, key removed, for reports). While a status stands for a
 * video, the AI captions replace that video's own captions; leaving them loads the captions again.
 */
data class LiveAudioCaptionStatus(
    val videoId: String,
    val phase: LiveAudioPhase,
    val problem: AiSubtitleProblem? = null,
    val detail: String? = null,
    /** Gemini Live Translate was asked for (Original language → AI live translate (Gemini 4)). */
    val liveTranslate: Boolean = false,
)

/** One finished sentence Gemini heard in [videoId], numbered in the order heard; each is translated once. */
internal data class LiveAudioSentence(
    val videoId: String,
    val number: Long,
    val text: String,
    val language: String?,
    val mediaTimeMs: Long,
    /** Gemini Live Translate's translation; null when the app translates it. */
    val translated: String? = null,
)

/** A finished sentence of the live captions in the panel's transcript list, with its translation once it has one. */
data class LiveSentenceLine(
    val number: Long,
    val original: String,
    val translated: String?,
    val mediaTimeMs: Long = 0L,
)

internal data class LiveAudioLine(
    val videoId: String,
    val text: String,
    val language: String?,
    val revision: Long,
    val mediaTimeMs: Long,
    val translated: String? = null,
    /** Character index in [text] where growing interim words begin (`text.length` when all finalized). */
    val tentativeStart: Int = text.length,
)

/**
 * Between the view model, which starts and stops a video's AI captions, and the listener in the
 * YouTube page (LiveAudioCaptionReader, src/github), which hears the video and asks Gemini. While they
 * replace the captions, [AppViewModel] collects [line] reactively (no polling wait) and the playback
 * ticker hands [liveSample] to the live subtitle path in place of the page's own captions. The Google
 * Play build never starts it: its listener and button are no-op stubs.
 */
internal object LiveAudioCaptionBridge {
    private val mutableRequest = MutableStateFlow<LiveAudioRequest?>(null)
    private val mutableStatus = MutableStateFlow<LiveAudioCaptionStatus?>(null)
    private val mutableLine = MutableStateFlow<LiveAudioLine?>(null)
    private val mutableSentences = MutableStateFlow<List<LiveAudioSentence>>(emptyList())
    private var revision = 0L
    private var sentenceNumber = 0L

    /** The video being captioned, or null. */
    val request: StateFlow<LiveAudioRequest?> = mutableRequest.asStateFlow()
    val status: StateFlow<LiveAudioCaptionStatus?> = mutableStatus.asStateFlow()

    /** The newest live line, collected reactively by [AppViewModel] for immediate word-by-word updates. */
    val line: StateFlow<LiveAudioLine?> = mutableLine.asStateFlow()

    /** The finished sentences heard in the video being captioned, oldest first, the newest [LIVE_SENTENCES_KEPT]. */
    val sentences: StateFlow<List<LiveAudioSentence>> = mutableSentences.asStateFlow()

    @Synchronized
    fun start(request: LiveAudioRequest) {
        mutableLine.value = null
        if (mutableSentences.value.firstOrNull()?.videoId != request.videoId) mutableSentences.value = emptyList()
        mutableStatus.value = LiveAudioCaptionStatus(request.videoId, LiveAudioPhase.LISTENING, liveTranslate = request.target != null)
        mutableRequest.value = request
    }

    @Synchronized
    fun stop(clearSentences: Boolean = true) {
        mutableRequest.value = null
        mutableStatus.value = null
        mutableLine.value = null
        if (clearSentences) mutableSentences.value = emptyList()
    }

    /** Listening stopped for [problem]; the card says why and offers Try again. */
    @Synchronized
    fun problem(
        videoId: String,
        problem: AiSubtitleProblem,
        detail: String? = null,
    ) {
        val request = mutableRequest.value?.takeIf { it.videoId == videoId } ?: return
        mutableRequest.value = null
        mutableLine.value = null
        mutableStatus.value =
            LiveAudioCaptionStatus(
                videoId = videoId,
                phase = LiveAudioPhase.PROBLEM,
                problem = problem,
                detail = detail?.take(DETAIL_CHARS),
                liveTranslate = request.target != null,
            )
    }

    /** Shows [text], heard at [mediaTimeMs] of [videoId], as the live line. */
    @Synchronized
    fun show(
        videoId: String,
        text: String,
        language: String?,
        mediaTimeMs: Long,
        translated: String? = null,
        tentativeStart: Int = text.length,
    ) {
        if (mutableRequest.value?.videoId != videoId) return
        revision++
        mutableLine.value =
            LiveAudioLine(
                videoId = videoId,
                text = text,
                language = language,
                revision = revision,
                mediaTimeMs = mediaTimeMs,
                translated = translated,
                tentativeStart = tentativeStart.coerceIn(0, text.length),
            )
    }

    /** The target language changed while listening: the listener starts again with the new one. */
    @Synchronized
    fun retarget(target: String) {
        val request = mutableRequest.value ?: return
        if (request.target != null && request.target != target) mutableRequest.value = request.copy(target = target)
    }

    /** Adds [text], a finished sentence heard at [mediaTimeMs] of [videoId], to [sentences]. */
    @Synchronized
    fun sentence(
        videoId: String,
        text: String,
        language: String?,
        mediaTimeMs: Long,
        translated: String? = null,
    ) {
        if (mutableRequest.value?.videoId != videoId || text.isBlank()) return
        sentenceNumber++
        val sentence = LiveAudioSentence(videoId, sentenceNumber, text.trim(), language, mediaTimeMs, translated?.trim()?.ifEmpty { null })
        mutableSentences.value = (mutableSentences.value.filter { it.videoId == videoId } + sentence).takeLast(LIVE_SENTENCES_KEPT)
    }

    /** True while [videoId]'s sound is being captioned. */
    fun listening(videoId: String?): Boolean = videoId != null && mutableRequest.value?.videoId == videoId

    /** True while [videoId] is captioned the way [request] asks (Live Translate or the transcription). */
    fun listening(request: LiveAudioRequest): Boolean {
        val current = mutableRequest.value ?: return false
        return current.videoId == request.videoId && (current.target == null) == (request.target == null)
    }

    /** True while the AI captions stand in for [videoId]'s own captions: listening, or showing why they stopped. */
    fun replacesCaptions(videoId: String?): Boolean = videoId != null && mutableStatus.value?.videoId == videoId

    /** The newest line Gemini wrote for [videoId], as a live caption; null when none. */
    fun liveSample(videoId: String): LiveCaptionSample? {
        val line = mutableLine.value?.takeIf { it.videoId == videoId } ?: return null
        return LiveCaptionSample(
            text = line.text,
            revision = LIVE_AUDIO_REVISION_BASE + line.revision,
            mediaTimeMs = line.mediaTimeMs,
            present = true,
            videoId = videoId,
            languageCode = line.language,
            aiAudio = true,
            translated = line.translated,
            tentativeStart = line.tentativeStart,
        )
    }
}

/** The open video's sound is being captioned by Gemini. */
internal fun DualSubUiState.listensToLiveAudio(): Boolean =
    liveAudio?.let { it.videoId == activeVideoId && it.phase == LiveAudioPhase.LISTENING } == true

/** Why the open video's AI captions stopped, or null. */
internal fun DualSubUiState.liveAudioProblem(): AiSubtitleProblem? = liveAudioStopped()?.problem

/** The open video's AI captions that stopped, with why, or null. */
internal fun DualSubUiState.liveAudioStopped(): LiveAudioCaptionStatus? =
    liveAudio?.takeIf { it.videoId == activeVideoId && it.phase == LiveAudioPhase.PROBLEM }

/** The AI captions stand in for the open video's own captions (listening, or stopped with a reason). */
internal fun DualSubUiState.picksLiveAudio(): Boolean = liveAudio?.videoId?.let { it == activeVideoId } == true

private const val DETAIL_CHARS = 200

/** The panel keeps this many finished sentences of the AI live captions, until the video is left. */
internal const val LIVE_SENTENCES_KEPT = 100

/** The words under the button after live AI captions stopped. */
internal fun liveAudioProblemText(problem: AiSubtitleProblem): Int =
    when (problem) {
        // Gemini's live transcription isn't open to this key (or not offered any more).
        AiSubtitleProblem.VIDEO_UNAVAILABLE -> R.string.live_audio_realtime_unavailable
        AiSubtitleProblem.NO_KEY -> R.string.ai_subtitles_problem_key
        AiSubtitleProblem.LIMIT -> R.string.ai_subtitles_problem_limit
        AiSubtitleProblem.BUSY -> R.string.ai_subtitles_problem_busy
        AiSubtitleProblem.NETWORK -> R.string.ai_subtitles_problem_network
        AiSubtitleProblem.REFUSED -> R.string.live_audio_problem_refused
        AiSubtitleProblem.NO_SPEECH -> R.string.live_audio_no_sound
        else -> R.string.ai_subtitles_problem_failed
    }

/**
 * The translation to show under the live AI line [line]: the translations of the finished [sentences]
 * that are on the line now, oldest first, or null while none of them is translated. A sentence from an
 * earlier line never shows under a new one (owner report 2026-12-12, PR 391's screenshots).
 */
internal fun lineTranslation(
    line: String?,
    sentences: List<LiveSentenceLine>,
): String? {
    val lineTokens = line?.let(::spokenTokens).orEmpty()
    if (lineTokens.isEmpty()) return null
    return sentences
        .takeLast(LINE_SENTENCES_CHECKED)
        .filter { sentence -> !sentence.translated.isNullOrBlank() && onLine(spokenTokens(sentence.original), lineTokens) }
        .joinToString(" ") { it.translated.orEmpty().trim() }
        .ifBlank { null }
}

/** True when most of [sentence] is on [line] side by side: the line can begin partway into its first sentence. */
private fun onLine(
    sentence: List<String>,
    line: List<String>,
): Boolean {
    if (sentence.isEmpty()) return false
    val needed = if (sentence.size <= 2) sentence.size else (sentence.size * 3 + 4) / 5
    return longestCommonRun(sentence, line) >= needed
}

private const val LINE_SENTENCES_CHECKED = 6
