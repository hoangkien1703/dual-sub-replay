package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.BUTTON_SAPPHIRE
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.ui.theme.dualSubColorScheme
import com.kienhoang.dualsubreplay.ui.theme.sapphireCornerBrush
import com.kienhoang.dualsubreplay.ui.theme.themeAccentColor
import kotlinx.coroutines.delay

/*
 * The "Colors & theme" section (owner picks 2026-12-15): the app theme comes first, as preview cards with their
 * names and a "Default" tag on Ocean, since it changes the whole app; then the accent, the subtitle colors and the
 * subtitle box; and last "Reset colors to default". A theme change or a reset shows Undo for a few seconds, so a
 * wrong tap is one touch to fix.
 */

/** How long Undo stays after a theme change or a reset. */
private const val UNDO_MILLIS = 6_000L

/** Theme cards per row. */
private const val THEME_CARDS_PER_ROW = 2

/** How wide the preview's card is, as a share of the preview. */
private const val PREVIEW_CARD_WIDTH = 0.72f

/** How long the preview's second text line is, as a share of the first. */
private const val PREVIEW_SHORT_LINE = 0.6f

/**
 * Saves the app theme the way "Colors & theme" does; the screens that use it listen for the change. Also used by the
 * AI panel's theme chips (AiAssistantSuggestions.kt).
 */
internal fun saveAppColorTheme(
    preferences: SharedPreferences,
    key: String,
) {
    preferences.edit().putString(APP_COLOR_THEME_PREFERENCE, key).apply()
    // A theme picked here answers the Ocean card too (OceanThemeOffer.kt).
    answerOceanOffer(preferences)
}

