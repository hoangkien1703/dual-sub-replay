package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD

/**
 * Settings → Word learning → Other meanings in the tap bar (owner, 2026-12-28: off by default, so the
 * bar stays short). While it is off, Google is not asked. The Play build has no Google translation.
 */
internal const val OTHER_MEANINGS_PREFERENCE = "other_meanings"

internal fun readOtherMeanings(context: Context): Boolean =
    !IS_PLAY_BUILD && context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(OTHER_MEANINGS_PREFERENCE, false)

/** Settings → Word learning → Other meanings in the tap bar, after Pronunciation in the tap bar. */
@Composable
internal fun OtherMeaningsSetting() {
    if (IS_PLAY_BUILD) return
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var enabled by remember { mutableStateOf(readOtherMeanings(context)) }
    DisposableEffect(preferences) {
        // "Reset all settings" and the AI assistant change the key while this section is open.
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == OTHER_MEANINGS_PREFERENCE || key == null) enabled = readOtherMeanings(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    SettingsSwitchRow(
        title = stringResource(R.string.settings_other_meanings_title),
        description = stringResource(R.string.settings_other_meanings_description),
        checked = enabled,
        onCheckedChange = {
            enabled = it
            preferences.edit().putBoolean(OTHER_MEANINGS_PREFERENCE, it).apply()
        },
        testTag = "other_meanings_switch",
    )
}

/** More than this many other meanings is a list to read, not a glance. */
internal const val MAX_OTHER_MEANINGS = 3

/** [found] without the word itself and the meanings already [shown], at most [MAX_OTHER_MEANINGS]. */
internal fun otherMeaningsBeside(
    found: List<String>,
    word: String,
    shown: List<String>,
): List<String> {
    val known = (shown + word).map(::comparableMeaning).toSet()
    return found
        .filter { comparableMeaning(it) !in known }
        .distinctBy(::comparableMeaning)
        .take(MAX_OTHER_MEANINGS)
}

private fun comparableMeaning(text: String): String = text.lowercase().trim { !it.isLetterOrDigit() }

/**
 * "Also: …" under the popup's meaning (lion737, #81, 2026-12-28). It calls [ask] only once the main
 * [meaning] is on screen, so that one never waits for the extra request. Its space is kept meanwhile, so
 * the popup's buttons don't move under the finger when the answer comes. Null [ask] shows nothing.
 */
@Composable
internal fun OtherMeaningsLine(
    word: String,
    meaning: QuickMeaning,
    ask: (suspend () -> List<String>)?,
) {
    val main = meaning.dictionary?.takeUnless { meaning.failed }
    if (main == null || ask == null) return
    var found by remember(word) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(word) { found = ask() }
    val others = found?.let { otherMeaningsBeside(it, word, listOfNotNull(main, meaning.inContext)) }
    if (others?.isEmpty() == true) return
    Text(
        others?.let { stringResource(R.string.practice_other_meanings, it.joinToString(", ")) }.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .then(NeverWidens)
                .padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
                .testTag("phrase_other_meanings"),
    )
}

/** Asks for no width of its own, so a long line wraps inside the popup instead of widening it. */
private object NeverWidens : LayoutModifier {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ) = measurable.measure(constraints).run { layout(width, height) { placeRelative(0, 0) } }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurable: IntrinsicMeasurable,
        height: Int,
    ): Int = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurable: IntrinsicMeasurable,
        height: Int,
    ): Int = 0
}
