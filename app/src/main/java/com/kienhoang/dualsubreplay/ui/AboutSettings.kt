package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Settings > About: the privacy policy and the open-source licences, moved out of the side menu so the
 * menu's bottom stays short (owner pick 2026-12-16, spec 2026-12-16-discord-links).
 */
@Composable
internal fun AboutSettingsSection() {
    val uriHandler = LocalUriHandler.current
    var showLicense by remember { mutableStateOf(false) }
    AboutLinkRow(stringResource(R.string.navigation_privacy_policy), "privacy_policy_link") { uriHandler.openUri(privacyPolicyUrl()) }
    AboutLinkRow(stringResource(R.string.navigation_licenses), "open_source_licenses") { showLicense = true }
    if (showLicense) LicensesDialog(onDismiss = { showLicense = false })
}

@Composable
private fun AboutLinkRow(
    title: String,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .settingAnchor(tag)
                .clickable(role = Role.Button, onClick = onClick)
                .testTag(tag)
                .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The app's licence, then each library's notice ([licenseAssets]), in one scrolling dialog. */
@Composable
private fun LicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val loadingLicense = stringResource(R.string.navigation_loading_license)
    val license by produceState(loadingLicense) {
        value =
            withContext(Dispatchers.IO) {
                licenseAssets().joinToString("\n\n") { name ->
                    context.assets
                        .open(name)
                        .bufferedReader()
                        .use { it.readText() }
                }
            }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle(stringResource(R.string.navigation_licenses), onClose = onDismiss) },
        text = {
            Text(
                stringResource(R.string.navigation_license_summary) + "\n\n" + license,
                modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {},
    )
}
