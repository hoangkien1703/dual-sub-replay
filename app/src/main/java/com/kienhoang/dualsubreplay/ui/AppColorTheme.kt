package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.kienhoang.dualsubreplay.R

const val APP_COLOR_THEME_PREFERENCE = "app_color_theme"

/**
 * The colors of the whole app: backgrounds, cards, dialogs and text. [hue] and [saturation] recolor
 * the dark teal palette ([saturation] scales it), and [lift] brightens its dark backgrounds; teal keeps
 * it as it is, and light has its own. The subtitle box over the video and its settings pill follow the
 * theme too, unless a fixed box color is picked ([SubtitleBoxBackgroundOption], [themeSubtitleBoxColor]).
 *
 * Ocean is the default (owner pick 2026-12-15, "E, bright ocean"): a blue that matches the logo, with the
 * logo's own cyan and sapphire touches ([logoColors]). Deep teal is the look before it. Later the same day the
 * owner asked for it darker ("A Deep Ocean", prototypes in the project files under `prototypes/darker-ocean/`):
 * its lift went from 1.6 to 1.1, and its top bar is the darkest part of the screen ([topBarBrush]).
 */
internal enum class AppColorThemeOption(
    override val key: String,
    @StringRes override val labelRes: Int,
    override val argb: Long,
    val hue: Float? = null,
    val saturation: Float = 1f,
    val lift: Float = 1f,
    val logoColors: Boolean = false,
) : ColorSettingOption {
    OCEAN("ocean", R.string.settings_color_ocean, 0xFF0C1C28, hue = 205f, saturation = 1.1f, lift = 1.1f, logoColors = true),
    DEEP_TEAL("deep_teal", R.string.settings_color_deep_teal, 0xFF0C2023),
    BLACK("black", R.string.settings_color_black, 0xFF000000, saturation = 0f),
    NAVY("navy", R.string.settings_color_navy, 0xFF0E1A30, hue = 220f),
    SLATE("slate", R.string.settings_color_slate, 0xFF1C2228, hue = 210f, saturation = 0.35f),
    PLUM("plum", R.string.settings_color_plum, 0xFF22132B, hue = 285f),
    FOREST("forest", R.string.settings_color_forest, 0xFF0D2219, hue = 152f),
    LIGHT("light", R.string.settings_color_light, 0xFFF4F8F8),
    ;

    val isLight: Boolean get() = this == LIGHT
}

internal val DEFAULT_APP_COLOR_THEME_KEY = AppColorThemeOption.OCEAN.key

internal fun storedAppColorTheme(raw: String?): AppColorThemeOption =
    AppColorThemeOption.entries.firstOrNull { it.key == raw } ?: AppColorThemeOption.OCEAN

/**
 * The app theme in use, provided by `DualSubTheme`. Parts that color themselves from the theme but not
 * from Material's color scheme, like the subtitle box over the video, read it here.
 */
internal val LocalAppColorTheme = staticCompositionLocalOf { AppColorThemeOption.OCEAN }

/** True while the app shows the light theme, so subtitle text on app surfaces uses its dark shades. */
@Composable
internal fun appThemeIsLight(): Boolean = MaterialTheme.colorScheme.background.luminance() > LIGHT_BACKGROUND_LUMINANCE

private const val LIGHT_BACKGROUND_LUMINANCE = 0.5f

/**
 * The main screen's top bar. Ocean's runs from nearly black at the top of the screen down to the page
 * background (owner pick 2026-12-15, "the top bar should have the darkest gradient"); the other themes keep
 * a plain `surface` bar.
 */
@Composable
internal fun topBarBrush(): Brush {
    val colors = MaterialTheme.colorScheme
    return if (LocalAppColorTheme.current == AppColorThemeOption.OCEAN) {
        Brush.verticalGradient(listOf(lerp(Color.Black, colors.surfaceContainerLowest, TOP_BAR_DARKEST_SHARE), colors.background))
    } else {
        SolidColor(colors.surface)
    }
}

/** How far the top of Ocean's top bar goes from black toward `surfaceContainerLowest`. */
private const val TOP_BAR_DARKEST_SHARE = 0.5f
