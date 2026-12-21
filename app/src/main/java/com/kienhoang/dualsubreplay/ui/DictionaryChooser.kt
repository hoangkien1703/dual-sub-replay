package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.Dictionary
import com.kienhoang.dualsubreplay.data.HIDDEN_DICTIONARIES_PREFERENCE
import com.kienhoang.dualsubreplay.data.HiddenDictionary
import com.kienhoang.dualsubreplay.data.MAX_DICTIONARY_ADDRESS
import com.kienhoang.dualsubreplay.data.MAX_DICTIONARY_NAME
import com.kienhoang.dualsubreplay.data.NewDictionaryProblem
import com.kienhoang.dualsubreplay.data.OWN_DICTIONARIES_PREFERENCE
import com.kienhoang.dualsubreplay.data.dictionariesFor
import com.kienhoang.dualsubreplay.data.dictionaryAddressToSave
import com.kienhoang.dualsubreplay.data.dictionaryLanguage
import com.kienhoang.dualsubreplay.data.dictionaryPage
import com.kienhoang.dualsubreplay.data.dictionarySite
import com.kienhoang.dualsubreplay.data.encodeHiddenDictionaries
import com.kienhoang.dualsubreplay.data.encodeOwnDictionaries
import com.kienhoang.dualsubreplay.data.hasHiddenBuiltIns
import com.kienhoang.dualsubreplay.data.newDictionaryProblem
import com.kienhoang.dualsubreplay.data.parseHiddenDictionaries
import com.kienhoang.dualsubreplay.data.parseOwnDictionaries
import com.kienhoang.dualsubreplay.data.readableDictionaryAddress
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
 * the learner's own for that language (jhonecard, Discussion #81, 2026-12-11 & 2026-12-14). A tap
 * opens the word's page in a browser tab; long-pressing a row reveals its remove button (for both
 * built-in and learner-added dictionaries); Add a dictionary saves one more for this language.
 */
@Composable
internal fun DictionaryChooserDialog(
    lookup: DictionaryLookup,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) { dictionaryPreferences(context) }
    var own by remember { mutableStateOf(parseOwnDictionaries(preferences.getString(OWN_DICTIONARIES_PREFERENCE, null))) }
    var hidden by remember { mutableStateOf(parseHiddenDictionaries(preferences.getString(HIDDEN_DICTIONARIES_PREFERENCE, null))) }
    var removingKey by remember { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val language = dictionaryLanguage(lookup.language)
    val saveOwn = { list: List<Dictionary> ->
        own = list
        preferences.edit().putString(OWN_DICTIONARIES_PREFERENCE, encodeOwnDictionaries(list)).apply()
    }
    val saveHidden = { set: Set<HiddenDictionary> ->
        hidden = set
        preferences.edit().putString(HIDDEN_DICTIONARIES_PREFERENCE, encodeHiddenDictionaries(set)).apply()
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
                dictionariesFor(language, own, hidden).forEach { dictionary ->
                    val rowKey = dictionaryRowKey(dictionary)
                    val canRemove = dictionary.own || language != null
                    DictionaryRow(
                        dictionary = dictionary,
                        showRemove = canRemove && removingKey == rowKey,
                        onOpen = {
                            if (removingKey == rowKey) {
                                removingKey = null
                            } else {
                                removingKey = null
                                openDictionaryPage(context, dictionary, lookup.word, onDismiss)
                            }
                        },
                        onLongPress =
                            if (canRemove) {
                                { removingKey = if (removingKey == rowKey) null else rowKey }
                            } else {
                                null
                            },
                        onRemove = {
                            removingKey = null
                            if (dictionary.own) {
                                saveOwn(own - dictionary)
                            } else if (language != null) {
                                saveHidden(hidden + HiddenDictionary(language, dictionary.name))
                            }
                        },
                    )
                }
                if (language != null) {
                    // Add a dictionary on its own row under the list; Restore built-in waits in the ⋯ menu
                    // (jhonecard, Discussion #81, 2026-12-21).
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { adding = true },
                            modifier = Modifier.weight(1f).testTag("dictionary_add"),
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Text(stringResource(R.string.dictionaries_add), Modifier.weight(1f).padding(start = 8.dp))
                        }
                        if (hasHiddenBuiltIns(language, hidden)) {
                            DictionaryMoreMenu(
                                onRestore = {
                                    removingKey = null
                                    saveHidden(hidden.filterTo(LinkedHashSet()) { it.language != language })
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/** The ⋯ button beside Add a dictionary, holding the rarely used Restore built-in. */
@Composable
private fun DictionaryMoreMenu(onRestore: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("dictionary_more")) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.dictionaries_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.dictionaries_restore)) },
                leadingIcon = { Icon(Icons.Default.SettingsBackupRestore, contentDescription = null, Modifier.size(20.dp)) },
                onClick = {
                    open = false
                    onRestore()
                },
                modifier = Modifier.testTag("dictionary_restore"),
            )
        }
    }
}

