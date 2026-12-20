package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlin.math.roundToInt

internal const val AUTO_PIP_PREFERENCE = "auto_pip"
internal const val PIP_ORIGINAL_PREFERENCE = "pip_original"
internal const val PIP_TRANSLATION_PREFERENCE = "pip_translation"
internal const val PIP_THIRD_PREFERENCE = "pip_third"
internal const val PIP_ABOVE_PREFERENCE = "pip_above"
internal const val PIP_TOP_PREFERENCE = "pip_top"
internal const val PIP_SIZE_PREFERENCE = "pip_size"
internal const val PIP_OPACITY_PREFERENCE = "pip_opacity"

internal val PIP_KEYS =
    listOf(
        AUTO_PIP_PREFERENCE,
        PIP_ORIGINAL_PREFERENCE,
        PIP_TRANSLATION_PREFERENCE,
        PIP_THIRD_PREFERENCE,
        PIP_ABOVE_PREFERENCE,
        PIP_TOP_PREFERENCE,
        PIP_SIZE_PREFERENCE,
        PIP_OPACITY_PREFERENCE,
    )

internal data class PipCaptions(
    val original: Boolean = true,
    val translation: Boolean = false,
    val third: Boolean = false,
    val above: Boolean? = null,
    val top: Boolean = false,
    val size: Int = 100,
    val opacity: Int = 70,
)

@Composable
internal fun rememberAutoPip() = rememberStoredSetting(AUTO_PIP_PREFERENCE) { it.getBoolean(AUTO_PIP_PREFERENCE, false) }

@Composable
internal fun rememberPipCaptions() =
    rememberStoredSetting(*PIP_KEYS.toTypedArray()) {
        PipCaptions(
            original = it.getBoolean(PIP_ORIGINAL_PREFERENCE, true),
            translation = it.getBoolean(PIP_TRANSLATION_PREFERENCE, false),
            third = it.getBoolean(PIP_THIRD_PREFERENCE, false),
            above = if (it.contains(PIP_ABOVE_PREFERENCE)) it.getBoolean(PIP_ABOVE_PREFERENCE, false) else null,
            top = it.getBoolean(PIP_TOP_PREFERENCE, false),
            size = it.getInt(PIP_SIZE_PREFERENCE, 100).coerceIn(70, 150),
            opacity = it.getInt(PIP_OPACITY_PREFERENCE, 70).coerceIn(0, 100),
        )
    }

/** What one of the Settings → Explore sections shows. */
@Composable
internal fun ExploreSettingsSection(section: MoreSettingsSection) {
    if (section == MoreSettingsSection.EXPLORE_PIP) ExplorePipSettingsSection() else ExplorePipSubtitlesSettingsSection()
}

/** Settings → Explore → Floating window (PiP): the switch that lets an Explore video float when the learner leaves the app. */
@Composable
private fun ExplorePipSettingsSection() {
    val context = LocalContext.current
    val prefs = remember(context) { studyPreferences(context) }
    val enabled by rememberAutoPip()
    val activity = context.findActivity() as? ComponentActivity
    val supported = activity?.supportsVideoPip() == true
    SettingsSwitchRow(
        title = stringResource(R.string.auto_pip),
        description = stringResource(if (supported) R.string.pip_hint else R.string.player_pip_unavailable),
        checked = enabled,
        onCheckedChange = { prefs.edit().putBoolean(AUTO_PIP_PREFERENCE, it).apply() },
        testTag = "auto_pip",
        enabled = supported,
    )
}

/** Settings → Explore → PiP subtitles: which lines the floating window shows, where, how big and on how dark a band. */
@Composable
private fun ExplorePipSubtitlesSettingsSection() {
    val context = LocalContext.current
    val prefs = remember(context) { studyPreferences(context) }
    Column(Modifier.fillMaxWidth().settingAnchor("pip_captions")) {
        val options by rememberPipCaptions()
        val normalOrder by rememberStoredSetting(TRANSLATION_POSITION_PREFERENCE) {
            storedTranslationPosition(it.getString(TRANSLATION_POSITION_PREFERENCE, null))
        }
        PipLineOptions(prefs, options, normalOrder)
        PipSlider(prefs, PIP_SIZE_PREFERENCE, options.size, R.string.settings_text_size, 70..150)
        PipSlider(prefs, PIP_OPACITY_PREFERENCE, options.opacity, R.string.overlay_opacity, 0..100)
        TextButton(onClick = {
            val edit = prefs.edit()
            PIP_KEYS.filterNot { it == AUTO_PIP_PREFERENCE }.forEach { edit.remove(it) }
            edit.apply()
        }) { Text(stringResource(R.string.settings_reset)) }
    }
}

/** The line names the PiP subtitles row shows under its title, in the window's order; none means video only. */
internal fun pipLineNames(options: PipCaptions): List<Int> =
    listOfNotNull(
        R.string.settings_colored_lines_original.takeIf { options.original },
        R.string.settings_colored_lines_translation.takeIf { options.translation },
        R.string.settings_third_line_title.takeIf { options.third },
    ).ifEmpty { listOf(R.string.pip_video_only) }

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun PipLineOptions(
    prefs: SharedPreferences,
    options: PipCaptions,
    normalOrder: TranslationPosition,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable
        fun LineChip(
            key: String,
            label: Int,
            selected: Boolean,
        ) {
            FilterChip(
                selected = selected,
                onClick = { prefs.edit().putBoolean(key, !selected).apply() },
                modifier = Modifier.testTag(key),
                label = { Text(stringResource(label)) },
            )
        }
        LineChip(PIP_ORIGINAL_PREFERENCE, R.string.settings_colored_lines_original, options.original)
        LineChip(PIP_TRANSLATION_PREFERENCE, R.string.settings_colored_lines_translation, options.translation)
        LineChip(PIP_THIRD_PREFERENCE, R.string.settings_third_line_title, options.third)
        LineChip(PIP_TOP_PREFERENCE, R.string.pip_top, options.top)
    }
    val above = options.above ?: (normalOrder == TranslationPosition.ABOVE)
    TranslationPositionSettings(if (above) TranslationPosition.ABOVE else TranslationPosition.BELOW) {
        prefs.edit().putBoolean(PIP_ABOVE_PREFERENCE, it == TranslationPosition.ABOVE).apply()
    }
}

@Composable
private fun PipSlider(
    prefs: SharedPreferences,
    key: String,
    percent: Int,
    label: Int,
    range: IntRange,
) {
    Text(stringResource(label, percent))
    Slider(
        value = percent.toFloat(),
        onValueChange = { prefs.edit().putInt(key, it.roundToInt()).apply() },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = (range.last - range.first) / 10 - 1,
        modifier = Modifier.testTag(key),
    )
}
