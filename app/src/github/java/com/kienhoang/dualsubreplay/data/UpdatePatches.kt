package com.kienhoang.dualsubreplay.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/** One `patches` entry of `update-info.json`: the patch from the release with [fromVersionCode]. */
internal data class UpdateInfoPatch(
    val fromVersionCode: Long,
    val name: String,
    val sha256: String,
    val sizeBytes: Long,
    /** 1 sends each changed file whole; 2 patches inside changed files (owner pick 2026-12-20). */
    val format: Int = PATCH_VERSION,
)

private val PATCH_NAME = Regex("""^update-from-v\d{1,4}\.\d{1,4}\.\d{1,4}\.patch$""")
private val FINE_PATCH_NAME = Regex("""^update-from-v\d{1,4}\.\d{1,4}\.\d{1,4}-v2\.patch$""")
private val HEX_SHA256 = Regex("^[0-9a-f]{64}$")

/** The well-formed `patches` entries; anything odd is left out, and the whole APK is downloaded instead. */
internal fun parseUpdateInfoPatches(patches: JSONArray?): List<UpdateInfoPatch> =
    (0 until (patches?.length() ?: 0)).mapNotNull { index ->
        val entry = patches?.optJSONObject(index) ?: return@mapNotNull null
        val format = entry.optInt("format", PATCH_VERSION)
        val name = entry.optString("name")
        val pattern = if (format == FINE_PATCH_VERSION) FINE_PATCH_NAME else PATCH_NAME
        val nameFits = format in setOf(PATCH_VERSION, FINE_PATCH_VERSION) && pattern.matches(name)
        UpdateInfoPatch(
            fromVersionCode = entry.optLong("from_version_code").takeIf { it > 0 } ?: return@mapNotNull null,
            name = name.takeIf { nameFits } ?: return@mapNotNull null,
            sha256 = entry.optString("sha256").lowercase().takeIf(HEX_SHA256::matches) ?: return@mapNotNull null,
            sizeBytes = entry.optLong("size").takeIf { it in 1..MAX_UPDATE_BYTES } ?: return@mapNotNull null,
            format = format,
        )
    }

/**
 * The patches of release [versionName] that start from [installedVersionCode], best first: the
 * smaller format 2 patch, then the format 1 patch for a phone that cannot rebuild it (owner pick 2026-12-20).
 */
internal fun officialPatchesFor(
    versionName: String,
    patches: List<UpdateInfoPatch>,
    installedVersionCode: Long,
): List<UpdatePatch> =
    patches
        .filter { it.fromVersionCode == installedVersionCode }
        .sortedByDescending { it.format }
        .distinctBy { it.format }
        .map { UpdatePatch("$UPDATE_RELEASES_PAGE_URL/download/v$versionName/${it.name}", it.sha256, it.sizeBytes, it.format) }

/** The best patch of release [versionName] from [installedVersionCode], if it has one. */
internal fun officialPatchFor(
    versionName: String,
    patches: List<UpdateInfoPatch>,
    installedVersionCode: Long,
): UpdatePatch? = officialPatchesFor(versionName, patches, installedVersionCode).firstOrNull()

private val PREVIEW_PATCH = Regex("""^DualSub-Replay-PR(\d+)-build(\d+)-from-build(\d+)(-v2)?\.patch$""")

/** The preview release's patches from build [fromBuild] to build [toBuild] of pull request [pullRequest], best first. */
internal fun previewPatchesFor(
    assets: List<JSONObject>,
    pullRequest: Int,
    fromBuild: Int,
    toBuild: Int,
): List<UpdatePatch> =
    assets
        .mapNotNull { asset ->
            val match = PREVIEW_PATCH.find(asset.optString("name")) ?: return@mapNotNull null
            val (pr, to, from, fine) = match.destructured
            if (pr.toInt() != pullRequest || to.toInt() != toBuild || from.toInt() != fromBuild) return@mapNotNull null
            val format = if (fine.isEmpty()) PATCH_VERSION else FINE_PATCH_VERSION
            val sha256 = sha256Digest(asset.optString("digest")) ?: return@mapNotNull null
            val size = asset.optLong("size").takeIf { it in 1..MAX_UPDATE_BYTES } ?: return@mapNotNull null
            UpdatePatch(
                asset.optString("browser_download_url").takeIf { it.startsWith("https://") } ?: return@mapNotNull null,
                sha256,
                size,
                format,
            )
        }
        .sortedByDescending { it.format }
        .distinctBy { it.format }

