package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.assistant.AiTranslationThinking
import com.kienhoang.dualsubreplay.assistant.aiTranslationModel
import com.kienhoang.dualsubreplay.data.AI_SUBTITLE_TRACK_ID
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.MY_TRANSCRIPT_TRACK_ID
import com.kienhoang.dualsubreplay.data.SONG_LYRICS_TRACK_ID
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.translation.GOOGLE_RECHECK_INTERVAL_MS
import com.kienhoang.dualsubreplay.translation.GoogleWait
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import com.kienhoang.dualsubreplay.data.activeWordIndex as timedActiveWordIndex

/**
 * Fast-changing playback fields split out of [DualSubUiState] so spoken-word ticks and segment
 * advances only recompose subtitle renderers instead of the root screen tree.
 */
@Immutable
data class PlaybackCursor(
    val currentIndex: Int = -1,
    val activeWordIndex: Int = -1,
    val liveOriginal: String? = null,
    val liveTranslated: String? = null,
    /** Character offset in [liveOriginal] where growing tentative words begin, or null when finalized. */
    val liveTentativeStart: Int? = null,
    /** Between lines in a long gap of the captions: when the next one starts, or null. */
    val captionGapEndMs: Long? = null,
)

internal val LocalPlaybackCursor = staticCompositionLocalOf<StateFlow<PlaybackCursor>?> { null }

internal fun DualSubUiState.playbackCursor(): PlaybackCursor =
    PlaybackCursor(currentIndex, activeWordIndex, liveOriginal, liveTranslated, liveTentativeStart, captionGapEndMs)

internal fun DualSubUiState.withCursor(cursor: PlaybackCursor): DualSubUiState =
    copy(
        currentIndex = cursor.currentIndex,
        activeWordIndex = cursor.activeWordIndex,
        liveOriginal = cursor.liveOriginal,
        liveTranslated = cursor.liveTranslated,
        liveTentativeStart = cursor.liveTentativeStart,
        captionGapEndMs = cursor.captionGapEndMs,
    )

/**
 * Lightweight [StateFlow] view over [this] mapped through [transform] that emits only distinct
 * values. Collecting it with `collectAsStateWithLifecycle()` seeds frame 1 from the live value
 * without calling `StateFlow.value` inside composition.
 */
internal fun <T, R> StateFlow<T>.mapState(transform: (T) -> R): StateFlow<R> = MappedStateFlow(this, transform)

private class MappedStateFlow<T, R>(
    private val source: StateFlow<T>,
    private val transform: (T) -> R,
) : StateFlow<R> {
    override val value: R get() = transform(source.value)
    override val replayCache: List<R> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        var hasLast = false
        var last: Any? = null
        source.collect { upstream ->
            val mapped = transform(upstream)
            if (!hasLast || mapped != last) {
                hasLast = true
                last = mapped
                collector.emit(mapped)
            }
        }
    }
}

/** Reads the live [PlaybackCursor] when attached to [AppViewModel], falling back to [state] in isolated tests. */
@Composable
internal fun currentPlaybackCursor(state: DualSubUiState): PlaybackCursor =
    LocalPlaybackCursor.current?.collectAsStateWithLifecycle()?.value ?: state.playbackCursor()

/** Reads only [PlaybackCursor.currentIndex], skipping recomposition on word-highlight ticks. */
@Composable
internal fun currentPlaybackIndex(state: DualSubUiState): Int {
    val flow = LocalPlaybackCursor.current ?: return state.currentIndex
    val indexFlow = remember(flow) { flow.mapState { it.currentIndex } }
    return indexFlow.collectAsStateWithLifecycle().value
}

enum class LoadStage { IDLE, LOADING_CAPTIONS, TRANSLATING, READY, ERROR }

data class PausedSeek(
    val sessionId: String,
    val timeMs: Long,
)

/** Wait for the right window and cursor. In a known silence, scroll without highlighting a word. */
internal fun PausedSeek.scrollTarget(
    segments: List<SubtitleSegment>,
    currentIndex: Int,
): Int {
    val timed = activeSubtitleIndex(segments, timeMs)
    if (timed >= 0) return if (timed == currentIndex) timed else -1
    if (currentIndex >= 0 || segments.isEmpty() || timeMs < segments.first().startMs) return -1
    val next = nearestSegmentIndex(segments, timeMs) + 1
    return if (next in segments.indices) next else -1
}

