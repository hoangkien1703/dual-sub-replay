package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiActionState
import com.kienhoang.dualsubreplay.assistant.AiChat
import com.kienhoang.dualsubreplay.assistant.AiChatMessage
import com.kienhoang.dualsubreplay.assistant.AiFailure
import com.kienhoang.dualsubreplay.assistant.AiRole
import com.kienhoang.dualsubreplay.assistant.AiSpanStyle
import com.kienhoang.dualsubreplay.assistant.AiStep
import com.kienhoang.dualsubreplay.assistant.AiWebSource
import com.kienhoang.dualsubreplay.assistant.formatAiReply
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.Motion
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.ui.theme.pressScaled
import com.kienhoang.dualsubreplay.ui.theme.rememberPressScale
import java.text.DateFormat
import java.util.Date

@Composable
internal fun AppProblemCard(
    problem: AppProblem,
    canAsk: Boolean,
    onAsk: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("ai_problem_${problem.key}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = if (problem.mild) mildProblemTint() else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(problem.title, style = MaterialTheme.typography.titleSmall)
            }
            problem.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            problem.detail?.let { ProblemDetailText(it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (canAsk) {
                    TextButton(onClick = onAsk, modifier = Modifier.testTag("ai_problem_ask")) {
                        Text(stringResource(R.string.ai_problem_ask))
                    }
                }
                TextButton(onClick = problem.action, modifier = Modifier.testTag("ai_problem_action")) { Text(problem.actionLabel) }
            }
        }
    }
}

/**
 * The empty chat: a sparkle that pops in, the greeting and suggestions to tap, coming in one after another each time
 * the chat opens empty. "Explain the current line" opens the line card and "Change the app's theme" the theme chips
 * in their place ([AiSuggestionPickers]).
 */
@Composable
internal fun AiWelcome(
    line: AiScreenLine?,
    enabled: Boolean,
    onAsk: (AiQuickQuestion) -> Unit,
) {
    var picker by rememberSaveable { mutableStateOf(AiSuggestionPicker.NONE) }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            modifier =
                Modifier
                    .padding(bottom = 4.dp)
                    .size(40.dp)
                    .aiPopIn()
                    .testTag("ai_welcome_sparkle"),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Box(
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(22.dp)) }
        }
        Text(stringResource(R.string.ai_welcome_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.aiStaggerIn(1))
        Text(
            stringResource(R.string.ai_welcome_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.aiStaggerIn(2),
        )
        Spacer(Modifier.size(8.dp))
        AiSuggestionPickers(picker, { picker = it }, line, enabled, onAsk) {
            AiWelcomeSuggestions(line, enabled, onAsk, onPicker = { picker = it }, firstIndex = 3)
        }
    }
}

/**
 * Short questions to tap under the last answer (owner ask 2026-12-18): ask for a simpler explanation or an example,
 * and with a line on screen, "Explain the current line", which opens the line card in their place. After a
 * [greeting] there is nothing to explain yet, so the empty chat's suggestions show instead (owner ask 2026-12-24).
 */
@Composable
internal fun AiFollowUps(
    line: AiScreenLine?,
    enabled: Boolean,
    greeting: Boolean,
    onAsk: (AiQuickQuestion) -> Unit,
) {
    var picker by rememberSaveable { mutableStateOf(AiSuggestionPicker.NONE) }
    val lineChip = line?.let { AiQuickQuestion(stringResource(R.string.ai_chip_explain_line), it.context, it.original) }
    val questions =
        listOfNotNull(
            AiQuickQuestion(stringResource(R.string.ai_chip_simpler)),
            AiQuickQuestion(stringResource(R.string.ai_chip_example)),
            lineChip,
        )
    Box(Modifier.fillMaxWidth().testTag("ai_follow_ups")) {
        AiSuggestionPickers(picker, { picker = it }, line, enabled, onAsk) {
            if (greeting) {
                AiWelcomeSuggestions(line, enabled, onAsk, onPicker = { picker = it }, firstIndex = 0)
            } else {
                AiSuggestionChips(questions, enabled, tag = "ai_follow_up") { question ->
                    if (question == lineChip) picker = AiSuggestionPicker.LINE else onAsk(question)
                }
            }
        }
    }
}

/** Chips that come in one after another, each springing when pressed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiSuggestionChips(
    questions: List<AiQuickQuestion>,
    enabled: Boolean,
    tag: String,
    onAsk: (AiQuickQuestion) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        questions.forEachIndexed { index, question ->
            val source = remember { MutableInteractionSource() }
            SuggestionChip(
                onClick = { onAsk(question) },
                enabled = enabled,
                label = { Text(question.text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                icon =
                    if (question.context != null) {
                        { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else {
                        null
                    },
                shape = RoundedCornerShape(16.dp),
                interactionSource = source,
                modifier =
                    Modifier
                        .aiStaggerIn(index)
                        .pressScaled(rememberPressScale(source, enabled))
                        .testTag(tag),
            )
        }
    }
}

/**
 * A message, and under an answer what it did in the app ([AiActionList]), the pages its web searches used, then Copy
 * and Report. A message that just arrived ([play]) rises into place; an answer then appears word by word, and what
 * goes under it fades in once the words are all there.
 */
