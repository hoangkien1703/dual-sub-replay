package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.*
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun dictionarySelection(
    word: String,
    target: String,
): LearningWordSelection {
    val token =
        LanguageAwareTokenizer.tokenize(word, "en").singleOrNull()?.takeIf { it.text == word }
            ?: AnalyzedToken(word, 0, word.length, PartOfSpeech.OTHER)
    return LearningWordSelection(token, "en", target, null, null, false)
}

@Composable
internal fun ExploreDictionary(
    initialTarget: String,
    select: (LearningWordSelection) -> Unit,
    close: () -> Unit,
) {
    var target by remember { mutableStateOf(initialTarget) }
    var family by remember { mutableStateOf<EnglishAffix?>(null) }
    var query by remember { mutableStateOf("") }
    var picker by remember { mutableStateOf(false) }
    val back = { if (family != null) family = null else close() }
    Dialog(onDismissRequest = back) {
        val focus = LocalFocusManager.current
        val lookup: (String) -> Unit = {
            focus.clearFocus()
            select(dictionarySelection(it, target))
        }
        Surface(shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.heightIn(max = 600.dp)) {
            Column(Modifier.padding(16.dp)) {
                val part = family
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.explore_dictionary), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { picker = true }) { Text(languageDisplayName(target, currentInterfaceLocale())) }
                    if (part == null) {
                        CloseIconButton(close)
                    } else {
                        IconButton(onClick = back) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.player_back))
                        }
                    }
                }
                val revision by EnglishWordParts.revision.collectAsState()
                val table = remember(revision) { EnglishWordParts.index() }
                if (part == null) {
                    val word = query.trim()
                    val valid = word.any { it.isLetter() } && word.none { it.isWhitespace() }
                    OutlinedTextField(
                        query,
                        { query = it.take(80) },
                        Modifier.fillMaxWidth().testTag("dictionary_query"),
                        label = { Text(stringResource(R.string.dictionary_query)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (valid) lookup(word) }),
                        trailingIcon = {
                            IconButton(onClick = { lookup(word) }, enabled = valid, modifier = Modifier.testTag("dictionary_search")) {
                                Icon(Icons.Default.Search, stringResource(R.string.ai_action_search_button))
                            }
                        },
                    )
                    DictionaryParts(table, word, target) {
                        focus.clearFocus()
                        family = it
                    }
                } else {
                    Text(stringResource(R.string.dictionary_family, part.forms.first()), style = MaterialTheme.typography.titleMedium)
                    val words = remember(table, part) { table?.family(part).orEmpty() }
                    LazyColumn {
                        items(words) { word ->
                            Column(Modifier.fillMaxWidth().clickable { lookup(word) }.padding(vertical = 12.dp)) {
                                Text(word, color = MaterialTheme.colorScheme.primary)
                                table?.words?.get(word)?.let { parts ->
                                    Text(parts.joinToString(" + ") { it.label }, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (picker) {
            var search by remember { mutableStateOf("") }
            val locale = currentInterfaceLocale()
            LanguagePickerDialog(
                stringResource(R.string.settings_translate_to),
                TranslationLanguages.choices().map { LanguageChoice(it.code, languageDisplayName(it.code, locale)) },
                target,
                search,
                { search = it },
                {
                    target = it.code
                    picker = false
                },
                { picker = false },
                "dictionary_language",
            )
        }
    }
}

@Composable
private fun DictionaryParts(
    table: EnglishWordPartsTable?,
    word: String,
    target: String,
    choose: (EnglishAffix) -> Unit,
) {
    val language = kanjiStoryLanguage(target, currentInterfaceLocale().language)
    val groups =
        remember(table, word) {
            table
                ?.affixes
                ?.values
                .orEmpty()
                .filter { entry ->
                    entry.forms.any { it.contains(word.trim('-'), ignoreCase = true) } ||
                        table?.words?.get(word.lowercase())?.any { it.affix == entry } == true
                }.sortedBy { it.forms.first() }
                .groupBy { it.kind }
        }
    LazyColumn {
        for (kind in listOf(WordPartKind.ROOT, WordPartKind.PREFIX, WordPartKind.SUFFIX)) {
            val entries = groups[kind] ?: continue
            item {
                Text(
                    stringResource(wordPartKindLabel(kind)),
                    Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            items(entries) { entry ->
                val part = WordPart(kind, entry.forms.first(), entry)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .testTag("dictionary_part_${entry.id}")
                        .clickable { choose(entry) }
                        .padding(vertical = 10.dp),
                ) {
                    Text(part.label + " · " + part.meaning(language), color = MaterialTheme.colorScheme.primary)
                    Text(entry.example, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

internal fun savedEnglishExamples(
    word: String,
    saved: List<SavedWord>,
): List<String> {
    val match = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(word) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    return saved
        .asSequence()
        .flatMap { card ->
            val original = if (card.translated) card.meaningLanguage else card.wordLanguage
            val translation = if (card.translated) card.wordLanguage else card.meaningLanguage
            listOfNotNull(
                card.sentence.takeIf { LanguageAwareTokenizer.isEnglishCode(original) },
                card.translatedSentence?.takeIf { LanguageAwareTokenizer.isEnglishCode(translation) },
                card.thirdSentence?.takeIf { LanguageAwareTokenizer.isEnglishCode(card.thirdLanguage) },
            )
        }.filter { match.containsMatchIn(it) }
        .distinct()
        .take(3)
        .toList()
}

@Composable
internal fun DictionaryExamples(
    selection: LearningWordSelection,
    saved: List<SavedWord>,
    speak: (AnalyzedToken) -> Unit,
) {
    if (IS_PLAY_BUILD || selection.isPhrase || !LanguageAwareTokenizer.isEnglishCode(selection.wordLanguage)) return
    val examples by produceState(emptyList<String>(), selection, saved) {
        value = withContext(Dispatchers.Default) { savedEnglishExamples(selection.token.text, saved) }
    }
    if (examples.isNotEmpty()) {
        Text(stringResource(R.string.dictionary_sentences), style = MaterialTheme.typography.titleSmall)
        examples.forEachIndexed { index, line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(line, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                SpeakerButton(stringResource(R.string.practice_play_line), "dictionary_example_$index") {
                    speak(AnalyzedToken(line, 0, line.length, PartOfSpeech.OTHER))
                }
            }
        }
    }
}
