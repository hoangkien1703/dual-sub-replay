package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.assistant.AiChatMessage
import com.kienhoang.dualsubreplay.ui.theme.Motion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/*
 * Motion for the AI assistant panel (owner ask 2026-12-18, spec docs/specs/2026-12-18-ai-panel-motion.md): the panel
 * springs in, a sent question rises from the chat box, three dots breathe while the answer is on its way, the answer
 * appears word by word, and suggestion chips come in one after another. Everything is bounded: the dots run only while
 * an answer is on its way (they replace the old endless spinner) and the reveal ends within AI_REVEAL_MAX_MS. Android's
 * "Remove animations" makes all of it instant, because every animation here runs on Compose's frame clock.
 */

/** How long the reveal of one word takes; a long answer is capped by [AI_REVEAL_MAX_MS]. */
internal const val AI_REVEAL_MS_PER_WORD = 28
internal const val AI_REVEAL_MIN_MS = 280
internal const val AI_REVEAL_MAX_MS = 1400

/** A message older than this when it shows up came from a saved chat, so it does not animate in. */
internal const val AI_FRESH_WINDOW_MS = 15_000L

/** More new messages than this at once means a chat was opened, not that one was sent or answered. */
private const val AI_MAX_FRESH_AT_ONCE = 2

/** The gap between items that come in one after another (welcome pieces, suggestion chips). */
internal const val AI_STAGGER_MS = 55
private const val AI_STAGGER_IN_MS = 320
private const val AI_DOTS_CYCLE_MS = 1100
private const val AI_DOT_LAG = 0.16f
private const val AI_ARRIVE_SCALE = 0.92f

/**
 * Where each piece of [text] ends, for the word-by-word reveal: a word in spaced scripts, and one character in
 * Chinese, Japanese kana and other scripts written without spaces, so a Japanese answer does not appear at once.
 */
internal fun aiWordEnds(text: String): IntArray {
    val ends = ArrayList<Int>()
    var index = 0
    while (index < text.length) {
        while (index < text.length && text[index].isWhitespace()) index++
        if (index >= text.length) break
        val first = text.codePointAt(index)
        if (isUnspacedScript(first)) {
            index += Character.charCount(first)
        } else {
            while (index < text.length) {
                val point = text.codePointAt(index)
                if (Character.isWhitespace(point) || isUnspacedScript(point)) break
                index += Character.charCount(point)
            }
        }
        ends += index
    }
    return ends.toIntArray()
}

private fun isUnspacedScript(codePoint: Int): Boolean =
    when (Character.UnicodeScript.of(codePoint)) {
        Character.UnicodeScript.HAN,
        Character.UnicodeScript.HIRAGANA,
        Character.UnicodeScript.KATAKANA,
        Character.UnicodeScript.THAI,
        Character.UnicodeScript.LAO,
        Character.UnicodeScript.KHMER,
        Character.UnicodeScript.MYANMAR,
        -> true
        else -> false
    }

/** How long revealing [pieces] words takes: about 28 ms each, never under 280 ms or over 1.4 s. */
internal fun aiRevealMillis(pieces: Int): Int = (pieces * AI_REVEAL_MS_PER_WORD).coerceIn(AI_REVEAL_MIN_MS, AI_REVEAL_MAX_MS)

/**
 * The messages that just arrived in the open chat and should animate in: at most two new ones (a question and its
 * answer), in the same chat as before, and written in the last few seconds. Opening a saved chat, starting the panel
 * or switching chats animates nothing.
 */
internal fun freshAiMessageIds(
    previousChatId: String?,
    previousIds: Set<String>?,
    chatId: String?,
    messages: List<AiChatMessage>,
    nowMs: Long,
): Set<String> {
    if (previousIds == null) return emptySet()
    if (previousChatId != null && previousChatId != chatId) return emptySet()
    val added = messages.filter { it.id !in previousIds }
    if (added.isEmpty() || added.size > AI_MAX_FRESH_AT_ONCE) return emptySet()
    return added.filter { abs(nowMs - it.timeMs) <= AI_FRESH_WINDOW_MS }.mapTo(HashSet()) { it.id }
}

/**
 * Remembers which messages the panel has seen, so only a message that just arrived animates in, and only once:
 * scrolling it out of view and back shows it as it is. Lives as long as the panel, open or closed.
 */
internal class AiMessageMotion {
    private var chatId: String? = null
    private var ids: Set<String>? = null
    private val pending = HashSet<String>()

    /** Answers still appearing word by word; the follow-up chips wait for them so they don't jump down. */
    private val revealing = mutableStateListOf<String>()

