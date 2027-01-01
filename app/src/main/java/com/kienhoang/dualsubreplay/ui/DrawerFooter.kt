package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.COMMUNITY_INVITE
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.PLAY_PRIVACY_URL
import com.kienhoang.dualsubreplay.data.PLAY_SOURCE_URL
import kotlinx.coroutines.launch

/** The app's licence, the libraries' notices, then the ML Kit translation terms. */
internal val LICENSE_ASSETS =
    listOf("licenses/MIT.txt", "licenses/libraries.txt", "licenses/hanzi.txt", "licenses/translation.txt")

/** The Google Play build also carries Google's Play In-App Updates library; its terms come last there. */
internal const val PLAY_LICENSE_ASSET = "licenses/google-play.txt"

/** Skip sponsors is only in the GitHub build, so only that build credits SponsorBlock. */
internal const val GITHUB_LICENSE_ASSET = "licenses/sponsorblock.txt"

/** Mozilla's offline translation engine is only in the GitHub build, and so are its licences. */
internal const val GITHUB_TRANSLATION_LICENSE_ASSET = "licenses/mozilla-translation.txt"

internal fun licenseAssets(playBuild: Boolean = IS_PLAY_BUILD): List<String> =
    LICENSE_ASSETS +
        if (playBuild) listOf(PLAY_LICENSE_ASSET) else listOf(GITHUB_TRANSLATION_LICENSE_ASSET, GITHUB_LICENSE_ASSET)

internal const val PROJECT_REPOSITORY_URL = "https://github.com/hoangkien1703/dual-sub-replay"

/** The DualSub Replay (DR) Discord server: an invite that never expires and has no use limit (owner, 2026-12-16). */
internal const val DISCORD_INVITE_URL = COMMUNITY_INVITE

internal fun repositoryUrl(playBuild: Boolean = IS_PLAY_BUILD): String = if (playBuild) PLAY_SOURCE_URL else PROJECT_REPOSITORY_URL

/** Google Play asks for the privacy policy inside the app too; the Play build has its own page, without the GitHub build's extras. */
internal fun privacyPolicyUrl(playBuild: Boolean = IS_PLAY_BUILD): String =
    if (playBuild) {
        PLAY_PRIVACY_URL
    } else {
        "$PROJECT_REPOSITORY_URL/blob/main/PRIVACY.md"
    }

/**
 * The scrolling end of the drawer, under Device language: Check for updates. Privacy policy and the
 * open-source licences moved to Settings > About, and Report a problem, Discord and GitHub to the
 * pinned [DrawerLinkBar] (owner pick 2026-12-16, spec 2026-12-16-discord-links).
 */
@Composable
internal fun DrawerFooter(beforeOpen: suspend () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    CheckForUpdatesRow(onOpen = { scope.launch { beforeOpen() } })
}

/**
 * The drawer's bottom bar, pinned outside the scrolling part so it stays in view with ten tabs open:
 * Discord, GitHub and Report a problem as small round icons, named for TalkBack and on a long press
 * (owner pick "A, icon row", 2026-12-16). The slim Pro button planned for after the Play Store launch
 * goes in this bar too, above the icons.
 */
@Composable
internal fun DrawerLinkBar(
    showDivider: Boolean,
    beforeOpen: suspend () -> Unit = {},
    onSponsorOpened: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showReport by remember { mutableStateOf(false) }
    var showSponsor by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("drawer_link_bar")) {
        // A hairline only while menu items scroll under the bar, so the short menu stays as calm as before.
        if (showDivider) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        Row(
            Modifier.padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(if (IS_PLAY_BUILD) 12.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DrawerLinkIcon(painterResource(R.drawable.ic_discord), stringResource(R.string.navigation_discord), "discord_link") {
                scope.launch {
                    beforeOpen()
                    openExternalPage(context, DISCORD_INVITE_URL)
                }
            }
            // Owner request 2026-10-24: a link so people can see the code and star the project.
            DrawerLinkIcon(
                painterResource(R.drawable.ic_github),
                stringResource(if (IS_PLAY_BUILD) R.string.navigation_source_code else R.string.navigation_github_repository),
                "github_repository_link",
            ) {
                scope.launch {
                    beforeOpen()
                    openExternalPage(context, repositoryUrl())
                }
            }
            DrawerLinkIcon(painterResource(R.drawable.ic_feedback), stringResource(R.string.report_problem_title), "report_problem") {
                scope.launch {
                    beforeOpen()
                    showReport = true
                }
            }
            sponsorUrl?.let {
                DrawerLinkIcon(painterResource(R.drawable.ic_sponsor), stringResource(R.string.navigation_sponsor), "sponsor_link") {
                    scope.launch {
                        beforeOpen()
                        showSponsor = true
                    }
                }
            }
        }
    }
    if (showReport) ReportProblemDialog(onDismiss = { showReport = false })
    if (showSponsor) {
        SupportSponsorDialog(
            onDismiss = { showSponsor = false },
            onOpenSponsor = { url ->
                showSponsor = false
                if (openExternalPage(context, url)) onSponsorOpened()
            },
        )
    }
}

/** A 40 dp round icon in a 48 dp tap area, named by [label] for screen readers and a long-press tooltip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerLinkIcon(
    icon: Painter,
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
                .testTag(tag),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}
