package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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

internal fun liveTranslationKey(
    sample: LiveCaptionSample?,
    videoId: String,
    target: String,
    hideSoundCues: Boolean = false,
): LiveTranslationKey? {
    if (sample == null || !sample.present || sample.videoId != videoId) return null
    val language =
        sample.languageCode
            ?.takeIf { it.matches(Regex("[a-zA-Z]{2,3}(-[a-zA-Z0-9]+)*")) }
            ?.let(TranslationLanguages::normalize) ?: return null
    val spoken = sample.text.replace(Regex("\\s+"), " ").trim()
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        val readingScreenText = state.readsScreenText()
        if (state.noCaptions && state.liveOriginal == null && !readingScreenText) {
            // No captions to wait for: say so and offer AI subtitles; the diagnostic lines stay below for reports.
            // A live stream's TV-style captions list no track, so once the player shows some, they win.
            if (VideoKeys.isBilibili(state.activeVideoId)) {
                BilibiliNoSubtitlesCard(state.captionsNeedSignIn, onRetry)
            } else {
                NoCaptionsSection(state)
            }
            state.fullTranscriptProblem?.let { problem ->
                Spacer(Modifier.height(12.dp))
                Text(problem, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        if (readingScreenText) {
            ScreenTextPanelStatus(state)
        } else {
            Text(stringResource(R.string.status_live_subtitles_title), style = MaterialTheme.typography.labelMedium)
            Text(
                state.statusMessage ?: stringResource(R.string.status_current_captions_only),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        state.liveOriginal?.let { original ->
            CompactSubtitleCard(
                segment = SubtitleSegment(0, 0, 0, original, state.liveTranslated, liveCaptionWords(original)),
                activeWordIndex = if (state.wordHighlightEnabled) state.activeWordIndex else -1,
                showOriginal = state.showOriginal(),
                showTranslation = state.showTranslation(),
                translationPosition = state.translationPosition,
                active = true,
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
        // Reading the picture's text: there is no transcript to retry.
        if (readingScreenText) return@Column
        TextButton(onClick = onRetry, enabled = !state.retryingTranscript) {
            Text(
                if (state.retryingTranscript) {
                    stringResource(R.string.status_retrying_full_transcript)
                } else {
                    stringResource(R.string.status_retry_full_transcript)
                },
            )
        }
        state.fullTranscriptProblem?.let { problem ->
            Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
