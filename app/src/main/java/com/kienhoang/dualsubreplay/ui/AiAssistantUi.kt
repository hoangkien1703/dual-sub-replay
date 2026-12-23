package com.kienhoang.dualsubreplay.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.BuildConfig
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiAssistantController
import com.kienhoang.dualsubreplay.assistant.AiErrorKind
import com.kienhoang.dualsubreplay.assistant.aiSubtitleLineContext
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme

/** The assistant, the page video's controls it may use, its screenshots, and the bundled app guide it reads. */
internal class AiAssistantHost(
    val controller: AiAssistantController,
    val player: AiPlayerControls = AiPlayerControls(),
    val screen: AiScreenCapture = AiScreenCapture(),
    val guide: () -> String,
)

internal val LocalAiAssistant = staticCompositionLocalOf<AiAssistantHost?> { null }

/** A problem the app reports, shown at the top of the assistant panel. */
internal data class AppProblem(
    val key: String,
    val title: String,
    val message: String?,
    /** English diagnostic text, for example the HTTP status. */
    val detail: String?,
    val actionLabel: String,
    val action: () -> Unit,
    /** Translation still works on the device: amber, not red. */
    val mild: Boolean,
)

/** The amber of the translation fallback notice: translation still works on the device. */
internal val MildProblemTint = Color(0xFFFFC857)

/** The same amber, darker on the light theme so it stays visible on white. */
private val MildProblemTintOnLight = Color(0xFF8F5F00)

@Composable
internal fun mildProblemTint(): Color = if (appThemeIsLight()) MildProblemTintOnLight else MildProblemTint

@Composable
internal fun appProblems(
    state: DualSubUiState,
    onTryGoogleAgain: () -> Unit,
    onRetry: () -> Unit,
): List<AppProblem> {
    val problems = mutableListOf<AppProblem>()
    when (val issue = state.translationIssue()) {
        is TranslationIssue.OnDeviceFallback ->
            problems +=
                AppProblem(
                    key = "translation_fallback",
                    title = stringResource(R.string.translation_issue_on_device_title),
                    message = stringResource(R.string.translation_issue_on_device_message),
                    detail = issue.detail,
                    actionLabel = stringResource(R.string.translation_issue_try_google),
                    action = onTryGoogleAgain,
                    mild = true,
                )
        is TranslationIssue.AiPaused ->
            problems +=
                AppProblem(
                    key = "translation_ai_paused",
                    title = stringResource(R.string.translation_issue_ai_title),
                    message = stringResource(aiPausedMessage(issue)),
                    detail = issue.detail,
                    actionLabel = stringResource(R.string.translation_issue_try_ai),
                    action = onTryGoogleAgain,
                    mild = true,
                )
        is TranslationIssue.Unavailable ->
            problems +=
                AppProblem(
                    key = "translation_unavailable",
                    title = stringResource(R.string.player_translation_unavailable),
                    message = null,
                    detail = issue.detail,
                    actionLabel = stringResource(R.string.player_retry_translation),
                    action = onRetry,
                    mild = false,
                )
        null -> Unit
    }
    if (state.activeVideoId != null && state.errorMessage != null) {
        problems +=
            AppProblem(
                key = "captions",
                title = stringResource(R.string.ai_problem_captions_title),
                message = null,
                detail = state.errorMessage,
                actionLabel = stringResource(R.string.ai_problem_retry),
                action = onRetry,
                mild = false,
            )
    }
    return problems
}

/**
 * The top-right button: the assistant when it is on, otherwise the translation problem icon exactly
 * as before. A dot on the assistant button means a problem is waiting in the panel.
 */
@Composable
internal fun TopBarAssistantOrIssueButton(
    state: DualSubUiState,
    problems: List<AppProblem>,
    onTryGoogleAgain: () -> Unit,
    onRetry: () -> Unit,
) {
    val host = LocalAiAssistant.current
    if (host == null) {
        TranslationIssueButton(state.translationIssue(), onTryGoogleAgain, onRetry)
        return
    }
    val aiState by host.controller.state.collectAsStateWithLifecycle()
    if (!aiState.settings.enabled) {
        TranslationIssueButton(state.translationIssue(), onTryGoogleAgain, onRetry)
        return
    }
    val tint =
        when {
            problems.isEmpty() -> null
            problems.all { it.mild } -> mildProblemTint()
            else -> MaterialTheme.colorScheme.error
        }
    // As wide as the menu button on the left (owner request 2026-11-28): a tap near the corner opens it too.
    Box(
        modifier =
            Modifier
                .size(width = TOP_BAR_BUTTON_WIDTH, height = TOP_BAR_BUTTON_HEIGHT)
                .testTag("ai_assistant_button")
                .clickable(role = Role.Button, onClick = host.controller::openPanel),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(Modifier.padding(end = 12.dp)) {
            Icon(
                Icons.Default.AutoAwesome,
                contentDescription =
                    stringResource(if (tint == null) R.string.ai_button else R.string.ai_button_with_problem),
                modifier = Modifier.size(24.dp),
            )
            if (tint != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .size(10.dp)
                        .background(tint, CircleShape)
                        .testTag("ai_assistant_problem_dot"),
                )
            }
        }
    }
}

