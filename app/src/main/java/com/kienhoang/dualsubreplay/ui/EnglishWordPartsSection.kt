package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiPendingQuestion
import com.kienhoang.dualsubreplay.assistant.aiWordPartsContext
import com.kienhoang.dualsubreplay.data.EnglishWordParts
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.WordPart
import com.kienhoang.dualsubreplay.data.WordPartKind
import com.kienhoang.dualsubreplay.data.kanjiStoryLanguage
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton

/**
 * The word card's Word parts section for a common English word: "un- + happy + -ness", then each
 * part with what it means (spec docs/specs/2026-12-21-word-parts-on-word-card.md). Offline, from
 * bundled data. While the assistant is on, "Explain roots with AI" asks it about any English word,
 * listed or not. Nothing for other languages, phrases, or in the Play build for now.
 */
@Composable
internal fun EnglishWordPartsSection(
    selection: LearningWordSelection,
    onAskedAi: () -> Unit = {},
    playBuild: Boolean = IS_PLAY_BUILD,
) {
    if (playBuild || selection.isPhrase || !LanguageAwareTokenizer.isEnglishCode(selection.wordLanguage)) return
    // The parts come from bundled data that loads on first use.
    val loaded by EnglishWordParts.revision.collectAsState()
    val parts = remember(selection, loaded) { EnglishWordParts.of(selection.token.text, selection.token.baseForm) }
    val askAi = askAiAboutWordParts(selection, parts.orEmpty(), onAskedAi)
    if (parts == null) {
        // A word the list lacks: the assistant, when it is on, can still explain it.
        askAi?.let { WordPartsAiButton(it) }
        return
    }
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
                parts.forEachIndexed { index, part -> WordPartRow(part, language, Modifier.testTag("word_part_$index")) }
            }
        }
        askAi?.let { WordPartsAiButton(it) }
    }
}

/**
 * Asks the assistant how the selection's word is built, with the parts the card shows ([onAsked]
 * then closes the card); null while the assistant is off, so the button hides.
 */
@Composable
private fun askAiAboutWordParts(
    selection: LearningWordSelection,
    parts: List<WordPart>,
    onAsked: () -> Unit,
): (() -> Unit)? {
    val host = LocalAiAssistant.current ?: return null
    val aiState by host.controller.state.collectAsStateWithLifecycle()
    if (!aiState.settings.enabled) return null
    val word = selection.token.text.trim()
    val question = stringResource(R.string.word_parts_ai_question, word)
    return {
        val segment = selection.segment
        val line = (if (selection.translated) segment?.translatedText else segment?.originalText) ?: word
        val shown = parts.map { part -> listOfNotNull(part.label, part.meaning("en")?.let { "($it)" }).joinToString(" ") }
        host.controller.askFromApp(AiPendingQuestion(question, aiWordPartsContext(word, selection.token.baseForm, line, shown), word))
        onAsked()
    }
}

@Composable
private fun WordPartsAiButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.testTag("word_parts_ask_ai")) {
        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.word_parts_ai_button))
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
private fun wordPartKindLabel(kind: WordPartKind): Int =
    when (kind) {
        WordPartKind.PREFIX -> R.string.word_parts_prefix
        WordPartKind.SUFFIX -> R.string.word_parts_suffix
        WordPartKind.ROOT -> R.string.word_parts_root
        WordPartKind.WORD -> R.string.word_parts_base_word
    }
