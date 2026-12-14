package com.kienhoang.dualsubreplay.ui

import android.webkit.WebView
import androidx.compose.runtime.Composable
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import kotlinx.coroutines.flow.StateFlow

/**
 * The Google Play build has no live captions from a video's sound: it never sends a live stream's sound
 * to Gemini and has no on-device recognition of it either (docs/specs/2026-12-11-live-ai-captions-from-page-sound.md,
 * docs/specs/2026-12-14-live-captions-on-this-phone.md).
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
    problemEngine: LiveCaptionsEngine = LiveCaptionsEngine.GEMINI,
) = Unit

@Composable
internal fun LiveCaptionsSetupHost(
    assistant: StateFlow<AiAssistantUiState>?,
    start: (videoId: String, engine: LiveCaptionsEngine, deviceLocale: String?) -> Unit,
) = Unit

@Composable
internal fun LiveCaptionsSettingsSection() = Unit
