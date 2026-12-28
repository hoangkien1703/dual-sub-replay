package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.RubyGuide
import com.kienhoang.dualsubreplay.data.SubtitleReadingGuides

/**
 * Settings → Subtitle text → Reading guides (Furigana / Pinyin) (owner pick 2026-12-28).
 * Off by default (owner, 2026-12-29). On, it shows kanji-aligned Furigana above Japanese subtitles and
 * tone-marked Pinyin above Chinese subtitles using the app's offline analyzers. Other languages stay untouched.
 */
internal const val SUBTITLE_READING_GUIDES_PREFERENCE = "subtitle_reading_guides"

internal const val SUBTITLE_READING_GUIDES_DEFAULT = false

internal fun readSubtitleReadingGuides(context: Context): Boolean =
    context
        .getSharedPreferences("dual_sub_preferences", 0)
        .getBoolean(SUBTITLE_READING_GUIDES_PREFERENCE, SUBTITLE_READING_GUIDES_DEFAULT)

/** Whether Japanese Furigana and Chinese Pinyin show above original subtitle words; `DualSubTheme` provides it. */
internal val LocalSubtitleReadingGuides = compositionLocalOf { SUBTITLE_READING_GUIDES_DEFAULT }

/** Test-only override for offline UI screenshot tests where the downloadable Kuromoji dictionary is absent. */
internal val LocalSubtitleReadingGuidesOverride = compositionLocalOf<((String, String?) -> List<RubyGuide>)?> { null }

/** The setting's current value, following changes from Settings, the AI assistant, and "Reset all settings". */
@Composable
internal fun rememberSubtitleReadingGuides(): Boolean {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var enabled by remember { mutableStateOf(readSubtitleReadingGuides(context)) }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == SUBTITLE_READING_GUIDES_PREFERENCE || key == null) enabled = readSubtitleReadingGuides(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return enabled
}

/** Settings → Subtitle text → Reading guides (Furigana / Pinyin). */
@Composable
internal fun SubtitleReadingGuidesSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    val enabled = rememberSubtitleReadingGuides()
    SettingsSwitchRow(
        title = stringResource(R.string.settings_reading_guides_title),
        description = stringResource(R.string.settings_reading_guides_description),
        checked = enabled,
        onCheckedChange = { preferences.edit().putBoolean(SUBTITLE_READING_GUIDES_PREFERENCE, it).apply() },
        testTag = "subtitle_reading_guides_switch",
    )
}

/** Computes [RubyGuide]s for an original subtitle line when the setting is on and analyzers are ready. */
@Composable
internal fun rememberSubtitleReadingGuides(
    text: String,
    languageCode: String?,
): List<RubyGuide> {
    if (!LocalSubtitleReadingGuides.current) return emptyList()
    val override = LocalSubtitleReadingGuidesOverride.current
    val revision = tokenizerRevision()
    return remember(text, languageCode, revision, override) {
        override?.invoke(text, languageCode) ?: SubtitleReadingGuides.guides(text, languageCode)
    }
}

/**
 * Reserves a ruby band directly above every wrapped line using [LineHeightStyle.Alignment.Bottom]
 * so Furigana and Pinyin sit above line 0 and every wrapped line without clipping or shifting taps.
 */
internal fun TextStyle.withRubyLineHeight(hasGuides: Boolean): TextStyle {
    if (!hasGuides) return this
    val baseSizeSp = fontSize.value.takeIf { it > 0f } ?: 17f
    val baseLineSp = lineHeight.value.takeIf { it > 0f } ?: (baseSizeSp * 1.4f)
    val rubyBandSp = baseSizeSp * RUBY_BAND_FACTOR
    return copy(
        lineHeight = (baseLineSp + rubyBandSp).sp,
        lineHeightStyle =
            LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Bottom,
                trim = LineHeightStyle.Trim.None,
            ),
    )
}

/**
 * Draws measured ruby readings centered above their kanji/hanzi spans with per-line collision
 * avoidance. No-op when [guides] is empty or [layout] is not ready.
 */
