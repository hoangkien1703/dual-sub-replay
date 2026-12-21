package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.mods.ModOverrides
import com.kienhoang.dualsubreplay.mods.ModPromptValues
import com.kienhoang.dualsubreplay.mods.fillModPrompt
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.Motion
import com.kienhoang.dualsubreplay.ui.theme.pressScaled
import com.kienhoang.dualsubreplay.ui.theme.rememberPressScale

/** The picker cards start a little small and grow into place as the suggestions fade out. */
private const val PICKER_START_SCALE = 0.96f

/**
 * The subtitle line on screen while the panel is open: its words, the app's translation, and the hidden [context] that
 * goes with a question about it.
 */
internal data class AiScreenLine(
    val original: String,
    val translation: String?,
    val context: String,
    // For a mod's own questions (Explore's Mods (beta)): they may name the video and the two languages.
    val videoTitle: String = "",
    val spokenLanguage: String = "",
    val targetLanguage: String = "",
)

/**
 * What shows where the suggestions are (owner pick 2026-12-18, design A with C): the suggestions themselves, the line
 * on screen with ways to study it, or the app themes to switch between.
 */
internal enum class AiSuggestionPicker { NONE, LINE, THEME }

/**
 * Swaps the suggestions for a picker with a short fade and grow, and back. A question asked from the line card closes
 * it before it is sent.
 */
@Composable
internal fun AiSuggestionPickers(
    picker: AiSuggestionPicker,
    onPicker: (AiSuggestionPicker) -> Unit,
    line: AiScreenLine?,
    enabled: Boolean,
    onAsk: (AiQuickQuestion) -> Unit,
    suggestions: @Composable () -> Unit,
) {
    AnimatedContent(
        targetState = if (picker == AiSuggestionPicker.LINE && line == null) AiSuggestionPicker.NONE else picker,
        transitionSpec = {
            (fadeIn(tween(Motion.FADE_MS)) + scaleIn(Motion.pop(), initialScale = PICKER_START_SCALE)) togetherWith
                fadeOut(tween(Motion.FADE_QUICK_MS))
        },
        label = "ai suggestion picker",
    ) { shown ->
        val close = { onPicker(AiSuggestionPicker.NONE) }
        when (shown) {
            AiSuggestionPicker.NONE -> suggestions()
            AiSuggestionPicker.LINE ->
                line?.let {
                    AiScreenLineCard(it, enabled, onClose = close) { question ->
                        close()
                        onAsk(question)
                    }
                }
            AiSuggestionPicker.THEME -> AiThemePicker(onClose = close)
        }
    }
}

/** One suggestion on the empty chat: what it does when tapped. */
private class AiSuggestion(
    @StringRes val textRes: Int,
    val icon: ImageVector,
    val tap: () -> Unit,
)

/**
 * The empty chat's suggestions as full-width rows (design A): with a line on screen, explain it (opens the line card)
 * and a quiz on the video's words; then what the app can do, and the app's theme (opens the theme chips).
 */
@Composable
internal fun AiWelcomeSuggestions(
    line: AiScreenLine?,
    enabled: Boolean,
    onAsk: (AiQuickQuestion) -> Unit,
    onPicker: (AiSuggestionPicker) -> Unit,
    firstIndex: Int,
) {
    val quiz = stringResource(R.string.ai_chip_quiz_video)
    val features = stringResource(R.string.ai_chip_features)
    val suggestions =
        listOfNotNull(
            line?.let { AiSuggestion(R.string.ai_chip_explain_line, Icons.Default.PlayArrow) { onPicker(AiSuggestionPicker.LINE) } },
            line?.let { AiSuggestion(R.string.ai_chip_quiz_video, Icons.Default.School) { onAsk(AiQuickQuestion(quiz)) } },
            AiSuggestion(R.string.ai_chip_features, Icons.Default.Info) { onAsk(AiQuickQuestion(features)) },
            AiSuggestion(R.string.ai_chip_theme, Icons.Default.Palette) { onPicker(AiSuggestionPicker.THEME) },
        )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        suggestions.forEachIndexed { index, suggestion ->
            AiSuggestionRow(suggestion, enabled, Modifier.aiStaggerIn(firstIndex + index))
        }
    }
}

