package com.kienhoang.dualsubreplay.mods

import androidx.annotation.StringRes
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.ModTier
import org.json.JSONArray
import org.json.JSONObject

/** What a mod may hold, and the lowest Mods level that runs it (docs/specs/2026-12-20-explore-mods-beta.md). */
internal enum class ModCapability(
    val key: String,
    val tier: ModTier,
) {
    THEME("theme", ModTier.THEMES),
    ACTIONS("actions", ModTier.THEMES),
    WIDGET("widget", ModTier.WIDGETS),
    SITE_ADAPTER("site_adapter", ModTier.SCRIPTS),
    USERSCRIPT("userscript", ModTier.SCRIPTS),
}

/** The capabilities this build can run; a mod asking for any other one needs a newer app. */
internal val BUILT_MOD_CAPABILITIES = ModCapability.entries.toSet()

/** Capabilities that run on websites, so the manifest must list their `hosts`. */
internal val SITE_MOD_CAPABILITIES = setOf(ModCapability.SITE_ADAPTER, ModCapability.USERSCRIPT)

/** What a widget may ask the app for through its bridge. */
internal enum class ModPermission(
    val key: String,
) {
    READ_SUBTITLES("read_subtitles"),
    CONTROL_PLAYBACK("control_playback"),
    ASK_AI("ask_ai"),
}

/** Why a mod was not added or cannot run, as the message the Mods page shows. */
internal enum class ModProblem(
    @StringRes val messageRes: Int,
) {
    NOT_A_MOD(R.string.mods_problem_not_a_mod),
    BAD_MANIFEST(R.string.mods_problem_bad_manifest),
    NEWER_APP(R.string.mods_problem_newer_app),
    UNKNOWN_PERMISSION(R.string.mods_problem_unknown_permission),
    TOO_BIG(R.string.mods_problem_too_big),
    BLOCKED_FILE(R.string.mods_problem_blocked_file),
    UNSAFE_PATH(R.string.mods_problem_unsafe_path),
    BAD_THEME(R.string.mods_problem_bad_theme),
    BAD_ACTIONS(R.string.mods_problem_bad_actions),
    BAD_WIDGET(R.string.mods_problem_bad_widget),
    BAD_ADAPTER(R.string.mods_problem_bad_adapter),
    BAD_SCRIPT(R.string.mods_problem_bad_script),
    BLOCKED_SITE(R.string.mods_problem_blocked_site),
    NEEDS_TIER(R.string.mods_problem_needs_tier),
    FAILED(R.string.mods_problem_failed),
}

/** A checked value, or the first problem found. */
internal sealed interface ModCheck<out T> {
    data class Ok<T>(
        val value: T,
    ) : ModCheck<T>

    data class Refused(
        val problem: ModProblem,
    ) : ModCheck<Nothing>
}

internal data class ModManifest(
    val id: String,
    val name: String,
    val version: String,
    val author: String = "",
    val description: String = "",
    val capabilities: Set<ModCapability>,
    val permissions: Set<ModPermission> = emptySet(),
    /** The widget's page inside the mod, such as `widget/index.html`; set only with [ModCapability.WIDGET]. */
    val widgetEntry: String? = null,
    /** The sites a page-script mod may run on, each still waiting for the learner's own yes; empty for other mods. */
    val hosts: List<String> = emptyList(),
    /** The page script inside the mod, such as `script/main.js`; set only with [ModCapability.USERSCRIPT]. */
    val userscript: String? = null,
) {
    /** The lowest Mods level that runs everything in this mod. */
    val tier: ModTier get() = capabilities.maxOfOrNull { it.tier } ?: ModTier.THEMES
}

internal const val MOD_SCHEMA_VERSION = 1
internal val MOD_ID = Regex("^[a-z0-9][a-z0-9._-]{2,63}$")

/**
 * The manifest, checked to fail closed: a newer schema, an unknown capability or a capability this build cannot run
 * needs a newer app; an unknown permission or a bad field refuses the mod.
 */
