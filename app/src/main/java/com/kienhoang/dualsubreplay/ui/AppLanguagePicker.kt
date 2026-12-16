package com.kienhoang.dualsubreplay.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R

/**
 * Settings > App > App language: Device language, then every interface language. Moved out of the side
 * menu, which keeps only Check for updates (owner pick 2026-12-16, spec 2026-12-16-discord-links).
 */
@Composable
internal fun AppLanguageSettingsSection(onSelect: ((AppLanguageOption?) -> Unit)? = null) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppLanguageSettings.selected(context)) }
    val choose: (AppLanguageOption?) -> Unit = { option ->
        if (option != selected) {
            selected = option
            if (onSelect != null) {
                onSelect(option)
            } else {
                context.findActivity()?.let { AppLanguageSettings.select(it, option) }
            }
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .selectableGroup()
            .settingAnchor("app_language_list"),
    ) {
        AppLanguageRow(
            label = stringResource(R.string.navigation_device_language),
            selected = selected == null,
            testTag = "app_language_option_device",
            onClick = { choose(null) },
        )
        APP_LANGUAGES.forEach { option ->
            AppLanguageRow(
                label = option.nativeName,
                selected = selected == option,
                testTag = "app_language_option_${option.tag}",
                onClick = { choose(option) },
            )
        }
    }
}

@Composable
private fun AppLanguageRow(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .testTag(testTag),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

internal tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
