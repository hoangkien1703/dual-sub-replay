package com.kienhoang.dualsubreplay.mods

import com.kienhoang.dualsubreplay.ui.ModTier
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

internal const val MAX_MOD_FILES = 50
internal const val MAX_MOD_BYTES = 5L * 1024 * 1024
internal const val MAX_MOD_FILE_BYTES = 2L * 1024 * 1024

/** The only file types a mod may hold: data, web files for widgets, pictures and fonts. Never app code. */
internal val MOD_FILE_TYPES = setOf("json", "html", "css", "js", "svg", "png", "webp", "txt", "woff2")

internal sealed interface ModImportResult {
    data class Installed(
        val mod: InstalledMod,
        val replaced: Boolean,
    ) : ModImportResult

    data class Refused(
        val problem: ModProblem,
        val neededTier: ModTier? = null,
    ) : ModImportResult
}

/**
 * Unpacks a `.dsrmod` or `.zip` into a staging folder with every guard of the spec's section 5.2 (paths, counts,
 * sizes measured while inflating, file types), checks its manifest and JSON files, and only then swaps it into
 * `<modsDir>/<mod-id>/`. A refused or failed import leaves the installed copy exactly as it was.
 */
internal class ModArchiveImporter(
    private val store: ModStore,
) {
    fun import(
        input: InputStream,
        tier: ModTier,
    ): ModImportResult {
        val modsDir = store.dir.apply { mkdirs() }
        val staging = File(modsDir, ".staging-${UUID.randomUUID()}")
        return try {
            unpack(input, staging)?.let { return ModImportResult.Refused(it) }
            val root = modRoot(staging) ?: return ModImportResult.Refused(ModProblem.NOT_A_MOD)
            val checked =
                when (val read = readMod(root, store.appVersion, folderIsId = false)) {
                    is ModCheck.Refused -> return ModImportResult.Refused(read.problem)
                    is ModCheck.Ok -> read.value
                }
            if (!tier.allows(checked.manifest.tier)) {
                return ModImportResult.Refused(ModProblem.NEEDS_TIER, checked.manifest.tier)
            }
            val replaced = File(modsDir, checked.manifest.id).exists()
            if (!swapIn(root, File(modsDir, checked.manifest.id))) return ModImportResult.Refused(ModProblem.FAILED)
            store.afterInstall(checked)
            ModImportResult.Installed(store.installed().first { it.manifest.id == checked.manifest.id }, replaced)
        } catch (_: java.io.IOException) {
            ModImportResult.Refused(ModProblem.NOT_A_MOD)
        } catch (_: IllegalArgumentException) {
            ModImportResult.Refused(ModProblem.NOT_A_MOD)
        } finally {
            staging.deleteRecursively()
        }
    }

    /** Extracts into [staging], or the problem that stopped it. */
    private fun unpack(
        input: InputStream,
        staging: File,
    ): ModProblem? {
        staging.mkdirs()
        val stagingPath = staging.canonicalPath + File.separator
        var files = 0
        var total = 0L
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (entry.isDirectory || isSystemClutter(name)) continue
                if (!isSafeEntryName(name)) return ModProblem.UNSAFE_PATH
                if (name.substringAfterLast('.', "").lowercase() !in MOD_FILE_TYPES) return ModProblem.BLOCKED_FILE
                if (++files > MAX_MOD_FILES) return ModProblem.TOO_BIG
                val target = File(staging, name)
                if (!target.canonicalPath.startsWith(stagingPath)) return ModProblem.UNSAFE_PATH
                target.parentFile?.mkdirs()
                val written = target.outputStream().use { copyCapped(zip, it, minOf(MAX_MOD_FILE_BYTES, MAX_MOD_BYTES - total)) }
                if (written < 0) return ModProblem.TOO_BIG
                total += written
            }
        }
        return if (files == 0) ModProblem.NOT_A_MOD else null
    }

    /** The folder holding `manifest.json`: the archive's top, or its one folder when someone zipped the folder itself. */
    private fun modRoot(staging: File): File? {
        if (File(staging, MANIFEST).isFile) return staging
        val children = staging.listFiles().orEmpty()
        val only = children.singleOrNull()?.takeIf { it.isDirectory } ?: return null
        return only.takeIf { File(it, MANIFEST).isFile }
    }

    /** Moves the checked mod into place, keeping the old copy until the new one is there. */
    private fun swapIn(
        root: File,
        target: File,
    ): Boolean {
        val old = File(target.parentFile, ".old-${UUID.randomUUID()}")
        val hadOld = target.exists()
        if (hadOld && !target.renameTo(old)) return false
        if (!root.renameTo(target)) {
            if (hadOld) old.renameTo(target)
            return false
        }
        old.deleteRecursively()
        return true
    }
}

/** Files that archive tools add on their own (macOS resource forks, Finder and Explorer leftovers). */
private fun isSystemClutter(name: String): Boolean =
    name.startsWith("__MACOSX/") || name.substringAfterLast('/') in setOf(".DS_Store", "Thumbs.db", "desktop.ini")

/** A plain relative path: no leading slash, no backslash, no empty, `.` or `..` part, no hidden files, no drive letter. */
internal fun isSafeEntryName(name: String): Boolean {
    if (name.isEmpty() || name.length > 200 || name.startsWith("/") || '\\' in name || ':' in name || '\u0000' in name) {
        return false
    }
    return name.split('/').all { part -> part.isNotEmpty() && part != "." && part != ".." && !part.startsWith(".") }
}

/** Copies up to [limit] bytes, counting what actually inflates; -1 when the file is longer. */
private fun copyCapped(
    input: InputStream,
    output: OutputStream,
    limit: Long,
): Long {
    val buffer = ByteArray(8 * 1024)
    var copied = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) return copied
        copied += read
        if (copied > limit) return -1
        output.write(buffer, 0, read)
    }
}
