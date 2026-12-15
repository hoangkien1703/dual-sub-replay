package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.Dictionary
import com.kienhoang.dualsubreplay.data.MAX_DICTIONARY_ADDRESS
import com.kienhoang.dualsubreplay.data.MAX_DICTIONARY_NAME
import com.kienhoang.dualsubreplay.data.NewDictionaryProblem
import com.kienhoang.dualsubreplay.data.OWN_DICTIONARIES_PREFERENCE
import com.kienhoang.dualsubreplay.data.dictionariesFor
import com.kienhoang.dualsubreplay.data.dictionaryLanguage
import com.kienhoang.dualsubreplay.data.dictionaryPage
import com.kienhoang.dualsubreplay.data.dictionarySite
import com.kienhoang.dualsubreplay.data.encodeOwnDictionaries
import com.kienhoang.dualsubreplay.data.newDictionaryProblem
import com.kienhoang.dualsubreplay.data.parseOwnDictionaries
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton

/** A word to look up from the tap bar, in the language of its line. */
internal data class DictionaryLookup(
    val word: String,
    val language: String?,
)

private fun dictionaryPreferences(context: Context): SharedPreferences = context.getSharedPreferences("dual_sub_preferences", 0)

/**
 * The tap bar's Dictionaries list for [lookup]: the language's built-in dictionaries, Wiktionary and
 * the learner's own for that language (jhonecard, Discussion #81, 2026-12-11). A tap opens the word's
 * page in a browser tab; Add a dictionary saves one more for this language.
 */
@Composable
internal fun DictionaryChooserDialog(
    lookup: DictionaryLookup,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) { dictionaryPreferences(context) }
    var own by remember { mutableStateOf(parseOwnDictionaries(preferences.getString(OWN_DICTIONARIES_PREFERENCE, null))) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val language = dictionaryLanguage(lookup.language)
    val saveOwn = { list: List<Dictionary> ->
        own = list
        preferences.edit().putString(OWN_DICTIONARIES_PREFERENCE, encodeOwnDictionaries(list)).apply()
    }
    if (adding && language != null) {
        AddDictionaryDialog(
            language = language,
            own = own,
            onSave = { added ->
                saveOwn(own + added)
                adding = false
            },
            onDismiss = { adding = false },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("dictionary_chooser"),
        title = { DialogTitle(stringResource(R.string.dictionaries_title, lookup.word), onDismiss) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                dictionariesFor(language, own).forEach { dictionary ->
                    DictionaryRow(
                        dictionary = dictionary,
                        onOpen = {
                            val page = dictionaryPage(dictionary.address, lookup.word)
                            if (page == null || !openInBrowser(context, page)) {
                                Toast.makeText(context, R.string.dictionaries_cannot_open, Toast.LENGTH_LONG).show()
                            } else {
                                onDismiss()
                            }
                        },
                        onRemove = if (dictionary.own) ({ saveOwn(own - dictionary) }) else null,
                    )
                }
                if (language != null) {
                    TextButton(onClick = { adding = true }, modifier = Modifier.testTag("dictionary_add")) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text(stringResource(R.string.dictionaries_add), Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun DictionaryRow(
    dictionary: Dictionary,
    onOpen: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp)
            .testTag("dictionary_${dictionary.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(dictionary.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                dictionarySite(dictionary.address),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        onRemove?.let { remove ->
            IconButton(onClick = remove, modifier = Modifier.testTag("dictionary_remove_${dictionary.name}")) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.dictionaries_remove, dictionary.name))
            }
        }
    }
}

/** A name and an address with {word} where the word goes, saved for [language]. */
@Composable
private fun AddDictionaryDialog(
    language: String,
    own: List<Dictionary>,
    onSave: (Dictionary) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<NewDictionaryProblem?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    val close = { if (name.isBlank() && address.isBlank()) onDismiss() else askDiscard = true }
    if (askDiscard) {
        DiscardChangesDialog(onDiscard = onDismiss, onKeepEditing = { askDiscard = false })
    }
    val save = {
        problem = newDictionaryProblem(name, address, language, own)
        if (problem == null) onSave(Dictionary(name.trim(), address.trim(), language))
    }
    AlertDialog(
        onDismissRequest = close,
        modifier = Modifier.testTag("dictionary_add_dialog"),
        title = {
            DialogTitle(stringResource(R.string.dictionaries_add_title, languageDisplayName(language, currentInterfaceLocale())), close)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(MAX_DICTIONARY_NAME)
                        problem = null
                    },
                    label = { Text(stringResource(R.string.dictionaries_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().testTag("dictionary_name"),
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it.take(MAX_DICTIONARY_ADDRESS)
                        problem = null
                    },
                    label = { Text(stringResource(R.string.dictionaries_address)) },
                    placeholder = { Text(stringResource(R.string.dictionaries_address_example)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().testTag("dictionary_address"),
                )
                problem?.let {
                    Text(
                        stringResource(it.message()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("dictionary_problem"),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = save, modifier = Modifier.testTag("dictionary_save")) { Text(stringResource(R.string.dictionaries_save)) }
        },
    )
}

private fun NewDictionaryProblem.message(): Int =
    when (this) {
        NewDictionaryProblem.NO_NAME -> R.string.dictionaries_problem_name
        NewDictionaryProblem.NOT_AN_ADDRESS -> R.string.dictionaries_problem_address
        NewDictionaryProblem.NO_WORD_PLACE -> R.string.dictionaries_problem_word
        NewDictionaryProblem.NO_ROOM -> R.string.dictionaries_problem_room
    }
