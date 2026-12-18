package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Settings → Word colors → the word types whose color is turned off, as [PartOfSpeech] names. */
internal const val WORD_COLOR_HIDDEN_PREFERENCE = "word_color_hidden_types"

/**
 * Settings → Word colors → Match words with AI (spec 2026-12-07-better-word-colors): off by default.
 * While on and the translation line is colored, the AI links each word of the playing line to the
 * words of its translation, one request per line through [LineMeanings].
 */
internal const val AI_WORD_MATCHING_PREFERENCE = "ai_word_matching"

/** The word types the Word colors section lists, in its order; each has its own chip. */
internal val WORD_COLOR_TYPES =
    listOf(
        PartOfSpeech.NOUN,
        PartOfSpeech.VERB,
        PartOfSpeech.ADJECTIVE,
        PartOfSpeech.ADVERB,
        PartOfSpeech.PRONOUN,
        PartOfSpeech.PREPOSITION,
        PartOfSpeech.CONJUNCTION,
        PartOfSpeech.PARTICLE,
        PartOfSpeech.UNALIGNED,
    )

/** The stored hidden word types; unknown names are dropped. */
internal fun storedHiddenWordTypes(raw: String?): Set<PartOfSpeech> =
    raw
        ?.split(',')
        ?.mapNotNull { name -> WORD_COLOR_TYPES.firstOrNull { it.name == name.trim() } }
        ?.toSet()
        .orEmpty()

/** How [hidden] is stored. */
internal fun hiddenWordTypesValue(hidden: Set<PartOfSpeech>): String =
    WORD_COLOR_TYPES.filter { it in hidden }.joinToString(",") { it.name }

internal fun readAiWordMatching(context: Context): Boolean =
    !IS_PLAY_BUILD && context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(AI_WORD_MATCHING_PREFERENCE, false)

/**
 * The word types whose color is off, for every subtitle line. [attach] keeps it in step with the
 * preference, whoever changes it (the section, Reset, a restored backup or the AI assistant).
 */
internal object HiddenWordTypes {
    private val hidden = MutableStateFlow<Set<PartOfSpeech>>(emptySet())
    val types: StateFlow<Set<PartOfSpeech>> = hidden.asStateFlow()

    // Kept here: SharedPreferences holds its listeners weakly.
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun attach(preferences: SharedPreferences) {
        hidden.value = storedHiddenWordTypes(preferences.getString(WORD_COLOR_HIDDEN_PREFERENCE, null))
        if (listener != null) return
        val watch =
            SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
                if (key == WORD_COLOR_HIDDEN_PREFERENCE || key == null) {
                    hidden.value = storedHiddenWordTypes(prefs.getString(WORD_COLOR_HIDDEN_PREFERENCE, null))
                }
            }
        listener = watch
        preferences.registerOnSharedPreferenceChangeListener(watch)
    }
}

/** The word types whose color is off, for a composable that colors subtitle words. */
@Composable
internal fun hiddenWordTypes(): Set<PartOfSpeech> = HiddenWordTypes.types.collectAsState().value

/**
 * Settings → Word colors (owner pick 2026-12-07): the switch, which lines are colored, playing line
 * only, a chip per word type in its own color (tap to turn that color off), and Match words with AI.
 */
@Composable
internal fun WordColorSettings(
    wordLearningEnabled: Boolean,
    onWordLearningChange: (Boolean) -> Unit,
    wordLearningTarget: String,
    onWordLearningTargetChange: (String) -> Unit,
    wordLearningActiveOnly: Boolean,
    onWordLearningActiveOnlyChange: (Boolean) -> Unit,
) {
    SettingsSwitchRow(
        title = stringResource(R.string.settings_word_learning_mode_title),
        description = stringResource(R.string.settings_word_learning_mode_description),
        checked = wordLearningEnabled,
        onCheckedChange = onWordLearningChange,
        testTag = "word_learning_mode_switch",
    )
    if (!wordLearningEnabled) return
    Spacer(Modifier.height(8.dp))
    ColoredLinesChoice(wordLearningTarget, onWordLearningTargetChange)
    SettingsSwitchRow(
        title = stringResource(R.string.settings_active_sentence_only_title),
        description = stringResource(R.string.settings_active_sentence_only_description),
        checked = wordLearningActiveOnly,
        onCheckedChange = onWordLearningActiveOnlyChange,
        testTag = "word_learning_active_only_switch",
    )
    WordTypeChips()
    if (wordLearningTarget != "original") AiWordMatchingSetting()
}

@Composable
private fun ColoredLinesChoice(
    target: String,
    onTargetChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().settingAnchor("colored_lines").testTag("colored_lines")) {
        Text(
            stringResource(R.string.settings_colored_lines_title),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "original" to R.string.settings_colored_lines_original,
                "translation" to R.string.settings_colored_lines_translation,
                "both" to R.string.settings_colored_lines_both,
            ).forEach { (key, label) ->
                FilterChip(
                    selected = target == key,
                    onClick = { onTargetChange(key) },
                    label = { Text(stringResource(label)) },
                )
            }
        }
    }
}

/** One chip per word type, its dot in the word type's color; an off chip turns that color off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordTypeChips() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    val hidden = hiddenWordTypes()
    val onLight = appThemeIsLight()
    Column(Modifier.fillMaxWidth().settingAnchor(WORD_TYPES_ANCHOR).padding(vertical = 6.dp)) {
        Text(
            stringResource(R.string.settings_word_types_title),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WORD_COLOR_TYPES.forEach { type ->
                val shown = type !in hidden
                FilterChip(
                    selected = shown,
                    onClick = {
                        val next = if (shown) hidden + type else hidden - type
                        preferences.edit().putString(WORD_COLOR_HIDDEN_PREFERENCE, hiddenWordTypesValue(next)).apply()
                    },
                    label = { Text(stringResource(partOfSpeechLabel(type))) },
                    leadingIcon = {
                        Box(
                            Modifier
                                .size(10.dp)
                                .background(
                                    if (shown) partOfSpeechColor(type, onLight) else MaterialTheme.colorScheme.outlineVariant,
                                    CircleShape,
                                ),
                        )
                    },
                    modifier = Modifier.testTag("word_type_${type.name.lowercase()}"),
                )
            }
        }
    }
}

internal const val WORD_TYPES_ANCHOR = "word_types"

/** Settings → Word colors → Match words with AI; off by default (uses the AI key). */
@Composable
private fun AiWordMatchingSetting() {
    if (IS_PLAY_BUILD) return
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var enabled by remember { mutableStateOf(readAiWordMatching(context)) }
    DisposableEffect(preferences) {
        // "Reset all settings" and the AI assistant change the key while this section is open.
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == AI_WORD_MATCHING_PREFERENCE || key == null) enabled = readAiWordMatching(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    SettingsSwitchRow(
        title = stringResource(R.string.settings_ai_word_matching_title),
        description = stringResource(R.string.settings_ai_word_matching_description),
        checked = enabled,
        onCheckedChange = {
            enabled = it
            preferences.edit().putBoolean(AI_WORD_MATCHING_PREFERENCE, it).apply()
        },
        testTag = "ai_word_matching_switch",
    )
}
