package com.kienhoang.dualsubreplay.mods

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal const val MANIFEST = "manifest.json"
internal const val THEME_FILE = "theme.json"
internal const val ACTIONS_FILE = "actions.json"
private const val STATE_FILE = ".state.json"
private const val SITES_FILE = ".sites.json"

/** A mod as read from its folder, with what the store remembers for it. */
internal data class InstalledMod(
    val manifest: ModManifest,
    val theme: ModTheme? = null,
    val actions: List<ModAction> = emptyList(),
    val siteAdapter: ModSiteAdapter? = null,
    val enabled: Boolean = true,
    /** The manifest's sites that the learner allowed; page scripts run on these and nowhere else. */
    val allowedHosts: Set<String> = emptySet(),
    /** Why the mod no longer reads; such a mod stays off until it is added again or removed. */
    val problem: ModProblem? = null,
)

/**
 * Installed mods under `noBackupFilesDir/explore/mods/<mod-id>/` (never backed up), plus one `.state.json` with each
 * mod's on/off switch. Reading never throws: a mod that no longer reads shows as off with its problem.
 */
internal class ModStore(
    val dir: File,
    val appVersion: Int,
) {
    fun installed(): List<InstalledMod> {
        val state = readState()
        val sites = readJson(SITES_FILE)
        return dir
            .listFiles()
            .orEmpty()
            .filter { it.isDirectory && MOD_ID.matches(it.name) }
            .map { folder ->
                when (val read = runCatching { readMod(folder, appVersion) }.getOrElse { ModCheck.Refused(ModProblem.FAILED) }) {
                    is ModCheck.Ok ->
                        read.value.copy(
                            enabled = state.optBoolean(folder.name, true),
                            allowedHosts =
                                sites
                                    .optJSONArray(folder.name)
                                    ?.strings()
                                    .orEmpty()
                                    .toSet() intersect
                                    read.value.manifest.hosts
                                        .toSet(),
                        )
                    is ModCheck.Refused ->
                        InstalledMod(
                            ModManifest(id = folder.name, name = folder.name, version = "?", capabilities = emptySet()),
                            enabled = false,
                            problem = read.problem,
                        )
                }
            }.sortedBy { it.manifest.name.lowercase() }
    }

    fun setEnabled(
        id: String,
        enabled: Boolean,
    ) {
        val state = readState()
        state.put(id, enabled)
        if (enabled) keepOneThemeOn(state, id)
        writeState(state)
    }

    /** A newly added mod starts on; one with a theme turns the other theme mods off. */
    internal fun afterInstall(mod: InstalledMod) {
        setEnabled(mod.manifest.id, true)
    }

    fun remove(id: String) {
        if (!MOD_ID.matches(id)) return
        File(dir, id).deleteRecursively()
        val state = readState()
        state.remove(id)
        writeState(state)
        setAllowedHosts(id, emptySet())
    }

    /**
     * The sites the learner allowed for a page-script mod. Only sites the installed manifest names are kept, so an
     * update that drops a site drops its yes too, and one that adds a site asks again.
     */
    fun setAllowedHosts(
        id: String,
        hosts: Set<String>,
    ) {
        if (!MOD_ID.matches(id)) return
        val named =
            installed()
                .firstOrNull { it.manifest.id == id }
                ?.manifest
                ?.hosts
                .orEmpty()
        val sites = readJson(SITES_FILE)
        val kept = hosts.filter { it in named && !isBlockedModHost(it) }
        if (kept.isEmpty()) sites.remove(id) else sites.put(id, JSONArray(kept.sorted()))
        writeJson(SITES_FILE, sites)
    }

    /** Reset mod appearance: every mod with a theme goes off; chips and widgets stay. */
    fun turnOffThemes() {
        val state = readState()
        installed().filter { it.theme != null }.forEach { state.put(it.manifest.id, false) }
        writeState(state)
    }

    fun turnOffAll() {
        val state = readState()
        installed().forEach { state.put(it.manifest.id, false) }
        writeState(state)
    }

    private fun keepOneThemeOn(
        state: JSONObject,
        id: String,
    ) {
        val mods = installed()
        if (mods.firstOrNull { it.manifest.id == id }?.theme == null) return
        mods.filter { it.theme != null && it.manifest.id != id }.forEach { state.put(it.manifest.id, false) }
    }

    private fun readState(): JSONObject = readJson(STATE_FILE)

    private fun writeState(state: JSONObject) = writeJson(STATE_FILE, state)

    private fun readJson(name: String): JSONObject = runCatching { JSONObject(File(dir, name).readText()) }.getOrNull() ?: JSONObject()

    private fun writeJson(
        name: String,
        json: JSONObject,
    ) {
        dir.mkdirs()
        val temp = File(dir, "$name.tmp")
        temp.writeText(json.toString())
        if (!temp.renameTo(File(dir, name))) temp.delete()
    }
}

/** Reads and checks a mod folder: its manifest, and each JSON file its capabilities declare. */
internal fun readMod(
    folder: File,
    appVersion: Int,
    folderIsId: Boolean = true,
): ModCheck<InstalledMod> {
    val manifestFile = File(folder, MANIFEST)
    if (!manifestFile.isFile) return ModCheck.Refused(ModProblem.NOT_A_MOD)
    val manifest =
        when (val read = parseModManifest(manifestFile.readText(), appVersion)) {
            is ModCheck.Refused -> return read
            is ModCheck.Ok -> read.value
        }
    if (folderIsId && manifest.id != folder.name) return ModCheck.Refused(ModProblem.BAD_MANIFEST)
    val theme =
        if (ModCapability.THEME in manifest.capabilities) {
            val file = File(folder, THEME_FILE).takeIf { it.isFile } ?: return ModCheck.Refused(ModProblem.BAD_THEME)
            when (val read = parseModTheme(file.readText())) {
                is ModCheck.Refused -> return read
                is ModCheck.Ok -> read.value
            }
        } else {
            null
        }
    val actions =
        if (ModCapability.ACTIONS in manifest.capabilities) {
            val file = File(folder, ACTIONS_FILE).takeIf { it.isFile } ?: return ModCheck.Refused(ModProblem.BAD_ACTIONS)
            when (val read = parseModActions(file.readText())) {
                is ModCheck.Refused -> return read
                is ModCheck.Ok -> read.value
            }
        } else {
            emptyList()
        }
    manifest.widgetEntry?.let { entry ->
        if (!File(folder, entry).isFile) return ModCheck.Refused(ModProblem.BAD_WIDGET)
    }
    manifest.userscript?.let { path ->
        val file = File(folder, path)
        if (!file.isFile || file.length() > MAX_USERSCRIPT_BYTES) return ModCheck.Refused(ModProblem.BAD_SCRIPT)
    }
    val siteAdapter =
        if (ModCapability.SITE_ADAPTER in manifest.capabilities) {
            val file = File(folder, SITE_ADAPTER_FILE).takeIf { it.isFile } ?: return ModCheck.Refused(ModProblem.BAD_ADAPTER)
            when (val read = parseSiteAdapter(file.readText(), manifest.hosts)) {
                is ModCheck.Refused -> return read
                is ModCheck.Ok -> read.value
            }
        } else {
            null
        }
    return ModCheck.Ok(InstalledMod(manifest, theme, actions, siteAdapter))
}
