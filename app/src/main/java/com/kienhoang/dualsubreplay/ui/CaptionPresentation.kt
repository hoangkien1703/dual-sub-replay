package com.kienhoang.dualsubreplay.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.data.DictationCheck
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleWord
import com.kienhoang.dualsubreplay.data.VideoKeys

internal data class LearningOverlayContent(
    val originalText: String?,
    val translatedText: String?,
    val statusText: String?,
    val activeWordIndex: Int = -1,
    val segment: SubtitleSegment? = null,
    val words: List<SubtitleWord> = segment?.words.orEmpty(),
    /** Settings → Languages → Third line, under the translation; null while off or not translated yet. */
    val thirdText: String? = null,
    /** A video with no captions: what the box's button offers (see [noCaptionsOverlayAction]); null shows Retry. */
    val noCaptionsAction: NoCaptionsOverlayAction? = null,
    /** Listening practice while the video plays: the line as dots, shown with a tap (see [listeningOverlayContent]). */
    val hiddenLine: HiddenOverlayLine? = null,
    /** "Waiting for the next caption…" between two lines: the box's ⏮ and ⏭ still show (lion737, #81, 2026-12-07). */
    val betweenLines: Boolean = false,
    /** A video with no captions: "Read the text on the video" under the AI button; null hides it. */
    val onReadScreenText: (() -> Unit)? = null,
    /** Character offset in [originalText] where growing live words start, or null when finalized. */
    val tentativeStart: Int? = null,
)

/** True when the box's ⏮ and ⏭ can play a line: on a line, or between two of them. */
internal fun LearningOverlayContent.hasLineButtons(): Boolean = segment != null || betweenLines

/** The box's line hidden as dots for Listening practice, and what a tap on them does. */
internal class HiddenOverlayLine(
    val dots: String,
    val onReveal: () -> Unit,
)

/**
 * The line the box's ▶ plays: the first one starting after [line]. The lines are a window around the
 * playing time, so it is looked up by time, not by index.
 */
internal fun lineAfter(
    segments: List<SubtitleSegment>,
    line: SubtitleSegment,
): SubtitleSegment? = segments.filter { it.startMs > line.startMs }.minByOrNull { it.startMs }

/** The line the box's ⏮ plays: the last one starting before [line], looked up by time like [lineAfter]. */
internal fun lineBefore(
    segments: List<SubtitleSegment>,
    line: SubtitleSegment,
): SubtitleSegment? = segments.filter { it.startMs < line.startMs }.maxByOrNull { it.startMs }

/** Between lines, ⏮ plays the line that just ended: the last one starting at or before [timeMs]. */
internal fun lineBeforeTime(
    segments: List<SubtitleSegment>,
    timeMs: Long,
): SubtitleSegment? = segments.filter { it.startMs <= timeMs }.maxByOrNull { it.startMs }

/** Between lines, ⏭ plays the next one: the first starting after [timeMs]. */
internal fun lineAfterTime(
    segments: List<SubtitleSegment>,
    timeMs: Long,
): SubtitleSegment? = segments.filter { it.startMs > timeMs }.minByOrNull { it.startMs }

/** Looks up the app's own texts, so plain JVM tests can pass a stub instead of Android resources. */
internal interface UiStrings {
    fun get(
        @StringRes id: Int,
        vararg formatArgs: Any,
    ): String
}

/** [UiStrings] read from these resources, in the interface language. */
internal fun Resources.uiStrings(): UiStrings =
    object : UiStrings {
        override fun get(
            id: Int,
            vararg formatArgs: Any,
        ): String = if (formatArgs.isEmpty()) getString(id) else getString(id, *formatArgs)
    }

/** [learningOverlayContent] with the app's own texts in the interface language. */
@Composable
internal fun learningOverlayContent(
    state: DualSubUiState,
    listening: ListeningPracticeState? = null,
): LearningOverlayContent? = learningOverlayContent(state, LocalResources.current.uiStrings(), listening)

internal fun learningOverlayContent(
    state: DualSubUiState,
    strings: UiStrings,
    listening: ListeningPracticeState? = null,
): LearningOverlayContent? {
    val content = unfilteredLearningOverlayContent(state, strings) ?: return null
    listening?.let { practice -> listeningOverlayContent(state, content, practice)?.let { return it } }
    return content.copy(
        originalText = content.originalText.takeIf { state.showOriginal() },
        translatedText = content.translatedText.takeIf { state.showTranslation() },
        thirdText = content.thirdText.takeIf { state.showTranslation() },
        statusText = content.statusText.takeIf { state.showOriginal() || state.showTranslation() },
    )
}

/**
 * Listening practice on the box and in fullscreen (owner report 2026-12-04): while the video plays,
 * the line shows as dots like the panel's rows, and a tap on them shows it. Null when the usual rules
 * apply (paused, a line set to show, Listen first or Dictation, live subtitles, or no line).
 */
