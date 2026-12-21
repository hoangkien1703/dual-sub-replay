package com.kienhoang.dualsubreplay.mods

import org.json.JSONObject
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A theme mod's look after its checks. v1 applies the three palette colours and the subtitle box darkness; text size
 * stays the learner's own Text size setting, so `subtitles.*SizeSp` and other keys are ignored.
 */
internal data class ModTheme(
    val palette: ModPalette?,
    val boxOpacity: Int?,
)

/** Text on the page must reach WCAG AA for normal text; the accent must stand out from the page. */
internal const val MOD_TEXT_CONTRAST = 4.5
internal const val MOD_ACCENT_CONTRAST = 3.0
internal val MOD_BOX_OPACITY_PERCENT = 25..100

/**
 * The theme, or [ModProblem.BAD_THEME] when a colour is malformed, the box darkness is not a number, or nothing in it
 * can be used. Low-contrast text becomes black or white, whichever reads better; a faint accent becomes the text colour.
 */
internal fun parseModTheme(text: String): ModCheck<ModTheme> {
    val json = runCatching { JSONObject(text) }.getOrNull() ?: return ModCheck.Refused(ModProblem.BAD_THEME)
    val palette =
        when (val value = json.opt("palette")) {
            null -> null
            is JSONObject -> readPalette(value) ?: return ModCheck.Refused(ModProblem.BAD_THEME)
            else -> return ModCheck.Refused(ModProblem.BAD_THEME)
        }
    val box =
        when (val value = json.optJSONObject("subtitles")?.opt("boxOpacity")) {
            null -> null
            is Number -> (value.toDouble().takeIf { it.isFinite() } ?: return ModCheck.Refused(ModProblem.BAD_THEME))
            else -> return ModCheck.Refused(ModProblem.BAD_THEME)
        }
    val boxPercent = box?.let { (it * 100).roundToInt().coerceIn(MOD_BOX_OPACITY_PERCENT) }
    if (palette == null && boxPercent == null) return ModCheck.Refused(ModProblem.BAD_THEME)
    return ModCheck.Ok(ModTheme(palette?.let(::readablePalette), boxPercent))
}

private fun readPalette(json: JSONObject): ModPalette? {
    val surface = parseModColor(json.opt("surface")) ?: return null
    val onSurface = parseModColor(json.opt("onSurface")) ?: return null
    val accent = parseModColor(json.opt("accent")) ?: return null
    return ModPalette(surface, onSurface, accent)
}

/** `#RRGGBB` or `#AARRGGBB` as an opaque ARGB int: the page under the app is never see-through. */
internal fun parseModColor(value: Any?): Int? {
    val text = value as? String ?: return null
    if (!Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$").matches(text)) return null
    val rgb = text.takeLast(6).toLong(16).toInt()
    return rgb or OPAQUE
}

/** The palette with readable text and a visible accent, adjusting only what fails. */
internal fun readablePalette(palette: ModPalette): ModPalette {
    val text =
        if (contrastRatio(palette.onSurface, palette.surface) >= MOD_TEXT_CONTRAST) {
            palette.onSurface
        } else {
            listOf(BLACK, WHITE).maxBy { contrastRatio(it, palette.surface) }
        }
    val accent = if (contrastRatio(palette.accent, palette.surface) >= MOD_ACCENT_CONTRAST) palette.accent else text
    return palette.copy(onSurface = text, accent = accent)
}

/** WCAG 2.1 contrast ratio between two opaque colours, from 1 to 21. */
internal fun contrastRatio(
    first: Int,
    second: Int,
): Double {
    val a = relativeLuminance(first)
    val b = relativeLuminance(second)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}

private fun relativeLuminance(color: Int): Double {
    fun channel(shift: Int): Double {
        val value = ((color shr shift) and 0xFF) / 255.0
        return if (value <= 0.03928) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

private const val OPAQUE = 0xFF shl 24
private const val BLACK = OPAQUE
private const val WHITE = -1
