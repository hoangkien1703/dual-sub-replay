package com.kienhoang.dualsubreplay.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.mods.InstalledMod
import com.kienhoang.dualsubreplay.mods.ModArchiveImporter
import com.kienhoang.dualsubreplay.mods.ModCapability
import com.kienhoang.dualsubreplay.mods.ModChanges
import com.kienhoang.dualsubreplay.mods.ModImportResult
import com.kienhoang.dualsubreplay.mods.ModLook
import com.kienhoang.dualsubreplay.mods.ModPermission
import com.kienhoang.dualsubreplay.mods.ModProblem
import com.kienhoang.dualsubreplay.mods.NoModWidgetPlayer
import com.kienhoang.dualsubreplay.mods.modLookFor
import com.kienhoang.dualsubreplay.mods.modStore
import com.kienhoang.dualsubreplay.mods.publishModLook
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import com.kienhoang.dualsubreplay.ui.theme.pressScaled
import com.kienhoang.dualsubreplay.ui.theme.rememberPressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** This build has Explore's Mods (beta); the Play build's stub says false. */
internal const val EXPLORE_MODS_BUILT = true

/**
 * Keeps the app's look and AI chips in step with the enabled mods and the chosen Mods level, from app start. A mod
 * that fails to read is shown off on the Mods page and never stops the app.
 */
@Composable
internal fun ExploreModsRuntime() {
    val context = LocalContext.current
    val tier by rememberModTier()
    val changes by ModChanges.count.collectAsState()
    LaunchedEffect(tier, changes) {
        val look =
            withContext(Dispatchers.IO) {
                runCatching { modLookFor(modStore(context).installed(), tier) }.getOrDefault(ModLook())
            }
        publishModLook(look)
    }
}

/** Settings → Explore → Mods: what mods may do, and a way to the Mods page once they may do anything. */
@Composable
internal fun ExploreModsSettingsSection() {
    var open by remember { mutableStateOf(false) }
    val tier by rememberModTier()
    Column(Modifier.fillMaxWidth()) {
        ModTierChoice()
        if (tier != ModTier.OFF) {
            Button(onClick = { open = true }, modifier = Modifier.padding(top = 8.dp).testTag("mods_open")) {
                Text(stringResource(R.string.mods_open))
            }
        }
    }
    if (open) ExploreModsPage(onDismiss = { open = false })
}

