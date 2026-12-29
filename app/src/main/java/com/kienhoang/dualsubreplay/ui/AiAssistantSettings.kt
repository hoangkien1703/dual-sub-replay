package com.kienhoang.dualsubreplay.ui

import android.content.ClipData
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiAssistantController
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiConnectionTest
import com.kienhoang.dualsubreplay.assistant.AiProvider
import com.kienhoang.dualsubreplay.assistant.AiSavedKey
import com.kienhoang.dualsubreplay.assistant.AiThinking
import com.kienhoang.dualsubreplay.assistant.ChatHistoryRetention
import com.kienhoang.dualsubreplay.assistant.MAX_AI_KEYS_PER_SERVICE
import com.kienhoang.dualsubreplay.assistant.aiCheckedSetup
import com.kienhoang.dualsubreplay.assistant.chatCompletionsUrl
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.launch

/**
 * Shown in the panel until the key has answered once: choose a service and paste its key, or
 * wait for, retry or start the check. Chat opens only after the check passes.
 */
@Composable
internal fun AiConnectCard(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("ai_setup_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (aiState.hasKey && aiState.addressValid) {
                AiKeyCheck(aiState, controller)
            } else {
                Text(stringResource(R.string.ai_setup_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.ai_setup_intro), style = MaterialTheme.typography.bodyMedium)
                AiServiceMenu(aiState, includeCustom = false, onSelect = controller::selectProvider)
                AiSetupSteps(aiState, controller)
            }
            TextButton(onClick = onOpenSettings, modifier = Modifier.testTag("ai_open_settings")) {
                Text(stringResource(R.string.ai_open_settings))
            }
        }
    }
}

