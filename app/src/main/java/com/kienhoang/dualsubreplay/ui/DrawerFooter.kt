package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The app's licence, the libraries' notices, then the ML Kit translation terms. */
internal val LICENSE_ASSETS =
    listOf("licenses/MIT.txt", "licenses/libraries.txt", "licenses/hanzi.txt", "licenses/translation.txt")

/** The Google Play build also carries Google's Play In-App Updates library; its terms come last there. */
internal const val PLAY_LICENSE_ASSET = "licenses/google-play.txt"

internal fun licenseAssets(playBuild: Boolean = IS_PLAY_BUILD): List<String> =
    if (playBuild) LICENSE_ASSETS + PLAY_LICENSE_ASSET else LICENSE_ASSETS

internal const val PROJECT_REPOSITORY_URL = "https://github.com/hoangkien1703/dual-sub-replay"

/** The DualSub Replay (DR) Discord server: an invite that never expires and has no use limit (owner, 2026-12-16). */
internal const val DISCORD_INVITE_URL = "https://discord.gg/qgcYvwvEw6"

/** Google Play asks for the privacy policy inside the app too; the Play build has its own page, without the GitHub build's extras. */
internal fun privacyPolicyUrl(playBuild: Boolean = IS_PLAY_BUILD): String =
    if (playBuild) {
        "https://hoangkien1703.github.io/dual-sub-replay/privacy/"
    } else {
        "$PROJECT_REPOSITORY_URL/blob/main/PRIVACY.md"
    }

@Composable
private fun FooterLinkText(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The bottom of the drawer: Check for updates, Report a problem, Join our Discord, Privacy policy, then the open-source licences and the GitHub link in small text. */
@Composable
internal fun DrawerFooter(beforeOpen: suspend () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLicense by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    val loadingLicense = stringResource(R.string.navigation_loading_license)
    val uriHandler = LocalUriHandler.current
    CheckForUpdatesRow(onOpen = { scope.launch { beforeOpen() } })
    TextButton(
        onClick = {
            scope.launch {
                beforeOpen()
                showReport = true
            }
        },
        modifier = Modifier.padding(start = 4.dp).testTag("report_problem"),
    ) {
        FooterLinkText(stringResource(R.string.report_problem_title))
    }
    if (showReport) ReportProblemDialog(onDismiss = { showReport = false })
    TextButton(
        onClick = {
            scope.launch {
                beforeOpen()
                uriHandler.openUri(DISCORD_INVITE_URL)
            }
        },
        modifier = Modifier.padding(start = 4.dp).testTag("discord_link"),
    ) {
        FooterLinkText(stringResource(R.string.navigation_discord))
    }
    TextButton(
        onClick = {
            scope.launch {
                beforeOpen()
                uriHandler.openUri(privacyPolicyUrl())
            }
        },
        modifier = Modifier.padding(start = 4.dp).testTag("privacy_policy_link"),
    ) {
        FooterLinkText(stringResource(R.string.navigation_privacy_policy))
    }
    Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = {
                scope.launch {
                    beforeOpen()
                    showLicense = true
                }
            },
            modifier = Modifier.testTag("open_source_licenses"),
        ) {
            FooterLinkText(stringResource(R.string.navigation_licenses))
        }
        Text("·", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Owner request 2026-10-24: a small link so people can see the code and star the project.
        TextButton(
            onClick = {
                scope.launch {
                    beforeOpen()
                    uriHandler.openUri(PROJECT_REPOSITORY_URL)
                }
            },
            modifier = Modifier.testTag("github_repository_link"),
        ) {
            FooterLinkText(stringResource(R.string.navigation_github_repository))
        }
    }
    if (showLicense) {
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
            onDismissRequest = { showLicense = false },
            title = { DialogTitle(stringResource(R.string.navigation_licenses), onClose = { showLicense = false }) },
            text = {
                Text(
                    stringResource(R.string.navigation_license_summary) + "\n\n" + license,
                    modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {},
        )
    }
}