data class DualSubUiState(
    val liveFallback: Boolean = false,
    /** Stays null in [AppViewModel.state]; populated only via [withCursor], [AppViewModel.currentStateSnapshot], or tests. */
    val liveOriginal: String? = null,
    /** Stays null in [AppViewModel.state]; populated only via [withCursor], [AppViewModel.currentStateSnapshot], or tests. */
    val liveTranslated: String? = null,
    /** Stays null in [AppViewModel.state]; populated via [withCursor] when live words are still tentative. */
    val liveTentativeStart: Int? = null,
    /** Stays null in [AppViewModel.state]; populated via [withCursor] in a long gap between two captions. */
    val captionGapEndMs: Long? = null,
    val retryingTranscript: Boolean = false,
    /** Why the full transcript is missing while live subtitles stand in, or null. */
    val fullTranscriptProblem: String? = null,
    /** YouTube has no caption track at all for the open video, so the panel offers AI subtitles. */
    val noCaptions: Boolean = false,
    /** With [noCaptions]: Bilibili shows this video's subtitles only to signed-in viewers (Bilibili beta). */
    val captionsNeedSignIn: Boolean = false,
    /** With [noCaptions]: the open video is a live stream now, which AI subtitles can't listen to. */
    val liveStream: Boolean = false,
    /** AI subtitles being made for a video, or why they could not be; null when nothing is going on. */
    val aiSubtitles: AiSubtitleStatus? = null,
    /** Reading the text burned into a video's picture (ScreenTextReader.kt), or why it can't; null when not asked. */
    val screenText: ScreenTextStatus? = null,
    /** A live stream's captions written by Gemini from its sound (LiveAudioCaptions.kt), or why they stopped. */
    val liveAudio: LiveAudioCaptionStatus? = null,
    /** The AI live captions' finished sentences for the open video, oldest first, each translated once. */
    val liveSentences: List<LiveSentenceLine> = emptyList(),
    /** The video the page player said is a live stream, known while its captions still load. */
    val pageLiveVideoId: String? = null,
    /** The loaded AI track is a song's synced lyrics from LRCLIB rather than Gemini's transcript. */
    val loadedLyrics: Boolean = false,
    /** Videos whose "Make an AI transcript?" card the person closed; kept in memory only. */
    val aiTranscriptSuggestionClosed: Set<String> = emptySet(),
    val browserUrl: String = YOUTUBE_HOME_URL,
    val browserNavigationRequestId: Long = 0L,
    /** The menu's YouTube tabs; the open one is shown in the one YouTube page, none shows an empty page. */
    val browserTabs: BrowserTabs = BrowserTabs(),
    val activeVideoId: String? = null,
    val subtitlePanelVisible: Boolean = true,
    /**
     * The person closed the subtitles (panel or box). They stay closed on other videos and across
     * fullscreen until the bubble is tapped; kept in memory only, so closing the app resets it.
     */
    val subtitlesClosedByUser: Boolean = false,
    val sourcePreference: String = "auto",
    val targetLanguage: String = "vi",
    /** Settings → Subtitle text → Third subtitle line: one more translation under each subtitle; off by default. */
    val thirdLineEnabled: Boolean = false,
    /** The third line's language, remembered while the line is off; null until one is picked. */
    val thirdLanguage: String? = null,
    /** The third line's texts near playback; see [thirdLineFor]. */
    val thirdLines: ThirdLines = ThirdLines(),
    /** Recent "Translate to" picks, newest first; see [recentLanguagesToShow]. */
    val recentTargetLanguages: List<String> = emptyList(),
    val onboardingCompleted: Boolean = false,
    val guideCompleted: Boolean = false,
    val dailyGoalPromptCompleted: Boolean = false,
    val dailyGoalMinutes: Int = 0,
    val availableSourceLanguages: List<CaptionLanguage> = emptyList(),
    /**
     * The caption track the user picked for [activeVideoId] (its `vssId`), or null to let the
     * language decide. Another video starts from the language again.
     */
    val pickedTrack: String? = null,
    /** The learner saved their own transcript for [activeVideoId] (Settings → Music → My transcripts). */
    val myTranscriptSaved: Boolean = false,
    /** The id of the caption track the transcript came from; counts only while [availableSourceLanguages] lists it. */
    val loadedTrackId: String = "",
    val resolvedSourceLanguage: String? = null,
    val generatedCaptions: Boolean = false,
    val segments: List<SubtitleSegment> = emptyList(),
    val playbackPaused: Boolean = false,
    val pausedSeek: PausedSeek? = null,
    /** Settings → Study tools → Play mode; Listen first shows subtitles only while paused. */
    val studyPlayMode: StudyPlayMode = StudyPlayMode.NORMAL,
    /** Listen first → Then replay it with subtitles: the line plays its second time, subtitles showing. */
    val studyReplayShowsLines: Boolean = false,
    val originalVisibility: CaptionVisibility = CaptionVisibility.ALWAYS,
    val translatedVisibility: CaptionVisibility = CaptionVisibility.ALWAYS,
    /** Stays -1 in [AppViewModel.state]; read via [currentPlaybackIndex], [AppViewModel.playbackCursor], or [withCursor]. */
    val currentIndex: Int = -1,
    /** Stays -1 in [AppViewModel.state]; read via [currentPlaybackCursor], [AppViewModel.playbackCursor], or [withCursor]. */
    val activeWordIndex: Int = -1,
    val fontScale: Float = 1f,
    /** Fullscreen text size (FullscreenTextSize.kt); null while it follows [fontScale]. */
    val fullscreenFontScale: Float? = null,
    val portraitPanelOffsetFraction: Float = DEFAULT_PORTRAIT_PANEL_OFFSET_FRACTION,
    val landscapeSplitEnabled: Boolean = true,
    val originalColorKey: String = DEFAULT_ORIGINAL_COLOR_KEY,
    val translatedColorKey: String = DEFAULT_TRANSLATED_COLOR_KEY,
    val highlightColorKey: String = DEFAULT_HIGHLIGHT_COLOR_KEY,
    val wordHighlightEnabled: Boolean = true,
    val customColorsEnabled: Boolean = true,
    val captionFormat: CaptionFormat = CaptionFormat.SHORT_PHRASES,
    val translationPosition: TranslationPosition = TranslationPosition.BELOW,
    val transcriptFollow: TranscriptFollow = TranscriptFollow.PAGE,
    val isDownloadingTranslationModel: Boolean = false,
    val lockOverlayToVideo: Boolean = false,
    val preloadModelsEnabled: Boolean = false,
    val naturalSubtitlesEnabled: Boolean = true,
    val hideSoundCues: Boolean = DEFAULT_HIDE_SOUND_CUES,
    /** Settings → Captions & translation → Fix sentence breaks with AI (issue #355): off by default. */
    val aiSentenceBreaks: Boolean = false,
    val wordLearningEnabled: Boolean = true,
    val wordLearningTarget: String = DEFAULT_WORD_LEARNING_TARGET,
    val wordLearningActiveOnly: Boolean = true,
    val tapToLearnEnabled: Boolean = true,
    val selectedLearningWord: LearningWordSelection? = null,
    val autoPronounce: Boolean = true,
    val stage: LoadStage = LoadStage.IDLE,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    /** Why translation stopped while the original captions keep playing, or null. */
    val translationError: String? = null,
    val translationEngine: TranslationEngine = TranslationEngine.ON_DEVICE,
    /** Settings → Translation → Wait for Google: how long a row waits for Google before translating without it. */
    val googleWait: GoogleWait = GoogleWait.AUTO,
    /** Settings → Translation → Translate subtitles with an AI choice: the AI assistant's service translates, Google fills the gaps. */
    val aiTranslation: Boolean = false,
    /** With [aiTranslation], rows wait for the AI instead of showing Google's lines first. */
    val aiTranslationOnly: Boolean = false,
    /** Settings → Translation → AI model for translation; empty uses the AI assistant's model. */
    val aiTranslationModel: String = "",
    /** Settings → Translation → AI thinking for translation; off by default. */
    val aiTranslationThinking: AiTranslationThinking = AiTranslationThinking.OFF,
    /**
     * Google failed, so this video translates on the device. The saved engine is unchanged: Google is
     * checked again every [GOOGLE_RECHECK_INTERVAL_MS] and tried again on the next load.
     */
    val onDeviceFallback: Boolean = false,
    /** During [onDeviceFallback], the lines come from YouTube's own translated captions (the device fills gaps). */
    val youTubeTranslationFallback: Boolean = false,
    /** Why Google failed (English diagnostic text, e.g. the HTTP status), shown in the top-right problem details. */
    val onlineTranslationFailureDetail: String? = null,
    /** Why the AI translator's last request failed while [aiTranslation] is on; Google's lines show meanwhile. */
    val aiTranslationProblem: String? = null,
    /** Whether [aiTranslationProblem] is about the AI's answer, not about reaching it: the key works. */
    val aiTranslationAnswerProblem: Boolean = false,
)