private fun listeningOverlayContent(
    state: DualSubUiState,
    content: LearningOverlayContent,
    listening: ListeningPracticeState,
): LearningOverlayContent? {
    val segment = content.segment ?: return null
    if (!state.listeningInPanel() || state.showOriginal() || state.showTranslation()) return null
    val key = DictationKey(state.activeVideoId, segment.id)
    if (!listening.isRevealed(key)) {
        val dots = DictationCheck.hiddenDots(segment.originalText, state.resolvedSourceLanguage ?: state.sourcePreference)
        return content.copy(
            originalText = null,
            translatedText = null,
            thirdText = null,
            statusText = null,
            hiddenLine = HiddenOverlayLine(dots) { listening.reveal(key) },
        )
    }
    val original = state.originalVisibility != CaptionVisibility.NEVER
    val translation = state.translatedVisibility != CaptionVisibility.NEVER
    return content.copy(
        originalText = content.originalText.takeIf { original },
        translatedText = content.translatedText.takeIf { translation },
        thirdText = content.thirdText.takeIf { translation },
        statusText = null,
    )
}

/** A long gap names the time the captions return, so the box does not look stuck (owner, 2027-01-01). */
private fun betweenLinesText(
    gapEndMs: Long?,
    strings: UiStrings,
): String =
    if (gapEndMs == null) {
        strings.get(R.string.player_waiting_next_caption)
    } else {
        strings.get(R.string.player_no_captions_until, clockTime(gapEndMs))
    }

private fun unfilteredLearningOverlayContent(
    state: DualSubUiState,
    strings: UiStrings,
): LearningOverlayContent? {
    if (state.activeVideoId == null) return null
    if (state.showsNoCaptions()) {
        // Nothing to wait for: say so, never "Live subtitles · Waiting for YouTube captions".
        return LearningOverlayContent(originalText = null, translatedText = null, statusText = noCaptionsStatus(state, strings))
    }
    if (state.liveFallback && (state.readsScreenText() || state.listensToLiveAudio())) {
        val waiting =
            when {
                state.readsScreenText() -> screenTextStatusText(state, strings)
                state.liveAudioRetrying() -> strings.get(R.string.live_audio_retrying)
                else -> strings.get(R.string.live_audio_listening)
            }
        return LearningOverlayContent(
            words = state.liveOriginal?.let(::liveCaptionWords).orEmpty(),
            originalText = state.liveOriginal,
            // AI live captions translate whole sentences: nothing under a line still being said (owner 2026-12-12).
            translatedText = state.liveTranslated ?: screenTextPending(state, strings),
            statusText = if (state.liveOriginal == null) waiting else null,
            tentativeStart = state.liveTentativeStart,
        )
    }
    if (state.liveFallback) {
        return LearningOverlayContent(
            activeWordIndex = if (state.wordHighlightEnabled) state.activeWordIndex else -1,
            words = state.liveOriginal?.let(::liveCaptionWords).orEmpty(),
            originalText = state.liveOriginal,
            translatedText = state.liveTranslated ?: if (state.liveOriginal != null) strings.get(R.string.player_translating) else null,
            // On a live stream the box shows only the line once there is one (owner 2026-12-12, fullscreen).
            statusText = liveFallbackStatus(state, strings),
            tentativeStart = state.liveTentativeStart,
        )
    }
    val active = state.segments.getOrNull(state.currentIndex)
    if (active != null) {
        return LearningOverlayContent(
            originalText = active.originalText,
            translatedText = active.translatedText ?: strings.get(pendingTranslationTextRes(false, state.translationError != null)),
            statusText = null,
            activeWordIndex = if (state.wordHighlightEnabled) state.activeWordIndex else -1,
            segment = active,
            thirdText = state.thirdLineFor(active),
        )
    }
    val betweenLines = state.errorMessage == null && state.statusMessage == null && state.segments.isNotEmpty()
    val status =
        state.errorMessage ?: state.statusMessage
            ?: if (betweenLines) betweenLinesText(state.captionGapEndMs, strings) else null
    return status?.let {
        LearningOverlayContent(originalText = null, translatedText = null, statusText = it, betweenLines = betweenLines)
    }
}

/**
 * True while YouTube has no captions at all for the open video and its player shows none: the
 * subtitle panel shows the no-captions card, and the box on the video says so in one line.
 */
internal fun DualSubUiState.showsNoCaptions(): Boolean =
    liveFallback && noCaptions && liveOriginal == null && !readsScreenText() && !listensToLiveAudio()

/** The text burned into the open video's picture is being read (or its reader is getting ready). */
internal fun DualSubUiState.readsScreenText(): Boolean =
    screenText?.let { it.videoId == activeVideoId && it.phase != ScreenTextPhase.UNAVAILABLE } == true

/** The open video's text couldn't be read on this phone. */
internal fun DualSubUiState.screenTextUnavailable(): Boolean =
    screenText?.let { it.videoId == activeVideoId && it.phase == ScreenTextPhase.UNAVAILABLE } == true

