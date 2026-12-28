package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.PartOfSpeech

const val SUBTITLE_ORIGINAL_COLOR_PREFERENCE = "subtitle_original_color"
const val SUBTITLE_TRANSLATED_COLOR_PREFERENCE = "subtitle_translated_color"
const val SUBTITLE_HIGHLIGHT_COLOR_PREFERENCE = "subtitle_highlight_color"
internal const val BOX_OPACITY = "subtitle_box_opacity"
internal const val BOX_TEXT_SHADOW = "subtitle_box_shadow"
const val SUBTITLE_BOX_BACKGROUND_PREFERENCE = "subtitle_box_background"
const val APP_THEME_ACCENT_PREFERENCE = "app_theme_accent"
const val WORD_HIGHLIGHT_ENABLED_PREFERENCE = "highlight_spoken_words_enabled"
const val CUSTOM_SUBTITLE_COLORS_ENABLED_PREFERENCE = "custom_subtitle_colors_enabled"

/** Default-on toggles so users can turn the issue #21 features off entirely. */
internal fun storedFeatureEnabled(
    raw: Boolean?,
    fallback: Boolean = true,
): Boolean = raw ?: fallback

/** Common shape for the preset color swatches used by subtitle and theme settings. */
internal interface ColorSettingOption {
    val key: String

    @get:StringRes
    val labelRes: Int
    val argb: Long
}

/**
 * Curated palette for subtitle text so custom colors stay readable on the dark
 * caption surfaces (issue #21).
 */
internal enum class SubtitleColorOption(
    override val key: String,
    @StringRes override val labelRes: Int,
    override val argb: Long,
    /** The shade used on the light app theme's white cards. */
    val lightArgb: Long,
) : ColorSettingOption {
    ICE_WHITE("ice_white", R.string.settings_color_ice_white, 0xFFF3FAFA, 0xFF14272A),
    SKY_BLUE("sky_blue", R.string.settings_color_sky_blue, 0xFF9EDCE4, 0xFF0B5E80),
    MINT("mint", R.string.settings_color_mint, 0xFF75E7C1, 0xFF0B7350),
    AMBER("amber", R.string.settings_color_amber, 0xFFFFD54F, 0xFF865600),
    ROSE("rose", R.string.settings_color_rose, 0xFFFF8A80, 0xFFB3261E),
    LAVENDER("lavender", R.string.settings_color_lavender, 0xFFC5A3FF, 0xFF6440B0),
}

/**
 * Semi-opaque backgrounds keep subtitles readable while preserving video context.
 *
 * [APP_THEME] is the default (owner question 2026-12-15, "did the panel in Fullscreen mode follow the
 * theme?"): the box takes the app theme's own shade ([themeSubtitleBoxColor]), so a theme change
 * recolors the box over the video and its settings pill too. Its [argb] is Ocean's shade, the default
 * theme's. The other options pin one color whatever the theme.
 */
internal enum class SubtitleBoxBackgroundOption(
    override val key: String,
    @StringRes override val labelRes: Int,
    override val argb: Long,
) : ColorSettingOption {
    APP_THEME("app_theme", R.string.settings_color_match_theme, OCEAN_SUBTITLE_BOX_ARGB),
    DEEP_TEAL("deep_teal", R.string.settings_color_deep_teal, 0xD7061719),
    BLACK("black", R.string.settings_color_black, 0xE6000000),
    NAVY("navy", R.string.settings_color_navy, 0xE6121B2D),
    SLATE("slate", R.string.settings_color_slate, 0xE6242A30),
    PLUM("plum", R.string.settings_color_plum, 0xE62A1834),
    FOREST("forest", R.string.settings_color_forest, 0xE6102A24),
}

/** Bright accents are used for switches, sliders, buttons, active borders, and controls. */
internal enum class AppThemeAccentOption(
    override val key: String,
    @StringRes override val labelRes: Int,
    override val argb: Long,
) : ColorSettingOption {
    CYAN("cyan", R.string.settings_color_cyan, 0xFF13C6D7),
    BLUE("blue", R.string.settings_color_blue, 0xFF4FA3FF),
    MINT("mint", R.string.settings_color_mint, 0xFF5ED6A3),
    AMBER("amber", R.string.settings_color_amber, 0xFFFFC857),
    ROSE("rose", R.string.settings_color_rose, 0xFFFF7A8A),
    LAVENDER("lavender", R.string.settings_color_lavender, 0xFFB08CFF),
}

internal val DEFAULT_ORIGINAL_COLOR_KEY = SubtitleColorOption.ICE_WHITE.key
internal val DEFAULT_TRANSLATED_COLOR_KEY = SubtitleColorOption.SKY_BLUE.key
internal val DEFAULT_HIGHLIGHT_COLOR_KEY = SubtitleColorOption.MINT.key
internal val DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY = SubtitleBoxBackgroundOption.APP_THEME.key
internal val DEFAULT_APP_THEME_ACCENT_KEY = AppThemeAccentOption.CYAN.key