/** [state] translating with Google again, without the fallback and its reasons. */
internal fun withGoogleAgain(state: DualSubUiState): DualSubUiState =
    state.copy(
        onDeviceFallback = false,
        youTubeTranslationFallback = false,
        onlineTranslationFailureDetail = null,
        translationError = null,
        aiTranslationProblem = null,
        aiTranslationAnswerProblem = false,
    )

/** The engine actually translating right now: Google, unless this video fell back to on-device. */
internal fun DualSubUiState.translatesWithGoogle(): Boolean = translationEngine == TranslationEngine.GOOGLE_WEB && !onDeviceFallback

internal fun DualSubUiState.onlineTranslationSettings() =
    OnlineTranslationSettings(translationEngine, googleWait, aiTranslation, aiTranslationOnly, aiTranslationModel, aiTranslationThinking)

/**
 * A source-language choice is only rejected when the video's track list is
 * known AND clearly does not contain the requested language. While a load is
 * still in flight (empty list) every valid selection must be accepted so
 * changing the subtitle language mid-video always takes effect (issue #20).
 */
internal fun shouldAcceptSourcePreference(
    requested: String,
    availableSourceLanguages: List<CaptionLanguage>,
): Boolean {
    val normalized = TranslationLanguages.normalize(requested)
    if (normalized == "auto") return true
    if (availableSourceLanguages.isEmpty()) return true
    return availableSourceLanguages.any {
        TranslationLanguages.normalize(it.code) == normalized
    }
}

