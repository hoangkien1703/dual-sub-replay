package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiErrorKind
import com.kienhoang.dualsubreplay.assistant.AiTranslationThinking
import com.kienhoang.dualsubreplay.translation.GoogleWait
import com.kienhoang.dualsubreplay.translation.SubtitleTranslator
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import com.kienhoang.dualsubreplay.translation.subtitleTranslator
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton

/** Chooses the translation engine from Settings → Translation, or tries Google again from the top-right icon. */
internal class TranslationEngineActions(
    val select: (TranslationEngine) -> Unit,
    val tryGoogleAgain: () -> Unit = {},
    val selectGoogleWait: (GoogleWait) -> Unit = {},
    val selectTranslator: (SubtitleTranslator) -> Unit = {},
    val selectAiTranslationModel: (String) -> Unit = {},
    val selectAiTranslationThinking: (AiTranslationThinking) -> Unit = {},
)

/** What Settings → Translation shows about the online engine. */
internal data class OnlineTranslationSettings(
    val engine: TranslationEngine = TranslationEngine.ON_DEVICE,
    val googleWait: GoogleWait = GoogleWait.AUTO,
    val aiTranslation: Boolean = false,
    val aiTranslationOnly: Boolean = false,
    /** Empty uses the AI assistant's model. */
    val aiTranslationModel: String = "",
    val aiTranslationThinking: AiTranslationThinking = AiTranslationThinking.OFF,
) {
    val translator: SubtitleTranslator
        get() = subtitleTranslator(engine, aiTranslation, aiTranslationOnly)
}

internal val LocalTranslationEngineActions = staticCompositionLocalOf<TranslationEngineActions?> { null }

/** A translation problem the top-right icon reports; [detail] is the English diagnostic text, if any. */
internal sealed interface TranslationIssue {
    val detail: String?

    /**
     * Google failed, so this video translates without it until Google answers again: with YouTube's
     * own translated captions when [youTube], otherwise on the device.
     */
    data class OnDeviceFallback(
        override val detail: String?,
        val youTube: Boolean = false,
    ) : TranslationIssue

    /**
     * The AI translator failed, so Google's lines show; the AI is asked again after a short rest.
     * [answer]: the AI answered, but not with a translation the app can use, so the key works.
     */
    data class AiPaused(
        override val detail: String,
        val answer: Boolean = false,
    ) : TranslationIssue

    /** Translation stopped; the original captions keep playing. */
    data class Unavailable(
        override val detail: String,
    ) : TranslationIssue
}

/** The AI notice's message: an unusable answer does not send the user to check a key that works. */
internal fun aiPausedMessage(issue: TranslationIssue): Int =
    when {
        issue.detail == AiErrorKind.PLAN_LIMIT.name -> R.string.ai_plan_limit
        issue.detail == AiErrorKind.PLAN_AUTH.name -> R.string.ai_plan_auth
        issue.detail == AiErrorKind.PLAN_UNAVAILABLE.name -> R.string.ai_plan_unavailable
        (issue as? TranslationIssue.AiPaused)?.answer == true -> R.string.translation_issue_ai_reply_message
        else -> R.string.translation_issue_ai_message
    }

/** The problem to show for the current video, or null when translation works. */
internal fun DualSubUiState.translationIssue(): TranslationIssue? =
    when {
        activeVideoId == null -> null
        translationError != null -> TranslationIssue.Unavailable(translationError)
        onDeviceFallback -> TranslationIssue.OnDeviceFallback(onlineTranslationFailureDetail, youTube = youTubeTranslationFallback)
        aiTranslation && translatesWithGoogle() && aiTranslationProblem != null ->
            TranslationIssue.AiPaused(aiTranslationProblem, aiTranslationAnswerProblem)
        else -> null
    }

private val UnavailableTint = Color(0xFFFFB4AB)

/**
 * A small icon at the top right of the app while translation has a problem. Tapping it shows what
 * happened and one action: try Google again, or retry translation.
 */
@Composable
internal fun TranslationIssueButton(
    issue: TranslationIssue?,
    onTryGoogleAgain: () -> Unit,
    onRetryTranslation: () -> Unit,
) {
    if (issue == null) return
    var expanded by remember { mutableStateOf(false) }
    // Translation still works (on the device, or with Google instead of the AI): the mild icon, and "try again".
    val fallback = issue !is TranslationIssue.Unavailable
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.testTag("translation_issue_button")) {
            Icon(
                if (fallback) Icons.Default.CloudOff else Icons.Default.ErrorOutline,
                contentDescription = stringResource(R.string.translation_issue_button),
                tint =
                    if (fallback) {
                        mildProblemTint()
                    } else if (appThemeIsLight()) {
                        MaterialTheme.colorScheme.error
                    } else {
                        UnavailableTint
                    },
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TranslationIssueDetails(
                issue = issue,
                onAction = {
                    expanded = false
                    if (fallback) onTryGoogleAgain() else onRetryTranslation()
                },
            )
        }
    }
}

@Composable
internal fun TranslationIssueDetails(
    issue: TranslationIssue,
    onAction: () -> Unit,
) {
    val fallback = issue !is TranslationIssue.Unavailable
    val ai = issue is TranslationIssue.AiPaused
    val youTube = (issue as? TranslationIssue.OnDeviceFallback)?.youTube == true
    Column(
        Modifier.widthIn(max = 300.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp).testTag("translation_issue_details"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            stringResource(
                when {
                    ai -> R.string.translation_issue_ai_title
                    youTube -> R.string.translation_issue_youtube_title
                    fallback -> R.string.translation_issue_on_device_title
                    else -> R.string.player_translation_unavailable
                },
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        if (fallback) {
            Text(
                stringResource(
                    when {
                        ai -> aiPausedMessage(issue)
                        youTube -> R.string.translation_issue_youtube_message
                        else -> R.string.translation_issue_on_device_message
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        // Diagnostic text (for example the HTTP status) so a report says why it failed.
        issue.detail?.let { ProblemDetailText(it, Modifier.testTag("translation_issue_detail")) }
        TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End).testTag("translation_issue_action")) {
            Text(
                stringResource(
                    when {
                        ai -> R.string.translation_issue_try_ai
                        fallback -> R.string.translation_issue_try_google
                        else -> R.string.player_retry_translation
                    },
                ),
            )
        }
    }
}

/** Lines of a problem's diagnostic text shown before "Show more". */
private const val PROBLEM_DETAIL_LINES = 3

/**
 * A problem's diagnostic text, cut to [PROBLEM_DETAIL_LINES] lines: a service's error can run to a
 * paragraph (owner request 2026-10-29). Tapping it shows all of it, and tapping again cuts it.
 */
@Composable
internal fun ProblemDetailText(
    detail: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(detail) { mutableStateOf(false) }
    var cut by remember(detail) { mutableStateOf(false) }
    val toggle = stringResource(if (expanded) R.string.problem_detail_show_less else R.string.problem_detail_show_more)
    val tappable = cut || expanded
    Column(
        modifier.then(if (tappable) Modifier.clickable(onClickLabel = toggle) { expanded = !expanded } else Modifier),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            maxLines = if (expanded) Int.MAX_VALUE else PROBLEM_DETAIL_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout -> if (!expanded) cut = layout.hasVisualOverflow },
        )
        if (tappable) Text(toggle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}