/** The Mods card on the Explore page, under its two cards. */
@Composable
internal fun ExploreModsCard() {
    var open by remember { mutableStateOf(false) }
    val press = remember { MutableInteractionSource() }
    Card(
        onClick = { open = true },
        interactionSource = press,
        modifier = Modifier.fillMaxWidth().pressScaled(rememberPressScale(press)).testTag("explore_mods"),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Extension, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(stringResource(R.string.mods_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.mods_card_body), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    if (open) ExploreModsPage(onDismiss = { open = false })
}

/** The levels as a radio list; Page scripts asks first, because those mods can change websites. */
@Composable
private fun ModTierChoice() {
    val context = LocalContext.current
    val prefs = remember(context) { studyPreferences(context) }
    val tier by rememberModTier()
    var askScripts by remember { mutableStateOf(false) }
    val save: (ModTier) -> Unit = { prefs.edit().putString(MODS_TIER_PREFERENCE, it.key).apply() }
    Column(Modifier.fillMaxWidth().settingAnchor("mods_tier").selectableGroup()) {
        Text(stringResource(R.string.mods_tier_title), style = MaterialTheme.typography.titleSmall)
        ModTier.entries.forEach { option ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = option == tier,
                        role = Role.RadioButton,
                        onClick = { if (option == ModTier.SCRIPTS && tier != ModTier.SCRIPTS) askScripts = true else save(option) },
                    ).padding(vertical = 6.dp)
                    .testTag("mods_tier_${option.key}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = option == tier, onClick = null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(stringResource(option.labelRes))
                    Text(
                        stringResource(option.bodyRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (askScripts) {
        AlertDialog(
            onDismissRequest = { askScripts = false },
            title = { Text(stringResource(R.string.mods_scripts_warning_title)) },
            text = { Text(stringResource(R.string.mods_scripts_warning_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askScripts = false
                        save(ModTier.SCRIPTS)
                    },
                    modifier = Modifier.testTag("mods_scripts_turn_on"),
                ) { Text(stringResource(R.string.mods_scripts_turn_on)) }
            },
            dismissButton = {
                TextButton(onClick = { askScripts = false }, modifier = Modifier.testTag("mods_scripts_cancel")) {
                    Text(stringResource(R.string.ai_action_cancel))
                }
            },
        )
    }
}

/** Explore → Mods: the level, adding a mod file, each installed mod with its switch, and the two resets. */
@Composable
internal fun ExploreModsPage(onDismiss: () -> Unit) {
    FullScreenPage(onDismiss) { close ->
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.mods_title), style = MaterialTheme.typography.headlineSmall)
                    ExploreBetaLabel(Modifier.padding(start = 8.dp).weight(1f))
                    CloseIconButton(close)
                }
                ModsPageBody()
            }
        }
    }
}

@Composable
private fun ModsPageBody() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tier by rememberModTier()
    val changes by ModChanges.count.collectAsState()
    var mods by remember { mutableStateOf<List<InstalledMod>>(emptyList()) }
    var result by remember { mutableStateOf<ModImportResult?>(null) }
    var removing by remember { mutableStateOf<InstalledMod?>(null) }
    var opened by remember { mutableStateOf<InstalledMod?>(null) }
    LaunchedEffect(
        changes,
    ) { mods = withContext(Dispatchers.IO) { runCatching { modStore(context).installed() }.getOrDefault(emptyList()) } }
    val change: (suspend () -> Unit) -> Unit = { work ->
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { work() } }
            ModChanges.changed()
        }
    }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    result =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                context.contentResolver.openInputStream(uri)?.use { ModArchiveImporter(modStore(context)).import(it, tier) }
                            }.getOrNull() ?: ModImportResult.Refused(ModProblem.FAILED)
                        }
                    ModChanges.changed()
                }
            }
        }
    LazyColumn(
        Modifier.fillMaxSize().testTag("mods_page"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ModTierChoice() }
        if (tier == ModTier.OFF) {
            item { Text(stringResource(R.string.mods_off_note), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            item {
                Column {
                    Button(onClick = { pick.launch(arrayOf("*/*")) }, modifier = Modifier.testTag("mods_import")) {
                        Text(stringResource(R.string.mods_import))
                    }
                    result?.let { ImportMessage(it) }
                }
            }
            if (mods.isEmpty()) {
                item { Text(stringResource(R.string.mods_none), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        items(mods, key = { it.manifest.id }) { mod ->
            ModRow(
                mod = mod,
                tier = tier,
                onEnabled = { on -> change { modStore(context).setEnabled(mod.manifest.id, on) } },
                onRemove = { removing = mod },
                onOpen = { opened = mod }.takeIf { mod.runsWidget(tier) },
            )
        }
        if (mods.isNotEmpty()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { change { modStore(context).turnOffThemes() } },
                        modifier = Modifier.testTag("mods_reset_look"),
                    ) {
                        Text(stringResource(R.string.mods_reset_look))
                    }
                    TextButton(onClick = { change { modStore(context).turnOffAll() } }, modifier = Modifier.testTag("mods_turn_off_all")) {
                        Text(stringResource(R.string.mods_turn_off_all))
                    }
                }
            }
        }
    }
    // From the Mods page a widget has no video next to it, so its subtitle and playback answers are empty.
    opened?.let { mod ->
        ModWidgetSheet(mod.manifest, File(modStore(context).dir, mod.manifest.id), NoModWidgetPlayer) { opened = null }
    }
    removing?.let { mod ->
        RemoveModDialog(mod, onDismiss = { removing = null }) {
            removing = null
            change { modStore(context).remove(mod.manifest.id) }
        }
    }
}

@Composable
private fun RemoveModDialog(
    mod: InstalledMod,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mods_remove_ask, mod.manifest.name)) },
        confirmButton = {
            TextButton(onClick = onRemove, modifier = Modifier.testTag("mods_remove_yes")) {
                Text(stringResource(R.string.my_transcript_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ai_action_cancel)) }
        },
    )
}

