package com.kienhoang.dualsubreplay.translation

import com.kienhoang.dualsubreplay.data.BackgroundMemory
import com.kienhoang.dualsubreplay.data.Releasable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.locks.ReentrantLock

/**
 * Manages Mozilla Bergamot models on disk and in native memory for the extra offline languages
 * ([BERGAMOT_EXTRA_LANGUAGES]). Implements [Releasable] and registers with [BackgroundMemory] so
 * native models (~35–70 MB) are freed as soon as Android backgrounds the app.
 */
internal class BergamotTranslator(
    private val store: BergamotModelStore,
    private val engine: BergamotEngine = BergamotNative.engine,
    registerMemory: Boolean = true,
) : Releasable {
    constructor(modelDirectory: File) : this(BergamotModelStore(modelDirectory))

    private val prepareMutex = Mutex()
    private val nativeLock = ReentrantLock()
    private val loadedModels = LinkedHashMap<BergamotPair, Long>()

    @Volatile
    private var releasePending = false

    init {
        if (registerMemory) BackgroundMemory.register(this)
    }

    /** Downloads [pairs] to disk if needed, without occupying native RAM before a line is translated. */
    suspend fun preparePairs(
        pairs: List<BergamotPair>,
        onDownloadingChange: ((Boolean) -> Unit)? = null,
    ) {
        if (pairs.isEmpty()) return
        pairs.forEach { store.prepare(it, onDownloadingChange) }
    }

    /** Translates [text] through 1 or 2 Bergamot pairs (direct to/from English, or pivot through English). */
    suspend fun translate(
        pairs: List<BergamotPair>,
        text: String,
        onDownloadingChange: ((Boolean) -> Unit)? = null,
    ): String {
        if (text.isBlank() || pairs.isEmpty()) return text
        return prepareMutex.withLock {
            val configs = pairs.map { pair -> pair to store.prepare(pair, onDownloadingChange) }
            withContext(Dispatchers.Default) {
                nativeLock.lock()
                try {
                    val handles = configs.map { (pair, config) -> ensureLoadedLocked(pair, config, keep = pairs) }
                    val input = arrayOf(text)
                    val output =
                        if (handles.size == 1) {
                            engine.translate(handles[0], input)
                        } else {
                            engine.pivot(handles[0], handles[1], input)
                        }
                    output.firstOrNull().orEmpty()
                } finally {
                    if (releasePending) releaseAllModelsLocked()
                    nativeLock.unlock()
                }
            }
        }
    }

    /** Whether [languageCode] has at least one direction downloaded (or both when [requireBoth] is true). */
    suspend fun isLanguageDownloaded(
        languageCode: String,
        requireBoth: Boolean = false,
    ): Boolean {
        val pairs = pairsForLanguage(languageCode)
        return if (requireBoth) {
            pairs.all { store.isDownloadedLocally(it) }
        } else {
            pairs.any { store.isDownloadedLocally(it) }
        }
    }

    /** Whether [pair] already exists on disk. */
    suspend fun isPairDownloaded(pair: BergamotPair): Boolean = store.isDownloadedLocally(pair)

    /** Downloads both English directions for [languageCode] now (Settings → Languages on this device). */
    suspend fun downloadLanguage(languageCode: String) {
        val pairs = pairsForLanguage(languageCode)
        pairs.forEach { store.prepare(it, null) }
    }

    /** Releases native handles for [languageCode] and deletes its model files on disk. */
    suspend fun removeLanguage(languageCode: String) {
        val pairs = pairsForLanguage(languageCode)
        prepareMutex.withLock {
            nativeLock.lock()
            try {
                pairs.forEach { pair ->
                    loadedModels.remove(pair)?.let(engine::releaseModel)
                }
            } finally {
                nativeLock.unlock()
            }
            pairs.forEach { store.remove(it) }
        }
    }

    /**
     * Frees all loaded native models without blocking the main thread. If a translation call holds
     * [nativeLock], sets [releasePending] so it frees models immediately on completion.
     */
    override fun releaseMemory() {
        releasePending = true
        if (nativeLock.tryLock()) {
            try {
                releaseAllModelsLocked()
            } finally {
                nativeLock.unlock()
            }
        }
    }

    private fun ensureLoadedLocked(
        pair: BergamotPair,
        config: String,
        keep: List<BergamotPair>,
    ): Long {
        loadedModels.remove(pair)?.let { existing ->
            loadedModels[pair] = existing
            return existing
        }
        val stale = loadedModels.keys.filter { it !in keep }
        stale.forEach { key -> loadedModels.remove(key)?.let(engine::releaseModel) }
        val handle = engine.loadModel(config)
        loadedModels[pair] = handle
        return handle
    }

    private fun releaseAllModelsLocked() {
        loadedModels.values.forEach(engine::releaseModel)
        loadedModels.clear()
        releasePending = false
    }

    private fun pairsForLanguage(languageCode: String): List<BergamotPair> {
        val code = TranslationLanguages.normalize(languageCode)
        require(code in BERGAMOT_EXTRA_LANGUAGES) {
            "${TranslationLanguages.displayName(languageCode)} is not available for Mozilla offline translation."
        }
        return listOf(BergamotPair(code, BERGAMOT_PIVOT_LANGUAGE), BergamotPair(BERGAMOT_PIVOT_LANGUAGE, code))
    }
}