/** The app theme as preview cards, and the accent color under it. Shown at the top of "Colors & theme". */
@Composable
internal fun AppThemeSettings() {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val themeKey by rememberStoredSetting(APP_COLOR_THEME_PREFERENCE) {
        storedAppColorTheme(it.getString(APP_COLOR_THEME_PREFERENCE, null)).key
    }
    val accentKey by rememberStoredSetting(APP_THEME_ACCENT_PREFERENCE) {
        storedAppThemeAccentKey(it.getString(APP_THEME_ACCENT_PREFERENCE, DEFAULT_APP_THEME_ACCENT_KEY))
    }
    val brightness by rememberStoredSetting(THEME_BRIGHTNESS_PREFERENCE, read = ::storedThemeBrightness)
    // The theme before the last tap and the one tapped, while Undo shows.
    var undoChange by remember { mutableStateOf<Pair<AppColorThemeOption, AppColorThemeOption>?>(null) }

    fun saveTheme(key: String) = saveAppColorTheme(preferences, key)

    Column(Modifier.fillMaxWidth().settingAnchor("app_colors")) {
        Text(stringResource(R.string.settings_app_theme_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.settings_app_colors_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        val theme = storedAppColorTheme(themeKey)
        AppColorThemeOption.entries.chunked(THEME_CARDS_PER_ROW).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { option ->
                    ThemeCard(
                        option = option,
                        accentKey = accentKey,
                        brightness = brightness,
                        selected = option == theme,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (option != theme) {
                            undoChange = theme to option
                            saveTheme(option.key)
                        }
                    }
                }
                repeat(THEME_CARDS_PER_ROW - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        UndoStrip(
            message = undoChange?.let { stringResource(R.string.settings_theme_changed, stringResource(it.second.labelRes)) },
            testTag = "app_theme_undo",
            onUndo = {
                undoChange?.let { saveTheme(it.first.key) }
                undoChange = null
            },
            onTimeout = { undoChange = null },
        )
        if (theme.hasBrightness) ThemeBrightnessSetting(preferences, brightness)
    }
    Spacer(Modifier.height(10.dp))
    ColorChoiceSetting(
        title = stringResource(R.string.settings_accent_color_title),
        hint = stringResource(R.string.settings_accent_color_hint),
        selectedKey = accentKey,
        options = AppThemeAccentOption.entries,
        testTagPrefix = "theme_accent",
        // In Ocean the default accent is the logo's own cyan, so its dot shows that.
        colorOf = { themeAccentColor(it.key, storedAppColorTheme(themeKey)) },
    ) {
        preferences.edit().putString(APP_THEME_ACCENT_PREFERENCE, it).apply()
    }
}

/** The subtitle box background and flat subtitle lines, under the subtitle colors. */
@Composable
internal fun SubtitleBoxSettings(opacitySlider: PeekSlider? = null) {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val theme = LocalAppColorTheme.current
    val backgroundKey by rememberStoredSetting(SUBTITLE_BOX_BACKGROUND_PREFERENCE) {
        storedSubtitleBoxBackgroundKey(it.getString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY))
    }
    ColorChoiceSetting(
        title = stringResource(R.string.settings_box_background_title),
        hint = stringResource(R.string.settings_box_background_hint),
        selectedKey = backgroundKey,
        options = SubtitleBoxBackgroundOption.entries,
        testTagPrefix = "box_background",
        // The first dot, "Match app theme", shows the current theme's own box color.
        colorOf = { subtitleBoxBackgroundColor(it.key, theme) },
    ) {
        preferences.edit().putString(SUBTITLE_BOX_BACKGROUND_PREFERENCE, it).apply()
    }
    OverlayContrastSettings(preferences, backgroundKey, opacitySlider)
    Spacer(Modifier.height(4.dp))
    FlatSubtitleLinesSetting()
    BrightPlayingLineSetting()
}

/** The three subtitle colors, which the player holds rather than the preferences. */
internal data class SubtitleColorKeys(
    val original: String,
    val translated: String,
    val highlight: String,
)

internal val DEFAULT_SUBTITLE_COLOR_KEYS =
    SubtitleColorKeys(DEFAULT_ORIGINAL_COLOR_KEY, DEFAULT_TRANSLATED_COLOR_KEY, DEFAULT_HIGHLIGHT_COLOR_KEY)

/** The stored color settings that "Reset colors to default" puts back; switches stay as they are. */
internal val RESETTABLE_COLOR_PREFERENCES =
    listOf(
        APP_COLOR_THEME_PREFERENCE,
        THEME_BRIGHTNESS_PREFERENCE,
        APP_THEME_ACCENT_PREFERENCE,
        SUBTITLE_BOX_BACKGROUND_PREFERENCE,
        BOX_OPACITY,
    )

/** "Reset colors to default" at the end of "Colors & theme", with Undo. */
@Composable
internal fun ResetColorsSetting(
    subtitleColors: SubtitleColorKeys,
    onSubtitleColorsChange: (SubtitleColorKeys) -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    // What the reset replaced, while its Undo shows.
    var before by remember { mutableStateOf<Pair<SubtitleColorKeys, Map<String, *>>?>(null) }
    Column(Modifier.fillMaxWidth().settingAnchor("reset_colors")) {
        Text(stringResource(R.string.settings_reset_colors_title))
        Text(
            stringResource(R.string.settings_reset_colors_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                before = subtitleColors to preferences.all.filterKeys { it in RESETTABLE_COLOR_PREFERENCES }
                preferences.edit().apply { RESETTABLE_COLOR_PREFERENCES.forEach { remove(it) } }.apply()
                onSubtitleColorsChange(DEFAULT_SUBTITLE_COLOR_KEYS)
            },
            modifier = Modifier.testTag("reset_colors"),
        ) {
            Icon(Icons.Filled.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.settings_reset_colors_title))
        }
        UndoStrip(
            message = before?.let { stringResource(R.string.settings_colors_reset_done) },
            testTag = "reset_colors_undo",
            onUndo = {
                before?.let { (colors, stored) ->
                    preferences
                        .edit()
                        .apply {
                            RESETTABLE_COLOR_PREFERENCES.forEach { key ->
                                when (val value = stored[key]) {
                                    is Int -> putInt(key, value)
                                    is String -> putString(key, value)
                                    else -> remove(key)
                                }
                            }
                        }.apply()
                    onSubtitleColorsChange(colors)
                }
                before = null
            },
            onTimeout = { before = null },
        )
    }
}

/** A theme's preview: its background, a card and a filled button in its own colors, with its name under it. */
@Composable
private fun ThemeCard(
    option: AppColorThemeOption,
    accentKey: String,
    brightness: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = remember(option, accentKey, brightness) { dualSubColorScheme(accentKey, option.key, brightness) }
    val logoButton = option.logoColors && accentKey == DEFAULT_APP_THEME_ACCENT_KEY
    val label = stringResource(option.labelRes)
    val isDefault = option.key == DEFAULT_APP_COLOR_THEME_KEY
    val defaultTag = stringResource(R.string.settings_theme_default_tag)
    val selectedText = stringResource(R.string.settings_color_selected)
    val notSelectedText = stringResource(R.string.settings_color_not_selected)
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = shape,
            ).clickable(role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = if (isDefault) "$label, $defaultTag" else label
                stateDescription = if (selected) selectedText else notSelectedText
                this.selected = selected
            }.testTag("color_option_app_colors_${option.key}")
            .padding(8.dp),
    ) {
        ThemePreview(colors, logoButton, selected)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isDefault) {
                Spacer(Modifier.width(6.dp))
                Text(
                    defaultTag,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                            .testTag("app_theme_default_tag"),
                )
            }
        }
    }
}

