package com.kienhoang.dualsubreplay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiAppSnapshot
import com.kienhoang.dualsubreplay.assistant.AiAssistantController
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiPanelPage
import com.kienhoang.dualsubreplay.assistant.AiRole
import com.kienhoang.dualsubreplay.assistant.ChatHistoryRetention
import com.kienhoang.dualsubreplay.assistant.aiProblemContext
import com.kienhoang.dualsubreplay.assistant.aiSystemPrompt
import com.kienhoang.dualsubreplay.assistant.answersAiGreeting
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.Motion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val PanelMaxWidth = 420.dp
private const val PANEL_WIDTH_FRACTION = 0.88f
private const val PANEL_EXIT_MS = 200

/** A page change moves a quarter of the panel's width. */
private const val PAGE_SHIFT_DIVISOR = 4

/** The app's Move spring (ui/theme/Motion.kt) for the panel's offset. */
private val PanelSpring = spring(dampingRatio = 0.85f, stiffness = 380f, visibilityThreshold = IntOffset.VisibilityThreshold)

/** A question the panel can send with extra context, for example the current subtitle line. */
internal data class AiQuickQuestion(
    val text: String,
    val context: String? = null,
    val contextLabel: String? = null,
)

/** Only a question or answer that arrives while the chat is in view animates in (AiAssistantMotion.kt). */
@Composable
private fun rememberAiMessageMotion(
    aiState: AiAssistantUiState,
    open: Boolean,
): AiMessageMotion {
    val motion = remember { AiMessageMotion() }
    motion.observe(aiState.chat?.id, aiState.messages, open && aiState.page == AiPanelPage.CHAT, System.currentTimeMillis())
    return motion
}

/**
 * The assistant panel: slides in from the right over a dim background. The first time, it shows
 * what the assistant does ([AiIntro]). Then problems come first, then the setup or key-check card,
 * or the chat. The gear opens the AI settings inside the panel; Back returns from settings or
 * history, then closes the panel.
 */