private fun dictionaryRowKey(dictionary: Dictionary): String = "${dictionary.own}:${dictionary.name}:${dictionary.address}"

private fun openDictionaryPage(
    context: Context,
    dictionary: Dictionary,
    word: String,
    onDismiss: () -> Unit,
) {
    val page = dictionaryPage(dictionary.address, word)
    if (page == null || !openInBrowser(context, page)) {
        Toast.makeText(context, R.string.dictionaries_cannot_open, Toast.LENGTH_LONG).show()
    } else {
        onDismiss()
    }
}

@Composable
private fun DictionaryRow(
    dictionary: Dictionary,
    showRemove: Boolean,
    onOpen: () -> Unit,
    onLongPress: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val removeLabel = stringResource(R.string.dictionaries_remove, dictionary.name)
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onOpen,
                onLongClick =
                    onLongPress?.let { reveal ->
                        {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            reveal()
                        }
                    },
                onLongClickLabel = removeLabel.takeIf { onLongPress != null },
            ).padding(vertical = 8.dp)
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
        AnimatedVisibility(visible = showRemove) {
            IconButton(onClick = onRemove, modifier = Modifier.testTag("dictionary_remove_${dictionary.name}")) {
                Icon(Icons.Default.Delete, contentDescription = removeLabel, tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/**
 * A name and an address with {word} where the word goes, saved for [language]. A pasted link shows
 * its letters instead of %XX codes, and the word the learner searched there can stand in for {word}
 * (jhonecard, Discussion #81, 2026-12-21).
 */
@Composable
private fun AddDictionaryDialog(
    language: String,
    own: List<Dictionary>,
    onSave: (Dictionary) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var word by rememberSaveable { mutableStateOf("") }
    var problem by remember { mutableStateOf<NewDictionaryProblem?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    val close = { if (name.isBlank() && address.isBlank() && word.isBlank()) onDismiss() else askDiscard = true }
    if (askDiscard) {
        DiscardChangesDialog(onDiscard = onDismiss, onKeepEditing = { askDiscard = false })
    }
    val save = {
        problem = newDictionaryProblem(name, address, language, own, word)
        val saved = dictionaryAddressToSave(address, word)
        if (problem == null && saved != null) onSave(Dictionary(name.trim(), saved, language))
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
                        address = readableDictionaryAddress(it).take(MAX_DICTIONARY_ADDRESS)
                        problem = null
                    },
                    label = { Text(stringResource(R.string.dictionaries_address)) },
                    placeholder = { Text(stringResource(R.string.dictionaries_address_example)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().testTag("dictionary_address"),
                )
                OutlinedTextField(
                    value = word,
                    onValueChange = {
                        word = it.take(MAX_DICTIONARY_NAME)
                        problem = null
                    },
                    label = { Text(stringResource(R.string.dictionaries_word)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().testTag("dictionary_word"),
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
        NewDictionaryProblem.WORD_NOT_FOUND -> R.string.dictionaries_problem_word_not_found
        NewDictionaryProblem.NO_ROOM -> R.string.dictionaries_problem_room
    }
