package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The Play build has no website browser (docs/specs/2026-12-31-explore-shelves-in-play-build.md): nothing opens a web
 * tab, saved ones are dropped, and tools/check_play_bundle.py refuses a bundle that carries the browser's code.
 */
internal const val WEB_BROWSER_BUILT = false

@Composable
@Suppress("UNUSED_PARAMETER")
internal fun WebBrowserScreen(
    initialUrl: String,
    navigationRequestId: Long,
    state: DualSubUiState,
    exploreActions: ExploreActions,
    account: Int,
    onPageChanged: (String) -> Unit,
    onPageTitle: (String, String?) -> Unit,
    settings: WebVideoSettings,
    onOpenInMainYouTube: (url: String, positionMs: Long, closeCurrentWebTab: Boolean) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) = Unit