@Composable
internal fun AiAssistantPanel(
    host: AiAssistantHost,
    problems: List<AppProblem>,
    snapshot: () -> AiAppSnapshot,
    currentLine: AiScreenLine?,
) {
    val controller = host.controller
    val aiState by controller.state.collectAsStateWithLifecycle()
    val open = aiState.panelOpen && aiState.settings.enabled
    val systemPrompt = { aiSystemPrompt(host.guide(), snapshot()) }
    BackHandler(open) { if (aiState.page != AiPanelPage.CHAT) controller.showPage(AiPanelPage.CHAT) else controller.closePanel() }
    // A question asked from the word card waits until the assistant can answer it.
    LaunchedEffect(open, aiState.ready, aiState.sending, aiState.pendingQuestion, aiState.settings.introSeen) {
        if (open && aiState.settings.introSeen) controller.sendPendingQuestion(systemPrompt())
    }
    val motion = rememberAiMessageMotion(aiState, open)
    // While the assistant takes a screenshot, the panel and its dim background draw nothing.
    val shown = Modifier.graphicsLayer { alpha = if (host.screen.hidden) 0f else 1f }
    AnimatedVisibility(
        visible = open,
        modifier = shown,
        enter = fadeIn(tween(Motion.FADE_MS)),
        exit = fadeOut(tween(Motion.PAGE_OUT_MS)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = controller::closePanel)
                .testTag("ai_panel_scrim"),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize().then(shown)) {
        val width = minOf(maxWidth * PANEL_WIDTH_FRACTION, PanelMaxWidth)
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(Alignment.CenterEnd),
            // Opens with the app's Move spring and a soft fade, and gets out of the way faster than it came.
            enter = slideInHorizontally(PanelSpring) { it } + fadeIn(tween(Motion.FADE_MS)),
            exit = slideOutHorizontally(tween(PANEL_EXIT_MS, easing = FastOutLinearInEasing)) { it } + fadeOut(tween(PANEL_EXIT_MS)),
        ) {
            Surface(
                modifier =
                    Modifier
                        .width(width)
                        .fillMaxHeight()
                        .swipeRightToClose(controller::closePanel)
                        .testTag("ai_panel"),
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                shadowElevation = 12.dp,
            ) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                    AiPanelHeader(aiState, controller)
                    AiPanelPages(aiState.page, Modifier.weight(1f)) { page ->
                        when (page) {
                            AiPanelPage.HISTORY ->
                                AiChatHistoryList(
                                    aiState.savedChats,
                                    onOpen = controller::openChat,
                                    onDelete = controller::deleteChat,
                                    modifier = Modifier.weight(1f),
                                )
                            AiPanelPage.SETTINGS ->
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                        .testTag("ai_settings_page"),
                                ) { AiAssistantSettingsSection(host) }
                            AiPanelPage.MODELS -> AiModelsPage(aiState, controller, Modifier.weight(1f))
                            AiPanelPage.MEMORY -> AiMemoryPage(aiState, controller, Modifier.weight(1f))
                            AiPanelPage.CHAT ->
                                if (!aiState.settings.introSeen) {
                                    AiIntro(
                                        onStart = controller::finishIntro,
                                        onDecline = controller::declineIntro,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    AiChatContent(
                                        aiState = aiState,
                                        controller = controller,
                                        problems = problems,
                                        currentLine = currentLine,
                                        motion = motion,
                                        onAsk = { question ->
                                            controller.send(question.text, systemPrompt(), question.context, question.contextLabel)
                                        },
                                        onRetry = { controller.retry(systemPrompt()) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (aiState.ready) {
                                        AiComposer(aiState, controller) { text, files ->
                                            controller.send(text, systemPrompt(), attachments = files)
                                        }
                                    }
                                }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The panel's pages change with a short slide and fade (owner ask 2026-12-18): settings, history, models and memory
 * come in from the right, and the chat comes back from the left.
 */
@Composable
private fun AiPanelPages(
    page: AiPanelPage,
    modifier: Modifier,
    content: @Composable ColumnScope.(AiPanelPage) -> Unit,
) {
    AnimatedContent(
        targetState = page,
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            val forward = targetState != AiPanelPage.CHAT
            val shift: (Int) -> Int = { width -> if (forward) width / PAGE_SHIFT_DIVISOR else -width / PAGE_SHIFT_DIVISOR }
            (slideInHorizontally(PanelSpring, shift) + fadeIn(tween(Motion.FADE_MS))) togetherWith
                (slideOutHorizontally(tween(Motion.PAGE_OUT_MS)) { -shift(it) } + fadeOut(tween(Motion.FADE_QUICK_MS)))
        },
        label = "ai panel page",
    ) { shownPage -> Column(Modifier.fillMaxSize()) { content(shownPage) } }
}

/**
 * A swipe to the right closes the panel (owner request 2026-11-28), like the subtitle side panel;
 * a short one springs back. Used inside the panel's animation, so each opening starts in place.
 */
@Composable
private fun Modifier.swipeRightToClose(onClose: () -> Unit): Modifier {
    var dragX by remember { mutableFloatStateOf(0f) }
    val dragState = rememberDraggableState { delta -> dragX = (dragX + delta).coerceAtLeast(0f) }
    val closeDistancePx = with(LocalDensity.current) { 72.dp.toPx() }
    val scope = rememberCoroutineScope()
    return offset { IntOffset(dragX.roundToInt(), 0) }
        .draggable(
            state = dragState,
            orientation = Orientation.Horizontal,
            onDragStopped = { velocity ->
                if (shouldCollapseSidePanel(dragX, velocity, closeDistancePx)) {
                    onClose()
                } else {
                    scope.launch { animate(dragX, 0f, animationSpec = tween(220)) { value, _ -> dragX = value } }
                }
            },
        )
}

/**
 * The chat page (design A, owner pick 2026-12-18): a small sparkle, the whole title, then new chat, one menu with
 * chat history, AI settings and memory, and close. The other pages show Back and their title.
 */
@Composable
private fun AiPanelHeader(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    val page = aiState.page
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (page == AiPanelPage.CHAT) {
            Spacer(Modifier.width(12.dp))
            Surface(
                modifier = Modifier.size(30.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(17.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
        } else {
            IconButton(onClick = { controller.showPage(AiPanelPage.CHAT) }, modifier = Modifier.testTag("ai_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.ai_back))
            }
        }
        Text(
            stringResource(
                when (page) {
                    AiPanelPage.CHAT -> R.string.ai_panel_title
                    AiPanelPage.HISTORY -> R.string.ai_history
                    AiPanelPage.SETTINGS -> R.string.ai_open_settings
                    AiPanelPage.MODELS -> R.string.ai_models_title
                    AiPanelPage.MEMORY -> R.string.ai_memory_title
                },
            ),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).testTag("ai_panel_title"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (page == AiPanelPage.CHAT && aiState.settings.introSeen) {
            IconButton(onClick = controller::newChat, enabled = aiState.chat != null, modifier = Modifier.testTag("ai_new_chat_button")) {
                Icon(Icons.Default.AddComment, contentDescription = stringResource(R.string.ai_new_chat))
            }
            AiPanelMenu(aiState, controller)
        }
        IconButton(onClick = controller::closePanel, modifier = Modifier.testTag("ai_close_button")) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.ai_panel_close))
        }
    }
}

/** The header's menu: chat history (unless history is off), AI settings and memory, each opening its page. */
@Composable
private fun AiPanelMenu(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    var open by remember { mutableStateOf(false) }
    val item: @Composable (Int, ImageVector, String, AiPanelPage) -> Unit = { label, icon, tag, target ->
        DropdownMenuItem(
            text = { Text(stringResource(label)) },
            onClick = {
                open = false
                controller.showPage(target)
            },
            leadingIcon = { Icon(icon, contentDescription = null) },
            modifier = Modifier.testTag(tag),
        )
    }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("ai_menu_button")) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.ai_menu_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (aiState.settings.historyRetention != ChatHistoryRetention.OFF) {
                item(R.string.ai_history, Icons.Default.History, "ai_history_button", AiPanelPage.HISTORY)
            }
            item(R.string.ai_open_settings, Icons.Default.Settings, "ai_settings_button", AiPanelPage.SETTINGS)
            item(R.string.ai_memory_title, Icons.Default.Psychology, "ai_memory_button", AiPanelPage.MEMORY)
        }
    }
}

@Composable
private fun AiChatContent(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
    problems: List<AppProblem>,
    currentLine: AiScreenLine?,
    motion: AiMessageMotion,
    onAsk: (AiQuickQuestion) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val messages = aiState.messages
    LaunchedEffect(messages.size, aiState.sending, aiState.failure, aiState.stopped) {
        val last = listState.layoutInfo.totalItemsCount - 1
        if (messages.isNotEmpty() && last >= 0) listState.animateScrollToItem(last)
    }
    val askAboutProblem = stringResource(R.string.ai_problem_ask_message)
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth().testTag("ai_chat_list"),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(problems, key = { "problem_${it.key}" }) { problem ->
            Box(Modifier.animateItem()) {
                AppProblemCard(
                    problem = problem,
                    canAsk = aiState.ready && !aiState.sending,
                    onAsk = {
                        onAsk(
                            AiQuickQuestion(
                                askAboutProblem,
                                aiProblemContext(problem.title, problem.message, problem.detail),
                                problem.title,
                            ),
                        )
                    },
                )
            }
        }
        if (aiState.settings.showsNews) item(key = "news") { AiNewsCard(controller) }
        if (!aiState.ready) {
            item(key = "setup") { AiConnectCard(aiState, controller) { controller.showPage(AiPanelPage.SETTINGS) } }
        } else {
            if (messages.isEmpty()) {
                item(key = "welcome") {
                    Box(Modifier.animateItem()) { AiWelcome(currentLine, enabled = !aiState.sending, onAsk = onAsk) }
                }
            }
            if (aiChatMemoryNoteShown(aiState)) item(key = "memory") { Box(Modifier.animateItem()) { AiChatMemoryNote() } }
        }
        val handlers =
            AiActionHandlers(controller::undoAction, controller::confirmAction, controller::cancelAction) {
                controller.showPage(AiPanelPage.MEMORY)
            }
        aiMessages(aiState, handlers, motion, onRetry)
        val lastId = aiState.messages.lastOrNull()?.id
        if (aiFollowUpsShown(aiState) && (lastId == null || !motion.isRevealing(lastId))) {
            item(key = "follow_ups") {
                Box(Modifier.animateItem()) {
                    AiFollowUps(currentLine, enabled = true, greeting = answersAiGreeting(messages), onAsk = onAsk)
                }
            }
        }
    }
}

/** Suggestions to tap show under the last answer, while nothing is on its way and the last question was answered. */
internal fun aiFollowUpsShown(aiState: AiAssistantUiState): Boolean =
    aiState.ready &&
        !aiState.sending &&
        aiState.failure == null &&
        aiState.messages.lastOrNull()?.let { it.role == AiRole.ASSISTANT && it.text.isNotBlank() } == true

private fun LazyListScope.aiMessages(
    aiState: AiAssistantUiState,
    handlers: AiActionHandlers,
    motion: AiMessageMotion,
    onRetry: () -> Unit,
) {
    items(aiState.messages, key = { it.id }) { message ->
        val play = remember { motion.take(message.id, reveals = message.role == AiRole.ASSISTANT && message.text.isNotEmpty()) }
        Box(Modifier.animateItem()) { AiMessageBubble(message, handlers, play) { motion.revealed(message.id) } }
    }
    // Three dots breathe while the answer is on its way; they replace the old spinner and stop when it arrives.
    if (aiState.sending) item(key = "thinking") { Box(Modifier.animateItem()) { AiThinkingRow(aiState.progress) } }
    // After actions that ran, the question has an answer, so asking it again is left to the user.
    val canRetry = aiState.ready && aiState.messages.lastOrNull()?.role == AiRole.USER
    aiState.failure?.let { failure ->
        item(key = "failure") { Box(Modifier.animateItem()) { AiFailureRow(failure, onRetry.takeIf { canRetry }) } }
    }
    if (aiState.stopped && !aiState.sending) {
        item(key = "stopped") { Box(Modifier.animateItem()) { AiStoppedRow(onRetry.takeIf { canRetry }) } }
    }
}
