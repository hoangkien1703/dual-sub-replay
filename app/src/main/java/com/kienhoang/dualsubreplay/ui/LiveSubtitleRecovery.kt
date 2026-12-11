package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.SoundCues
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.translation.TranslationLanguages

internal const val LIVE_TRANSLATION_DEBOUNCE_MS = 300L

internal suspend fun debouncedLiveTranslation(
    key: LiveTranslationKey,
    isCurrent: () -> Boolean,
    translate: suspend (String, String, String) -> String,
): String? {
    kotlinx.coroutines.delay(LIVE_TRANSLATION_DEBOUNCE_MS)
    if (!isCurrent()) return null
    val result = translate(key.language, key.target, key.text)
    return result.takeIf { isCurrent() }
}

internal data class LiveTranslationKey(
    val videoId: String,
    val language: String,
    val target: String,
    val text: String,
)

private val LIVE_LANGUAGE_CODE = Regex("[a-zA-Z]{2,3}(-[a-zA-Z0-9]+)*")
private val LIVE_WHITESPACE = Regex("\\s+")

internal fun liveTranslationKey(
    sample: LiveCaptionSample?,
    videoId: String,
    target: String,
    hideSoundCues: Boolean = false,
): LiveTranslationKey? {
    if (sample == null || !sample.present || sample.videoId != videoId) return null
    val language =
        sample.languageCode
            ?.takeIf { it.matches(LIVE_LANGUAGE_CODE) }
            ?.let(TranslationLanguages::normalize) ?: return null
    val spoken = sample.text.replace(LIVE_WHITESPACE, " ").trim()
    val text = if (hideSoundCues) SoundCues.strip(spoken) else spoken
    if (text.isEmpty() || text.length > 4_000) return null
    return LiveTranslationKey(videoId, language, target, text)
}

/** Revision numbers may change without the displayed words changing. */
internal class LiveTranslationGate {
    var key: LiveTranslationKey? = null
        private set
    var generation = 0L
        private set

    fun update(
        next: LiveTranslationKey?,
        seek: Boolean = false,
    ): Boolean {
        if (!seek && next == key) return false
        key = next
        generation++
        return true
    }

    fun accepts(
        ticket: Long,
        expected: LiveTranslationKey,
    ) = generation == ticket && key == expected

    fun reset() {
        key = null
        generation++
    }
}

