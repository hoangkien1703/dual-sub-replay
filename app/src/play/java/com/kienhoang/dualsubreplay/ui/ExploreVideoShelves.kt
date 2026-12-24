package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable

// The Play build has no video shelves: Explore keeps one page (docs/specs/2026-12-24-explore-video-shelves.md).
@Composable
internal fun ExploreHomeTabs(
    sourcePreference: String,
    targetLanguage: String,
    onOpenVideo: (String) -> Unit,
    header: @Composable () -> Unit,
    files: @Composable () -> Unit,
) {
    header()
    files()
}
