package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import androidx.compose.runtime.Composable
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import kotlinx.coroutines.flow.StateFlow

/**
 * The Google Play build has no live AI captions: it never sends a live stream's sound to Gemini
 * (docs/specs/2026-12-11-live-ai-captions-from-page-sound.md).
 */
internal const val LIVE_AUDIO_CAPTIONS_BUILT = false

@Composable
internal fun LiveAudioCaptionReader(
    webView: WebView,
    onScreen: StateFlow<Boolean>,
) = Unit

@Composable
internal fun LiveAudioCaptionOffer(
    assistant: StateFlow<AiAssistantUiState>?,
    listen: (() -> Unit)?,
    openAiSettings: (() -> Unit)?,
    problem: AiSubtitleProblem?,
) = Unit
