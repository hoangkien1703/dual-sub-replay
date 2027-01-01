package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.BreakIterator
import java.util.Locale

internal fun Modifier.readerGesture(
    tap: (Offset) -> Unit,
    hold: (Boolean) -> Unit,
    doubleTap: (() -> Unit)? = null,
): Modifier =
    this
        .semantics {
            onClick {
                tap(Offset.Unspecified)
                true
            }
        }.pointerInput(doubleTap != null) {
            detectTapGestures(
                onTap = tap,
                onDoubleTap = doubleTap?.let { action -> { _: Offset -> action() } },
                onPress = {
                    try {
                        tryAwaitRelease()
                    } finally {
                        hold(false)
                    }
                },
                onLongPress = { hold(true) },
            )
        }

internal fun wordAt(
    text: String,
    offset: Int,
    language: String,
): String? {
    if (offset !in text.indices || !text[offset].isLetterOrDigit()) return null
    val iterator = BreakIterator.getWordInstance(Locale.forLanguageTag(language))
    iterator.setText(text)
    val start = iterator.preceding(offset + 1)
    val end = iterator.following(offset)
    return if (start >= 0 && end > start && end - start <= 64) text.substring(start, end) else null
}

@Composable
internal fun NovelPassage(
    index: Int,
    text: String,
    study: NovelStudy,
    known: Set<String>,
    spoken: SpokenPart?,
    ink: Color,
) {
    val mode = study.mode(index)
    var holding by remember { mutableStateOf(false) }
    val display =
        when {
            study.peek -> NovelMode.ORIGINAL
            holding -> mode.flip()
            else -> mode
        }
    val active = spoken?.takeIf { it.row == index }
    var words by remember(text, known) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(mode, holding, known, study.retry) {
        if (mode == NovelMode.WORDS) {
            words = newWords(text, study.from, known)
            study.translate(words)
        }
        if (mode == NovelMode.TRANSLATED || mode == NovelMode.BOTH || holding) study.translate(listOf(text))
    }
    val translated = study.value(text)
    val options = study.options
    val style =
        TextStyle(
            fontSize = options.size.sp,
            lineHeight = (options.size * options.spacing).sp,
            fontFamily = if (options.serif) FontFamily.Serif else FontFamily.SansSerif,
            color = ink,
        )
    val original = display != NovelMode.TRANSLATED || translated == null || active != null
    val value = if (original) text else translated.orEmpty()
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = .3f)
    val annotated =
        buildAnnotatedString {
            append(value)
            if (active != null) addStyle(SpanStyle(background = highlight), active.start, active.end)
        }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp).testTag("novel_row_$index")) {
        Text(
            annotated,
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .readerGesture(
                    tap = { position ->
                        val result = layout
                        val hit =
                            if (position != Offset.Unspecified && result != null && study.mode(index) != NovelMode.TRANSLATED) {
                                val offset = result.getOffsetForPosition(position)
                                if (offset < text.length && offset < result.layoutInput.text.length &&
                                    result.getBoundingBox(offset).inflate(2f).contains(position)
                                ) {
                                    wordAt(text, offset, study.from)
                                } else {
                                    null
                                }
                            } else {
                                null
                            }
                        if (hit != null) study.session.onArticleWordTap(hit, text, "") else study.reveal(index)
                    },
                    hold = { holding = it },
                    doubleTap = { study.reveal(index) },
                ),
            style = style,
            onTextLayout = { layout = it },
        )
        if (display == NovelMode.BOTH && translated != null) {
            Text(
                translated,
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        study.reveal(index)
                    }.padding(start = 10.dp),
                style = style.copy(color = ink.copy(alpha = .78f)),
            )
        }
        if (display == NovelMode.WORDS) {
            Text(
                words.mapNotNull { word -> study.value(word)?.let { "$word · $it" } }.joinToString("   "),
                style =
                    style.copy(
                        fontSize =
                            (
                                options.size *
                                    .85f
                            ).sp,
                    ),
            )
        }
    }
}

@Composable
internal fun NovelImage(
    page: NovelPage,
    study: NovelStudy,
) {
    val bitmap = page.bitmap ?: return
    val rows = page.book.rows
    val mode = study.options.mode
    LaunchedEffect(mode, study.retry) {
        if (rows.isNotEmpty() && (mode == NovelMode.TRANSLATED || mode == NovelMode.BOTH)) study.translate(rows)
    }
    val ratio = bitmap.width.toFloat() / bitmap.height
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(.25f, 8f))) {
        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize())
        val scale = minOf(maxWidth / bitmap.width.toFloat(), maxHeight / bitmap.height.toFloat())
        val left = (maxWidth - scale * bitmap.width.toFloat()) / 2f
        val top = (maxHeight - scale * bitmap.height.toFloat()) / 2f
        page.regions.forEachIndexed { index, box ->
            var held by remember { mutableStateOf(false) }
            val local = study.mode(index)
            val show = !study.peek && (if (held) local.flip() else local) in listOf(NovelMode.TRANSLATED, NovelMode.BOTH)
            if (local != mode || held) LaunchedEffect(show) { if (show) study.translate(listOf(rows[index])) }
            val overlay = study.value(rows[index])?.takeIf { show }
            Box(
                Modifier
                    .absoluteOffset(left + scale * box.left.toFloat(), top + scale * box.top.toFloat())
                    .width((scale * box.width().toFloat()).coerceAtLeast(36.dp))
                    .height((scale * box.height().toFloat()).coerceAtLeast(12.dp))
                    .readerGesture(tap = { study.reveal(index) }, hold = { held = it }),
            ) {
                if (overlay != null) {
                    Text(
                        overlay,
                        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(horizontal = 1.dp),
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }
}
