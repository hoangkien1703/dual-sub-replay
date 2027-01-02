package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.EnglishWordParts
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.WordPart
import com.kienhoang.dualsubreplay.data.WordPartKind
import com.kienhoang.dualsubreplay.data.kanjiStoryLanguage

/**
 * The word card's Word parts section for a common English word: "un- + happy + -ness", then each
 * part with what it means (spec docs/specs/2026-12-21-word-parts-on-word-card.md). Offline, from
 * bundled data; nothing for other languages, phrases, unlisted words, or in the Play build for now.
 */
@Composable
internal fun EnglishWordPartsSection(
    selection: LearningWordSelection,
    playBuild: Boolean = IS_PLAY_BUILD,
    onLookup: ((String) -> Unit)? = null,
) {
    if (playBuild || selection.isPhrase || !LanguageAwareTokenizer.isEnglishCode(selection.wordLanguage)) return
    // The parts come from bundled data that loads on first use.
    val loaded by EnglishWordParts.revision.collectAsState()
    val parts = remember(selection, loaded) { EnglishWordParts.of(selection.token.text, selection.token.baseForm) } ?: return
    // Meanings are written in English and Vietnamese, like the kanji stories.
    val language = kanjiStoryLanguage(selection.meaningLanguage, currentInterfaceLocale().language)
    CollapsibleWordCardSection(
        title = stringResource(R.string.word_parts_title),
        count = parts.size,
        preferenceKey = WORD_CARD_WORD_PARTS_OPEN_PREFERENCE,
        testTag = "word_parts_section",
    ) {
        val colors = MaterialTheme.colorScheme
        Surface(color = colors.surfaceContainerHighest, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    parts.joinToString(" + ") { it.label },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("word_parts_formula"),
                )
                var chosen by remember(parts) {
                    mutableStateOf(parts.firstOrNull { it.kind == WordPartKind.ROOT }?.affix ?: parts.firstNotNullOfOrNull { it.affix })
                }
                parts.forEachIndexed { index, part ->
                    val modifier = Modifier.testTag("word_part_$index")
                    val action =
                        if (onLookup == null) {
                            modifier
                        } else {
                            modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (part.affix == null) onLookup(part.text) else chosen = part.affix
                                }.padding(vertical = 10.dp)
                        }
                    WordPartRow(part, language, action)
                }
                val family = chosen
                if (family != null && onLookup != null) {
                    val related =
                        remember(family, selection) {
                            EnglishWordParts
                                .index()
                                ?.family(family)
                                .orEmpty()
                                .filterNot { it.equals(selection.token.text, true) }
                        }
                    if (related.isNotEmpty()) {
                        Text(stringResource(R.string.dictionary_family, family.forms.first()), style = MaterialTheme.typography.labelLarge)
                        androidx.compose.runtime.key(family) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(related) { word -> AssistChip(onClick = { onLookup(word) }, label = { Text(word) }) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "un-   Prefix · not; the opposite of", or "happy   Base word". */
@Composable
private fun WordPartRow(
    part: WordPart,
    language: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            part.label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = colors.primary,
            modifier = Modifier.widthIn(min = 64.dp),
        )
        Text(
            listOfNotNull(stringResource(wordPartKindLabel(part.kind)), part.meaning(language)).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@StringRes
internal fun wordPartKindLabel(kind: WordPartKind): Int =
    when (kind) {
        WordPartKind.PREFIX -> R.string.word_parts_prefix
        WordPartKind.SUFFIX -> R.string.word_parts_suffix
        WordPartKind.ROOT -> R.string.word_parts_root
        WordPartKind.WORD -> R.string.word_parts_base_word
    }