@Composable
private fun ImportMessage(result: ModImportResult) {
    val text =
        when (result) {
            is ModImportResult.Installed ->
                stringResource(if (result.replaced) R.string.mods_updated else R.string.mods_installed, result.mod.manifest.name)
            is ModImportResult.Refused ->
                result.neededTier?.let { stringResource(R.string.mods_problem_needs_tier, stringResource(it.labelRes)) }
                    ?: stringResource(result.problem.messageRes)
        }
    val color = if (result is ModImportResult.Refused) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Text(text, Modifier.padding(top = 8.dp).testTag("mods_import_message"), color = color)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModRow(
    mod: InstalledMod,
    tier: ModTier,
    onEnabled: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onOpen: (() -> Unit)?,
) {
    val manifest = mod.manifest
    Card(Modifier.fillMaxWidth().testTag("mods_row_${manifest.id}")) {
        Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(manifest.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                val switchLabel = stringResource(R.string.mods_use, manifest.name)
                Switch(
                    checked = mod.enabled,
                    onCheckedChange = onEnabled,
                    enabled = mod.problem == null,
                    modifier = Modifier.semantics { contentDescription = switchLabel }.testTag("mods_switch_${manifest.id}"),
                )
            }
            val by =
                if (manifest.author.isBlank()) {
                    stringResource(R.string.mods_version, manifest.version)
                } else {
                    stringResource(R.string.mods_version_by, manifest.version, manifest.author)
                }
            Text(by, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (manifest.description.isNotBlank()) {
                Text(
                    manifest.description,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                manifest.capabilities.sortedBy { it.ordinal }.forEach { capability ->
                    capabilityLabel(capability)?.let {
                        Text(stringResource(it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                manifest.permissions.sortedBy { it.ordinal }.forEach { permission ->
                    Text(
                        stringResource(permissionLabel(permission)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val note =
                when {
                    mod.problem != null -> stringResource(mod.problem.messageRes)
                    !tier.allows(manifest.tier) -> stringResource(R.string.mods_paused, stringResource(manifest.tier.labelRes))
                    else -> null
                }
            note?.let {
                Text(
                    it,
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row {
                onOpen?.let {
                    TextButton(onClick = it, modifier = Modifier.testTag("mods_open_${manifest.id}")) {
                        Text(stringResource(R.string.mods_widget_open))
                    }
                }
                TextButton(onClick = onRemove, modifier = Modifier.testTag("mods_remove_${manifest.id}")) {
                    Text(stringResource(R.string.my_transcript_remove))
                }
            }
        }
    }
}

/** The short label for what a mod holds, as the Mods page lists it. */
private fun capabilityLabel(capability: ModCapability): Int? =
    when (capability) {
        ModCapability.THEME -> R.string.mods_badge_theme
        ModCapability.ACTIONS -> R.string.mods_badge_actions
        ModCapability.WIDGET -> R.string.mods_badge_widget
        else -> null
    }

/** What a mod's widget may do, as the Mods page lists it next to what the mod holds. */
private fun permissionLabel(permission: ModPermission): Int =
    when (permission) {
        ModPermission.READ_SUBTITLES -> R.string.mods_permission_read_subtitles
        ModPermission.CONTROL_PLAYBACK -> R.string.mods_permission_control_playback
        ModPermission.ASK_AI -> R.string.mods_permission_ask_ai
    }

/** The mod's widget can open now: the mod is on, read cleanly and fits the chosen level. */
private fun InstalledMod.runsWidget(tier: ModTier): Boolean =
    enabled && problem == null && manifest.widgetEntry != null && tier.allows(manifest.tier)
