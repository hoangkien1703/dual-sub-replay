package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * Welcome logo intro (owner pick 2026-12-15, prototype 1C "Two subtitle lines"; docs/specs/2026-12-15-motion-redesign.md).
 * At the top of the first welcome page the app logo drops in, then a greeting writes itself word by word as two
 * subtitle lines, the language being learned on top and the person's own language under it, like the app shows
 * every video. Then everything under it comes down into place one piece at a time, top to bottom: the welcome
 * title, its line, each language field and the buttons (owner test 2026-12-15: slower, smoother, and nothing
 * showing before the pieces above it). It plays once per visit to the page (not again after a rotation), about
 * 2.7 s, after the app-open animation; the fields and buttons can be tapped from the first frame.
 */

/** The pieces of the welcome page in the order they come in, top to bottom. */
internal enum class WelcomeStep(
    val startMs: Int,
    val durationMs: Int,
) {
    LOGO(0, 700),
    FIRST_LINE(400, 1000),
    SECOND_LINE(850, 1000),
    TITLE(1450, 650),
    INTRO(1650, 650),
    NATIVE_FIELD(1850, 650),
    LEARNING_FIELD(2050, 650),
    BUTTONS(2250, 650),
}

/** How far (dp) each piece comes down from as it fades in. */
private const val DROP_DP = 18
private const val LOGO_START_SCALE = 0.85f

/** How far through the whole page intro the pieces are; one per [WelcomeStep], 1 when shown. */
internal class WelcomeCascade(
    shown: Boolean,
) {
    private val steps = WelcomeStep.entries.associateWith { Animatable(if (shown) 1f else 0f) }

    fun progress(step: WelcomeStep): Float = steps.getValue(step).value

    /** Plays every step on its own clock; the greeting lines write at a steady pace, the rest ease to a stop. */
    suspend fun play(continued: Boolean = false) {
        coroutineScope {
            WelcomeStep.entries.forEach { step ->
                launch {
                    delay(step.startMs.toLong() / if (continued) 5 else 1)
                    val typing = step == WelcomeStep.FIRST_LINE || step == WelcomeStep.SECOND_LINE
                    val easing = if (typing) LinearEasing else WelcomeEasing
                    steps.getValue(step).animateTo(1f, tween(if (continued) 320 else step.durationMs, easing = easing))
                }
            }
        }
    }
}

/** A long, soft stop, so each piece glides in rather than snapping. */
private val WelcomeEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** The welcome page's intro, started once the app-open animation is over and remembered across rotation. */
@Composable
internal fun rememberWelcomeCascade(continued: Boolean = false): WelcomeCascade {
    val animate = !systemAnimationsOff(LocalContext.current)
    var played by rememberSaveable { mutableStateOf(!animate) }
    val cascade = remember { WelcomeCascade(shown = played) }
    LaunchedEffect(Unit) {
        if (played) return@LaunchedEffect
        snapshotFlow { AppOpenMotion.finished }.first { it }
        cascade.play(continued)
        played = true
    }
    return cascade
}

/** Fades this piece in while it comes down [DROP_DP] into place, when its [step] comes. */
internal fun Modifier.welcomeDropIn(
    cascade: WelcomeCascade,
    step: WelcomeStep,
): Modifier =
    graphicsLayer {
        val shown = cascade.progress(step)
        alpha = shown
        translationY = -DROP_DP.dp.toPx() * (1f - shown)
    }

/** "Hello, nice to meet you" in the languages people most often learn or speak here; others use English. */
private val GREETINGS =
    mapOf(
        "en" to "Hello, nice to meet you",
        "vi" to "Xin chào, rất vui được gặp bạn",
        "ja" to "こんにちは、はじめまして",
        "ko" to "안녕하세요, 만나서 반가워요",
        "zh" to "你好，很高兴认识你",
        "zh-tw" to "你好，很高興認識你",
        "es" to "Hola, mucho gusto",
        "pt" to "Olá, muito prazer",
        "fr" to "Bonjour, quel plaisir de vous rencontrer",
        "de" to "Hallo, schön, dich kennenzulernen",
        "it" to "Ciao, piacere di conoscerti",
        "ru" to "Привет, приятно познакомиться",
        "id" to "Halo, senang bertemu denganmu",
        "az" to "Salam, tanış olmağıma şadam",
        "th" to "สวัสดี ยินดีที่ได้รู้จัก",
        "hi" to "नमस्ते, आपसे मिलकर खुशी हुई",
        "tr" to "Merhaba, tanıştığıma memnun oldum",
    )

/** The greeting for a language code like "ja", "pt-BR" or "zh-TW". */
internal fun welcomeGreeting(language: String?): String {
    val code = language?.lowercase().orEmpty()
    return GREETINGS[code] ?: GREETINGS[code.substringBefore('-')] ?: GREETINGS.getValue("en")
}

/** The pieces a line writes itself in: words, or characters for scripts written without spaces. */
internal fun greetingPieces(line: String): List<String> {
    val words = line.split(' ').filter { it.isNotEmpty() }
    return if (words.size > 1) words.mapIndexed { index, word -> if (index == 0) word else " $word" } else line.map { it.toString() }
}

/** [line] with its pieces shown up to [progress] (0 to 1); a piece fades in as its turn comes. */
private fun revealed(
    line: String,
    progress: Float,
    color: Color,
): AnnotatedString {
    val pieces = greetingPieces(line)
    val shown = progress * pieces.size
    return buildAnnotatedString {
        pieces.forEachIndexed { index, piece ->
            withStyle(SpanStyle(color = color.copy(alpha = color.alpha * (shown - index).coerceIn(0f, 1f)))) { append(piece) }
        }
    }
}

@Composable
internal fun WelcomeLogoIntro(
    learningLanguage: String?,
    nativeLanguage: String?,
    title: String,
    intro: String,
    cascade: WelcomeCascade = rememberWelcomeCascade(),
    continuedLogo: Modifier? = null,
) {
    val learningLine = welcomeGreeting(learningLanguage)
    val nativeLine = welcomeGreeting(nativeLanguage).takeIf { it != learningLine }
    val onBackground = MaterialTheme.colorScheme.onBackground
    val primary = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier.testTag("welcome_logo_intro"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandLogoTile(
            continuedLogo?.size(64.dp) ?: Modifier
                .size(64.dp)
                .welcomeDropIn(cascade, WelcomeStep.LOGO)
                .graphicsLayer {
                    val scale = LOGO_START_SCALE + (1f - LOGO_START_SCALE) * cascade.progress(WelcomeStep.LOGO)
                    scaleX = scale
                    scaleY = scale
                },
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = revealed(learningLine, cascade.progress(WelcomeStep.FIRST_LINE), onBackground),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (nativeLine != null || continuedLogo != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = revealed(nativeLine.orEmpty(), cascade.progress(WelcomeStep.SECOND_LINE), primary),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.welcomeDropIn(cascade, WelcomeStep.TITLE),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = intro,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.welcomeDropIn(cascade, WelcomeStep.INTRO),
        )
    }
}