/** Playback tracking only restarts from zero when a different video loads. */
internal fun shouldResetPlaybackClock(
    previousVideoId: String?,
    newVideoId: String,
): Boolean = previousVideoId != newVideoId

internal fun activeSubtitleIndex(
    segments: List<SubtitleSegment>,
    timeMs: Long,
): Int {
    var low = 0
    var high = segments.lastIndex
    var candidate = -1
    while (low <= high) {
        val middle = (low + high).ushr(1)
        if (segments[middle].startMs <= timeMs) {
            candidate = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return candidate.takeIf { it >= 0 && timeMs < segments[it].endMs } ?: -1
}

internal fun nearestSegmentIndex(
    segments: List<SubtitleSegment>,
    timeMs: Long,
): Int {
    var low = 0
    var high = segments.lastIndex
    var candidate = -1
    while (low <= high) {
        val middle = (low + high).ushr(1)
        if (segments[middle].startMs <= timeMs) {
            candidate = middle
            low = middle + 1
        } else {
            high = middle - 1
        }
    }
    return candidate.coerceAtLeast(0)
}

/** Word currently being spoken inside [segmentIndex]; -1 when none is tracked. */
internal fun activeWordIndex(
    segments: List<SubtitleSegment>,
    segmentIndex: Int,
    timeMs: Long,
): Int =
    segments
        .getOrNull(segmentIndex)
        ?.takeIf { segment -> segment.startMs <= timeMs && timeMs < segment.endMs }
        ?.let { segment -> timedActiveWordIndex(segment.words, timeMs) }
        ?: -1

internal const val YOUTUBE_HOME_URL = "https://m.youtube.com/"

internal fun preferredCaptionLanguages(sourcePreference: String): List<String> =
    sourcePreference.takeUnless { it == "auto" }?.let(::listOf).orEmpty()

/** The start of a source choice that names one caption track instead of a language. */
internal const val TRACK_CHOICE_PREFIX = "track:"

/** The source choice for [language]'s own track, or its language code when the track is unknown. */
internal fun trackChoiceCode(language: CaptionLanguage): String =
    if (language.trackId.isBlank()) language.code else TRACK_CHOICE_PREFIX + language.trackId

/** The track a source choice names, if it names one the video has. */
internal fun pickedCaptionTrack(
    choice: String,
    availableSourceLanguages: List<CaptionLanguage>,
): CaptionLanguage? =
    choice
        .takeIf { it.startsWith(TRACK_CHOICE_PREFIX) }
        ?.removePrefix(TRACK_CHOICE_PREFIX)
        ?.let { id -> availableSourceLanguages.firstOrNull { it.trackId == id } }

/**
 * The Original language list's "AI transcript (Gemini)" (owner pick 2026-11-17): Gemini writes this
 * video's transcript from its sound, even when YouTube has auto-generated captions.
 */
internal const val AI_TRANSCRIPT_CHOICE = TRACK_CHOICE_PREFIX + AI_SUBTITLE_TRACK_ID

/**
 * The Original language list's "Text on the video" (owner OK 2026-12-08): the subtitles burned into the
 * picture are read on the phone in place of the video's own captions (ScreenTextReader.kt).
 */
internal const val SCREEN_TEXT_CHOICE = TRACK_CHOICE_PREFIX + "screen-text"

/**
 * The Original language list's "AI live real-time (Gemini)" for any video (GitHub build only, owner
 * pick 2026-12-12): Gemini's live transcription of the video's sound (LiveAudioCaptions.kt). No dash in
 * the code: the list marks as selected every choice whose code matches up to the first dash.
 */
internal const val LIVE_AI_CHOICE = TRACK_CHOICE_PREFIX + "liveaicaptions"

/** The Original language list's "Song lyrics (LRCLIB)" (owner pick 2026-11-25): the song's free synced lyrics, never AI. */
internal const val SONG_LYRICS_CHOICE = TRACK_CHOICE_PREFIX + SONG_LYRICS_TRACK_ID

/** The Original language list's "My transcript" (owner request 2026-12-18): the learner's own lines for this video. */
internal const val MY_TRANSCRIPT_CHOICE = TRACK_CHOICE_PREFIX + MY_TRANSCRIPT_TRACK_ID

/**
 * What the source list shows as chosen: the AI transcript, the song lyrics, Auto, the loaded track,
 * or the chosen language while loading.
 */
internal fun sourceChoiceSelection(state: DualSubUiState): String =
    when {
        state.picksScreenText() -> SCREEN_TEXT_CHOICE
        state.picksLiveAudio() -> LIVE_AI_CHOICE
        state.loadedTrackId == AI_SUBTITLE_TRACK_ID -> AI_TRANSCRIPT_CHOICE
        state.loadedTrackId == SONG_LYRICS_TRACK_ID -> SONG_LYRICS_CHOICE
        state.loadedTrackId == MY_TRANSCRIPT_TRACK_ID -> MY_TRANSCRIPT_CHOICE
        state.sourcePreference == "auto" -> "auto"
        state.loadedTrackId.isNotBlank() && state.availableSourceLanguages.any { it.trackId == state.loadedTrackId } ->
            TRACK_CHOICE_PREFIX + state.loadedTrackId
        else -> state.sourcePreference
    }

/** "Text on the video" is picked for the open video and is being read. */
private fun DualSubUiState.picksScreenText(): Boolean {
    val reading = screenText ?: return false
    return reading.replacesCaptions && reading.videoId == activeVideoId && reading.phase != ScreenTextPhase.UNAVAILABLE
}

internal fun resolvedSourcePreference(
    requested: String,
    resolved: String,
): String =
    requested.takeIf {
        it == "auto" || TranslationLanguages.normalize(it) == TranslationLanguages.normalize(resolved)
    } ?: "auto"

/**
 * The language the user studies, which Auto uses when a video gives no clearer sign of its spoken
 * language: the onboarding choice, or else the caption language they last picked by hand. Unlike
 * the source preference it never falls back to Auto after a video without that language.
 */
internal fun storedLearningLanguage(
    learning: String?,
    preferredCaption: String?,
): String? =
    listOf(learning, preferredCaption).firstNotNullOfOrNull { raw ->
        raw?.takeIf { it != "auto" }?.let(::normalizeSupportedLanguage)
    }

internal fun storedSourcePreference(raw: String?): String =
    raw
        ?.takeIf { it != "auto" }
        ?.let(::normalizeSupportedLanguage)
        ?: "auto"

private fun normalizeSupportedLanguage(code: String): String? {
    val normalized = TranslationLanguages.normalize(code)
    return normalized.takeIf(TranslationLanguages::isSupported)
}

internal fun normalizedOnboardingLanguages(
    nativeLanguage: String,
    learningLanguage: String,
): Pair<String, String>? {
    val native =
        TranslationLanguages.targetCode(nativeLanguage).takeIf(TranslationLanguages::isSupported)
            ?: return null
    val learning =
        TranslationLanguages.normalize(learningLanguage).takeIf(TranslationLanguages::isSupported)
            ?: return null
    return native to learning
}

internal const val GUIDE_COMPLETED_PREFERENCE = "guide_completed"
internal const val DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE = "daily_goal_prompt_completed"
internal const val DAILY_GOAL_MINUTES_PREFERENCE = "daily_goal_minutes"
internal const val SPLIT_LONG_SENTENCES_PREFERENCE = "split_long_sentences"
internal const val LOCK_OVERLAY_TO_VIDEO_PREFERENCE = "lock_overlay_to_video_player"
internal const val PRELOAD_MODELS_ENABLED_PREFERENCE = "preload_translation_models"

internal const val NATURAL_SUBTITLES_PREFERENCE = "enhanced_natural_subtitles"
internal const val HIDE_SOUND_CUES_PREFERENCE = "hide_sound_cues"

/**
 * Hide sound descriptions is on until the user turns it off (owner request 2026-12-11, back to the
 * 2026-10-25 default). Only a saved choice is kept, so installs that never touched the switch follow this.
 */
internal const val DEFAULT_HIDE_SOUND_CUES = true
internal const val WORD_LEARNING_ENABLED_PREFERENCE = "word_learning_mode_enabled"
internal const val WORD_LEARNING_TARGET_PREFERENCE = "word_learning_target"

/** POS colors go on the original line only until the learner picks Translation or Both. */
internal const val DEFAULT_WORD_LEARNING_TARGET = "original"
internal const val TAP_TO_LEARN_PREFERENCE = "tap_to_learn_enabled"
internal const val WORD_LEARNING_ACTIVE_ONLY_PREFERENCE = "word_learning_active_only"
internal const val MIN_FONT_SCALE = 0.8f
internal const val MAX_FONT_SCALE = 2f

/**
 * Text size until the user moves the slider (owner request 2026-12-13, was 100%). Only a saved size is
 * kept, so installs that never touched Text size get 120%; Fullscreen text size follows it until set.
 */
internal const val DEFAULT_FONT_SCALE = 1.2f

/** Subtitle text size multiplier; the slider and stored value share these bounds (issue #88). */
internal fun normalizeFontScale(scale: Float): Float =
    if (scale.isFinite()) scale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE) else DEFAULT_FONT_SCALE

/**
 * The "guide_completed" preference only exists after the first-launch guide has
 * been finished once, so a missing preference means: show the guide to
 * brand-new users while treating users who onboarded before the guide existed
 * as already having seen it.
 */
internal fun initialGuideCompleted(
    preferenceExists: Boolean,
    preferenceValue: Boolean,
    onboardingCompleted: Boolean,
): Boolean = if (preferenceExists) preferenceValue else onboardingCompleted

/** A new video or an automatic restore opens the panel, but never after the person closed the subtitles. */
internal fun DualSubUiState.withPanelShown(): DualSubUiState = if (subtitlesClosedByUser) this else copy(subtitlePanelVisible = true)