/** The best preview patch from build [fromBuild] to build [toBuild] of pull request [pullRequest]. */
internal fun previewPatchFor(
    assets: List<JSONObject>,
    pullRequest: Int,
    fromBuild: Int,
    toBuild: Int,
): UpdatePatch? = previewPatchesFor(assets, pullRequest, fromBuild, toBuild).firstOrNull()

/** The patch does not fit the installed APK, or is damaged; the whole APK is downloaded instead. */
internal class UpdatePatchException(
    message: String,
) : IOException(message)

private val PATCH_MAGIC = "DSRPATCH".toByteArray(Charsets.US_ASCII)
internal const val PATCH_VERSION = 1
internal const val FINE_PATCH_VERSION = 2
private const val OP_END = 0
private const val OP_COPY = 1
private const val OP_DATA = 2
private const val OP_ENTRY = 3
private const val STORED = 0
private const val DEFLATED = 8
private val KINDS = setOf(STORED, DEFLATED)

/** `tools/apk_patch.py` never writes more new bytes than this in one operation. */
private const val MAX_DATA_BYTES = 1 shl 20

/** A file patched inside is unpacked in memory; `tools/apk_patch.py` patches none bigger (MAX_ENTRY_BYTES there). */
private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024

/** Gradle's APK packager compresses with zlib level 6; format 2 makes those bytes again. */
private const val APK_DEFLATE_LEVEL = 6

/**
 * Rebuilds the new APK into [output] from the installed [old] APK and the downloaded [patch], and
 * returns the new APK's SHA-256 in lowercase hex. Throws [UpdatePatchException] when the patch starts
 * from another APK, is damaged, or makes something other than the APK it names.
 */