@Composable
private fun AiSuggestionRow(
    suggestion: AiSuggestion,
    enabled: Boolean,
    modifier: Modifier,
) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = suggestion.tap,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        interactionSource = source,
        modifier = modifier.fillMaxWidth().pressScaled(rememberPressScale(source, enabled)).testTag("ai_chip"),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(suggestion.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(suggestion.textRes),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A card's small heading, with the cross that goes back to the suggestions. */
@Composable
private fun AiPickerHeading(
    text: String,
    onClose: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClose, modifier = Modifier.size(36.dp).testTag("ai_picker_close")) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.ai_suggestions_back), modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * The line on screen (design C): its words and translation, then Explain, Word by word, Grammar and Quiz me. Each one
 * sends its question with the line as hidden context, like the old "Explain the current line" chip did.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiScreenLineCard(
    line: AiScreenLine,
    enabled: Boolean,
    onClose: () -> Unit,
    onAsk: (AiQuickQuestion) -> Unit,
) {
    val actions =
        listOf(
            R.string.ai_line_explain to stringResource(R.string.ai_chip_explain_line),
            R.string.ai_line_word_by_word to stringResource(R.string.ai_line_word_by_word_question),
            R.string.ai_line_grammar to stringResource(R.string.ai_line_grammar_question),
            R.string.ai_line_quiz to stringResource(R.string.ai_line_quiz_question),
        )
    val modActions by ModOverrides.actions.collectAsState()
    val modWidgets by ModOverrides.widgets.collectAsState()
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("ai_line_card"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 12.dp)) {
            AiPickerHeading(stringResource(R.string.ai_line_on_screen), onClose)
            Text(line.original, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(end = 8.dp))
            line.translation?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, end = 8.dp),
                )
            }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEachIndexed { index, (labelRes, question) ->
                    val source = remember { MutableInteractionSource() }
                    SuggestionChip(
                        onClick = { onAsk(AiQuickQuestion(question, line.context, line.original)) },
                        enabled = enabled,
                        label = { Text(stringResource(labelRes)) },
                        shape = RoundedCornerShape(16.dp),
                        interactionSource = source,
                        modifier =
                            Modifier
                                .aiStaggerIn(index)
                                .pressScaled(rememberPressScale(source, enabled))
                                .testTag("ai_line_action"),
                    )
                }
                modActions.forEachIndexed { index, action ->
                    ModChip(action.label, enabled, index + actions.size, "ai_line_mod_action") {
                        onAsk(AiQuickQuestion(fillModPrompt(action.promptTemplate, line.modPromptValues()), line.context, line.original))
                    }
                }
                // A widget opens next to the video; the player closes this panel once it shows.
                modWidgets.forEachIndexed { index, widget ->
                    ModChip(
                        stringResource(R.string.mods_widget_chip, widget.label),
                        enabled,
                        index + actions.size + modActions.size,
                        "ai_line_mod_widget",
                    ) { ModOverrides.openWidget.value = widget.modId }
                }
            }
        }
    }
}

private fun AiScreenLine.modPromptValues() =
    ModPromptValues(
        currentLine = original,
        translation = translation.orEmpty(),
        videoTitle = videoTitle,
        spokenLanguage = spokenLanguage,
        targetLanguage = targetLanguage,
    )

/** A question that a mod the learner turned on adds to the line card, marked so it is not taken for the app's own. */
@Composable
private fun ModChip(
    label: String,
    enabled: Boolean,
    index: Int,
    tag: String,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    SuggestionChip(
        onClick = onClick,
        enabled = enabled,
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(
                    stringResource(R.string.mods_chip_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        },
        shape = RoundedCornerShape(16.dp),
        interactionSource = source,
        modifier =
            Modifier
                .aiStaggerIn(index)
                .pressScaled(rememberPressScale(source, enabled))
                .testTag(tag),
    )
}

/**
 * The app themes as chips with their colour (owner ask 2026-12-18): a tap switches the app at once, the way "Colors &
 * theme" does, and the chip shows a tick. Nothing is sent to the assistant.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiThemePicker(onClose: () -> Unit) {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val themeKey by rememberStoredSetting(APP_COLOR_THEME_PREFERENCE) {
        storedAppColorTheme(it.getString(APP_COLOR_THEME_PREFERENCE, null)).key
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("ai_theme_picker"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 12.dp)) {
            AiPickerHeading(stringResource(R.string.ai_theme_title), onClose)
            Text(
                stringResource(R.string.ai_theme_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
            FlowRow(Modifier.padding(top = 10.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppColorThemeOption.entries.forEachIndexed { index, option ->
                    val selected = option.key == themeKey
                    FilterChip(
                        selected = selected,
                        onClick = { if (!selected) saveAppColorTheme(preferences, option.key) },
                        label = { Text(stringResource(option.labelRes)) },
                        leadingIcon = {
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                            } else {
                                AiThemeDot(Color(option.argb))
                            }
                        },
                        modifier = Modifier.aiStaggerIn(index).testTag("ai_theme_option"),
                    )
                }
            }
        }
    }
}

/** The theme's own background colour, with a thin ring so a dark one still shows on a dark card. */
@Composable
private fun AiThemeDot(color: Color) {
    Box(
        Modifier
            .size(FilterChipDefaults.IconSize)
            .background(color, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
    )
}