/** The chosen service's three steps and its key buttons, or where to enter Other's address. */
@Composable
private fun AiSetupSteps(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    val provider = aiState.settings.provider
    if (provider == AiProvider.CUSTOM && !aiState.addressValid) {
        Text(stringResource(R.string.ai_setup_custom_address), style = MaterialTheme.typography.bodyMedium)
        return
    }
    listOf(provider.getKeyStepRes, provider.createKeyStepRes, R.string.ai_setup_step_paste)
        .distinct()
        .forEachIndexed { index, step ->
            Text("${index + 1}. " + stringResource(step), style = MaterialTheme.typography.bodyMedium)
        }
    AiKeyButtons(provider, aiState.keyNotSaved, controller)
    if (provider.freeLimitsTip) AiFreeLimitsTip()
    Text(
        stringResource(R.string.ai_settings_key_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Free keys stop at a daily limit; one line on getting the most from it (owner 2026-12-11: no link). */
@Composable
private fun AiFreeLimitsTip() {
    Text(
        stringResource(R.string.ai_setup_gemini_limits_tip),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("ai_free_limits_tip"),
    )
}

/** A service's name, with a small "Recommended" tag on the one we suggest. */
@Composable
private fun AiProviderName(provider: AiProvider) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(provider.labelRes), style = MaterialTheme.typography.bodyLarge)
        if (provider.recommended) {
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Text(
                    stringResource(R.string.ai_provider_recommended),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** Material's menu keeps this far from the window's top and bottom; a little more covers rounding. */
private val DROPDOWN_WINDOW_MARGIN = 52.dp

/** Below the field when at least this fits, so the list never covers the choice it changes. */
private val DROPDOWN_MIN_HEIGHT_BELOW = 240.dp

/**
 * The tallest a dropdown list may be so that it opens wholly below or above its field instead of
 * over it (Material's menu covers the field when the list fits on neither side), scrolling the rest.
 * Below is preferred while [preferBelow] pixels fit there.
 */
internal fun dropdownListMaxHeight(
    windowHeight: Int,
    anchorTop: Int,
    anchorBottom: Int,
    margin: Int,
    preferBelow: Int,
): Int {
    val below = windowHeight - anchorBottom - margin
    val above = anchorTop - margin
    return (if (below >= preferBelow) below else maxOf(below, above)).coerceAtLeast(0)
}

/** A saved key that has not answered yet: checking, why it failed, or a button to check it. */
@Composable
private fun AiKeyCheck(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    when (val test = aiState.connectionTest) {
        AiConnectionTest.Testing ->
            Row(Modifier.testTag("ai_key_checking"), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.ai_checking), style = MaterialTheme.typography.titleMedium)
            }
        is AiConnectionTest.Failed -> {
            Text(stringResource(R.string.ai_check_failed_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(test.failure.kind.messageRes()),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("ai_key_check_failed"),
            )
            test.failure.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
            Button(onClick = controller::testConnection, modifier = Modifier.testTag("ai_check_key")) {
                Text(stringResource(R.string.ai_retry))
            }
            AiKeyButtons(aiState.settings.provider, aiState.keyNotSaved, controller)
        }
        AiConnectionTest.Idle, AiConnectionTest.Passed -> {
            Text(stringResource(R.string.ai_check_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ai_check_message), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = controller::testConnection, modifier = Modifier.testTag("ai_check_key")) {
                Text(stringResource(R.string.ai_check_key))
            }
            // Another key was pasted after this one failed its check, and that screen is gone now.
            if (aiState.keyNotSaved) AiKeyNotSaved()
        }
    }
}

/** The phone's Keystore refused to lock a key (issue #616): what happened and what to do. */
@Composable
internal fun AiKeyNotSaved() {
    Text(
        stringResource(R.string.ai_error_key_not_saved),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("ai_key_not_saved"),
    )
}

/** "Get a free key" and "Paste key". Pasting recognizes the service from the key. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiKeyButtons(
    provider: AiProvider,
    keyNotSaved: Boolean,
    controller: AiAssistantController,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<Int?>(null) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        provider.keyPageUrl?.let { url ->
            Button(
                onClick = { notice = if (openExternalPage(context, url)) null else R.string.navigation_no_browser },
                modifier = Modifier.testTag("ai_get_key"),
            ) { Text(stringResource(if (provider.freeKeys) R.string.ai_get_free_key else R.string.ai_get_key)) }
        }
        OutlinedButton(
            onClick = {
                scope.launch {
                    val text =
                        clipboard
                            .getClipEntry()
                            ?.clipData
                            ?.firstText(context)
                            .orEmpty()
                    notice =
                        when {
                            text.isBlank() -> R.string.ai_key_clipboard_empty
                            // A Tavily key pasted here is a search key, not an AI service's.
                            controller.saveTavilyKey(text) -> R.string.ai_search_tavily_saved
                            controller.saveKey(text) == null -> R.string.ai_key_not_a_key
                            else -> null
                        }
                }
            },
            modifier = Modifier.testTag("ai_paste_key"),
        ) { Text(stringResource(R.string.ai_paste_key)) }
    }
    if (keyNotSaved) AiKeyNotSaved()
    notice?.takeUnless { keyNotSaved && it == R.string.ai_search_tavily_saved }?.let {
        val color = if (it == R.string.ai_search_tavily_saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        Text(stringResource(it), color = color, style = MaterialTheme.typography.bodySmall)
    }
}

private fun ClipData.firstText(context: android.content.Context): String? =
    if (itemCount >
        0
    ) {
        getItemAt(0).coerceToText(context)?.toString()
    } else {
        null
    }

/** The sections under the AI service row; one is open at a time, like the settings page's own. */
internal enum class AiSettingsSection(
    val key: String,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
) {
    KEYS("keys", R.string.ai_settings_keys_section, Icons.Default.Key),
    MODEL("model", R.string.ai_settings_model_section, Icons.Default.Tune),
    SEARCH("search", R.string.ai_search_section, Icons.Default.TravelExplore),
    MEMORY("memory", R.string.ai_memory_title, Icons.Default.Psychology),
    HISTORY("history", R.string.ai_history, Icons.Default.History),
    PERMISSIONS("permissions", R.string.ai_settings_permissions_section, Icons.Default.Shield),
    ;

    /** Where Search settings lands for a result that is this whole card ([settingAnchor]). */
    val anchor: String get() = "ai_section_$key"
}

/**
 * Settings → AI assistant, and the settings page inside the panel: the on/off switch, the
 * service row, then sections that open one at a time. [nested] is true inside a settings page
 * card, so the sections take a lighter color.
 */
@Composable
internal fun AiAssistantSettingsSection(
    host: AiAssistantHost,
    nested: Boolean = false,
) {
    val controller = host.controller
    val aiState by controller.state.collectAsStateWithLifecycle()
    SettingsSwitchRow(
        title = stringResource(R.string.ai_settings_enabled_title),
        description = stringResource(R.string.ai_settings_enabled_description),
        checked = aiState.settings.enabled,
        onCheckedChange = controller::setEnabled,
        testTag = "ai_enabled_switch",
    )
    if (!aiState.settings.enabled) return
    SettingsSectionDivider()
    Column(Modifier.fillMaxWidth().settingAnchor("ai_service")) {
        SettingsSubheading(stringResource(R.string.ai_settings_service))
        AiServiceMenu(aiState, onSelect = controller::selectProvider)
    }
    if (aiState.settings.provider == AiProvider.CUSTOM) AiCustomAddressField(aiState, controller)
    Spacer(Modifier.height(12.dp))
    // Without a key, the keys section starts open: adding one is the next step.
    var open by rememberSaveable { mutableStateOf(if (aiState.hasKey) null else AiSettingsSection.KEYS.key) }
    // A jump from Search settings to a setting in one of the cards opens that card.
    val anchors = LocalSettingsAnchors.current
    val wanted = anchors?.aiSectionToOpen
    LaunchedEffect(wanted) {
        if (wanted != null) {
            open = wanted.key
            anchors.aiSectionToOpen = null
        }
    }
    val color = if (nested) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AiSettingsSection.entries.forEach { section ->
            Box(Modifier.fillMaxWidth().settingAnchor(section.anchor)) {
                SettingsExpandableCard(
                    title = stringResource(section.titleRes),
                    summary = aiSectionSummary(section, aiState),
                    icon = section.icon,
                    expanded = open == section.key,
                    onToggle = { open = if (open == section.key) null else section.key },
                    testTag = "ai_section_${section.key}",
                    color = color,
                ) {
                    when (section) {
                        AiSettingsSection.KEYS -> AiKeySettings(aiState, controller)
                        AiSettingsSection.MODEL -> AiModelSettings(aiState, controller)
                        AiSettingsSection.SEARCH -> AiSearchSettings(aiState, controller)
                        AiSettingsSection.MEMORY -> AiMemorySettings(aiState, controller)
                        AiSettingsSection.HISTORY -> AiHistorySettings(aiState, controller)
                        AiSettingsSection.PERMISSIONS -> AiPermissionSettings(aiState, controller)
                    }
                }
            }
        }
    }
}

/** One line under each section's title: how many keys, the model, memory, history and access as they are now. */
@Composable
private fun aiSectionSummary(
    section: AiSettingsSection,
    aiState: AiAssistantUiState,
): String {
    val settings = aiState.settings
    val on = stringResource(R.string.ai_action_on)
    val off = stringResource(R.string.ai_action_off)
    val onOff = { enabled: Boolean -> if (enabled) on else off }
    return when (section) {
        AiSettingsSection.KEYS ->
            aiState.currentKeys.size.let { count ->
                if (count == 0) {
                    stringResource(R.string.ai_settings_keys_none)
                } else {
                    pluralStringResource(R.plurals.ai_settings_keys_count, count, count)
                }
            }
        AiSettingsSection.MODEL ->
            settings.modelFor(settings.provider).ifEmpty { stringResource(R.string.ai_settings_model) } + " · " +
                stringResource(R.string.ai_effort_button, stringResource(settings.thinking.labelRes))
        AiSettingsSection.SEARCH -> aiSearchSummary(aiState)
        AiSettingsSection.MEMORY ->
            stringResource(R.string.ai_action_setting, stringResource(R.string.ai_memory_enabled_title), onOff(settings.memoryEnabled))
        AiSettingsSection.HISTORY ->
            stringResource(
                R.string.ai_action_setting,
                stringResource(R.string.ai_settings_history_title),
                stringResource(settings.historyRetention.labelRes),
            )
        AiSettingsSection.PERMISSIONS ->
            stringResource(R.string.ai_action_setting, stringResource(R.string.ai_settings_full_access_title), onOff(settings.fullAccess))
    }
}

/**
 * The chosen service in one row; tapping it lists every service with what it costs and whether a key
 * is saved. Other (OpenAI-compatible) is left out of the first-time setup card, for people who know
 * their address.
 */
@Composable
private fun AiServiceMenu(
    aiState: AiAssistantUiState,
    onSelect: (AiProvider) -> Unit,
    includeCustom: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = aiState.settings.provider
    val view = LocalView.current
    val density = LocalDensity.current
    var anchor by remember { mutableStateOf(Rect.Zero) }
    var listMaxHeight by remember { mutableStateOf(Dp.Unspecified) }
    Box(Modifier.onGloballyPositioned { anchor = it.boundsInWindow() }) {
        Surface(
            onClick = {
                val frame = android.graphics.Rect().also(view::getWindowVisibleDisplayFrame)
                listMaxHeight =
                    with(density) {
                        dropdownListMaxHeight(
                            windowHeight = frame.height(),
                            anchorTop = anchor.top.toInt(),
                            anchorBottom = anchor.bottom.toInt(),
                            margin = DROPDOWN_WINDOW_MARGIN.roundToPx(),
                            preferBelow = DROPDOWN_MIN_HEIGHT_BELOW.roundToPx(),
                        ).toDp()
                    }
                expanded = true
            },
            modifier = Modifier.fillMaxWidth().testTag("ai_service_menu"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    AiProviderName(selected)
                    Text(
                        stringResource(selected.noteRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.ai_settings_service_choose))
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = listMaxHeight).testTag("ai_service_list"),
        ) {
            AiProvider.entries.filter { includeCustom || it != AiProvider.CUSTOM }.forEach { provider ->
                val keys = aiState.keys[provider].orEmpty().size
                DropdownMenuItem(
                    text = {
                        Column {
                            AiProviderName(provider)
                            Text(
                                if (keys > 0) {
                                    stringResource(provider.noteRes) + " · " +
                                        pluralStringResource(R.plurals.ai_settings_keys_count, keys, keys)
                                } else {
                                    stringResource(provider.noteRes)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(provider)
                    },
                    trailingIcon = {
                        if (provider ==
                            selected
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier.testTag("ai_service_${provider.key}"),
                )
            }
        }
    }
}

@Composable
private fun AiCustomAddressField(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    val address = aiState.settings.customBaseUrl
    OutlinedTextField(
        value = address,
        onValueChange = controller::setCustomBaseUrl,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("ai_base_url"),
        label = { Text(stringResource(R.string.ai_settings_base_url)) },
        placeholder = { Text("https://example.com/v1") },
        singleLine = true,
        isError = address.isNotBlank() && chatCompletionsUrl(address) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
}

/** Each saved key with its state and Remove, then how to add another and Test all keys. */
@Composable
private fun AiKeySettings(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    val provider = aiState.settings.provider
    val keys = aiState.currentKeys
    Column(Modifier.selectableGroup()) {
        keys.forEach { key ->
            AiKeyRow(
                aiState,
                key,
                onUse = { controller.useKey(provider, key.id) },
                onRemove = { controller.removeKey(provider, key.id) },
            )
        }
    }
    if (keys.isNotEmpty()) {
        OutlinedButton(
            onClick = controller::testConnection,
            enabled = aiState.connectionTest != AiConnectionTest.Testing,
            modifier = Modifier.padding(top = 4.dp).testTag("ai_test_connection"),
        ) { Text(stringResource(if (keys.size > 1) R.string.ai_settings_test_all else R.string.ai_settings_test)) }
        SettingsHint(stringResource(if (keys.size > 1) R.string.ai_settings_keys_several else R.string.ai_settings_keys_fallback))
        if (provider == AiProvider.GEMINI && keys.size > 1) SettingsHint(stringResource(R.string.ai_settings_gemini_keys_note))
        SettingsSectionDivider()
    }
    when {
        keys.size >= MAX_AI_KEYS_PER_SERVICE -> SettingsHint(stringResource(R.string.ai_settings_keys_full, MAX_AI_KEYS_PER_SERVICE))
        keys.isEmpty() -> {
            AiSetupSteps(aiState, controller)
            AiTypedKeyField(controller)
        }
        else -> {
            Text(stringResource(R.string.ai_settings_add_key), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            AiKeyButtons(provider, aiState.keyNotSaved, controller)
            AiTypedKeyField(controller)
        }
    }
    if (provider == AiProvider.GEMINI) SettingsHint(stringResource(R.string.ai_settings_gemini_note))
}

/** "•••• fpzA", what its last check said, and Remove; with several keys, a tap makes it the assistant's key. */
@Composable
private fun AiKeyRow(
    aiState: AiAssistantUiState,
    key: AiSavedKey,
    onUse: () -> Unit,
    onRemove: () -> Unit,
) {
    val test = aiState.keyTests[key.id]
    val failure = (test as? AiConnectionTest.Failed)?.failure
    val checked = key.checkedSetup == aiCheckedSetup(aiState.settings, aiState.settings.provider)
    val several = aiState.currentKeys.size > 1
    val inUse = several && aiState.keyInUse(aiState.settings.provider) == key.id
    val result =
        when {
            test == AiConnectionTest.Testing -> stringResource(R.string.ai_checking)
            failure != null -> stringResource(failure.kind.messageRes())
            checked && several -> stringResource(R.string.ai_settings_key_works)
            checked -> stringResource(R.string.ai_settings_test_passed)
            else -> stringResource(R.string.ai_settings_not_checked)
        }
    val status = if (inUse) stringResource(R.string.ai_settings_key_in_use, result) else result
    val color =
        when {
            failure != null -> MaterialTheme.colorScheme.error
            test == AiConnectionTest.Testing || checked -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val choose =
        if (several) {
            Modifier.selectable(selected = inUse, role = Role.RadioButton, onClick = onUse)
        } else {
            Modifier
        }
    Row(
        Modifier
            .fillMaxWidth()
            .then(choose)
            .padding(vertical = 4.dp)
            .testTag("ai_key_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (inUse) Icons.Default.CheckCircle else Icons.Default.Key,
            contentDescription = null,
            tint = if (inUse) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.ai_settings_key_ending, key.hint), modifier = Modifier.testTag("ai_key_saved"))
            Text(status, color = color, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("ai_test_result"))
            failure?.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline) }
        }
        IconButton(onClick = onRemove, modifier = Modifier.testTag("ai_remove_key")) {
            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.ai_settings_remove_key))
        }
    }
}

@Composable
private fun AiTypedKeyField(controller: AiAssistantController) {
    var typed by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = typed,
        onValueChange = {
            typed = it
            invalid = false
        },
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("ai_key_field"),
        label = { Text(stringResource(R.string.ai_settings_key_label)) },
        singleLine = true,
        isError = invalid,
        supportingText = if (invalid) ({ Text(stringResource(R.string.ai_key_not_a_key)) }) else null,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    TextButton(
        onClick = {
            if (controller.saveTavilyKey(typed) || controller.saveKey(typed) != null) typed = "" else invalid = true
        },
        enabled = typed.isNotBlank(),
        modifier = Modifier.testTag("ai_save_key"),
    ) { Text(stringResource(R.string.ai_settings_save_key)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiHistorySettings(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    var deleted by remember { mutableStateOf(false) }
    SettingsSubheading(stringResource(R.string.ai_settings_history_title))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChatHistoryRetention.entries.forEach { retention ->
            FilterChip(
                selected = aiState.settings.historyRetention == retention,
                onClick = { controller.setHistoryRetention(retention) },
                label = { Text(stringResource(retention.labelRes)) },
                modifier = Modifier.testTag("ai_history_${retention.key}"),
            )
        }
    }
    SettingsHint(stringResource(R.string.ai_settings_history_description))
    OutlinedButton(
        onClick = {
            controller.deleteHistory()
            deleted = true
        },
        modifier = Modifier.padding(top = 8.dp).testTag("ai_delete_history"),
    ) { Text(stringResource(R.string.ai_settings_delete_history)) }
    if (deleted) SettingsHint(stringResource(R.string.ai_settings_history_deleted))
}

/** The model typed for the chosen service and the thinking level; the chat's model menu picks from a list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiModelSettings(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    val settings = aiState.settings
    val provider = settings.provider
    OutlinedTextField(
        value = settings.models[provider].orEmpty(),
        onValueChange = { controller.setModel(provider, it) },
        modifier = Modifier.fillMaxWidth().testTag("ai_model"),
        label = { Text(stringResource(R.string.ai_settings_model)) },
        placeholder = { Text(provider.defaultModel) },
        singleLine = true,
    )
    if (provider == AiProvider.OPENROUTER) SettingsHint(stringResource(R.string.ai_settings_openrouter_note))
    SettingsSubheading(stringResource(R.string.ai_settings_thinking_title))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AiThinking.entries.forEach { thinking ->
            FilterChip(
                selected = settings.thinking == thinking,
                onClick = { controller.setThinking(thinking) },
                label = { Text(stringResource(thinking.labelRes)) },
                modifier = Modifier.testTag("ai_settings_thinking_${thinking.key}"),
            )
        }
    }
    SettingsHint(stringResource(settings.thinking.noteRes))
}

/** Full access: off by default, with what it allows and what still waits for a tap. */
@Composable
private fun AiPermissionSettings(
    aiState: AiAssistantUiState,
    controller: AiAssistantController,
) {
    SettingsSwitchRow(
        title = stringResource(R.string.ai_settings_full_access_title),
        description = stringResource(R.string.ai_settings_full_access_description),
        checked = aiState.settings.fullAccess,
        onCheckedChange = controller::setFullAccess,
        testTag = "ai_full_access_switch",
    )
    Text(
        stringResource(R.string.ai_settings_full_access_warning),
        style = MaterialTheme.typography.bodySmall,
        color = if (aiState.settings.fullAccess) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
    SettingsHint(stringResource(R.string.ai_settings_permissions_default))
}
