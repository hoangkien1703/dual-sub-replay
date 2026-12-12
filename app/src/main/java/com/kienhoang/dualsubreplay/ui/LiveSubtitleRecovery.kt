package com.kienhoang.dualsubreplay.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.SoundCues
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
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

/** Formats the chronological live transcript for clipboard copy. */
internal fun formatLiveTranscriptForCopy(
    sentences: List<LiveSentenceLine>,
    showOriginal: Boolean = true,
    showTranslation: Boolean = true,
): String =
    sentences
        .mapNotNull { line ->
            val parts =
                buildList {
                    if (showOriginal && line.original.isNotBlank()) add(line.original.trim())
                    if (showTranslation && !line.translated.isNullOrBlank()) add(line.translated.trim())
                }
            parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
        }.joinToString("\n\n")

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
    val history = remember(liveState.liveSentences) { liveState.liveSentences.asReversed() }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (stopped != null) {
            item(key = "live_stopped") { LiveAudioStoppedSection(stopped) }
            if (history.isNotEmpty()) {
                item(key = "live_history_header") { LiveTranscriptHeader(liveState) }
                items(history, key = { it.number }) { line -> LiveSentenceRow(liveState, line, onWordClick, onSeekMs) }
            }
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
                    tentativeStart = liveState.liveTentativeStart,
                )
            }
        }
        if (listening) {
            item(key = "live_stop") { LiveAudioStopButton() }
        }
        if (!readingScreenText && history.isNotEmpty()) {
            item(key = "live_history_header") { LiveTranscriptHeader(liveState) }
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

/** Heading for the live transcript list, with a Copy button to grab the chronological transcript. */
@Composable
private fun LiveTranscriptHeader(state: DualSubUiState) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (!copied) return@LaunchedEffect
        delay(COPIED_RESET_MS)
        copied = false
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("live_audio_sentences"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(R.string.live_audio_earlier), style = MaterialTheme.typography.labelMedium)
        TextButton(
            onClick = {
                val text = formatLiveTranscriptForCopy(state.liveSentences, state.showOriginal(), state.showTranslation())
                if (text.isNotEmpty()) {
                    val manager = context.getSystemService(ClipboardManager::class.java)
                    manager?.setPrimaryClip(ClipData.newPlainText("live_transcript", text))
                    copied = true
                }
            },
            modifier = Modifier.testTag("live_transcript_copy"),
        ) {
            Text(stringResource(if (copied) R.string.practice_copied else R.string.practice_copy))
        }
    }
}

private const val COPIED_RESET_MS = 2_000L

@Composable
private fun LiveSentenceRow(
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