internal fun storedSubtitleColorKey(
    raw: String?,
    fallback: String,
): String = SubtitleColorOption.entries.firstOrNull { it.key == raw }?.key ?: fallback

/** [key]'s color; [onLight] picks the shade for the light app theme's white cards. */
internal fun subtitleColor(
    key: String,
    onLight: Boolean = false,
): Color {
    val option = SubtitleColorOption.entries.firstOrNull { it.key == key } ?: SubtitleColorOption.ICE_WHITE
    return Color(if (onLight) option.lightArgb else option.argb)
}

/** Part-of-speech colors are made for dark cards; on light cards they are darkened to stay readable. */
internal fun partOfSpeechColor(
    partOfSpeech: PartOfSpeech,
    onLight: Boolean,
): Color {
    val color = Color(partOfSpeech.colorHex)
    return if (onLight) lerp(color, Color.Black, PART_OF_SPEECH_DARKENING) else color
}

private const val PART_OF_SPEECH_DARKENING = 0.45f

/** Below this luminance a subtitle's text color is dark, so it sits on a light card. */
internal const val DARK_TEXT_LUMINANCE = 0.4f

internal fun storedSubtitleBoxBackgroundKey(raw: String?): String =
    SubtitleBoxBackgroundOption.entries.firstOrNull { it.key == raw }?.key
        ?: DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY

/**
 * The subtitle box color for the stored [key] under the app [theme]: "app_theme" (the default, and
 * any unknown key) follows the theme, the rest are fixed colors.
 */
internal fun subtitleBoxBackgroundColor(
    key: String,
    theme: AppColorThemeOption,
): Color {
    val option = SubtitleBoxBackgroundOption.entries.firstOrNull { it.key == key } ?: SubtitleBoxBackgroundOption.APP_THEME
    return if (option == SubtitleBoxBackgroundOption.APP_THEME) themeSubtitleBoxColor(theme) else Color(option.argb)
}

/** [subtitleBoxBackgroundColor] under the app theme in use ([LocalAppColorTheme]). */
@Composable
internal fun subtitleBoxBackgroundColor(key: String): Color = subtitleBoxBackgroundColor(key, LocalAppColorTheme.current)

/**
 * The box shade of each app theme: a darker, see-through take on the theme's own background, so white
 * subtitles stay readable over any video. A theme that has a box option of the same name uses it; Light
 * keeps the deep teal box, because light text needs a dark box over a bright video.
 */
internal fun themeSubtitleBoxColor(theme: AppColorThemeOption): Color =
    when (theme) {
        AppColorThemeOption.OCEAN -> Color(OCEAN_SUBTITLE_BOX_ARGB)
        AppColorThemeOption.LIGHT -> Color(SubtitleBoxBackgroundOption.DEEP_TEAL.argb)
        else ->
            SubtitleBoxBackgroundOption.entries
                .firstOrNull { it != SubtitleBoxBackgroundOption.APP_THEME && it.key == theme.key }
                ?.let { Color(it.argb) }
                ?: Color(SubtitleBoxBackgroundOption.DEEP_TEAL.argb)
    }

/** Ocean's box: the theme's blue (hue about 205), darkened and see-through like the other boxes. */
private const val OCEAN_SUBTITLE_BOX_ARGB = 0xE00A2133

internal fun storedAppThemeAccentKey(raw: String?): String =
    AppThemeAccentOption.entries.firstOrNull { it.key == raw }?.key
        ?: DEFAULT_APP_THEME_ACCENT_KEY

internal fun appThemeAccentColor(key: String): Color =
    AppThemeAccentOption.entries
        .firstOrNull { it.key == key }
        ?.let { Color(it.argb) }
        ?: Color(AppThemeAccentOption.CYAN.argb)

/** Custom text colors apply only while the "Custom subtitle colors" switch is on. */
internal fun effectiveOriginalColor(
    state: DualSubUiState,
    onLight: Boolean = false,
): Color = subtitleColor(if (state.customColorsEnabled) state.originalColorKey else DEFAULT_ORIGINAL_COLOR_KEY, onLight)

internal fun effectiveTranslatedColor(
    state: DualSubUiState,
    onLight: Boolean = false,
): Color = subtitleColor(if (state.customColorsEnabled) state.translatedColorKey else DEFAULT_TRANSLATED_COLOR_KEY, onLight)

internal fun effectiveHighlightColor(
    state: DualSubUiState,
    onLight: Boolean = false,
): Color =
    subtitleColor(
        if (state.customColorsEnabled && state.wordHighlightEnabled) state.highlightColorKey else DEFAULT_HIGHLIGHT_COLOR_KEY,
        onLight,
    )

