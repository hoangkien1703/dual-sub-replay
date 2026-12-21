package com.kienhoang.dualsubreplay.ui

import androidx.compose.runtime.Composable

// The Play build has no Mods (beta): every entry point is a no-op (docs/specs/2026-12-20-explore-mods-beta.md).
internal const val EXPLORE_MODS_BUILT = false

@Composable
internal fun ExploreModsRuntime() = Unit

@Composable
internal fun ExploreModsSettingsSection() = Unit

@Composable
internal fun ExploreModsCard() = Unit

@Composable
internal fun ModWidgetHost(
    host: AiAssistantHost,
    state: DualSubUiState,
) = Unit
