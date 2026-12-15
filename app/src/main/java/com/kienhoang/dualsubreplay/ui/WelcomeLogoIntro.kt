package com.kienhoang.dualsubreplay.ui

import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.ui.theme.Motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * Welcome logo intro (owner pick 2026-12-15, prototype 1C "Two subtitle lines"; docs/specs/2026-12-15-motion-redesign.md).
 * At the top of the first welcome page the app logo pops in, then a greeting writes itself word by word as two
 * subtitle lines, the language being learned on top and the person's own language under it, like the app shows
 * every video. Then the welcome title rises in. It plays once per visit to the page (not again after a rotation),
 * about 1.3 s, after the app-open animation; the language fields and buttons below work from the first frame.
 */

private const val LOGO_FADE_MS = 200
private const val LINE_MS = 550
private const val FIRST_LINE_AT_MS = 250L
private const val SECOND_LINE_AFTER_MS = 300L
private const val TITLE_AFTER_MS = 400L
private const val TITLE_MS = 300
private const val LOGO_START_SCALE = 0.6f
private const val TITLE_RISE_DP = 12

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
) {
    val animate = !systemAnimationsOff(LocalContext.current)
    var played by rememberSaveable { mutableStateOf(!animate) }
    val start = if (played) 1f else 0f
    val logo = remember { Animatable(if (played) 1f else LOGO_START_SCALE) }
    val logoAlpha = remember { Animatable(start) }
    val firstLine = remember { Animatable(start) }
    val secondLine = remember { Animatable(start) }
    val titleIn = remember { Animatable(start) }
    LaunchedEffect(Unit) {
        if (played) return@LaunchedEffect
        snapshotFlow { AppOpenMotion.finished }.first { it }
        launch { logo.animateTo(1f, Motion.pop()) }
        launch { logoAlpha.animateTo(1f, tween(LOGO_FADE_MS)) }
        delay(FIRST_LINE_AT_MS)
        launch { firstLine.animateTo(1f, tween(LINE_MS, easing = LinearEasing)) }
        delay(SECOND_LINE_AFTER_MS)
        launch { secondLine.animateTo(1f, tween(LINE_MS, easing = LinearEasing)) }
        delay(TITLE_AFTER_MS)
        titleIn.animateTo(1f, tween(TITLE_MS, easing = Motion.BrandEasing))
        played = true
    }

    val learningLine = welcomeGreeting(learningLanguage)
    val nativeLine = welcomeGreeting(nativeLanguage).takeIf { it != learningLine }
    val onBackground = MaterialTheme.colorScheme.onBackground
    val primary = MaterialTheme.colorScheme.primary
    val rise = with(LocalDensity.current) { TITLE_RISE_DP.dp.toPx() }
    Column(
        modifier = Modifier.testTag("welcome_logo_intro"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandLogoTile(
            Modifier.size(64.dp).graphicsLayer {
                scaleX = logo.value
                scaleY = logo.value
                alpha = logoAlpha.value
            },
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = revealed(learningLine, firstLine.value, onBackground),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (nativeLine != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = revealed(nativeLine, secondLine.value, primary),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
        Column(
            modifier =
                Modifier.graphicsLayer {
                    alpha = titleIn.value
                    translationY = rise * (1f - titleIn.value)
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = intro,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
