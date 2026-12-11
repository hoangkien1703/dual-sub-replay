package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Live AI caption lines get revisions far from the page's own and from the picture text's, so none collide. */
private const val LIVE_AUDIO_REVISION_BASE = 2_000_000_000_000L

enum class LiveAudioPhase { LISTENING, PROBLEM }

/**
 * Caption [videoId]'s sound with Gemini's live transcription (lines about 1–2 s behind; owner pick
 * 2026-12-12: this one mode only, for any video); [language] is the Original language picked, or null for Auto.
 */
internal data class LiveAudioRequest(
    val videoId: String,
    val language: String? = null,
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
)

internal data class LiveAudioLine(
    val videoId: String,
    val text: String,
    val language: String?,
    val revision: Long,
    val mediaTimeMs: Long,
)

/**
 * Between the view model, which starts and stops a video's AI captions, and the listener in the
 * YouTube page (LiveAudioCaptionReader, src/github), which hears the video and asks Gemini. While they
 * replace the captions, the playback ticker hands [liveSample] to the live subtitle path in place of
 * the page's own captions. The Google Play build never starts it: its listener and button are no-op stubs.
 */
internal object LiveAudioCaptionBridge {
    private val mutableRequest = MutableStateFlow<LiveAudioRequest?>(null)
    private val mutableStatus = MutableStateFlow<LiveAudioCaptionStatus?>(null)
    private val mutableLine = MutableStateFlow<LiveAudioLine?>(null)
    private var revision = 0L

    /** The video being captioned, or null. */
    val request: StateFlow<LiveAudioRequest?> = mutableRequest.asStateFlow()
    val status: StateFlow<LiveAudioCaptionStatus?> = mutableStatus.asStateFlow()

    @Synchronized
    fun start(request: LiveAudioRequest) {
        mutableLine.value = null
        mutableStatus.value = LiveAudioCaptionStatus(request.videoId, LiveAudioPhase.LISTENING)
        mutableRequest.value = request
    }

    @Synchronized
    fun stop() {
        mutableRequest.value = null
        mutableStatus.value = null
        mutableLine.value = null
    }

    /** Listening stopped for [problem]; the card says why and offers Try again. */
    @Synchronized
    fun problem(
        videoId: String,
        problem: AiSubtitleProblem,
        detail: String? = null,
    ) {
        if (mutableRequest.value?.videoId != videoId) return
        mutableRequest.value = null
        mutableLine.value = null
        mutableStatus.value = LiveAudioCaptionStatus(videoId, LiveAudioPhase.PROBLEM, problem, detail?.take(DETAIL_CHARS))
    }

    /** Shows [text], heard at [mediaTimeMs] of [videoId], as the live line. */
    @Synchronized
    fun show(
        videoId: String,
        text: String,
        language: String?,
        mediaTimeMs: Long,
    ) {
        if (mutableRequest.value?.videoId != videoId) return
        revision++
        mutableLine.value = LiveAudioLine(videoId, text, language, revision, mediaTimeMs)
    }

    /** True while [videoId]'s sound is being captioned. */
    fun listening(videoId: String?): Boolean = videoId != null && mutableRequest.value?.videoId == videoId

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