@Composable
internal fun Modifier.drawSubtitleReadingGuides(
    guides: List<RubyGuide>,
    layout: TextLayoutResult?,
    baseStyle: TextStyle,
): Modifier {
    if (guides.isEmpty() || layout == null) return this
    val baseSizeSp = baseStyle.fontSize.value.takeIf { it > 0f } ?: 17f
    val rubyStyle = rememberRubyTextStyle(baseStyle, baseSizeSp * RUBY_FONT_FACTOR)
    val compactStyle = rememberRubyTextStyle(baseStyle, baseSizeSp * RUBY_COMPACT_FONT_FACTOR)
    val textMeasurer = rememberTextMeasurer()
    val measured =
        remember(guides, rubyStyle, compactStyle, textMeasurer) {
            guides.map { guide ->
                MeasuredRubyGuide(
                    guide = guide,
                    normal = textMeasurer.measure(guide.reading, style = rubyStyle, maxLines = 1),
                    compact = textMeasurer.measure(guide.reading, style = compactStyle, maxLines = 1),
                )
            }
        }
    return drawWithContent {
        drawContent()
        val textLength = layout.layoutInput.text.length
        val lineCount = layout.lineCount
        if (textLength == 0 || lineCount == 0) return@drawWithContent
        val lastRightByLine = FloatArray(lineCount) { -1f }
        val minGapPx = RUBY_MIN_GAP_DP.dp.toPx()
        val rubyGapPx = RUBY_BASE_GAP_DP.dp.toPx()
        val baseAscentPx = baseSizeSp.sp.toPx() * RUBY_BASE_ASCENT_FACTOR
        val canvasWidth = size.width

        for (item in measured) {
            val guide = item.guide
            if (guide.startIndex < 0 || guide.endIndex > textLength || guide.startIndex >= guide.endIndex) continue
            val startLine = layout.getLineForOffset(guide.startIndex)
            val endLine = layout.getLineForOffset(guide.endIndex - 1)
            if (startLine != endLine || startLine !in 0 until lineCount) continue

            val span = rubySpanBounds(layout, guide.startIndex, guide.endIndex) ?: continue
            val rubyLayout = if (item.normal.size.width > span.width * RUBY_COMPACT_TRIGGER) item.compact else item.normal
            val drawX = placeRubyX(span, rubyLayout.size.width.toFloat(), canvasWidth, lastRightByLine[startLine]) ?: continue

            val lineTop = layout.getLineTop(startLine)
            val glyphTop = layout.getLineBaseline(startLine) - baseAscentPx
            val drawY = (glyphTop - rubyLayout.size.height.toFloat() - rubyGapPx).coerceAtLeast(lineTop)
            drawText(rubyLayout, topLeft = Offset(drawX, drawY))
            lastRightByLine[startLine] = drawX + rubyLayout.size.width.toFloat() + minGapPx
        }
    }
}

@Composable
private fun rememberRubyTextStyle(
    baseStyle: TextStyle,
    sizeSp: Float,
): TextStyle =
    remember(baseStyle.color, sizeSp, baseStyle.fontFamily, baseStyle.shadow) {
        TextStyle(
            color = baseStyle.color.copy(alpha = baseStyle.color.alpha * RUBY_TEXT_ALPHA),
            fontSize = sizeSp.sp,
            lineHeight = (sizeSp * 1.15f).sp,
            fontWeight = FontWeight.Normal,
            fontFamily = baseStyle.fontFamily,
            shadow = baseStyle.shadow,
        )
    }

private data class MeasuredRubyGuide(
    val guide: RubyGuide,
    val normal: TextLayoutResult,
    val compact: TextLayoutResult,
)

private data class SpanHorizontalBounds(
    val left: Float,
    val right: Float,
) {
    val width: Float get() = right - left
    val center: Float get() = (left + right) / 2f
}

private fun rubySpanBounds(
    layout: TextLayoutResult,
    startIndex: Int,
    endIndex: Int,
): SpanHorizontalBounds? {
    var left = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    for (offset in startIndex until endIndex) {
        val box = layout.getBoundingBox(offset)
        if (box.left < left) left = box.left
        if (box.right > right) right = box.right
    }
    return if (left.isFinite() && right.isFinite() && right > left) SpanHorizontalBounds(left, right) else null
}

private fun placeRubyX(
    span: SpanHorizontalBounds,
    rubyWidth: Float,
    canvasWidth: Float,
    minAllowed: Float,
): Float? {
    val centeredX = span.center - rubyWidth / 2f
    val drawX = centeredX.coerceIn(0f, (canvasWidth - rubyWidth).coerceAtLeast(0f))
    if (minAllowed < 0f || drawX >= minAllowed) return drawX
    val shift = minAllowed - drawX
    val canNudge = minAllowed + rubyWidth <= canvasWidth && shift <= rubyWidth * RUBY_MAX_NUDGE_FRACTION
    return if (canNudge) minAllowed else null
}

private const val RUBY_FONT_FACTOR = 0.50f
private const val RUBY_COMPACT_FONT_FACTOR = 0.42f
private const val RUBY_COMPACT_TRIGGER = 1.15f
private const val RUBY_BAND_FACTOR = 0.68f
private const val RUBY_TEXT_ALPHA = 0.86f
private const val RUBY_MIN_GAP_DP = 1.5f
private const val RUBY_BASE_GAP_DP = 1.5f
private const val RUBY_BASE_ASCENT_FACTOR = 0.92f
private const val RUBY_MAX_NUDGE_FRACTION = 0.35f