@StringRes
internal fun AiErrorKind.messageRes(): Int =
    when (this) {
        AiErrorKind.NO_KEY -> R.string.ai_error_no_key
        AiErrorKind.KEY_UNREADABLE -> R.string.ai_error_key_unreadable
        AiErrorKind.BAD_ADDRESS -> R.string.ai_error_bad_address
        AiErrorKind.INVALID_KEY -> R.string.ai_error_invalid_key
        AiErrorKind.NO_CREDIT -> R.string.ai_error_no_credit
        AiErrorKind.UNKNOWN_MODEL -> R.string.ai_error_unknown_model
        AiErrorKind.RATE_LIMITED -> R.string.ai_error_rate_limited
        AiErrorKind.BAD_REQUEST, AiErrorKind.UNSUPPORTED_TOOLS, AiErrorKind.UNSUPPORTED_WEB_SEARCH -> R.string.ai_error_bad_request
        AiErrorKind.SERVER, AiErrorKind.NOT_A_CHAT_MODEL -> R.string.ai_error_server
        AiErrorKind.NETWORK -> R.string.ai_error_network
        AiErrorKind.TIMEOUT -> R.string.ai_error_timeout
        AiErrorKind.BAD_REPLY -> R.string.ai_error_bad_reply
        AiErrorKind.UNSUPPORTED_THINKING -> R.string.ai_error_unsupported_thinking
        AiErrorKind.UNSUPPORTED_ATTACHMENT -> R.string.ai_error_unsupported_attachment
    }

/** Opens [url] in the browser; false when no browser can open it. */
internal fun openExternalPage(
    context: Context,
    url: String,
): Boolean =
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

/**
 * The panel with this screen's problems, the current subtitle line, and what the app knows right
 * now. It sits next to [DualSubApp] rather than inside it, so it applies the app theme itself;
 * without it, Material's light purple defaults would show.
 */
@Composable
internal fun AiAssistantOverlay(
    host: AiAssistantHost,
    state: DualSubUiState,
    playerMode: PlayerExperienceMode,
    fullscreen: Boolean,
    onTryGoogleAgain: () -> Unit,
    onRetry: () -> Unit,
    overrideCurrentLine: AiScreenLine? = null,
) = DualSubTheme {
    // The button is not reachable in fullscreen video, so the panel does not stay over it either.
    LaunchedEffect(fullscreen) { if (fullscreen) host.controller.closePanel() }
    val locale = currentInterfaceLocale()
    val context = LocalContext.current
    val cursorFlow = LocalPlaybackCursor.current
    val controllerState = host.controller.state
    val panelOpenFlow = remember(controllerState) { controllerState.mapState { it.panelOpen } }
    val panelOpen by panelOpenFlow.collectAsStateWithLifecycle()
    val currentIndex = if (panelOpen) currentPlaybackIndex(state) else -1
    // Only the playing video's id and title, so position ticks do not recompose the panel.
    val playingVideo by remember { WebVideoBridge.playback.mapState { it?.videoId to it?.title } }
        .collectAsStateWithLifecycle()
    val currentLine =
        overrideCurrentLine
            ?: state.segments.getOrNull(currentIndex)?.takeIf { state.activeVideoId != null }?.let { segment ->
                val spokenLanguage = TranslationLanguages.displayName(state.resolvedSourceLanguage ?: state.sourcePreference)
                val targetLanguage = TranslationLanguages.displayName(state.targetLanguage)
                AiScreenLine(
                    original = segment.originalText,
                    translation = segment.translatedText,
                    context =
                        aiSubtitleLineContext(
                            original = segment.originalText,
                            originalLanguage = spokenLanguage,
                            translation = segment.translatedText,
                            translationLanguage = targetLanguage,
                        ),
                    videoTitle = playingVideo.second?.takeIf { playingVideo.first == state.activeVideoId }.orEmpty(),
                    spokenLanguage = spokenLanguage,
                    targetLanguage = targetLanguage,
                )
            }
    AiAssistantPanel(
        host = host,
        problems = appProblems(state, onTryGoogleAgain, onRetry),
        snapshot = {
            val liveState = cursorFlow?.let { state.withCursor(it.value) } ?: state
            aiAppSnapshot(
                liveState,
                playerMode,
                locale,
                BuildConfig.VERSION_NAME,
                readAiStoredSettings(context),
                host.player.speedFor(liveState.activeVideoId),
            )
        },
        currentLine = currentLine,
    )
    // Explore Mods (beta): a widget the line card opened, next to the video. Nothing in the Play build.
    ModWidgetHost(host, state)
}
