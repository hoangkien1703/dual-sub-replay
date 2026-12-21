package com.kienhoang.dualsubreplay.mods

import com.kienhoang.dualsubreplay.ui.ModTier

/** At most this many mod chips join the AI panel's line card, so the built-in ones stay in view. */
internal const val MAX_MOD_CHIPS = 12

/** What the enabled mods change, at the chosen Mods level. */
internal data class ModLook(
    val palette: ModPalette? = null,
    val boxOpacity: Int? = null,
    val actions: List<ModActionChip> = emptyList(),
    val widgets: List<ModWidgetChip> = emptyList(),
)

/** Only mods that are on, read cleanly and fit [tier] count; the first theme mod sets the look. */
internal fun modLookFor(
    mods: List<InstalledMod>,
    tier: ModTier,
): ModLook {
    val running = mods.filter { it.enabled && it.problem == null && tier.allows(it.manifest.tier) }
    val theme = running.firstNotNullOfOrNull { it.theme }
    return ModLook(
        palette = theme?.palette,
        boxOpacity = theme?.boxOpacity,
        actions =
            running
                .flatMap { mod -> mod.actions.map { ModActionChip(mod.manifest.id, it.id, it.label, it.promptTemplate) } }
                .take(MAX_MOD_CHIPS),
        widgets =
            running
                .filter { it.manifest.widgetEntry != null }
                .map { ModWidgetChip(it.manifest.id, it.manifest.name) }
                .take(MAX_MOD_CHIPS),
    )
}

/** Publishes [look] to the screens that read [ModOverrides]. */
internal fun publishModLook(look: ModLook) {
    ModOverrides.palette.value = look.palette
    ModOverrides.boxOpacity.value = look.boxOpacity
    ModOverrides.actions.value = look.actions
    ModOverrides.widgets.value = look.widgets
}
