package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.knownWordKey
import kotlinx.coroutines.delay

/**
 * How long a word must stay picked in the tap bar before it counts as looked up: tapping more words
 * grows the selection a word at a time, and a passing word is not a look at its meaning.
 */
internal const val LOOK_UP_COUNT_DELAY_MS = 500L

/** A tap bar's word that Mark looked-up words can count: [key] of a line in [languageCode]. */
internal data class LookUp(
    val key: String,
    val languageCode: String?,
)

/** The bar's word to count: a single word of the original line, never a phrase, the translation or the third line. */
internal fun lookUpOf(
    tokens: List<AnalyzedToken>,
    words: IntRange,
    translated: Boolean,
    lineLanguage: String?,
    languageCode: String?,
): LookUp? =
    if (words.first != words.last || translated || lineLanguage != null) {
        null
    } else {
        tokens.getOrNull(words.first)?.let(::knownWordKey)?.let { LookUp(it, languageCode) }
    }

/**
 * Word learning → Mark looked-up words (Discussion #81, lion737, owner pick 2026-12-10): the tap bar
 * counts each look at a word's meaning and shows the count beside its close button, as 👁 3.
 * Shows nothing while the setting is off or the line is in another language.
 */
@Composable
internal fun LookedUpCount(lookUp: LookUp?) {
    val tools = LocalStudyTools.current ?: return
    if (lookUp == null || !tools.marksLookedUpWords(lookUp.languageCode)) return
    LaunchedEffect(lookUp) {
        delay(LOOK_UP_COUNT_DELAY_MS)
        tools.countLookup(lookUp.languageCode, lookUp.key)
    }
    val count = tools.lookedUp[lookUp.key] ?: return
    val label = pluralStringResource(R.plurals.study_looked_up_count, count, count)
    val color = MaterialTheme.colorScheme.tertiary
    Row(
        modifier =
            Modifier
                .padding(horizontal = 4.dp)
                .semantics(mergeDescendants = true) { contentDescription = label }
                .testTag("phrase_looked_up_count"),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Visibility, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(count.toString(), style = MaterialTheme.typography.labelLarge, color = color)
    }
}
