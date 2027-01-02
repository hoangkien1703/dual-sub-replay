package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.data.*
import kotlinx.coroutines.flow.conflate

/** Prefer the actual spelling in the split. Some head examples have no full analysis. */
internal fun familyHighlight(
    word: String,
    affix: EnglishAffix,
    parts: List<WordPart>?,
): IntRange? {
    val spelling = parts?.firstOrNull { it.affix == affix }?.text
    val choices = listOfNotNull(spelling) + affix.forms.sortedByDescending { it.length }
    for (form in choices) {
        val start =
            when (affix.kind) {
                WordPartKind.SUFFIX -> word.lastIndexOf(form)
                else -> word.indexOf(form)
            }
        if (start >= 0) return start until start + form.length
    }
    return null
}

@Composable
internal fun DictionaryFamily(
    table: EnglishWordPartsTable?,
    affix: EnglishAffix,
    target: String,
    actions: ExploreActions,
    lookup: (String) -> Unit,
) {
    val language = kanjiStoryLanguage(target, currentInterfaceLocale().language)
    val part = WordPart(affix.kind, affix.forms.first(), affix)
    val words = remember(table, affix) { table?.family(affix).orEmpty() }
    val list = rememberLazyListState()
    val meanings = remember(words, target) { mutableStateMapOf<String, String>() }
    // Translate only bundled words in view. The pipeline returns null when unavailable.
    LaunchedEffect(words, target, actions) {
        if (LanguageAwareTokenizer.isEnglishCode(target)) return@LaunchedEffect
        val requested = mutableSetOf<String>()
        snapshotFlow { list.layoutInfo.visibleItemsInfo.mapNotNull { words.getOrNull(it.index) } }
            .conflate()
            .collect { visible ->
                val batch = visible.filter(requested::add)
                if (batch.isEmpty()) return@collect
                val results = actions.translate("en", target, batch) ?: return@collect
                batch.zip(results).forEach { (word, meaning) ->
                    if (!meaning.isNullOrBlank()) meanings[word] = meaning.trim()
                }
            }
    }
    Text(
        part.label + " — " + part.meaning(language),
        Modifier.padding(vertical = 8.dp),
        style = MaterialTheme.typography.titleMedium,
    )
    LazyColumn(state = list) {
        items(words, key = { it }) { word ->
            val parts = table?.words?.get(word)
            val range = remember(word, affix, parts) { familyHighlight(word, affix, parts) }
            val highlight = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Column(Modifier.fillMaxWidth().clickable { lookup(word) }.padding(vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        buildAnnotatedString {
                            append(word)
                            if (range != null) addStyle(highlight, range.first, range.last + 1)
                        },
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    meanings[word]?.let { translation ->
                        Text(
                            translation,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (parts != null) {
                    Text(
                        parts.joinToString(" + ") { it.label },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
