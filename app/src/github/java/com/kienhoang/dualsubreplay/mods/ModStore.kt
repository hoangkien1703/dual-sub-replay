package com.kienhoang.dualsubreplay.mods

import org.json.JSONObject
import java.io.File

internal const val MANIFEST = "manifest.json"
internal const val THEME_FILE = "theme.json"
internal const val ACTIONS_FILE = "actions.json"
private const val STATE_FILE = ".state.json"

/** A mod as read from its folder, with what the store remembers for it. */
internal data class InstalledMod(
    val manifest: ModManifest,
    val theme: ModTheme? = null,
    val actions: List<ModAction> = emptyList(),
    val enabled: Boolean = true,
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
        return dir
            .listFiles()
            .orEmpty()
            .filter { it.isDirectory && MOD_ID.matches(it.name) }
            .map { folder ->
                when (val read = runCatching { readMod(folder, appVersion) }.getOrElse { ModCheck.Refused(ModProblem.FAILED) }) {
                    is ModCheck.Ok -> read.value.copy(enabled = state.optBoolean(folder.name, true))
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

    private fun readState(): JSONObject = runCatching { JSONObject(File(dir, STATE_FILE).readText()) }.getOrNull() ?: JSONObject()

    private fun writeState(state: JSONObject) {
        dir.mkdirs()
        val temp = File(dir, "$STATE_FILE.tmp")
        temp.writeText(state.toString())
        if (!temp.renameTo(File(dir, STATE_FILE))) temp.delete()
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
    return ModCheck.Ok(InstalledMod(manifest, theme, actions))
}