/** A small picture of a theme: its background, a card with two lines of text, and a filled button. */
@Composable
private fun ThemePreview(
    colors: ColorScheme,
    logoButton: Boolean,
    selected: Boolean,
) {
    val previewShape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(previewShape)
            .background(colors.background)
            .border(1.dp, colors.outlineVariant, previewShape),
    ) {
        Column(
            Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .fillMaxWidth(PREVIEW_CARD_WIDTH)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.surfaceContainerHigh)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.onSurface),
            )
            Box(
                Modifier
                    .fillMaxWidth(PREVIEW_SHORT_LINE)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(colors.onSurfaceVariant),
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .size(width = 34.dp, height = 14.dp)
                .clip(CircleShape)
                .background(if (logoButton) sapphireCornerBrush(colors.primary, BUTTON_SAPPHIRE) else SolidColor(colors.primary)),
        )
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** "[message] · Undo" for a few seconds after a change; [onTimeout] once it has gone. */
@Composable
private fun UndoStrip(
    message: String?,
    testTag: String,
    onUndo: () -> Unit,
    onTimeout: () -> Unit,
) {
    // Keep the last words while the strip slides away.
    var shown by remember { mutableStateOf("") }
    if (message != null) shown = message
    LaunchedEffect(message) {
        if (message != null) {
            delay(UNDO_MILLIS)
            onTimeout()
        }
    }
    AnimatedVisibility(visible = message != null) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(start = 14.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onUndo, modifier = Modifier.testTag("${testTag}_button")) {
                Text(stringResource(R.string.settings_colors_undo))
            }
        }
    }
}

/** A titled row of color swatches with a short hint. */
@Composable
private fun ColorChoiceSetting(
    title: String,
    hint: String,
    selectedKey: String,
    options: List<ColorSettingOption>,
    testTagPrefix: String,
    colorOf: (ColorSettingOption) -> Color = { Color(it.argb) },
    onColorChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().settingAnchor(testTagPrefix)) {
        Text(title)
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SettingsColorSwatchRow(selectedKey, options, onColorChange, testTagPrefix, colorOf)
    }
}

@Composable
private fun SettingsColorSwatchRow(
    selectedKey: String,
    options: List<ColorSettingOption>,
    onColorChange: (String) -> Unit,
    testTagPrefix: String,
    colorOf: (ColorSettingOption) -> Color,
) {
    val selectedText = stringResource(R.string.settings_color_selected)
    val notSelectedText = stringResource(R.string.settings_color_not_selected)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        options.forEach { option ->
            val selected = option.key == selectedKey
            val label = stringResource(option.labelRes)
            Box(
                modifier =
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colorOf(option))
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = CircleShape,
                                )
                            } else {
                                Modifier.border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                            },
                        ).clip(CircleShape)
                        .clickable { onColorChange(option.key) }
                        .semantics {
                            contentDescription = label
                            stateDescription = if (selected) selectedText else notSelectedText
                        }.testTag("color_option_${testTagPrefix}_${option.key}"),
            )
        }
    }
}