internal fun applyUpdatePatch(
    old: File,
    patch: File,
    output: File,
): String {
    DataInputStream(BufferedInputStream(patch.inputStream())).use { input ->
        val header = ByteArray(PATCH_MAGIC.size)
        readOrFail(input, header)
        if (!header.contentEquals(PATCH_MAGIC)) throw UpdatePatchException("Not an update patch")
        val version = input.read()
        if (version != PATCH_VERSION && version != FINE_PATCH_VERSION) throw UpdatePatchException("Not an update patch")
        val oldSize = input.readLong()
        val oldHash = ByteArray(32).also { readOrFail(input, it) }
        val newSize = input.readLong()
        val newHash = ByteArray(32).also { readOrFail(input, it) }
        if (newSize !in 0..MAX_UPDATE_BYTES) throw UpdatePatchException("The patch makes too big a file")
        if (old.length() != oldSize || !sha256(old).contentEquals(oldHash)) {
            throw UpdatePatchException("The patch starts from another APK")
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val fine = version == FINE_PATCH_VERSION
        val written =
            RandomAccessFile(old, "r").use { source ->
                BufferedOutputStream(FileOutputStream(output)).use { sink ->
                    runOperations(DataInputStream(InflaterInputStream(input)), source, oldSize, newSize, fine) { bytes, count ->
                        digest.update(bytes, 0, count)
                        sink.write(bytes, 0, count)
                    }
                }
            }
        if (written != newSize || !digest.digest().contentEquals(newHash)) {
            throw UpdatePatchException("The patched APK is not the one the patch names")
        }
        return newHash.joinToString("") { "%02x".format(it) }
    }
}

/** Plays the patch's operations, handing each piece of the new APK to [write]; returns its length. */
private fun runOperations(
    ops: DataInputStream,
    source: RandomAccessFile,
    oldSize: Long,
    newSize: Long,
    fine: Boolean,
    write: (ByteArray, Int) -> Unit,
): Long {
    val buffer = ByteArray(64 * 1024)
    var written = 0L
    while (true) {
        val length: Long
        when (ops.read()) {
            OP_END -> return written
            OP_COPY -> {
                val offset = ops.readLong()
                length = ops.readLong()
                if (offset < 0 || length < 0 || offset > oldSize - length) throw UpdatePatchException("The patch copies past the old APK")
                if (length > newSize - written) throw UpdatePatchException("The patch makes a bigger APK than it says")
                source.seek(offset)
                copy(length, buffer, { size -> source.readFully(buffer, 0, size) }, write)
            }
            OP_DATA -> {
                length = ops.readInt().toLong()
                if (length !in 0..MAX_DATA_BYTES) throw UpdatePatchException("Damaged patch")
                if (length > newSize - written) throw UpdatePatchException("The patch makes a bigger APK than it says")
                copy(length, buffer, { size -> readOrFail(ops, buffer, size) }, write)
            }
            OP_ENTRY -> {
                if (!fine) throw UpdatePatchException("Damaged patch")
                length = patchedEntry(ops, source, oldSize, newSize - written, write)
            }
            else -> throw UpdatePatchException("Damaged patch")
        }
        written += length
    }
}

/**
 * Plays one format 2 operation (see `tools/apk_patch.py`): unpacks a file of the old APK, applies
 * the bsdiff-style steps to its bytes, compresses the result again when the new file is deflated,
 * and hands it to [write]. Returns its length, at most [room]. The whole APK's SHA-256 is still
 * checked afterwards, so a phone whose zlib compresses differently only falls back to format 1.
 */
private fun patchedEntry(
    ops: DataInputStream,
    source: RandomAccessFile,
    oldApkSize: Long,
    room: Long,
    write: (ByteArray, Int) -> Unit,
): Long {
    val entry = readEntryOperation(ops, oldApkSize, room)
    val old = oldEntry(source, entry.oldStart, entry.oldLength, entry.oldKind, entry.oldSize)
    val raw = ByteArray(entry.size)
    applySteps(ops, old, raw, entry.steps)
    val made = if (entry.kind == STORED) raw else deflateLikeApkPackager(raw)
    if (made.size.toLong() != entry.length) throw UpdatePatchException("The patched APK is not the one the patch names")
    write(made, made.size)
    return entry.length
}

/** One format 2 operation's fields, checked; sizes are of the unpacked files, lengths as stored in the APKs. */
private class EntryOperation(
    val oldStart: Long,
    val oldLength: Long,
    val oldKind: Int,
    val kind: Int,
    val oldSize: Int,
    val size: Int,
    val length: Long,
    val steps: Int,
)

private fun readEntryOperation(
    ops: DataInputStream,
    oldApkSize: Long,
    room: Long,
): EntryOperation {
    val oldStart = ops.readLong()
    val oldLength = ops.readLong()
    val oldKind = ops.read()
    val kind = ops.read()
    val oldSize = ops.readLong()
    val size = ops.readLong()
    val length = ops.readLong()
    val steps = ops.readInt()
    if (oldStart < 0 || oldLength < 0 || oldStart > oldApkSize - oldLength) throw UpdatePatchException("The patch copies past the old APK")
    if (length < 0 || length > room) throw UpdatePatchException("The patch makes a bigger APK than it says")
    val known = oldKind in KINDS && kind in KINDS && oldSize in 0..MAX_ENTRY_BYTES && size in 0..MAX_ENTRY_BYTES
    val storedFits = (oldKind != STORED || oldLength == oldSize) && (kind != STORED || length == size)
    if (!known || !storedFits || steps < 0 || steps > size + 1) throw UpdatePatchException("Damaged patch")
    return EntryOperation(oldStart, oldLength, oldKind, kind, oldSize.toInt(), size.toInt(), length, steps)
}

/**
 * Fills [raw] from the [count] steps that follow in [ops]: first every step's added bytes, each on
 * top of the [old] bytes it lines up with, then every step's new bytes in the gaps between them.
 */
private fun applySteps(
    ops: DataInputStream,
    old: ByteArray,
    raw: ByteArray,
    count: Int,
) {
    val adds = IntArray(count)
    val copies = IntArray(count)
    val seeks = LongArray(count)
    for (step in 0 until count) {
        adds[step] = ops.readInt()
        copies[step] = ops.readInt()
        seeks[step] = ops.readLong()
        if (adds[step] < 0 || copies[step] < 0) throw UpdatePatchException("Damaged patch")
    }
    var position = 0L
    var at = 0L
    for (step in 0 until count) {
        val add = adds[step]
        if (at < 0 || at > old.size - add.toLong() || position + add + copies[step] > raw.size) throw UpdatePatchException("Damaged patch")
        val start = position.toInt()
        val from = at.toInt()
        readOrFail(ops, raw, add, start)
        for (offset in 0 until add) raw[start + offset] = (raw[start + offset] + old[from + offset]).toByte()
        position += add.toLong() + copies[step]
        at += add.toLong() + seeks[step]
    }
    if (position != raw.size.toLong()) throw UpdatePatchException("Damaged patch")
    position = 0L
    for (step in 0 until count) {
        position += adds[step]
        readOrFail(ops, raw, copies[step], position.toInt())
        position += copies[step]
    }
}

/** The unpacked bytes of the old APK's file at [start]. */
private fun oldEntry(
    source: RandomAccessFile,
    start: Long,
    length: Long,
    kind: Int,
    size: Int,
): ByteArray {
    if (length > 2L * MAX_ENTRY_BYTES) throw UpdatePatchException("Damaged patch")
    val stored = ByteArray(length.toInt())
    source.seek(start)
    source.readFully(stored)
    if (kind == STORED) return stored
    // One byte of room more than the file needs shows a file that unpacks bigger than it says.
    val raw = ByteArray(size + 1)
    var filled = 0
    val inflater = Inflater(true)
    try {
        inflater.setInput(stored)
        while (!inflater.finished() && filled <= size) {
            val count = inflater.inflate(raw, filled, raw.size - filled)
            if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            filled += count
        }
        if (!inflater.finished() || filled != size) throw UpdatePatchException("The patch starts from another APK")
    } catch (_: DataFormatException) {
        throw UpdatePatchException("The patch starts from another APK")
    } finally {
        inflater.end()
    }
    return raw.copyOf(size)
}

/** [raw] compressed as Gradle's APK packager does: zlib level 6, raw deflate. */
internal fun deflateLikeApkPackager(raw: ByteArray): ByteArray {
    val deflater = Deflater(APK_DEFLATE_LEVEL, true)
    val output = ByteArrayOutputStream(raw.size / 2 + 64)
    try {
        deflater.setInput(raw)
        deflater.finish()
        val buffer = ByteArray(64 * 1024)
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            output.write(buffer, 0, count)
        }
    } finally {
        deflater.end()
    }
    return output.toByteArray()
}

private inline fun copy(
    length: Long,
    buffer: ByteArray,
    read: (Int) -> Unit,
    write: (ByteArray, Int) -> Unit,
) {
    var left = length
    while (left > 0) {
        val size = minOf(left, buffer.size.toLong()).toInt()
        read(size)
        write(buffer, size)
        left -= size
    }
}

private fun readOrFail(
    input: DataInputStream,
    into: ByteArray,
    size: Int = into.size,
    offset: Int = 0,
) {
    try {
        input.readFully(into, offset, size)
    } catch (_: EOFException) {
        throw UpdatePatchException("The patch ends too early")
    }
}

private fun sha256(file: File): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest()
}