    /** Notes the chat's messages; with [watching] off (panel closed, another page) nothing new animates. */
    fun observe(
        chatId: String?,
        messages: List<AiChatMessage>,
        watching: Boolean,
        nowMs: Long,
    ) {
        if (watching) pending += freshAiMessageIds(this.chatId, ids, chatId, messages, nowMs)
        this.chatId = chatId
        ids = messages.mapTo(HashSet()) { it.id }
    }

    /**
     * True once for a message that just arrived: its item starts hidden and animates in. An answer that [reveals] word
     * by word counts as appearing until [revealed] is called for it.
     */
    fun take(
        id: String,
        reveals: Boolean = false,
    ): Boolean {
        val fresh = pending.remove(id)
        if (fresh && reveals) revealing += id
        return fresh
    }

    /** The answer [id] is fully shown (or left the screen before it was). */
    fun revealed(id: String) {
        revealing.remove(id)
    }

    /** Whether the answer [id] is still appearing word by word. Read in composition, so it updates when it ends. */
    fun isRevealing(id: String): Boolean = id in revealing
}

/**
 * A message that just arrived ([play]) rises into place with the panel's spring: the user's question from the chat box
 * at the bottom right ([fromEnd]), an answer from the bottom left. Read while drawing, so it does not recompose.
 */
@Composable
internal fun Modifier.aiArrive(
    play: Boolean,
    fromEnd: Boolean,
): Modifier {
    val progress = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) { if (progress.value < 1f) progress.animateTo(1f, Motion.move()) }
    val rise = with(LocalDensity.current) { 24.dp.toPx() }
    return graphicsLayer {
        val value = progress.value
        alpha = value.coerceIn(0f, 1f)
        translationY = (1f - value) * rise
        val scale = AI_ARRIVE_SCALE + (1f - AI_ARRIVE_SCALE) * value
        scaleX = scale
        scaleY = scale
        transformOrigin = TransformOrigin(if (fromEnd) 1f else 0f, 1f)
    }
}

/**
 * The [index]th piece of a group that comes in one after another: a fade and a 12 dp rise, [AI_STAGGER_MS] after the
 * piece before it. Plays once, the first time the piece shows.
 */
@Composable
internal fun Modifier.aiStaggerIn(index: Int): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(AI_STAGGER_IN_MS, delayMillis = index * AI_STAGGER_MS, easing = Motion.BrandEasing))
    }
    val rise = with(LocalDensity.current) { 12.dp.toPx() }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * rise
    }
}

/** Something that pops in once when it first shows, like the welcome sparkle. */
@Composable
internal fun Modifier.aiPopIn(): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, Motion.pop()) }
    return graphicsLayer {
        val value = progress.value
        alpha = value.coerceIn(0f, 1f)
        val scale = 0.6f + 0.4f * value
        scaleX = scale
        scaleY = scale
    }
}

/**
 * [text] up to the word the reveal has reached. With [play] off, or once the reveal is done, it is the whole text and
 * [onDone] has been called. Recomposes once per word, not per frame.
 */
@Composable
internal fun rememberRevealedText(
    text: AnnotatedString,
    play: Boolean,
    onDone: () -> Unit,
): AnnotatedString {
    val ends = remember(text.text) { aiWordEnds(text.text) }
    val total = ends.size
    val progress = remember { Animatable(if (play && total > 0) 0f else Float.MAX_VALUE) }
    LaunchedEffect(total) {
        try {
            if (progress.value < total) {
                progress.animateTo(total.toFloat(), tween(aiRevealMillis(total), easing = LinearEasing))
            }
        } finally {
            // Also when the answer scrolls away mid-reveal, so what waits for it is not left hidden.
            onDone()
        }
    }
    val shown by remember(total) { derivedStateOf { progress.value.toInt().coerceIn(0, total) } }
    return if (shown >= total) text else text.subSequence(0, ends.getOrElse(shown - 1) { 0 })
}

/**
 * Three dots that rise and brighten one after another while the answer is on its way, like someone typing. Shown only
 * while waiting, in place of the old endless spinner, and drawn without recomposing.
 */
@Composable
internal fun AiTypingDots(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "ai typing dots")
    val phase =
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(AI_DOTS_CYCLE_MS, easing = LinearEasing)),
            label = "ai typing phase",
        )
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(width = 28.dp, height = 14.dp)) {
        val radius = 3.dp.toPx()
        val lift = 3.dp.toPx()
        val gap = (size.width - 2 * radius) / 2
        repeat(3) { dot ->
            val local = ((phase.value - dot * AI_DOT_LAG) % 1f + 1f) % 1f
            // Each dot bumps once in the first half of the cycle and rests for the second half.
            val bump = if (local < 0.5f) sin(local * 2f * PI.toFloat()) else 0f
            drawCircle(
                color = color.copy(alpha = 0.35f + 0.65f * bump),
                radius = radius,
                center = Offset(radius + dot * gap, size.height / 2 + lift / 2 - bump * lift),
            )
        }
    }
}