@Composable
internal fun LiveSubtitlePanel(
    state: DualSubUiState,
    onRetry: () -> Unit,
    onWordClick: (WordTap) -> Unit,
) {
    val liveState = state.withCursor(currentPlaybackCursor(state))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        val readingScreenText = liveState.readsScreenText()
        val listening = liveState.listensToLiveAudio()
        // "AI live real-time (Gemini)" stopped: why, with Try again and the way back to the captions.
        liveState.liveAudioStopped()?.let { stopped ->
            LiveAudioStoppedSection(stopped)
            return@Column
        }
        if (liveState.noCaptions && liveState.liveOriginal == null && !readingScreenText && !listening) {
            // No captions to wait for: say so and offer AI subtitles; the diagnostic lines stay below for reports.
            // A live stream's TV-style captions list no track, so once the player shows some, they win.
            if (VideoKeys.isBilibili(liveState.activeVideoId)) {
                BilibiliNoSubtitlesCard(liveState.captionsNeedSignIn, onRetry)
            } else {
                NoCaptionsSection(liveState)
            }
            liveState.fullTranscriptProblem?.let { problem ->
                Spacer(Modifier.height(12.dp))
                Text(problem, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        if (readingScreenText) {
            ScreenTextPanelStatus(liveState)
        } else if (listening) {
            LiveAudioPanelStatus(liveState)
        } else {
            // A live stream needn't wait for YouTube's captions: the AI live captions are offered at once (owner pick 2026-12-12).
            val pageSaysLive = liveState.activeVideoId != null && liveState.pageLiveVideoId == liveState.activeVideoId
            if ((liveState.liveStream || pageSaysLive) && liveState.liveOriginal == null) LiveAudioPanelOffer()
            Text(stringResource(R.string.status_live_subtitles_title), style = MaterialTheme.typography.labelMedium)
            Text(
                liveState.statusMessage ?: stringResource(R.string.status_current_captions_only),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        liveState.liveOriginal?.let { original ->
            CompactSubtitleCard(
                segment = SubtitleSegment(0, 0, 0, original, liveState.liveTranslated, liveCaptionWords(original)),
                activeWordIndex = if (liveState.wordHighlightEnabled) liveState.activeWordIndex else -1,
                showOriginal = liveState.showOriginal(),
                showTranslation = liveState.showTranslation(),
                translationPosition = liveState.translationPosition,
                active = true,
                fontScale = liveState.fontScale,
                onReplay = {},
                replayEnabled = false,
                wordLearningEnabled = liveState.wordLearningEnabled && liveState.resolvedSourceLanguage != null,
                wordLearningTarget = liveState.wordLearningTarget,
                tapToLearnEnabled = liveState.tapToLearnEnabled && liveState.resolvedSourceLanguage != null,
                resolvedSourceLanguage = liveState.resolvedSourceLanguage,
                targetLanguage = liveState.targetLanguage,
                onWordClick = { onWordClick(it.copy(segment = null)) },
            )
        }
        // Reading the picture's text or hearing the stream: there is no transcript to retry.
        if (readingScreenText) return@Column
        if (listening) {
            LiveAudioStopButton()
            LiveSentenceHistory(liveState, onWordClick)
            return@Column
        }
        TextButton(onClick = onRetry, enabled = !liveState.retryingTranscript) {
            Text(
                if (liveState.retryingTranscript) {
                    stringResource(R.string.status_retrying_full_transcript)
                } else {
                    stringResource(R.string.status_retry_full_transcript)
                },
            )
        }
        liveState.fullTranscriptProblem?.let { problem ->
            Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The panel's heading while Gemini writes the stream's captions from its sound, and its status until a line shows. */
@Composable
private fun LiveAudioPanelStatus(state: DualSubUiState) {
    Text(stringResource(R.string.live_audio_title), style = MaterialTheme.typography.labelMedium)
    if (state.liveOriginal == null) {
        Text(stringResource(R.string.live_audio_listening), style = MaterialTheme.typography.bodySmall)
    }
}

/** The AI live captions stopped: their heading, why, Try again (or Add a key) and Back to captions. */
@Composable
private fun LiveAudioStoppedSection(stopped: LiveAudioCaptionStatus) {
    Column(Modifier.fillMaxWidth().testTag("live_audio_stopped"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.live_audio_title), style = MaterialTheme.typography.labelMedium)
        LiveAudioPanelOffer(problem = stopped.problem)
        val back = LocalAiSubtitleActions.current?.stopListening
        if (back != null) {
            TextButton(onClick = back, modifier = Modifier.testTag("live_audio_back")) {
                Text(stringResource(R.string.live_audio_back))
            }
        }
        stopped.detail?.let { detail ->
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * The AI live captions' finished sentences, newest first, each with its translation once it has one, so
 * words can still be tapped after the line has moved on (owner pick 2026-12-12). Kept until the video is left.
 */
@Composable
private fun LiveSentenceHistory(
    state: DualSubUiState,
    onWordClick: (WordTap) -> Unit,
) {
    if (state.liveSentences.isEmpty()) return
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.live_audio_earlier), style = MaterialTheme.typography.labelMedium)
    Spacer(Modifier.height(4.dp))
    Column(Modifier.fillMaxWidth().testTag("live_audio_sentences"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        state.liveSentences.asReversed().take(LIVE_SENTENCES_SHOWN).forEach { line ->
            CompactSubtitleCard(
                segment = SubtitleSegment(0, 0, 0, line.original, line.translated, liveCaptionWords(line.original)),
                activeWordIndex = -1,
                showOriginal = state.showOriginal(),
                showTranslation = state.showTranslation(),
                translationPosition = state.translationPosition,
                active = false,
                fontScale = state.fontScale,
                onReplay = {},
                replayEnabled = false,
                wordLearningEnabled = state.wordLearningEnabled && state.resolvedSourceLanguage != null,
                wordLearningTarget = state.wordLearningTarget,
                tapToLearnEnabled = state.tapToLearnEnabled && state.resolvedSourceLanguage != null,
                resolvedSourceLanguage = state.resolvedSourceLanguage,
                targetLanguage = state.targetLanguage,
                onWordClick = { onWordClick(it.copy(segment = null)) },
            )
        }
    }
}

private const val LIVE_SENTENCES_SHOWN = 50

/** "Stop AI captions": nothing more of the video goes to Gemini, and its captions come back. */
@Composable
private fun LiveAudioStopButton() {
    val stop = LocalAiSubtitleActions.current?.stopListening ?: return
    TextButton(onClick = stop, modifier = Modifier.testTag("live_audio_stop")) {
        Text(stringResource(R.string.live_audio_stop))
    }
}

/** The panel's heading while the picture's text is read, and its status until a line shows. */
@Composable
private fun ScreenTextPanelStatus(state: DualSubUiState) {
    Text(stringResource(R.string.screen_text_title), style = MaterialTheme.typography.labelMedium)
    if (state.liveOriginal == null) {
        Text(
            screenTextStatusText(state, androidx.compose.ui.platform.LocalResources.current.uiStrings()),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
