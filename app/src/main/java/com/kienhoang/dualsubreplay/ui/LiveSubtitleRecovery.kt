package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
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
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.delay

internal const val LIVE_TRANSLATION_DEBOUNCE_MS = 300L

/** Source-language stand-in for AI live captions before the first finalized turn reports `languageCode`. */
internal const val AUTO_LIVE_LANGUAGE = "auto"

internal suspend fun debouncedLiveTranslation(
    key: LiveTranslationKey,
    isCurrent: () -> Boolean,
    translate: suspend (String, String, String) -> String,
): String? {
    delay(LIVE_TRANSLATION_DEBOUNCE_MS)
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
            ?.let(TranslationLanguages::normalize)
            ?: if (sample.aiAudio) AUTO_LIVE_LANGUAGE else return null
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
    onSeekMs: ((Long) -> Unit)? = null,
) {
    val liveState = state.withCursor(currentPlaybackCursor(state))
    val readingScreenText = liveState.readsScreenText()
    val listening = liveState.listensToLiveAudio()
    val stopped = liveState.liveAudioStopped()
    val emptyNoCaptions = stopped == null && liveState.noCaptions && liveState.liveOriginal == null && !readingScreenText && !listening
    // Newest first; while listening, sentences already on the live line show only there.
    val shownLine = liveState.liveOriginal.takeIf { stopped == null }
    val history = remember(liveState.liveSentences, shownLine) { sentencesBelowLine(shownLine, liveState.liveSentences).asReversed() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (stopped != null) {
            item(key = "live_stopped") { LiveAudioStoppedSection(stopped) }
            if (history.isNotEmpty()) item(key = "live_history_header") { LiveHistoryHeader() }
            items(history, key = { it.number }) { line -> LiveSentenceRow(liveState, line, onWordClick, onSeekMs) }
            return@LazyColumn
        }
        if (emptyNoCaptions) {
            item(key = "live_no_captions") { LiveNoCaptionsBlock(liveState, onRetry) }
            return@LazyColumn
        }
        item(key = "live_header") { LiveStatusHeader(liveState, readingScreenText, listening) }
        liveState.liveOriginal?.let { original ->
            item(key = "live_current") {
                CompactSubtitleCard(
                    segment = SubtitleSegment(0, 0, 0, original, liveState.liveTranslated, liveCaptionWords(original)),
                    activeWordIndex = if (liveState.wordHighlightEnabled) liveState.activeWordIndex else -1,
                    showOriginal = liveState.showOriginal(),
                    // AI live captions translate whole sentences: no "Translating…" under a line still being said.
                    showTranslation = liveState.showTranslation() && (!listening || liveState.liveTranslated != null),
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
                    tentativeStart = liveState.liveTentativeStart,
                )
            }
        }
        if (!readingScreenText && history.isNotEmpty()) {
            item(key = "live_history_header") { LiveHistoryHeader() }
            items(history, key = { it.number }) { line -> LiveSentenceRow(liveState, line, onWordClick, onSeekMs) }
        }
        if (!readingScreenText && !listening) {
            item(key = "live_retry") { LiveRetrySection(liveState, onRetry) }
        }
    }
}

@Composable
private fun LiveNoCaptionsBlock(
    liveState: DualSubUiState,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (VideoKeys.isBilibili(liveState.activeVideoId)) {
            BilibiliNoSubtitlesCard(liveState.captionsNeedSignIn, onRetry)
        } else {
            NoCaptionsSection(liveState)
        }
        liveState.fullTranscriptProblem?.let { problem ->
            Spacer(Modifier.height(12.dp))
            Text(problem, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LiveStatusHeader(
    liveState: DualSubUiState,
    readingScreenText: Boolean,
    listening: Boolean,
) {
    Column(Modifier.fillMaxWidth()) {
        if (readingScreenText) {
            ScreenTextPanelStatus(liveState)
        } else if (listening) {
            LiveAudioPanelStatus(liveState)
        } else {
            val pageSaysLive = liveState.activeVideoId != null && liveState.pageLiveVideoId == liveState.activeVideoId
            if ((liveState.liveStream || pageSaysLive) && liveState.liveOriginal == null) LiveAudioPanelOffer()
            Text(stringResource(R.string.status_live_subtitles_title), style = MaterialTheme.typography.labelMedium)
            Text(
                liveState.statusMessage ?: stringResource(R.string.status_current_captions_only),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun LiveRetrySection(
    liveState: DualSubUiState,
    onRetry: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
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

/**
 * The panel's heading while Gemini writes the video's captions from its sound, "Paused" while the video
 * is (nothing is sent then; they go on by themselves when it plays), and the status until a line shows.
 * No Stop button (owner ask 2026-12-12): another Original language ends them; the panel's X only hides them.
 */
@Composable
private fun LiveAudioPanelStatus(state: DualSubUiState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.live_audio_title), style = MaterialTheme.typography.labelMedium)
        if (state.playbackPaused) {
            Text(
                stringResource(R.string.live_audio_paused),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("live_audio_paused"),
            )
        } else if (state.liveAudioRetrying()) {
            Text(
                stringResource(R.string.live_audio_retrying),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("live_audio_retrying"),
            )
        }
    }
    if (state.liveOriginal == null && !state.playbackPaused && !state.liveAudioRetrying()) {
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

/** "Earlier sentences" over the list, so it reads as newest first (owner ask 2026-12-12); no Copy button. */
@Composable
private fun LiveHistoryHeader() {
    Text(
        stringResource(R.string.live_audio_earlier),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp).testTag("live_audio_sentences"),
    )
}

@Composable
internal fun LiveSentenceRow(
    state: DualSubUiState,
    line: LiveSentenceLine,
    onWordClick: (WordTap) -> Unit,
    onSeekMs: ((Long) -> Unit)?,
) {
    val canSeek = onSeekMs != null && line.mediaTimeMs > 0L
    CompactSubtitleCard(
        segment = SubtitleSegment(0, line.mediaTimeMs, line.mediaTimeMs, line.original, line.translated, liveCaptionWords(line.original)),
        activeWordIndex = -1,
        showOriginal = state.showOriginal(),
        showTranslation = state.showTranslation(),
        translationPosition = state.translationPosition,
        active = false,
        fontScale = state.fontScale,
        onReplay = { if (canSeek) onSeekMs?.invoke(line.mediaTimeMs) },
        replayEnabled = canSeek,
        wordLearningEnabled = state.wordLearningEnabled && state.resolvedSourceLanguage != null,
        wordLearningTarget = state.wordLearningTarget,
        tapToLearnEnabled = state.tapToLearnEnabled && state.resolvedSourceLanguage != null,
        resolvedSourceLanguage = state.resolvedSourceLanguage,
        targetLanguage = state.targetLanguage,
        onWordClick = { onWordClick(it.copy(segment = null)) },
    )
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
