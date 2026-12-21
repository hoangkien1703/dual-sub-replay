package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.mods.ModOverrides
import kotlin.math.roundToInt

/** A missing override tracks the exact alpha of the selected preset, including later theme changes. */
internal data class OverlayContrast(
    val opacity: Int,
    val shadow: Boolean,
) {
    fun applyTo(color: Color): Color = if (opacity < 0) color else color.copy(alpha = opacity.coerceAtMost(100) / 100f)
}

@Composable
internal fun rememberOverlayContrast(): OverlayContrast {
    val contrast by rememberStoredSetting(BOX_OPACITY, BOX_TEXT_SHADOW) {
        OverlayContrast(it.getInt(BOX_OPACITY, -1), it.getBoolean(BOX_TEXT_SHADOW, false))
    }
    // A theme mod's box darkness (GitHub build) fills in only while the learner never set their own.
    val modOpacity by ModOverrides.boxOpacity.collectAsState()
    return withModOpacity(contrast, modOpacity)
}

/** The learner's own box darkness wins; a mod's applies only while theirs is unset. */
internal fun withModOpacity(
    contrast: OverlayContrast,
    modOpacity: Int?,
): OverlayContrast = if (contrast.opacity < 0 && modOpacity != null) contrast.copy(opacity = modOpacity) else contrast

@Composable
internal fun OverlayContrastSettings(
    preferences: SharedPreferences,
    backgroundKey: String,
    peek: PeekSlider?,
) {
    val contrast = rememberOverlayContrast()
    val alpha = contrast.applyTo(subtitleBoxBackgroundColor(backgroundKey)).alpha
    val value = (alpha * 100).roundToInt()
    val label = stringResource(R.string.overlay_opacity, value)
    val range = 0f..100f
    val slider = rememberSliderState(value = value.toFloat(), trackRange = range)
    // Reset, Undo and a theme switch can all change the effective alpha while this page is open.
    SideEffect { slider.value = value.toFloat() }
    Text(label, modifier = Modifier.padding(top = 12.dp))
    Slider(
        state = slider,
        onValueChange = { preferences.edit().putInt(BOX_OPACITY, it.roundToInt()).apply() },
        modifier =
            Modifier
                .semantics { contentDescription = label }
                .tvArrowsLeave()
                .peekWhileHeld(peek, label, value.toFloat(), range, 0)
                .testTag(BOX_OPACITY),
        interactionSource = peek?.interaction ?: remember { MutableInteractionSource() },
    )
    SettingsSwitchRow(
        title = stringResource(R.string.overlay_shadow),
        description = stringResource(R.string.overlay_shadow_hint),
        checked = contrast.shadow,
        onCheckedChange = { preferences.edit().putBoolean(BOX_TEXT_SHADOW, it).apply() },
        testTag = BOX_TEXT_SHADOW,
    )
}
