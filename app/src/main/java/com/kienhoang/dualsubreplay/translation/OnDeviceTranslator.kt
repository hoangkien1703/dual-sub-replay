package com.kienhoang.dualsubreplay.translation

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.kienhoang.dualsubreplay.data.ChineseScriptConverter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device subtitle and word translator.
 *
 * - ML Kit handles its 59 languages directly.
 * - Traditional Chinese (`zh-TW`) translates to Simplified Chinese via ML Kit (or directly when
 *   source captions are Simplified Chinese) and converts to Taiwan Traditional Chinese via HanLP.
 * - Six extra languages (`az, bs, eu, ml, sr, ug`) use Mozilla Firefox Translations (Bergamot)
 *   on 64-bit devices, pivoting through English with ML Kit when the other language is an ML Kit
 *   language.
 */
class OnDeviceTranslator(
    cacheDirectory: File? = null,
    bergamotModelDirectory: File? = null,
    private val toTraditionalTaiwan: (String) -> String = ChineseScriptConverter::toTraditionalTaiwan,
) {
    private val diskCache = cacheDirectory?.let { TranslationDiskCache(it) }
    private val cache = TranslationCache()
    private val bergamot = bergamotModelDirectory?.let { BergamotTranslator(it) }
    private val modelDownloadMutex = Mutex()
    private val preparedPairs = mutableSetOf<String>()
    private val modelManager by lazy { RemoteModelManager.getInstance() }

    /**
     * Downloads the translation model(s) ahead of time. First-launch onboarding can
     * call this while the user is still reading the guide so the first video does
     * not appear to sit on "Translating…" while models download.
     */
    suspend fun prepare(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        onDownloadingChange: DownloadingChange? = null,
    ) {
        val plan = resolveRoute(sourceLanguageCode, targetLanguageCode)
        val mlPair = plan.mlKitPair
        if (mlPair != null) {
            val translator = newTranslator(mlPair)
            try {
                ensureModelReady(mlPair, translator, onDownloadingChange)
            } finally {
                translator.close()
            }
        }
        val bergamotPairs = plan.bergamotPairs
        if (bergamotPairs.isNotEmpty()) {
            val activeBergamot = requireBergamot()
            val bergamotLanguages =
                bergamotPairs
                    .flatMap { listOf(it.source, it.target) }
                    .filter { it != BERGAMOT_PIVOT_LANGUAGE }
                    .distinct()
            activeBergamot.preparePairs(bergamotPairs) { downloading ->
                onDownloadingChange?.invoke(downloading, if (downloading) bergamotLanguages else emptyList())
            }
        }
    }

    suspend fun translateSingle(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        text: String,
    ): String = withSession(sourceLanguageCode, targetLanguageCode) { translate -> translate(text) }

    /** One ML Kit client for the playback session, opened lazily only on a cache miss. */
    internal suspend fun <T> withSession(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        onDownloadingChange: DownloadingChange? = null,
        block: suspend (suspend (String) -> String) -> T,
    ): T {
        val plan = resolveRoute(sourceLanguageCode, targetLanguageCode)
        var mlClient: Translator? = null
        try {
            return block { text ->
                if (text.isBlank() || plan.route == OnDeviceRoute.NoOp) {
                    text
                } else {
                    val cached =
                        cache.get(plan.cacheSource, plan.cacheTarget, text)
                            ?: withContext(Dispatchers.IO) { diskCache?.get(plan.cacheSource, plan.cacheTarget, text) }
                    if (cached != null) {
                        cache.put(plan.cacheSource, plan.cacheTarget, text, cached)
                        cached
                    } else {
                        val translated =
                            translateWithRoute(
                                route = plan.route,
                                text = text,
                                onDownloadingChange = onDownloadingChange,
                                mlKitClient = { pair ->
                                    mlClient ?: newTranslator(pair).also { created ->
                                        try {
                                            ensureModelReady(pair, created, onDownloadingChange)
                                        } catch (error: Throwable) {
                                            created.close()
                                            throw error
                                        }
                                        mlClient = created
                                    }
                                },
                            )
                        cache.put(plan.cacheSource, plan.cacheTarget, text, translated)
                        withContext(Dispatchers.IO) { diskCache?.put(plan.cacheSource, plan.cacheTarget, text, translated) }
                        translated
                    }
                }
            }
        } finally {
            mlClient?.close()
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
            currentCoroutineContext().ensureActive()
            onTranslation(index, translate(text))
        }
    }

    /** Both languages can translate on this device (via ML Kit, HanLP zh-TW, or Bergamot on 64-bit). */
    fun supports(
        sourceLanguageCode: String,
        targetLanguageCode: String,
    ): Boolean = resolveOnDeviceRouteOrNull(sourceLanguageCode, targetLanguageCode, bergamotAvailable()) != null

    /**
     * The app languages whose model this build can download. English is built in; Traditional Chinese
     * shares Simplified Chinese's ML Kit model and needs no separate download.
     */
    suspend fun downloadableLanguages(): List<String> {
        val includeBergamot = bergamotAvailable()
        return TranslationLanguages.all
            .map(TranslationLanguageOption::code)
            .filter { code ->
                code != TranslateLanguage.ENGLISH &&
                    code != TRADITIONAL_CHINESE &&
                    (TranslateLanguage.fromLanguageTag(code) != null || (includeBergamot && code in BERGAMOT_EXTRA_LANGUAGES))
            }
    }

    /** The app languages whose model is on this device, English excluded. */
    suspend fun downloadedLanguages(): Set<String> {
        val mlKit =
            modelManager
                .getDownloadedModels(TranslateRemoteModel::class.java)
                .awaitResult()
                .map { TranslationLanguages.normalize(it.language) }
                .filter { it != TranslateLanguage.ENGLISH }
                .toSet()
        val activeBergamot = bergamot?.takeIf { BergamotNative.isSupported() } ?: return mlKit
        val downloadedBergamot =
            BERGAMOT_EXTRA_LANGUAGES
                .filter { code -> activeBergamot.isLanguageDownloaded(code) }
                .toSet()
        return mlKit + downloadedBergamot
    }

    /** Downloads [languageCode]'s model now, so later translations need no network. */
    suspend fun downloadLanguage(languageCode: String) {
        if (isBergamotExtraLanguage(languageCode)) {
            requireBergamot().downloadLanguage(languageCode)
            return
        }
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
        if (isBergamotExtraLanguage(languageCode)) {
            requireBergamot().removeLanguage(languageCode)
            return
        }
        val model = remoteModel(languageCode)
        modelDownloadMutex.withLock {
            modelManager.deleteDownloadedModel(model).awaitResult()
            preparedPairs.removeAll { pair -> model.language in pair.split('>') }
        }
    }

    private suspend fun translateWithRoute(
        route: OnDeviceRoute,
        text: String,
        onDownloadingChange: DownloadingChange?,
        mlKitClient: suspend (MlKitPair) -> Translator,
    ): String =
        when (route) {
            OnDeviceRoute.NoOp -> text
            OnDeviceRoute.SimplifiedToTraditional -> withContext(Dispatchers.Default) { toTraditionalTaiwan(text) }
            is OnDeviceRoute.MlKitDirect -> {
                val translated = mlKitClient(route.pair).translate(text).awaitResult()
                if (route.convertTraditionalTaiwan) withContext(Dispatchers.Default) { toTraditionalTaiwan(translated) } else translated
            }
            is OnDeviceRoute.BergamotDirect -> translateBergamot(route.pairs, text, onDownloadingChange)
            is OnDeviceRoute.MlKitThenBergamot -> {
                val english = mlKitClient(route.mlPair).translate(text).awaitResult()
                if (english.isBlank()) english else translateBergamot(listOf(route.bergamotPair), english, onDownloadingChange)
            }
            is OnDeviceRoute.BergamotThenMlKit -> {
                val english = translateBergamot(listOf(route.bergamotPair), text, onDownloadingChange)
                if (english.isBlank()) {
                    english
                } else {
                    val translated = mlKitClient(route.mlPair).translate(english).awaitResult()
                    if (route.convertTraditionalTaiwan) withContext(Dispatchers.Default) { toTraditionalTaiwan(translated) } else translated
                }
            }
        }

    private suspend fun translateBergamot(
        pairs: List<BergamotPair>,
        text: String,
        onDownloadingChange: DownloadingChange?,
    ): String {
        val activeBergamot = requireBergamot()
        val languages = pairs.flatMap { listOf(it.source, it.target) }.filter { it != BERGAMOT_PIVOT_LANGUAGE }.distinct()
        return activeBergamot.translate(pairs, text) { downloading ->
            onDownloadingChange?.invoke(downloading, if (downloading) languages else emptyList())
        }
    }

    private fun bergamotAvailable(): Boolean = bergamot != null && BergamotNative.isSupported()

    private fun requireBergamot(): BergamotTranslator {
        if (!BergamotNative.isSupported()) {
            throw IllegalStateException("Offline translation for this language requires a 64-bit device.")
        }
        return bergamot ?: throw IllegalStateException("Offline translation has no storage for Mozilla models.")
    }

    private fun remoteModel(languageCode: String): TranslateRemoteModel {
        val language =
            TranslateLanguage.fromLanguageTag(TranslationLanguages.normalize(languageCode))
                ?: throw IllegalArgumentException("${TranslationLanguages.displayName(languageCode)} translation is not supported.")
        return TranslateRemoteModel.Builder(language).build()
    }

    private fun resolveRoute(
        sourceLanguageCode: String,
        targetLanguageCode: String,
    ): ResolvedOnDevicePlan =
        resolveOnDeviceRouteOrNull(sourceLanguageCode, targetLanguageCode, bergamotAvailable())
            ?: throw IllegalArgumentException(
                "${TranslationLanguages.displayName(sourceLanguageCode)} to " +
                    "${TranslationLanguages.displayName(targetLanguageCode)} translation is not supported on this device.",
            )

    private fun newTranslator(languages: MlKitPair): Translator =
        Translation.getClient(
            TranslatorOptions
                .Builder()
                .setSourceLanguage(languages.source)
                .setTargetLanguage(languages.target)
                .build(),
        )

    private suspend fun ensureModelReady(
        languages: MlKitPair,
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
    private suspend fun missingLanguages(languages: MlKitPair): List<String> =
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

    private companion object {
        const val MODEL_DOWNLOAD_TIMEOUT_MS = 45_000L

        // A settings download has no caption waiting on it, so it may take longer on slow networks.
        const val LANGUAGE_DOWNLOAD_TIMEOUT_MS = 5 * 60_000L
    }
}

internal data class MlKitPair(
    val source: String,
    val target: String,
)

internal sealed interface OnDeviceRoute {
    data object NoOp : OnDeviceRoute

    data object SimplifiedToTraditional : OnDeviceRoute

    data class MlKitDirect(
        val pair: MlKitPair,
        val convertTraditionalTaiwan: Boolean = false,
    ) : OnDeviceRoute

    data class BergamotDirect(
        val pairs: List<BergamotPair>,
    ) : OnDeviceRoute

    data class MlKitThenBergamot(
        val mlPair: MlKitPair,
        val bergamotPair: BergamotPair,
    ) : OnDeviceRoute

    data class BergamotThenMlKit(
        val bergamotPair: BergamotPair,
        val mlPair: MlKitPair,
        val convertTraditionalTaiwan: Boolean = false,
    ) : OnDeviceRoute
}

internal data class ResolvedOnDevicePlan(
    val cacheSource: String,
    val cacheTarget: String,
    val route: OnDeviceRoute,
) {
    val mlKitPair: MlKitPair?
        get() =
            when (route) {
                is OnDeviceRoute.MlKitDirect -> route.pair
                is OnDeviceRoute.MlKitThenBergamot -> route.mlPair
                is OnDeviceRoute.BergamotThenMlKit -> route.mlPair
                OnDeviceRoute.NoOp, OnDeviceRoute.SimplifiedToTraditional, is OnDeviceRoute.BergamotDirect -> null
            }

    val bergamotPairs: List<BergamotPair>
        get() =
            when (route) {
                is OnDeviceRoute.BergamotDirect -> route.pairs
                is OnDeviceRoute.MlKitThenBergamot -> listOf(route.bergamotPair)
                is OnDeviceRoute.BergamotThenMlKit -> listOf(route.bergamotPair)
                OnDeviceRoute.NoOp, OnDeviceRoute.SimplifiedToTraditional, is OnDeviceRoute.MlKitDirect -> emptyList()
            }
}

/**
 * Pure routing decision for on-device translation between [sourceLanguageCode] and
 * [targetLanguageCode], or null when this device cannot translate the pair offline.
 */
internal fun resolveOnDeviceRouteOrNull(
    sourceLanguageCode: String,
    targetLanguageCode: String,
    bergamotSupported: Boolean = BergamotNative.isSupported(),
): ResolvedOnDevicePlan? {
    val targetCode = TranslationLanguages.targetCode(targetLanguageCode)
    val source = resolveEndpoint(TranslationLanguages.normalize(sourceLanguageCode), bergamotSupported) ?: return null
    val target = resolveEndpoint(TranslationLanguages.normalize(targetCode), bergamotSupported) ?: return null
    val wantTraditional = targetCode == TRADITIONAL_CHINESE

    val route =
        when {
            source.base == target.base ->
                if (wantTraditional && !TranslationLanguages.isTraditionalChinese(sourceLanguageCode)) {
                    OnDeviceRoute.SimplifiedToTraditional
                } else {
                    OnDeviceRoute.NoOp
                }
            source.mlKit != null && target.mlKit != null ->
                OnDeviceRoute.MlKitDirect(MlKitPair(source.mlKit, target.mlKit), convertTraditionalTaiwan = wantTraditional)
            else -> resolveBergamotOrHybridRoute(source, target, wantTraditional) ?: return null
        }

    return ResolvedOnDevicePlan(cacheSource = source.base, cacheTarget = targetCode, route = route)
}

private data class OnDeviceEndpoint(
    val base: String,
    val mlKit: String?,
    val bergamot: String?,
)

private fun resolveEndpoint(
    base: String,
    bergamotSupported: Boolean,
): OnDeviceEndpoint? {
    val mlKit = TranslateLanguage.fromLanguageTag(base)
    val bergamot = base.takeIf { bergamotSupported && it in BERGAMOT_EXTRA_LANGUAGES }
    return if (mlKit == null && bergamot == null) null else OnDeviceEndpoint(base, mlKit, bergamot)
}

private fun resolveBergamotOrHybridRoute(
    source: OnDeviceEndpoint,
    target: OnDeviceEndpoint,
    wantTraditional: Boolean,
): OnDeviceRoute? =
    when {
        source.bergamot != null && target.bergamot != null ->
            OnDeviceRoute.BergamotDirect(bergamotRoute(source.bergamot, target.bergamot))
        source.base == BERGAMOT_PIVOT_LANGUAGE && target.bergamot != null ->
            OnDeviceRoute.BergamotDirect(listOf(BergamotPair(BERGAMOT_PIVOT_LANGUAGE, target.bergamot)))
        source.bergamot != null && target.base == BERGAMOT_PIVOT_LANGUAGE ->
            OnDeviceRoute.BergamotDirect(listOf(BergamotPair(source.bergamot, BERGAMOT_PIVOT_LANGUAGE)))
        source.mlKit != null && target.bergamot != null ->
            OnDeviceRoute.MlKitThenBergamot(
                mlPair = MlKitPair(source.mlKit, TranslateLanguage.ENGLISH),
                bergamotPair = BergamotPair(BERGAMOT_PIVOT_LANGUAGE, target.bergamot),
            )
        source.bergamot != null && target.mlKit != null ->
            OnDeviceRoute.BergamotThenMlKit(
                bergamotPair = BergamotPair(source.bergamot, BERGAMOT_PIVOT_LANGUAGE),
                mlPair = MlKitPair(TranslateLanguage.ENGLISH, target.mlKit),
                convertTraditionalTaiwan = wantTraditional,
            )
        else -> null
    }

/** True when translating [sourceLanguageCode] to [targetLanguageCode] on-device uses Google ML Kit. */
internal fun onDeviceTranslationUsesMlKit(
    sourceLanguageCode: String?,
    targetLanguageCode: String,
): Boolean {
    val targetBase = TranslationLanguages.normalize(targetLanguageCode)
    val sourceBase = sourceLanguageCode?.let(TranslationLanguages::normalize)
    if (targetBase in BERGAMOT_EXTRA_LANGUAGES) {
        return sourceBase != null && sourceBase != BERGAMOT_PIVOT_LANGUAGE && sourceBase !in BERGAMOT_EXTRA_LANGUAGES
    }
    if (sourceBase != null && sourceBase in BERGAMOT_EXTRA_LANGUAGES) {
        return targetBase != BERGAMOT_PIVOT_LANGUAGE && targetBase !in BERGAMOT_EXTRA_LANGUAGES
    }
    return true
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