@Composable
internal fun AiMessageBubble(
    message: AiChatMessage,
    handlers: AiActionHandlers,
    play: Boolean = false,
    onRevealed: () -> Unit = {},
) {
    val answer = message.role == AiRole.ASSISTANT
    var revealed by remember { mutableStateOf(!(play && answer && message.text.isNotEmpty())) }
    Column(Modifier.aiArrive(play, fromEnd = !answer), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (message.role == AiRole.USER || message.text.isNotEmpty()) {
            AiMessageText(message, play) {
                revealed = true
                onRevealed()
            }
        }
        AnimatedVisibility(
            visible = revealed,
            enter = fadeIn(tween(Motion.FADE_MS)) + expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (message.actions.isNotEmpty()) AiActionList(message.actions, handlers)
                if (message.sources.isNotEmpty()) AiSourceList(message.sources)
                if (answer && message.text.isNotBlank()) AiAnswerTools(message.text)
            }
        }
    }
}

/** "Sources", then each page's title and site; a tap opens the page in the browser. */
@Composable
private fun AiSourceList(sources: List<AiWebSource>) {
    val context = LocalContext.current
    Column(Modifier.widthIn(max = 340.dp).testTag("ai_sources")) {
        Text(
            stringResource(R.string.ai_sources_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
        )
        sources.forEach { source ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { openExternalPage(context, source.url) }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .testTag("ai_source"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(source.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(source.site, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiMessageText(
    message: AiChatMessage,
    play: Boolean,
    onRevealed: () -> Unit,
) {
    val user = message.role == AiRole.USER
    Box(Modifier.fillMaxWidth(), contentAlignment = if (user) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            modifier = Modifier.widthIn(max = 340.dp).testTag(if (user) "ai_user_message" else "ai_reply"),
            shape = RoundedCornerShape(16.dp),
            color = if (user) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = if (user) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (message.attachments.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) { message.attachments.forEach { AiAttachmentChip(it, onRemove = null) } }
                }
                message.contextLabel?.let {
                    Text(
                        stringResource(R.string.ai_message_about, it),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SelectionContainer {
                    if (user) Text(message.text) else Text(rememberRevealedText(rememberAiReply(message.text), play, onRevealed))
                }
            }
        }
    }
}

@Composable
private fun rememberAiReply(text: String): AnnotatedString {
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant
    return remember(text, codeBackground) {
        val formatted = formatAiReply(text)
        buildAnnotatedString {
            append(formatted.text)
            formatted.spans.forEach { span ->
                val style =
                    when (span.style) {
                        AiSpanStyle.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                        AiSpanStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                        AiSpanStyle.CODE -> SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)
                    }
                addStyle(style, span.start, span.end)
            }
        }
    }
}

@Composable
internal fun AiThinkingRow(steps: List<AiStep> = emptyList()) {
    Column(
        Modifier.padding(4.dp).animateContentSize(spring(dampingRatio = 0.85f, stiffness = 380f)).testTag("ai_thinking"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Like an agent's tool log: each step the answer took so far, while it is still at work. A new step slides in.
        steps.forEach { step -> AiStepRow(step, Modifier.aiStaggerIn(0)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AiTypingDots()
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.ai_thinking), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AiStepRow(
    step: AiStep,
    modifier: Modifier = Modifier,
) {
    Row(modifier.testTag("ai_step"), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            when (step.state) {
                AiActionState.FAILED, AiActionState.CANCELLED -> Icons.Default.Close
                AiActionState.WAITING -> Icons.Default.MoreHoriz
                else -> Icons.Default.Check
            },
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (step.guide) stringResource(R.string.ai_step_read_guide) else step.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The user stopped the last question; [onRetry] asks it again, null when it can't be asked now. */
@Composable
internal fun AiStoppedRow(onRetry: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().testTag("ai_stopped")) {
        Text(stringResource(R.string.ai_stopped), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onRetry != null) {
            OutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 4.dp).testTag("ai_retry")) {
                Text(stringResource(R.string.ai_retry))
            }
        }
    }
}

/** Why the last question got no answer. [onRetry] is null while the key needs a new check first. */
@Composable
internal fun AiFailureRow(
    failure: AiFailure,
    onRetry: (() -> Unit)?,
) {
    Column(Modifier.fillMaxWidth().testTag("ai_failure")) {
        Text(stringResource(failure.kind.messageRes()), color = MaterialTheme.colorScheme.error)
        failure.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline) }
        if (onRetry != null) {
            OutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 4.dp).testTag("ai_retry")) {
                Text(stringResource(R.string.ai_retry))
            }
        }
    }
}

@Composable
internal fun AiChatHistoryList(
    chats: List<AiChat>,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chats.isEmpty()) {
        Text(
            stringResource(R.string.ai_history_empty),
            modifier = modifier.fillMaxWidth().padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val locale = currentInterfaceLocale()
    val format = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale) }
    LazyColumn(modifier.fillMaxWidth().testTag("ai_history_list"), contentPadding = PaddingValues(vertical = 4.dp)) {
        items(chats, key = { it.id }) { chat ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onOpen(chat.id) }, modifier = Modifier.weight(1f).testTag("ai_history_chat")) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(chat.title, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            format.format(Date(chat.updatedMs)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { onDelete(chat.id) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.ai_delete_chat))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
