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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.PROJECT_SITE_URL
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
import java.util.Locale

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

/** The website's guide for people who use mods, in the app's language; it also has mods to download. */
internal fun modsGuideUrl(locale: Locale): String {
    val language = appLanguageOptionFor(locale.toLanguageTag())?.tag
    return PROJECT_SITE_URL + "mods/" + language?.let { "?lang=${it.lowercase(Locale.ROOT)}" }.orEmpty()
}

@Composable
private fun ModsGuideButton() {
    val uriHandler = LocalUriHandler.current
    val url = modsGuideUrl(currentInterfaceLocale())
    TextButton(onClick = { runCatching { uriHandler.openUri(url) } }, modifier = Modifier.testTag("mods_guide")) {
        Text(stringResource(R.string.mods_guide))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModsPageBody() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tier by rememberModTier()
    val changes by ModChanges.count.collectAsState()
    var mods by remember { mutableStateOf<List<InstalledMod>>(emptyList()) }
    var result by remember { mutableStateOf<ModImportResult?>(null) }
    val overlay = remember { ModsPageOverlay() }
    LaunchedEffect(
        changes,
    ) { mods = withContext(Dispatchers.IO) { runCatching { modStore(context).installed() }.getOrDefault(emptyList()) } }
    // A page-script mod that was just added asks right away which of its sites it may run on.
    LaunchedEffect(result) { overlay.sites = (result as? ModImportResult.Installed)?.mod?.takeIf { it.manifest.hosts.isNotEmpty() } }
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
            item {
                Column {
                    Text(stringResource(R.string.mods_off_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ModsGuideButton()
                }
            }
        } else {
            item {
                Column {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { pick.launch(arrayOf("*/*")) }, modifier = Modifier.testTag("mods_import")) {
                            Text(stringResource(R.string.mods_import))
                        }
                        ModsGuideButton()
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
                actions =
                    ModRowActions(
                        onEnabled = { on -> change { modStore(context).setEnabled(mod.manifest.id, on) } },
                        onRemove = { overlay.removing = mod },
                        onOpenWidget = { overlay.widget = mod }.takeIf { mod.runsWidget(tier) },
                        onOpenSite = { overlay.browser = mod }.takeIf { mod.runsOnSites(tier) },
                        onChooseSites = { overlay.sites = mod }.takeIf { mod.manifest.hosts.isNotEmpty() && mod.problem == null },
                    ),
            )
        }
        if (mods.any { it.manifest.hosts.isNotEmpty() }) {
            item { ModBrowserSignOut() }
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
    ModsPageOverlays(overlay, change)
}

/** The one sheet, browser or dialog the Mods page shows over its list, if any. */
private class ModsPageOverlay {
    var widget by mutableStateOf<InstalledMod?>(null)
    var browser by mutableStateOf<InstalledMod?>(null)
    var sites by mutableStateOf<InstalledMod?>(null)
    var removing by mutableStateOf<InstalledMod?>(null)
}

@Composable
private fun ModsPageOverlays(
    overlay: ModsPageOverlay,
    change: (suspend () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val folder: (InstalledMod) -> File = { File(modStore(context).dir, it.manifest.id) }
    // From the Mods page a widget has no video next to it, so its subtitle and playback answers are empty.
    overlay.widget?.let { mod -> ModWidgetSheet(mod.manifest, folder(mod), NoModWidgetPlayer) { overlay.widget = null } }
    overlay.browser?.let { mod -> ModPageBrowser(mod, folder(mod)) { overlay.browser = null } }
    overlay.sites?.let { mod ->
        ModSitesDialog(mod, onDismiss = { overlay.sites = null }) { hosts ->
            overlay.sites = null
            change { modStore(context).setAllowedHosts(mod.manifest.id, hosts) }
        }
    }
    overlay.removing?.let { mod ->
        RemoveModDialog(mod, onDismiss = { overlay.removing = null }) {
            overlay.removing = null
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
    actions: ModRowActions,
) {
    val manifest = mod.manifest
    Card(Modifier.fillMaxWidth().testTag("mods_row_${manifest.id}")) {
        Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(manifest.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                val switchLabel = stringResource(R.string.mods_use, manifest.name)
                Switch(
                    checked = mod.enabled,
                    onCheckedChange = actions.onEnabled,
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
                    Text(
                        stringResource(capabilityLabel(capability)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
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
            if (manifest.hosts.isNotEmpty()) ModSitesLine(mod)
            ModRowButtons(mod, actions)
        }
    }
}

/** What the learner can do with one mod on the Mods page; a null action has no button. */
private data class ModRowActions(
    val onEnabled: (Boolean) -> Unit,
    val onRemove: () -> Unit,
    val onOpenWidget: (() -> Unit)?,
    val onOpenSite: (() -> Unit)?,
    val onChooseSites: (() -> Unit)?,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModRowButtons(
    mod: InstalledMod,
    actions: ModRowActions,
) {
    val id = mod.manifest.id
    FlowRow {
        actions.onOpenWidget?.let {
            TextButton(onClick = it, modifier = Modifier.testTag("mods_open_$id")) { Text(stringResource(R.string.mods_widget_open)) }
        }
        actions.onOpenSite?.let {
            TextButton(onClick = it, modifier = Modifier.testTag("mods_open_site_$id")) {
                Text(stringResource(R.string.mods_site_open, mod.allowedHosts.sorted().first()))
            }
        }
        actions.onChooseSites?.let {
            TextButton(onClick = it, modifier = Modifier.testTag("mods_sites_$id")) { Text(stringResource(R.string.mods_sites_button)) }
        }
        TextButton(onClick = actions.onRemove, modifier = Modifier.testTag("mods_remove_$id")) {
            Text(stringResource(R.string.my_transcript_remove))
        }
    }
}

/** The sites a page-script mod names and which of them the learner allowed. */
@Composable
private fun ModSitesLine(mod: InstalledMod) {
    val allowed = mod.manifest.hosts.filter { it in mod.allowedHosts }
    Text(
        if (allowed.isEmpty()) {
            stringResource(R.string.mods_sites_none)
        } else {
            stringResource(R.string.mods_sites_allowed, allowed.joinToString(", "))
        },
        Modifier.padding(top = 6.dp).testTag("mods_sites_line_${mod.manifest.id}"),
        style = MaterialTheme.typography.bodySmall,
        color = if (allowed.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    )
}

/**
 * Which sites a page-script mod may run on, one checkbox each and none ticked at first: the warning and the site
 * names come before any script runs anywhere (owner request 2026-12-21).
 */
@Composable
private fun ModSitesDialog(
    mod: InstalledMod,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    var chosen by remember(mod) { mutableStateOf(mod.allowedHosts) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mods_sites_title, mod.manifest.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.mods_sites_body))
                mod.manifest.hosts.forEach { host ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = host in chosen,
                                role = Role.Checkbox,
                                onValueChange = { on -> chosen = if (on) chosen + host else chosen - host },
                            ).padding(vertical = 4.dp)
                            .testTag("mods_site_$host"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = host in chosen, onCheckedChange = null)
                        Text(host, Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(chosen) }, modifier = Modifier.testTag("mods_sites_save")) {
                Text(stringResource(R.string.mods_sites_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("mods_sites_not_now")) {
                Text(stringResource(R.string.mods_sites_not_now))
            }
        },
    )
}

/** Signs out of every site in the mod browser, which never shares its sign-ins with the rest of the app. */
@Composable
private fun ModBrowserSignOut() {
    var done by remember { mutableStateOf<Boolean?>(null) }
    Column {
        OutlinedButton(onClick = { done = clearModBrowser() }, modifier = Modifier.testTag("mods_browser_sign_out")) {
            Text(stringResource(R.string.mods_browser_sign_out))
        }
        done?.let {
            Text(
                stringResource(if (it) R.string.mods_browser_signed_out else R.string.mods_browser_nothing_to_clear),
                Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** The short label for what a mod holds, as the Mods page lists it. */
private fun capabilityLabel(capability: ModCapability): Int =
    when (capability) {
        ModCapability.THEME -> R.string.mods_badge_theme
        ModCapability.ACTIONS -> R.string.mods_badge_actions
        ModCapability.WIDGET -> R.string.mods_badge_widget
        ModCapability.SITE_ADAPTER -> R.string.mods_badge_site_adapter
        ModCapability.USERSCRIPT -> R.string.mods_badge_userscript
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

/** The mod's page scripts can run now: the mod is on, read cleanly, fits the level, and has an allowed site. */
private fun InstalledMod.runsOnSites(tier: ModTier): Boolean =
    enabled && problem == null && manifest.hosts.isNotEmpty() && allowedHosts.isNotEmpty() && tier.allows(manifest.tier)