internal fun parseModManifest(
    text: String,
    appVersion: Int,
): ModCheck<ModManifest> {
    val json = runCatching { JSONObject(text) }.getOrNull() ?: return ModCheck.Refused(ModProblem.BAD_MANIFEST)
    versionProblem(json, appVersion)?.let { return ModCheck.Refused(it) }
    val id = json.optString("id")
    val name = json.optString("name").trim()
    val version = json.optString("version").trim()
    val author = json.optString("author").trim()
    val description = json.optString("description").trim()
    val fieldsOk =
        MOD_ID.matches(id) &&
            name.length in 1..60 &&
            version.length in 1..24 &&
            author.length <= 60 &&
            description.length <= 300
    if (!fieldsOk) return ModCheck.Refused(ModProblem.BAD_MANIFEST)
    val capabilityNames = json.optJSONArray("capabilities")?.strings() ?: return ModCheck.Refused(ModProblem.BAD_MANIFEST)
    if (capabilityNames.isEmpty()) return ModCheck.Refused(ModProblem.BAD_MANIFEST)
    val capabilities = capabilityNames.map { key -> ModCapability.entries.firstOrNull { it.key == key } }
    if (capabilities.any { it == null || it !in BUILT_MOD_CAPABILITIES }) return ModCheck.Refused(ModProblem.NEWER_APP)
    val permissionNames =
        when (val value = json.opt("permissions")) {
            null -> emptyList()
            is JSONArray -> value.strings() ?: return ModCheck.Refused(ModProblem.BAD_MANIFEST)
            else -> return ModCheck.Refused(ModProblem.BAD_MANIFEST)
        }
    val permissions = permissionNames.map { key -> ModPermission.entries.firstOrNull { it.key == key } }
    if (permissions.any { it == null }) return ModCheck.Refused(ModProblem.UNKNOWN_PERMISSION)
    val built = capabilities.filterNotNull().toSet()
    val widgetEntry =
        if (ModCapability.WIDGET in built) {
            widgetEntryOf(json) ?: return ModCheck.Refused(ModProblem.BAD_WIDGET)
        } else {
            null
        }
    val hosts =
        when (val read = hostsOf(json, built)) {
            is ModCheck.Refused -> return read
            is ModCheck.Ok -> read.value
        }
    val userscript =
        when (val read = userscriptOf(json, built)) {
            is ModCheck.Refused -> return read
            is ModCheck.Ok -> read.value
        }
    return ModCheck.Ok(
        ModManifest(
            id = id,
            name = name,
            version = version,
            author = author,
            description = description,
            capabilities = built,
            permissions = permissions.filterNotNull().toSet(),
            widgetEntry = widgetEntry,
            hosts = hosts,
            userscript = userscript,
        ),
    )
}

/** Why the manifest's schema or minimum app version rules it out, or null when this app can read it. */
private fun versionProblem(
    json: JSONObject,
    appVersion: Int,
): ModProblem? {
    val schema = json.opt("schemaVersion")
    val minApp = json.opt("minAppVersion")
    return when {
        schema !is Int || (minApp != null && minApp !is Int) -> ModProblem.BAD_MANIFEST
        schema > MOD_SCHEMA_VERSION -> ModProblem.NEWER_APP
        schema != MOD_SCHEMA_VERSION -> ModProblem.BAD_MANIFEST
        minApp is Int && minApp > appVersion -> ModProblem.NEWER_APP
        else -> null
    }
}

/**
 * The sites a page-script mod names. Only such a mod may name any, it must name one at least, and a site that mods
 * may never change refuses the whole mod with [ModProblem.BLOCKED_SITE].
 */
private fun hostsOf(
    json: JSONObject,
    capabilities: Set<ModCapability>,
): ModCheck<List<String>> {
    val value = json.opt("hosts")
    if (capabilities.none { it in SITE_MOD_CAPABILITIES }) {
        return if (value == null) ModCheck.Ok(emptyList()) else ModCheck.Refused(ModProblem.BAD_MANIFEST)
    }
    val hosts = modHostsOf(value) ?: return ModCheck.Refused(ModProblem.BAD_MANIFEST)
    return if (hosts.any(::isBlockedModHost)) ModCheck.Refused(ModProblem.BLOCKED_SITE) else ModCheck.Ok(hosts)
}

/** The page script's path inside `script/` for a page-script mod, null for any other mod. */
private fun userscriptOf(
    json: JSONObject,
    capabilities: Set<ModCapability>,
): ModCheck<String?> {
    if (ModCapability.USERSCRIPT !in capabilities) return ModCheck.Ok(null)
    val path = (json.opt("userscript") ?: DEFAULT_USERSCRIPT) as? String
    return if (path != null && isUserscriptPath(path)) ModCheck.Ok(path) else ModCheck.Refused(ModProblem.BAD_SCRIPT)
}

/** The widget's page, or null when `widgetEntry` is not a plain `.html` path inside `widget/`. */
private fun widgetEntryOf(json: JSONObject): String? {
    val entry = json.opt("widgetEntry") ?: DEFAULT_WIDGET_ENTRY
    return (entry as? String)?.takeIf(::isWidgetEntry)
}

internal const val WIDGET_FOLDER = "widget"
internal const val DEFAULT_WIDGET_ENTRY = "$WIDGET_FOLDER/index.html"

/** An `.html` page inside the mod's `widget/` folder, named with plain parts only. */
internal fun isWidgetEntry(entry: String): Boolean = isWidgetPath(entry) && entry.endsWith(".html")

/** A file inside the mod's `widget/` folder, named with plain parts only: no `..`, no hidden files, no odd characters. */
internal fun isWidgetPath(path: String): Boolean {
    val parts = path.split('/')
    return parts.size >= 2 &&
        parts.first() == WIDGET_FOLDER &&
        path.length <= 200 &&
        parts.all { it.isNotEmpty() && it != "." && it != ".." && !it.startsWith('.') && WIDGET_PART.matches(it) }
}

private val WIDGET_PART = Regex("^[A-Za-z0-9._-]+$")

/** Every item as a string, or null when one is not a string. */
internal fun JSONArray.strings(): List<String>? = (0 until length()).map { opt(it) as? String ?: return null }
