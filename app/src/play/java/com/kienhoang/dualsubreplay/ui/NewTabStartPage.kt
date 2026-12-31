package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The Google Play build has no web browser (docs/specs/2026-12-31-explore-shelves-in-play-build.md),
 * so new tabs open YouTube directly and closing every tab keeps the plain Play empty page.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun NewTabStartPage(
    onOpenYouTube: (String) -> Unit,
    onOpenWeb: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialBookmarks: List<String>? = null,
) {
    EmptyTabsPage(
        onOpenNewTab = { onOpenYouTube(YOUTUBE_HOME_URL) },
        modifier = modifier,
        onOpenSite = onOpenYouTube,
    )
}
