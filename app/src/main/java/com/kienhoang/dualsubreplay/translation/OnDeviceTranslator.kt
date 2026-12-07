package com.kienhoang.dualsubreplay.translation

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class OnDeviceTranslator(
    cacheDirectory: File? = null,
) {
    private val diskCache = cacheDirectory?.let { TranslationDiskCache(it) }
    private val cache = TranslationCache()
    private val modelDownloadMutex = Mutex()
    private val preparedPairs = mutableSetOf<String>()
    private val modelManager by lazy { RemoteModelManager.getInstance() }

    /**
     * Downloads the translation model ahead of time. First-launch onboarding can
     * call this while the user is still reading the guide so the first video does
     * not appear to sit on "Translating…" while ML Kit fetches its model.
     */
    suspend fun prepare(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        onDownloadingChange: DownloadingChange? = null,
    ) {
        val languages = resolveLanguages(sourceLanguageCode, targetLanguageCode)
        if (languages.source == languages.target) return
        val translator = newTranslator(languages)
        try {
            ensureModelReady(languages, translator, onDownloadingChange)
        } finally {
            translator.close()
        }
    }

    suspend fun translateSingle(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        text: String,
    ): String = withSession(sourceLanguageCode, targetLanguageCode) { translate -> translate(text) }

    /** One client for the playback session, opened lazily only on a cache miss. */
    internal suspend fun <T> withSession(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        onDownloadingChange: DownloadingChange? = null,
        block: suspend (suspend (String) -> String) -> T,
    ): T {
        val languages = resolveLanguages(sourceLanguageCode, targetLanguageCode)
        var client: Translator? = null
        try {
            return block { text ->
                if (text.isBlank() || languages.source == languages.target) {
                    text
                } else {
                    val cached =
                        cache.get(languages.source, languages.target, text)
                            ?: withContext(Dispatchers.IO) { diskCache?.get(languages.source, languages.target, text) }
                    if (cached != null) {
                        cache.put(languages.source, languages.target, text, cached)
                        cached
                    } else {
                        // Keep the client only once its model is ready, so a retry downloads it again.
                        val active =
                            client ?: newTranslator(languages).also { created ->
                                try {
                                    ensureModelReady(languages, created, onDownloadingChange)
                                } catch (error: Throwable) {
                                    created.close()
                                    throw error
                                }
                                client = created
                            }
                        val translated = active.translate(text).awaitResult()
                        cache.put(languages.source, languages.target, text, translated)
                        withContext(Dispatchers.IO) { diskCache?.put(languages.source, languages.target, text, translated) }
                        translated
                    }
                }
            }
        } finally {
            client?.close()
        }
    }

    suspend fun translateAll(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        texts: List<String>,
        onDownloadingChange: DownloadingChange? = null,
        onTranslation: suspend (index: Int, translatedText: String) -> Unit,
    ) = withSession(sourceLanguageCode, targetLanguageCode, onDownloadingChange) { translate ->
        texts.forEachIndexed { index, text ->
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            onTranslation(index, translate(text))
        }
    }

    /** Both languages have an ML Kit model, so this pair can translate on the device. */
    fun supports(
        sourceLanguageCode: String,
        targetLanguageCode: String,
    ): Boolean =
        TranslateLanguage.fromLanguageTag(TranslationLanguages.normalize(sourceLanguageCode)) != null &&
            onDeviceTarget(targetLanguageCode) != null

    /** The app languages whose model this build can download. English is built in, so it is not listed. */
    suspend fun downloadableLanguages(): List<String> =
        TranslationLanguages.all
            .map(TranslationLanguageOption::code)
            .filter { it != TranslateLanguage.ENGLISH && onDeviceTarget(it) != null }

    /** The app languages whose model is on this device, English excluded. */
    suspend fun downloadedLanguages(): Set<String> =
        modelManager
            .getDownloadedModels(TranslateRemoteModel::class.java)
            .awaitResult()
            .map { TranslationLanguages.normalize(it.language) }
            .filter { it != TranslateLanguage.ENGLISH }
            .toSet()

    /** Downloads [languageCode]'s model now, so later translations need no network. */
    suspend fun downloadLanguage(languageCode: String) {
        val model = remoteModel(languageCode)
        try {
            withTimeout(LANGUAGE_DOWNLOAD_TIMEOUT_MS) {
                modelManager.download(model, DownloadConditions.Builder().build()).awaitResult()
            }
        } catch (error: TimeoutCancellationException) {
            throw IllegalStateException("The language download took too long. Check your internet connection and retry.", error)
        }
    }

    /** Deletes [languageCode]'s model; it downloads again the next time it is needed. */
    suspend fun removeLanguage(languageCode: String) {
        val model = remoteModel(languageCode)
        modelDownloadMutex.withLock {
            modelManager.deleteDownloadedModel(model).awaitResult()
            preparedPairs.removeAll { pair -> model.language in pair.split('>') }
        }
    }

    /**
     * ML Kit's language for translating into [languageCode], or null without a model. Traditional
     * Chinese has none: ML Kit's one Chinese model writes Simplified, so it stays online only.
     */
    private fun onDeviceTarget(languageCode: String): String? =
        if (TranslationLanguages.find(languageCode)?.onDevice == false) {
            null
        } else {
            TranslateLanguage.fromLanguageTag(TranslationLanguages.normalize(languageCode))
        }

    private fun remoteModel(languageCode: String): TranslateRemoteModel {
        val language =
            TranslateLanguage.fromLanguageTag(TranslationLanguages.normalize(languageCode))
                ?: throw IllegalArgumentException("${TranslationLanguages.displayName(languageCode)} translation is not supported.")
        return TranslateRemoteModel.Builder(language).build()
    }

    private fun resolveLanguages(
        sourceLanguageCode: String,
        targetLanguageCode: String,
    ): TranslationPair {
        val normalizedSource = TranslationLanguages.normalize(sourceLanguageCode)
        val source =
            TranslateLanguage.fromLanguageTag(normalizedSource)
                ?: throw IllegalArgumentException(
                    "${TranslationLanguages.displayName(sourceLanguageCode)} translation is not supported.",
                )
        val target =
            onDeviceTarget(targetLanguageCode)
                ?: throw IllegalArgumentException(
                    "${TranslationLanguages.displayName(targetLanguageCode)} translation is not supported.",
                )
        return TranslationPair(source, target)
    }

    private fun newTranslator(languages: TranslationPair): Translator =
        Translation.getClient(
            TranslatorOptions
                .Builder()
                .setSourceLanguage(languages.source)
                .setTargetLanguage(languages.target)
                .build(),
        )

    private suspend fun ensureModelReady(
        languages: TranslationPair,
        translator: Translator,
        onDownloadingChange: DownloadingChange? = null,
    ) {
        val pairKey = "${languages.source}>${languages.target}"
        modelDownloadMutex.withLock {
            if (pairKey in preparedPairs) return
            try {
                onDownloadingChange?.invoke(true, missingLanguages(languages))
                withTimeout(MODEL_DOWNLOAD_TIMEOUT_MS) {
                    translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).awaitResult()
                }
                preparedPairs += pairKey
            } catch (error: TimeoutCancellationException) {
                throw IllegalStateException(
                    "The translation model download took too long. Check your internet connection and retry.",
                    error,
                )
            } finally {
                onDownloadingChange?.invoke(false, emptyList())
            }
        }
    }

    /** The languages of [languages] that still need a download, for the status line; empty when that is unknown. */
    private suspend fun missingLanguages(languages: TranslationPair): List<String> =
        try {
            languagesToDownload(languages.source, languages.target, downloadedLanguages())
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyList()
        }

    private suspend fun <T> Task<T>.awaitResult(): T =
        suspendCancellableCoroutine { continuation ->
            addOnSuccessListener { result -> if (continuation.isActive) continuation.resume(result) }
            addOnFailureListener { error -> if (continuation.isActive) continuation.resumeWithException(error) }
            addOnCanceledListener { continuation.cancel() }
        }

    private data class TranslationPair(
        val source: String,
        val target: String,
    )

    private companion object {
        const val MODEL_DOWNLOAD_TIMEOUT_MS = 45_000L

        // A settings download has no caption waiting on it, so it may take longer on slow networks.
        const val LANGUAGE_DOWNLOAD_TIMEOUT_MS = 5 * 60_000L
    }
}

/** Called with true and the languages being downloaded (empty when unknown) as a download starts, and false as it ends. */
internal typealias DownloadingChange = (downloading: Boolean, languages: List<String>) -> Unit

/** Which of [source] and [target] still need their model; English is built in. */
internal fun languagesToDownload(
    source: String,
    target: String,
    downloaded: Set<String>,
): List<String> =
    listOf(source, target)
        .map(TranslationLanguages::normalize)
        .distinct()
        .filter { it != TranslateLanguage.ENGLISH && it !in downloaded }
