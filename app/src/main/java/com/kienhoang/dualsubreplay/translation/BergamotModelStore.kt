package com.kienhoang.dualsubreplay.translation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal const val BERGAMOT_MODELS_DIRECTORY = "translation-models"

/**
 * Downloads Mozilla's free translation models on demand and keeps them in app
 * storage. Only model files are fetched; subtitle text never leaves the device.
 */
internal class BergamotModelStore(
    private val directory: File,
    private val client: OkHttpClient = defaultClient(),
    private val catalogUrl: String = BERGAMOT_CATALOG_URL,
    private val attachmentBaseUrl: String = BERGAMOT_ATTACHMENT_BASE_URL,
) {
    @Volatile
    private var catalog: Map<BergamotPair, BergamotModel>? = null
    private val pairLocks = mutableMapOf<BergamotPair, Mutex>()

    /** Files whose SHA-256 was checked since the app started, so each is read in full only once. */
    private val verifiedFiles: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun pairLock(pair: BergamotPair): Mutex = synchronized(pairLocks) { pairLocks.getOrPut(pair) { Mutex() } }

    /** Returns the model's local config, downloading any missing or damaged file first. */
    suspend fun prepare(
        pair: BergamotPair,
        onDownloadingChange: ((Boolean) -> Unit)? = null,
    ): String =
        // One download per pair at a time: a settings download and a caption translation may ask together.
        pairLock(pair).withLock { prepareUnlocked(pair, onDownloadingChange) }

    private suspend fun prepareUnlocked(
        pair: BergamotPair,
        onDownloadingChange: ((Boolean) -> Unit)?,
    ): String =
        withContext(Dispatchers.IO) {
            // A model on this device keeps working offline, even after Mozilla lists a newer version.
            installedModel(pair)?.let { installed ->
                if (damagedOrMissing(installed).isEmpty()) return@withContext localConfig(installed)
            }
            val model =
                loadCatalog()[pair]
                    ?: throw IllegalArgumentException("No offline model translates ${pair.source} to ${pair.target}.")
            val pairDirectory = modelDirectory(model).apply { mkdirs() }
            val missing = damagedOrMissing(model)
            if (missing.isNotEmpty()) {
                onDownloadingChange?.invoke(true)
                try {
                    missing.forEach { download(it, File(pairDirectory, it.name)) }
                } finally {
                    onDownloadingChange?.invoke(false)
                }
                removeOtherVersions(pair, keep = pairDirectory)
            }
            writeAtomically(File(pairDirectory, INSTALLED_FILE), installedModelJson(model))
            localConfig(model)
        }

    private fun modelDirectory(model: BergamotModel) = File(directory, "${model.pair.key}/${model.version}")

    private fun localConfig(model: BergamotModel): String {
        val pairDirectory = modelDirectory(model)
        return bergamotModelConfig(
            modelPath = File(pairDirectory, model.model.name).absolutePath,
            lexicalShortlistPath = File(pairDirectory, model.lexicalShortlist.name).absolutePath,
            sourceVocabularyPath = File(pairDirectory, model.sourceVocabulary.name).absolutePath,
            targetVocabularyPath = File(pairDirectory, model.targetVocabulary.name).absolutePath,
        )
    }

    /** The newest version of [pair] that finished downloading, or null when there is none. */
    private fun installedModel(pair: BergamotPair): BergamotModel? =
        File(directory, pair.key)
            .listFiles()
            .orEmpty()
            .mapNotNull { versionDirectory ->
                val installed = File(versionDirectory, INSTALLED_FILE)
                if (!installed.isFile) return@mapNotNull null
                runCatching { parseInstalledModel(pair, versionDirectory.name, installed.readText()) }.getOrNull()
            }.maxWithOrNull { left, right -> compareModelVersions(left.version, right.version) }

    /**
     * Files of [model] to download again. The engine can close the app on a damaged file, so each file's
     * SHA-256 is checked once before its first use after the app starts, not only its size.
     */
    private suspend fun damagedOrMissing(model: BergamotModel): List<BergamotFile> {
        val pairDirectory = modelDirectory(model)
        return model.files.filterNot { expected ->
            val file = File(pairDirectory, expected.name)
            file.isComplete(expected) && (file.path in verifiedFiles || file.matches(expected))
        }
    }

    private suspend fun File.matches(expected: BergamotFile): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val matches = digest.hex().equals(expected.sha256, ignoreCase = true)
        if (matches) verifiedFiles += path
        return matches
    }

    private fun MessageDigest.hex(): String = digest().joinToString("") { "%02x".format(it) }

    /**
     * Checks disk only (no network) for whether [pair] already has a downloaded model on this device.
     * Used by Settings → Languages on this device and the downloading status indicator so they work offline.
     */
    suspend fun isDownloadedLocally(pair: BergamotPair): Boolean =
        withContext(Dispatchers.IO) {
            installedModel(pair)?.let { installed ->
                val pairDirectory = modelDirectory(installed)
                if (installed.files.all { File(pairDirectory, it.name).isComplete(it) }) return@withContext true
            }
            val cachedCatalog = loadCachedCatalogOnly()
            if (cachedCatalog != null) {
                val model = cachedCatalog[pair] ?: return@withContext false
                val pairDirectory = File(directory, "${pair.key}/${model.version}")
                return@withContext model.files.all { File(pairDirectory, it.name).isComplete(it) }
            }
            val pairRoot = File(directory, pair.key)
            val versions = pairRoot.listFiles()?.filter(File::isDirectory).orEmpty()
            versions.any { versionDir ->
                val files = versionDir.listFiles().orEmpty().filter { it.isFile && it.length() > 0 && !it.name.endsWith(".part") }
                files.any { it.name.startsWith("model.") } &&
                    files.any { it.name.startsWith("lex.") } &&
                    files.any { it.name.endsWith(".spm") }
            }
        }

    /** Deletes every downloaded version of [pair]. */
    suspend fun remove(pair: BergamotPair) {
        pairLock(pair).withLock {
            withContext(Dispatchers.IO) {
                val pairRoot = File(directory, pair.key)
                verifiedFiles.removeAll { File(it).startsWith(pairRoot) }
                pairRoot.deleteRecursively()
            }
        }
    }

    private fun loadCachedCatalogOnly(): Map<BergamotPair, BergamotModel>? {
        catalog?.let { return it }
        val cached = File(directory, CATALOG_FILE)
        if (!cached.isFile) return null
        val fresh = System.currentTimeMillis() - cached.lastModified() < CATALOG_MAX_AGE_MS
        return runCatching {
            parseBergamotCatalog(cached.readText(), attachmentBaseUrl).also { if (fresh) catalog = it }
        }.getOrNull()
    }

    private fun loadCatalog(): Map<BergamotPair, BergamotModel> {
        catalog?.let { return it }
        val cached = File(directory, CATALOG_FILE)
        val fresh = cached.isFile && System.currentTimeMillis() - cached.lastModified() < CATALOG_MAX_AGE_MS
        if (fresh) parseCachedCatalog(cached)?.let { return it.also { parsed -> catalog = parsed } }
        // Parse before saving: an unreadable reply must not replace a good list for the next seven days.
        val parsed =
            try {
                val json = fetchCatalog()
                parseBergamotCatalog(json, attachmentBaseUrl)
                    .ifEmpty { throw IOException("The translation model list could not be read.") }
                    .also { writeAtomically(cached, json) }
            } catch (error: IOException) {
                parseCachedCatalog(cached) ?: throw error
            } catch (error: JSONException) {
                parseCachedCatalog(cached) ?: throw IOException("The translation model list could not be read.", error)
            }
        return parsed.also { catalog = it }
    }

    private fun parseCachedCatalog(cached: File): Map<BergamotPair, BergamotModel>? {
        if (!cached.isFile) return null
        return runCatching { parseBergamotCatalog(cached.readText(), attachmentBaseUrl) }.getOrNull()?.ifEmpty { null }
    }

    private fun fetchCatalog(): String {
        val request = Request.Builder().url(catalogUrl).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The translation model list could not be loaded (${response.code}).")
            return response.body.string().ifBlank { throw IOException("The translation model list was empty.") }
        }
    }

    private suspend fun download(
        file: BergamotFile,
        destination: File,
    ) {
        val partial = File(destination.parentFile, destination.name + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        var totalRead = 0L
        try {
            client.newCall(Request.Builder().url(file.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("A translation model download failed (${response.code}).")
                response.body.byteStream().use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            totalRead += read
                            digest.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                        }
                        // Reach storage before the rename, so a sudden power loss can't leave an empty file.
                        output.fd.sync()
                    }
                }
            }
        } catch (error: Throwable) {
            partial.delete()
            throw error
        }
        val actual = digest.hex()
        if (totalRead != file.size || !actual.equals(file.sha256, ignoreCase = true)) {
            partial.delete()
            throw IOException("A downloaded translation model was damaged. Retry to download it again.")
        }
        if (destination.exists()) destination.delete()
        if (!partial.renameTo(destination)) {
            partial.delete()
            throw IOException("A translation model could not be saved.")
        }
        verifiedFiles += destination.path
    }

    private fun removeOtherVersions(
        pair: BergamotPair,
        keep: File,
    ) {
        File(directory, pair.key).listFiles()?.filter { it != keep }?.forEach { it.deleteRecursively() }
    }

    private fun File.isComplete(expected: BergamotFile): Boolean = isFile && length() == expected.size

    private fun writeAtomically(
        file: File,
        text: String,
    ) {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, file.name + ".tmp")
        temporary.writeText(text)
        if (file.exists()) file.delete()
        temporary.renameTo(file)
    }

    private companion object {
        const val CATALOG_FILE = "catalog.json"
        const val INSTALLED_FILE = "installed.json"
        const val CATALOG_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
        const val BUFFER_BYTES = 64 * 1024

        fun defaultClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
    }
}