/** Every preference key that "Reset all settings to defaults" clears (issue #22). */
val RESETTABLE_SETTING_KEYS =
    listOf(
        "auto_pronounce",
        PRONUNCIATION_VOLUME_PREFERENCE,
        PHONE_VOICE_PREFERENCE,
        MEANING_IN_CONTEXT_PREFERENCE,
        MEANING_ORDER_PREFERENCE,
        PREPARE_MEANINGS_PREFERENCE,
        TRANSLATE_AGAIN_PREFERENCE,
        TAP_BAR_READING_PREFERENCE,
        TAP_BAR_WORD_FORM_PREFERENCE,
        OTHER_MEANINGS_PREFERENCE,
        LINKED_WORDS_PREFERENCE,
        // Tap bar buttons (TapBarButton): written out, since another file's list may not exist yet while this one starts.
        "tap_bar_copy",
        "tap_bar_translate",
        "tap_bar_pronounce",
        "tap_bar_anki",
        "tap_bar_google_translate",
        "tap_bar_dictionaries",
        "font_scale",
        FULLSCREEN_FONT_SCALE_PREFERENCE,
        SUBTITLE_FONT_PREFERENCE,
        PORTRAIT_PANEL_OFFSET_PREFERENCE,
        "preferred_caption_language",
        "target_language",
        RECENT_TARGET_LANGUAGES_PREFERENCE,
        THIRD_LANGUAGE_PREFERENCE,
        THIRD_LINE_ENABLED_PREFERENCE,
        "landscape_split_enabled",
        PLAYER_EXPERIENCE_MODE_PREFERENCE,
        AUTO_OVERLAY_FULLSCREEN_PREFERENCE,
        AUTO_OVERLAY_LANDSCAPE_PREFERENCE,
        AUTO_OVERLAY_SHORTS_PREFERENCE,
        AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE,
        REMEMBER_OVERLAY_POSITION_PREFERENCE,
        OVERLAY_VERTICAL_POSITION_PREFERENCE,
        OVERLAY_HORIZONTAL_POSITION_PREFERENCE,
        MOVABLE_OVERLAY_PREFERENCE,
        COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE,
        COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE,
        FULLSCREEN_OVERLAY_VERTICAL_POSITION_PREFERENCE,
        FULLSCREEN_OVERLAY_HORIZONTAL_POSITION_PREFERENCE,
        SPLIT_LONG_SENTENCES_PREFERENCE,
        CAPTION_FORMAT_PREFERENCE,
        TRANSLATION_POSITION_PREFERENCE,
        TRANSCRIPT_FOLLOW_PREFERENCE,
        LANDSCAPE_VIDEO_FRACTION_PREFERENCE,
        SUBTITLE_ORIGINAL_COLOR_PREFERENCE,
        SUBTITLE_TRANSLATED_COLOR_PREFERENCE,
        SUBTITLE_HIGHLIGHT_COLOR_PREFERENCE,
        SUBTITLE_BOX_BACKGROUND_PREFERENCE,
        BOX_OPACITY,
        BOX_TEXT_SHADOW,
        APP_THEME_ACCENT_PREFERENCE,
        APP_COLOR_THEME_PREFERENCE,
        THEME_BRIGHTNESS_PREFERENCE,
        FLAT_SUBTITLE_LINES_PREFERENCE,
        BRIGHT_PLAYING_LINE_PREFERENCE,
        WORD_HIGHLIGHT_ENABLED_PREFERENCE,
        SUBTITLE_READING_GUIDES_PREFERENCE,
        KARAOKE_TIMING_MODE_PREFERENCE,
        CUSTOM_SUBTITLE_COLORS_ENABLED_PREFERENCE,
        LOCK_OVERLAY_TO_VIDEO_PREFERENCE,
        PRELOAD_MODELS_ENABLED_PREFERENCE,
        NATURAL_SUBTITLES_PREFERENCE,
        HIDE_SOUND_CUES_PREFERENCE,
        WORD_LEARNING_ENABLED_PREFERENCE,
        WORD_LEARNING_TARGET_PREFERENCE,
        TAP_TO_LEARN_PREFERENCE,
        WORD_LEARNING_ACTIVE_ONLY_PREFERENCE,
        com.kienhoang.dualsubreplay.translation.TRANSLATION_ENGINE_PREFERENCE,
        com.kienhoang.dualsubreplay.translation.GOOGLE_WAIT_PREFERENCE,
        com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_PREFERENCE,
        com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_ONLY_PREFERENCE,
        com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_MODEL_PREFERENCE,
        com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_THINKING_PREFERENCE,
        com.kienhoang.dualsubreplay.update.APP_AUTO_UPDATE_PREFERENCE,
        com.kienhoang.dualsubreplay.update.UPDATE_REMINDERS_PREFERENCE,
        com.kienhoang.dualsubreplay.data.MESSAGES_FROM_US_PREFERENCE,
        HOLIDAY_EFFECTS_PREFERENCE,
    ) + STUDY_SETTING_KEYS + WORD_CARD_SECTION_KEYS + AD_SKIP_SETTING_KEYS + YOUTUBE_TABS_SETTING_KEYS + PLAYBACK_SETTING_KEYS +
        MUSIC_SETTING_KEYS + TV_LAYOUT_SETTING_KEYS + BETA_SETTING_KEYS
