package com.kienhoang.dualsubreplay.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.BUTTON_SAPPHIRE
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.LocalLogoTouches
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.pressScaled
import com.kienhoang.dualsubreplay.ui.theme.rememberPressScale
import com.kienhoang.dualsubreplay.ui.theme.sapphireCornerBrush
import com.kienhoang.dualsubreplay.ui.theme.selectedRowBrush

/**
 * Resolves a Start page search/URL submission: direct YouTube links go to main YouTube so they get
 * full dual subtitles, while everything else opens in Browse the web.
 */
internal fun submitStartPageQuery(
    input: String,
    onOpenYouTube: (String) -> Unit,
    onOpenWeb: (String) -> Unit,
): Boolean {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return false
    val resolved = resolveWebBrowserInput(trimmed)
    val youtubeUrl = mainYouTubeRedirectUrl(resolved)
    if (youtubeUrl != null) {
        onOpenYouTube(youtubeUrl)
    } else {
        onOpenWeb(resolved)
    }
    return true
}

/**
 * GitHub-build Start page shown for new tabs (by default) and when every tab is closed
 * (owner pick 2026-12-31): search/URL bar, YouTube and Browse the web cards, and saved bookmarks.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewTabStartPage(
    onOpenYouTube: (String) -> Unit,
    onOpenWeb: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialBookmarks: List<String>? = null,
) {
    val context = LocalContext.current
    val betaSites by rememberBetaSitesOn()
    var query by remember { mutableStateOf("") }
    var bookmarks by remember(context, initialBookmarks) {
        mutableStateOf(initialBookmarks ?: ExplorePlaces.links(context))
    }
    BackHandler { (context as? Activity)?.leaveKeepingState() }

    val submit = {
        submitStartPageQuery(query, onOpenYouTube = onOpenYouTube, onOpenWeb = onOpenWeb)
        Unit
    }

    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("new_tab_start_page"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StartPageSearchBar(
                query = query,
                onQueryChange = { query = it },
                onSubmit = submit,
            )
            StartPageYouTubeHeroCard(
                title = stringResource(R.string.tabs_start_youtube_title),
                subtitle = stringResource(R.string.tabs_start_youtube_body),
                icon = Icons.Default.OndemandVideo,
                testTag = "start_page_youtube",
                onClick = { onOpenYouTube(YOUTUBE_HOME_URL) },
            )
            StartPageChoiceCard(
                title = stringResource(R.string.explore_browse_web),
                subtitle = stringResource(R.string.tabs_start_web_body),
                icon = Icons.Default.Public,
                iconContainer = MaterialTheme.colorScheme.secondaryContainer,
                iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                testTag = "start_page_web",
                onClick = { onOpenWeb(WEB_BROWSER_HOME_URL) },
            )
            if (betaSites.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    betaSites.forEach { site ->
                        OutlinedButton(
                            onClick = { onOpenYouTube(site.homeUrl) },
                            modifier = Modifier.testTag("start_page_site_${site.name.lowercase()}"),
                        ) {
                            Text(stringResource(site.title))
                        }
                    }
                }
            }
            if (bookmarks.isNotEmpty()) {
                StartPageBookmarks(
                    bookmarks = bookmarks,
                    onOpen = onOpenWeb,
                    onRemove = { url ->
                        if (initialBookmarks == null) ExplorePlaces.remove(context, url)
                        bookmarks = bookmarks - url
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private val YOUTUBE_HERO_MIN_HEIGHT = 188.dp
private const val YOUTUBE_HERO_BORDER_ALPHA = 0.55f
private const val YOUTUBE_HERO_SUBTITLE_ALPHA = 0.82f

@Composable
private fun StartPageSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        placeholder = { Text(stringResource(R.string.web_browser_address_hint)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotBlank()) {
                IconButton(onClick = onSubmit, modifier = Modifier.testTag("start_page_search_go")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(R.string.tabs_start_go))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }, onGo = { onSubmit() }),
        modifier = Modifier.fillMaxWidth().arrowsLeave().testTag("start_page_search"),
    )
}

@Composable
private fun StartPageYouTubeHeroCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    val iconShape = RoundedCornerShape(16.dp)
    val iconFill =
        if (LocalLogoTouches.current) {
            sapphireCornerBrush(MaterialTheme.colorScheme.primary, BUTTON_SAPPHIRE)
        } else {
            SolidColor(MaterialTheme.colorScheme.primary)
        }
    val cardFill = selectedRowBrush(MaterialTheme.colorScheme.primaryContainer)
    Card(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = YOUTUBE_HERO_BORDER_ALPHA)),
        modifier = Modifier.fillMaxWidth().pressScaled(scale).testTag(testTag),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = YOUTUBE_HERO_MIN_HEIGHT)
                .background(cardFill)
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(iconShape)
                    .background(iconFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = YOUTUBE_HERO_SUBTITLE_ALPHA),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StartPageChoiceCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconContainer: Color,
    iconTint: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction)
    Card(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().pressScaled(scale).testTag(testTag),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StartPageBookmarks(
    bookmarks: List<String>,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        Text(
            stringResource(R.string.tabs_start_bookmarks),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().testTag("start_page_bookmarks"),
        ) {
            Column {
                bookmarks.forEachIndexed { index, url ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    StartPageBookmarkRow(url = url, onOpen = { onOpen(url) }, onRemove = { onRemove(url) })
                }
            }
        }
    }
}

@Composable
private fun StartPageBookmarkRow(
    url: String,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val webIcon = rememberWebTabIcon(url)
    val label =
        url
            .substringBefore('?')
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .trimEnd('/')
            .ifBlank { url }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            .testTag("start_page_bookmark_$label"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (webIcon != null) {
                WebTabLogo(icon = webIcon, size = 22.dp)
            } else {
                Icon(
                    Icons.Default.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRemove) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.web_menu_remove_bookmark),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
