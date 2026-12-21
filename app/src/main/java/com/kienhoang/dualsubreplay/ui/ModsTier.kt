package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import com.kienhoang.dualsubreplay.R

/** Settings → Explore → Mods: what mods may do (docs/specs/2026-12-20-explore-mods-beta.md). Never backed up or shared. */
internal const val MODS_TIER_PREFERENCE = "mods_tier"

/**
 * How far mods may go, each level including the ones before it (owner pick 2026-12-21): off by default, then
 * themes and AI chips, then sandboxed widgets, then page scripts in a separate browser.
 */
internal enum class ModTier(
    val key: String,
    @StringRes val labelRes: Int,
    @StringRes val bodyRes: Int,
) {
    OFF("off", R.string.mods_tier_off, R.string.mods_tier_off_body),
    THEMES("themes", R.string.mods_tier_themes, R.string.mods_tier_themes_body),
    WIDGETS("widgets", R.string.mods_tier_widgets, R.string.mods_tier_widgets_body),
    SCRIPTS("scripts", R.string.mods_tier_scripts, R.string.mods_tier_scripts_body),
    ;

    /** Whether a mod that needs [needed] may run at this level. */
    fun allows(needed: ModTier): Boolean = this != OFF && ordinal >= needed.ordinal
}

internal fun storedModTier(value: String?): ModTier = ModTier.entries.firstOrNull { it.key == value } ?: ModTier.OFF

@Composable
internal fun rememberModTier() = rememberStoredSetting(MODS_TIER_PREFERENCE) { storedModTier(it.getString(MODS_TIER_PREFERENCE, null)) }