/** The open video's AI subtitles run, if any. */
internal fun DualSubUiState.openVideoAiSubtitles(): AiSubtitleStatus? = aiSubtitles?.takeIf { it.videoId == activeVideoId }

/** What the button on the box over the video offers for a video with no captions (see [noCaptionsOverlayAction]). */
internal enum class NoCaptionsOverlayAction {
    /** A song: free synced lyrics first, never AI (owner pick 2026-11-25). */
    GET_REAL_LYRICS,

    /** The AI assistant has a Gemini key: make the subtitles now (for a song, after no free lyrics matched). */
    MAKE_AI_SUBTITLES,

    /** No Gemini key yet: open Settings → AI assistant. Nothing turns on by itself. */
    ADD_GEMINI_KEY,
}

/**
 * The button the box over the video shows for a YouTube video with no captions, like the panel's
 * no-captions card: none for a live stream (Gemini can't listen to one), a Bilibili video (Gemini
 * reads YouTube links only) or while AI subtitles are being made. A [song] offers its free synced
 * lyrics first.
 */
internal fun noCaptionsOverlayAction(
    state: DualSubUiState,
    geminiReady: Boolean,
    song: Boolean = false,
): NoCaptionsOverlayAction? {
    if (!state.showsNoCaptions() || state.liveStream || VideoKeys.isBilibili(state.activeVideoId)) return null
    if (state.openVideoAiSubtitles()?.working == true) return null
    if (song && !state.noFreeLyrics()) return NoCaptionsOverlayAction.GET_REAL_LYRICS
    return if (geminiReady) NoCaptionsOverlayAction.MAKE_AI_SUBTITLES else NoCaptionsOverlayAction.ADD_GEMINI_KEY
}

/** Free synced lyrics were looked for and none matched the open video. */
internal fun DualSubUiState.noFreeLyrics(): Boolean = openVideoAiSubtitles()?.problem == AiSubtitleProblem.NO_FREE_LYRICS

/** "Translating…" under a line read from the picture; AI live captions show nothing until a sentence ends. */
private fun screenTextPending(
    state: DualSubUiState,
    strings: UiStrings,
): String? {
    val waits = state.liveOriginal != null && state.readsScreenText()
    return if (waits) strings.get(R.string.player_translating) else null
}

/** The box's "Live subtitles · …" line; on a live stream only until a line shows. */
private fun liveFallbackStatus(
    state: DualSubUiState,
    strings: UiStrings,
): String? {
    if (state.liveStream && state.liveOriginal != null) return null
    return strings.get(R.string.player_live_subtitles_status, state.statusMessage.orEmpty())
}

/** "Retry full transcript" on the box over the video: only while live subtitles may still come, or for Bilibili's Try again. */
internal fun showsOverlayRetry(state: DualSubUiState): Boolean =
    // A live stream has no full transcript to retry: the box keeps only the line (owner 2026-12-12, fullscreen).
    state.liveFallback && !state.liveStream && !state.retryingTranscript && !state.readsScreenText() && !state.listensToLiveAudio() &&
        (!state.showsNoCaptions() || VideoKeys.isBilibili(state.activeVideoId))

private fun noCaptionsStatus(
    state: DualSubUiState,
    strings: UiStrings,
): String {
    // Bilibili's own words (sign in, or no subtitles) are already the status.
    if (VideoKeys.isBilibili(state.activeVideoId)) return state.statusMessage ?: strings.get(R.string.bilibili_no_subtitles_title)
    if (state.screenTextUnavailable()) return strings.get(R.string.screen_text_unavailable)
    state.liveAudioProblem()?.let { return strings.get(liveAudioProblemText(it)) }
    if (state.liveStream) return strings.get(R.string.live_no_captions_title)
    if (IS_PLAY_BUILD) return strings.get(R.string.ai_subtitles_no_captions_title)
    val ai = state.openVideoAiSubtitles()
    if (ai?.working == true) return aiSubtitleProgressText(ai, strings)
    ai?.problem?.let { return strings.get(aiSubtitleProblemText(it)) }
    return strings.get(R.string.ai_subtitles_no_captions_body)
}

internal fun LearningOverlayContent.isEmpty(): Boolean =
    originalText == null && translatedText == null && statusText == null && hiddenLine == null

/** The status line while the open video's text is read: getting the reader, or reading. */
internal fun screenTextStatusText(
    state: DualSubUiState,
    strings: UiStrings,
): String =
    strings.get(
        if (state.screenText?.phase == ScreenTextPhase.PREPARING) R.string.screen_text_preparing else R.string.screen_text_reading,
    )

/** The no-captions card and box offer to read the text on the picture: a YouTube video, nothing being made. */
internal fun canReadScreenText(state: DualSubUiState): Boolean =
    state.showsNoCaptions() && !VideoKeys.isBilibili(state.activeVideoId) && state.openVideoAiSubtitles()?.working != true &&
        !screenTextOff()
