package com.kienhoang.dualsubreplay.ui

import android.app.Application
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiHttpTransport
import com.kienhoang.dualsubreplay.assistant.AiKeyPacer
import com.kienhoang.dualsubreplay.assistant.aiTranslationModel
import com.kienhoang.dualsubreplay.data.CaptionTrackResult
import com.kienhoang.dualsubreplay.data.CaptionUnavailableException
import com.kienhoang.dualsubreplay.data.ChineseMorphology
import com.kienhoang.dualsubreplay.data.PageTranslationSource
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.SoundCues
import com.kienhoang.dualsubreplay.data.SubtitleMerger
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleStore
import com.kienhoang.dualsubreplay.translation.AiSubtitleTranslator
import com.kienhoang.dualsubreplay.translation.AiTranslationModel
import com.kienhoang.dualsubreplay.translation.GOOGLE_EARLY_CHECK_POLL_MS
import com.kienhoang.dualsubreplay.translation.GOOGLE_RECHECK_INTERVAL_MS
import com.kienhoang.dualsubreplay.translation.GOOGLE_TRANSLATE_ADDRESS_KEY
import com.kienhoang.dualsubreplay.translation.GoogleSlowException
import com.kienhoang.dualsubreplay.translation.GoogleWebTranslator
import com.kienhoang.dualsubreplay.translation.OnDeviceTranslator
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.translation.aiSentences
import com.kienhoang.dualsubreplay.translation.awaitWithin
import com.kienhoang.dualsubreplay.translation.googleAddressMemory
import com.kienhoang.dualsubreplay.translation.googleSlowDetail
import com.kienhoang.dualsubreplay.translation.googleWaitMs
import com.kienhoang.dualsubreplay.translation.onWifi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException

/** After a switch away from Google, how long a row waits for YouTube's own translation before the device translates it. */
private const val YOUTUBE_TRANSLATION_WAIT_MS = 1_000L

/** Rows read to fill an AI request; 60 sentences need far fewer. */
private const val AI_FILL_MAX_ROWS = 240

/**
 * Owns the subtitle translation engines, caption window persistence, Google/AI/on-device/YouTube
 * translation loops, and window publishing for [AppViewModel].
 */
internal class SubtitleTranslationPipeline(
    private val application: Application,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<DualSubUiState>,
    private val playbackCursor: MutableStateFlow<PlaybackCursor>,
    private val playbackRequests: StateFlow<CaptionPlaybackRequest>,
    private val openTranscript: MutableStateFlow<WholeTranscript?>,
    private val pageTranslations: PageTranslationSource,
    private val aiTransport: () -> AiHttpTransport,
    private val playbackTimeMs: () -> Long,
    private val isCurrentLoad: (DualSubUiState, String, Long) -> Boolean,
    private val onWindowShift: (Int?) -> Unit,
    private val text: (Int, Array<out Any>) -> String,
    private val languageName: (String) -> String,
) {
    val translator = OnDeviceTranslator(cacheDirectory = File(application.cacheDir, "subtitle-translations"))
    val googleTranslator =
        GoogleWebTranslator(
            cacheDirectory = File(application.cacheDir, "google-translations"),
            addressMemory = application.googleAddressMemory(GOOGLE_TRANSLATE_ADDRESS_KEY),
        )
    private val alignment = SenseAlignment(File(application.cacheDir, "sense-alignment"))
    val aiTranslator = AiSubtitleTranslator(File(application.cacheDir, "ai-translations"))
    val lineCorrections = LineCorrections(File(application.filesDir, "line-corrections.tsv"))

    private val subtitleDirectory by lazy {
        File(application.cacheDir, "subtitle-transcripts").apply {
            // Cached transcripts belong to this ViewModel; discard leftovers after process death.
            deleteRecursively()
            mkdirs()
        }
    }

    private val thirdLineTranslation =
        ThirdLineTranslation(state, playbackRequests, googleTranslator, translator, ::currentGoogleWaitMs, isCurrentLoad)

    /** Google failed or was too slow on mobile data and has not answered since. */
    @Volatile private var googleFailedOnMobile = false

    /** This load started without Google, so its first check of Google comes as soon as a row plays. */
    private var checkGoogleSoon = false

    /** The language pair whose on-device model was last downloaded ahead of time on Wi-Fi. */
    private var warmedPair: Pair<String, String>? = null
    private var translationWarmupJob: Job? = null

    fun warmTranslationModel(
        sourceLanguage: String,
        targetLanguage: String,
    ) {
        translationWarmupJob?.cancel()
        translationWarmupJob =
            scope.launch {
                try {
                    translator.prepare(sourceLanguage, targetLanguage)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Warm-up is opportunistic. The normal translation path retries
                    // model preparation and surfaces any real failure to the user.
                }
            }
    }

    fun clearGoogleMobileFailure() {
        googleFailedOnMobile = false
    }

    /** Every load, of this video again or the next one, tries Google first, unless [startsWithoutGoogle]. */
    fun resetGoogleFallbackForLoad() {
        val withoutGoogle = startsWithoutGoogle()
        state.update {
            it.copy(
                onDeviceFallback = withoutGoogle,
                youTubeTranslationFallback = false,
                onlineTranslationFailureDetail = it.onlineTranslationFailureDetail.takeIf { withoutGoogle },
            )
        }
    }

    /** The problem details' "Try Google again", and the periodic check once Google answers again. */
    fun tryGoogleTranslationAgain() {
        googleFailedOnMobile = false
        aiTranslator.tryAgain()
        scope.launch { AiKeyPacer.Shared.wakeAll() }
        state.update(::withGoogleAgain)
    }

    /** One text through the chosen engine. Subtitle rows use [runStoredTranslation]'s session instead. */
    suspend fun translateText(
        source: String,
        target: String,
        text: String,
    ): String {
        val onDevice = translator.supports(source, target)
        // A language without an on-device model stays with Google, even after Google failed once.
        val online = state.value.translatesWithGoogle() || (!onDevice && state.value.translationEngine == TranslationEngine.GOOGLE_WEB)
        if (!online) {
            requireOnDeviceModel(source, target)
            return translator.translateSingle(source, target, text)
        }
        val translated =
            try {
                googleTranslator.translate(source, target, text)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                fallBackToOnDevice(error)
                if (!onDevice) throw error
                null
            }
        // A text Google leaves blank is translated on the device; only a failure moves the video off Google.
        return translated ?: if (onDevice) translator.translateSingle(source, target, text) else ""
    }

    /**
     * [words] one by one through the translator the learner picked, in one request; null when it
     * cannot. A failure here never moves the video off Google: the words just stay without links.
     */
    suspend fun translateWordsForLinks(
        source: String,
        target: String,
        words: List<String>,
    ): List<String?>? =
        try {
            when {
                state.value.translatesWithGoogle() -> googleTranslator.translateAll(source, target, words)
                translator.supports(source, target) -> {
                    val found = arrayOfNulls<String>(words.size)
                    translator.translateAll(source, target, words) { index, translated -> found[index] = translated }
                    found.toList()
                }
                else -> null
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }

    suspend fun persistCaptionTrack(
        track: CaptionTrackResult,
        natural: Boolean,
        transformCues: (CaptionTrackResult, List<RawCaptionCue>) -> List<RawCaptionCue>,
        onStored: (SubtitleStore) -> Unit,
    ): CaptionTrackResult {
        currentCoroutineContext().ensureActive()
        // A track of nothing but sound descriptions keeps them rather than failing as empty.
        val cues = if (state.value.hideSoundCues) SoundCues.filter(track.cues).ifEmpty { track.cues } else track.cues
        val merged = SubtitleMerger.merge(transformCues(track, cues), enhancedNaturalFlow = natural)
        if (merged.isEmpty()) throw CaptionUnavailableException("This caption track contains no readable text.")
        onStored(SubtitleStore.create(subtitleDirectory, merged))
        // Do not retain every raw cue across the long-lived translation coroutine.
        return track.copy(cues = emptyList())
    }

    /**
     * Translates the stored track again whenever the format, target language or on-device fallback changes.
     * Every load tries Google again (loadVideo clears the fallback), except on mobile data right after
     * Google failed there.
     */
    suspend fun followStoredTranslation(
        rawStore: SubtitleStore,
        videoId: String,
        generation: Long,
        sourceLanguage: String,
        generated: Boolean,
        natural: Boolean,
    ) = coroutineScope {
        // Google requests a row stopped waiting for keep going here, across engine switches, until the next load.
        val googleRequests = CoroutineScope(coroutineContext + SupervisorJob(coroutineContext.job))
        var shown: Pair<CaptionFormat, String>? = null
        state
            .map { Triple(it.captionFormat, it.targetLanguage, it.onDeviceFallback) }
            .distinctUntilChanged()
            .collectLatest { (format, target) ->
                // Only the engine changed: the rows stay on screen until the other engine's lines replace them.
                val keepRows = shown == (format to target)
                shown = format to target
                runStoredTranslation(
                    rawStore,
                    videoId,
                    generation,
                    sourceLanguage to generated,
                    target,
                    format,
                    natural,
                    googleRequests,
                    keepRows,
                )
            }
    }

    private suspend fun runStoredTranslation(
        rawStore: SubtitleStore,
        videoId: String,
        generation: Long,
        source: Pair<String, Boolean>,
        targetLanguage: String,
        format: CaptionFormat,
        natural: Boolean,
        googleRequests: CoroutineScope,
        keepRows: Boolean,
    ) {
        val sourceLanguage = source.first
        if (format == CaptionFormat.SENSE_GROUPS && targetLanguage.startsWith("zh")) ChineseMorphology.warmUp()
        var displayStore: SubtitleStore? = null
        onWindowShift(null)
        showPreparingSubtitles(keepRows)
        var following = false

        suspend fun follow(
            prefetch: (suspend (List<String>) -> Unit)? = null,
            upgrades: TranslationUpgrades? = null,
            translate: suspend (String) -> String,
        ) {
            following = true
            openTranscript.value = WholeTranscript(checkNotNull(displayStore), translate, prefetch)
            lineCorrections.load()
            coroutineScope {
                translatePlaybackWindow(
                    checkNotNull(displayStore),
                    playbackRequests,
                    translate,
                    onTranslationFailure = { error -> showTranslationUnavailable(videoId, generation, error) },
                    prefetch = prefetch,
                    // Translate again's corrections come first, over the AI's lines when those replace Google's.
                    upgrades = lineCorrections.over(upgrades, targetLanguage, this),
                ) { rows, preparing ->
                    publishSubtitleWindow(videoId, generation, rows, preparing)
                }
            }
        }
        try {
            withContext(Dispatchers.IO) {
                if (natural && format == CaptionFormat.SENSE_GROUPS && targetLanguage.startsWith("zh") &&
                    sourceLanguage.substringBefore('-').equals("en", ignoreCase = true)
                ) {
                    warmSenseDictionary()
                }
                displayStore =
                    prepareCaptionDisplayStore(
                        source = rawStore,
                        directory = subtitleDirectory,
                        format = format,
                        natural = natural,
                        english = sourceLanguage.substringBefore('-').equals("en", ignoreCase = true),
                    )
            }
            val store = checkNotNull(displayStore)
            if (natural && format == CaptionFormat.SENSE_GROUPS && targetLanguage.startsWith("zh")) {
                withContext(Dispatchers.IO) { ChineseMorphology.awaitReady(600) }
            }
            coroutineScope {
                // The third line runs beside the second; it never delays or stops it.
                val thirdLine = launch { thirdLineTranslation.follow(store, videoId, generation, sourceLanguage, googleRequests) }
                try {
                    followTranslation(store, videoId, generation, source, targetLanguage, googleRequests, { prefetch, upgrades, translate ->
                        follow(prefetch, upgrades, translate)
                    }) { following }
                } finally {
                    thirdLine.cancel()
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            state.update { current ->
                if (!isCurrentLoad(current, videoId, generation)) {
                    current
                } else {
                    current.copy(
                        stage = LoadStage.ERROR,
                        isDownloadingTranslationModel = false,
                        statusMessage = null,
                        errorMessage = error.message ?: text(R.string.status_subtitles_load_failed, emptyArray()),
                    )
                }
            }
        } finally {
            openTranscript.value = null
            withContext(NonCancellable + Dispatchers.IO) { displayStore?.close() }
        }
    }

    /** Google (with AI when chosen) or the device for the second line; an untranslatable pair still shows the captions. */
    private suspend fun followTranslation(
        store: SubtitleStore,
        videoId: String,
        generation: Long,
        source: Pair<String, Boolean>,
        targetLanguage: String,
        googleRequests: CoroutineScope,
        follow: suspend (
            prefetch: (suspend (List<String>) -> Unit)?,
            upgrades: TranslationUpgrades?,
            translate: suspend (String) -> String,
        ) -> Unit,
        following: () -> Boolean,
    ) {
        val sourceLanguage = source.first
        try {
            if (state.value.translatesWithGoogle()) {
                followGoogleTranslation(
                    store,
                    videoId,
                    generation,
                    sourceLanguage to targetLanguage,
                    googleRequests,
                ) { prefetch, upgrades, translate ->
                    follow(prefetch, upgrades, translate)
                }
            } else {
                followOnDevice(store, videoId, generation, source, targetLanguage) { translate -> follow(null, null, translate) }
            }
        } catch (error: Exception) {
            if (error is CancellationException || following()) throw error
            // The pair cannot be translated at all (an unsupported language): still show the captions.
            follow(null, null) { throw error }
        }
    }

    /** Clears the subtitles while the track is prepared again; [keepRows] (only the engine changed) leaves them showing. */
    private fun showPreparingSubtitles(keepRows: Boolean) {
        if (!keepRows) {
            playbackCursor.update { it.copy(currentIndex = -1, activeWordIndex = -1) }
        }
        state.update {
            if (keepRows) {
                it.copy(errorMessage = null, translationError = null, isDownloadingTranslationModel = false)
            } else {
                it.copy(
                    segments = emptyList(),
                    currentIndex = -1,
                    activeWordIndex = -1,
                    stage = LoadStage.LOADING_CAPTIONS,
                    errorMessage = null,
                    translationError = null,
                    isDownloadingTranslationModel = false,
                    statusMessage = text(R.string.status_preparing_subtitles, emptyArray()),
                )
            }
        }
    }

    /**
     * The Google half of [runStoredTranslation]: [follow] translates the playing minute, sending upcoming
     * sentences in one request that rows then read from the cache, while minutes 2 to 5 fill in the
     * background one request at a time. A row waits for Google at most [currentGoogleWaitMs]; then the
     * video moves off Google while the request runs on in [googleRequests] (see [catchUpWithGoogle]).
     * With "AI, with Google while waiting", Google's lines show first and each sentence takes the AI's
     * as it arrives; with "AI only", rows wait for the AI and Google translates only what it fails to.
     */
    private suspend fun followGoogleTranslation(
        store: SubtitleStore,
        videoId: String,
        generation: Long,
        languages: Pair<String, String>,
        googleRequests: CoroutineScope,
        follow: suspend (
            prefetch: suspend (List<String>) -> Unit,
            upgrades: TranslationUpgrades?,
            translate: suspend (String) -> String,
        ) -> Unit,
    ) = coroutineScope {
        val (source, target) = languages
        val ai =
            if (state.value.aiTranslation) {
                withContext(Dispatchers.IO) {
                    application.aiTranslationModel(
                        state.value.aiTranslationModel,
                        state.value.aiTranslationThinking,
                        aiTransport(),
                    )
                }
            } else {
                null
            }
        if (ai != null) {
            launch {
                combine(aiTranslator.problem, aiTranslator.answerProblem, ::Pair).collect { (problem, answer) ->
                    state.update { current ->
                        val updated = current.copy(aiTranslationProblem = problem, aiTranslationAnswerProblem = answer)
                        if (isCurrentLoad(current, videoId, generation)) updated else current
                    }
                }
            }
        }
        launch {
            val pace = {
                val base = RemoteSwitchState.switches.value.backgroundPauseMs ?: BACKGROUND_PREFETCH_PAUSE_MS
                backgroundPrefetchPauseMs(base, googleTranslator.refusalStreak)
            }
            prefetchInBackground(store, playbackRequests, pauseMs = pace) { texts ->
                ai?.let { model -> aiNextBatch(model, languages, texts) } ?: googleTranslator.translateNextBatch(source, target, texts)
            }
        }
        warmModelOnWifi(source, target)
        val waitMs = currentGoogleWaitMs()
        val upgrades =
            ai?.let { model ->
                senseUpgrades(model, languages, store, videoId, generation)
            }
        val aiWindow = ai?.let { model -> AiWindowTranslation(this, aiTranslator, model, languages) { aiFillTexts(store) } }
        val aiOnly = aiWindow != null && state.value.aiTranslationOnly

        // Google is down or slow: the AI's running request may still bring [line], so the video stays on it.
        suspend fun aiInstead(
            error: IOException,
            line: String,
        ): String = aiWindow?.await(line) ?: throw error
        follow({ texts ->
            if (aiOnly) {
                aiWindow?.first(texts)
                return@follow
            }
            aiWindow?.ask(texts)
            val rest = aiWindow?.let { window -> texts.filter { window.cached(it) == null } } ?: texts
            try {
                if (rest.isNotEmpty()) awaitWithin(googleRequests, waitMs) { googleTranslator.translateAll(source, target, rest) }
            } catch (error: IOException) {
                aiInstead(error, aiSentences(texts).firstOrNull()?.text ?: throw error)
            }
        }, upgrades) { line ->
            // AI only waits for the AI; a line Google leaves blank on every address is translated on the device.
            aiWindow?.cached(line)
                ?: (if (aiOnly) aiWindow?.await(line) else null)
                ?: try {
                    awaitWithin(googleRequests, waitMs) { googleTranslator.translate(source, target, line) }
                } catch (error: IOException) {
                    if (aiOnly) throw error
                    aiInstead(error, line)
                }
                ?: translateOnDevice(videoId, generation, source, target, line)
        }
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun CoroutineScope.senseUpgrades(
        model: AiTranslationModel,
        languages: Pair<String, String>,
        store: SubtitleStore,
        videoId: String,
        generation: Long,
    ): TranslationUpgrades {
        val (source, target) = languages
        val lookup = { line: String -> aiTranslator.shownTranslation(model, source, target, line) }
        if (state.value.captionFormat != CaptionFormat.SENSE_GROUPS || !source.startsWith("en") || !target.startsWith("zh")) {
            return TranslationUpgrades(aiTranslator.updates, lookup = lookup)
        }
        val scope = "v1:${model.scope}:$source:$target"
        val changes =
            combine(aiTranslator.updates, alignment.changes) { a, b -> a + b }
                .stateIn(this, SharingStarted.Eagerly, aiTranslator.updates.value + alignment.changes.value)
        launch(Dispatchers.IO) {
            lineCorrections.load()
            playbackRequests
                .map { if (it.enabled) it.timeMs / ALIGN_BATCH_MS else null }
                .distinctUntilChanged()
                .collectLatest { minute ->
                    if (minute == null) return@collectLatest
                    val start = minute * ALIGN_BATCH_MS
                    val track = store.read(store.indicesBetween(start - 1, start + ALIGN_BATCH_MS - 1, 128))
                    val sentences = track.mapNotNull { row -> row.sentence?.takeIf { it.semantic }?.copy(index = 0) }.distinct()
                    if (sentences.isEmpty()) return@collectLatest
                    // Wait for a quiet point in the main stream, without delaying playback.
                    aiTranslator.updates.debounce(700L).collect {
                        val pairs =
                            sentences.mapNotNull { s ->
                                if (lineCorrections.lookup(target, s.text) != null) return@mapNotNull null
                                val full = aiTranslator.cachedTranslation(model, source, target, s.text) ?: return@mapNotNull null
                                val pair = SensePair(s, full)
                                val texts = s.cuts.map { cut -> s.text.substring(0, cut).trim() }
                                val direct = aiTranslator.cachedRows(model, languages, s.text, texts, full)
                                if (!alignment.reuseGroups(scope, pair, direct)) {
                                    val prefixes = texts.map { aiTranslator.cachedTranslation(model, source, target, it) }
                                    alignment.reuse(scope, pair, prefixes)
                                }
                                pair
                            }
                        alignment.repair(scope, "$videoId:$minute", pairs, model) {
                            val now = state.value
                            val request = playbackRequests.value
                            request.enabled && request.timeMs / ALIGN_BATCH_MS == minute &&
                                isCurrentLoad(now, videoId, generation) && now.aiTranslation &&
                                now.captionFormat == CaptionFormat.SENSE_GROUPS
                        }
                    }
                }
        }
        return TranslationUpgrades(changes, { s, full -> alignment.shown(scope, s, full) }, allowReference = true, lookup = lookup)
    }

    /** The sentences of minutes 2 to 5 ahead, which fill the playing window's AI request. */
    private suspend fun aiFillTexts(store: SubtitleStore): List<String> {
        val timeMs = playbackRequests.value.timeMs
        val indices = store.indicesBetween(timeMs + PREFETCH_AHEAD_MS, timeMs + BACKGROUND_PREFETCH_AHEAD_MS, AI_FILL_MAX_ROWS)
        return translationTexts(withContext(Dispatchers.IO) { store.read(indices) })
    }

    /** One background step with the AI; when it fails, Google takes the step as before. */
    private suspend fun aiNextBatch(
        model: AiTranslationModel,
        languages: Pair<String, String>,
        texts: List<String>,
    ): List<String> {
        val (source, target) = languages
        return try {
            aiTranslator.translateNextBatch(model, source, target, texts)
        } catch (_: IOException) {
            googleTranslator.translateNextBatch(source, target, texts)
        }
    }

    /**
     * The on-device half of [runStoredTranslation]. After a Google failure rows keep what Google already
     * translated, then take YouTube's own translated captions (as LingoTube does) and the device
     * translates the rest, while Google is checked again in the background. Rows wait for YouTube at
     * most [YOUTUBE_TRANSLATION_WAIT_MS], so the switch adds little waiting; a later answer still serves
     * the rows after it.
     */
    private suspend fun followOnDevice(
        store: SubtitleStore,
        videoId: String,
        generation: Long,
        source: Pair<String, Boolean>,
        targetLanguage: String,
        follow: suspend (translate: suspend (String) -> String) -> Unit,
    ) = coroutineScope {
        val sourceLanguage = source.first
        val fallback = state.value.onDeviceFallback
        val soon = checkGoogleSoon.also { checkGoogleSoon = false }
        if (fallback) launch { recheckGoogle(sourceLanguage, targetLanguage, soon) }
        val fromYouTube = if (fallback) async { youTubeTranslations(store, videoId, generation, source, targetLanguage) } else null
        val youTubeInTime = fromYouTube?.let { answer -> async { withTimeoutOrNull(YOUTUBE_TRANSLATION_WAIT_MS) { answer.await() } } }
        if (!translator.supports(sourceLanguage, targetLanguage)) {
            // No on-device model (Azerbaijani, Kazakh...): after a Google failure rows take YouTube's own
            // translation, else ask Google again; "On this device only" cannot translate them at all.
            if (fromYouTube == null || youTubeInTime == null) throw onlineOnlyError(sourceLanguage, targetLanguage)
            follow { line ->
                googleTranslator.cachedTranslation(sourceLanguage, targetLanguage, line)
                    ?: (if (fromYouTube.isCompleted) fromYouTube.await() else youTubeInTime.await())?.get(line)
                    ?: googleTranslator.translate(sourceLanguage, targetLanguage, line).orEmpty()
            }
            return@coroutineScope
        }
        translator.withSession(sourceLanguage, targetLanguage, onDownloadingChange = { downloading, languages ->
            showTranslationModelDownload(videoId, generation, downloading, languages)
        }) { translate ->
            if (fromYouTube == null || youTubeInTime == null) {
                follow(translate)
            } else {
                follow { line ->
                    googleTranslator.cachedTranslation(sourceLanguage, targetLanguage, line)
                        ?: (if (fromYouTube.isCompleted) fromYouTube.await() else youTubeInTime.await())?.get(line)
                        ?: translate(line)
                }
            }
        }
    }

    /** On Wi-Fi, while Google works, the on-device model downloads, so a later switch on mobile data needs no download. */
    private fun warmModelOnWifi(
        source: String,
        target: String,
    ) {
        if (!state.value.preloadModelsEnabled || warmedPair == source to target || !onWifiNow()) return
        warmedPair = source to target
        warmTranslationModel(sourceLanguage = source, targetLanguage = target)
    }

    /** One text Google left blank, translated on the device without moving the video off Google. */
    private suspend fun translateOnDevice(
        videoId: String,
        generation: Long,
        source: String,
        target: String,
        line: String,
    ): String {
        // Without an on-device model the line Google left blank stays blank.
        if (!translator.supports(source, target)) return ""
        val onDownloadingChange = { downloading: Boolean, languages: List<String> ->
            showTranslationModelDownload(videoId, generation, downloading, languages)
        }
        return translator.withSession(source, target, onDownloadingChange) { translate -> translate(line) }
    }

    /**
     * YouTube's own translation of this video's caption track, from the page (as LingoTube gets its
     * second line), paired with the texts the rows translate; empty when YouTube has none for it.
     */
    private suspend fun youTubeTranslations(
        store: SubtitleStore,
        videoId: String,
        generation: Long,
        source: Pair<String, Boolean>,
        targetLanguage: String,
    ): Map<String, String> {
        val youTubeTarget = TranslationLanguages.youTubeTranslationCode(targetLanguage)
        val cues = pageTranslations.translation(videoId, source.first, source.second, youTubeTarget)
        val rows =
            try {
                if (cues == null) emptyList() else withContext(Dispatchers.IO) { store.read(0 until store.size) }
            } catch (_: IOException) {
                emptyList()
            }
        val shownCues = if (cues != null && state.value.hideSoundCues) SoundCues.filter(cues) else cues
        val translations = if (shownCues == null) emptyMap() else youTubeRowTranslations(rows, shownCues, targetLanguage)
        state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) {
                current
            } else {
                current.copy(youTubeTranslationFallback = translations.isNotEmpty())
            }
        }
        return translations
    }

    private fun showTranslationModelDownload(
        videoId: String,
        generation: Long,
        downloading: Boolean,
        languages: List<String>,
    ) {
        val status =
            when {
                !downloading -> text(R.string.status_preparing_nearby_translations, emptyArray())
                languages.isEmpty() -> text(R.string.status_downloading_translation_model, emptyArray())
                else ->
                    text(
                        R.string.status_downloading_translation_language,
                        arrayOf(languages.joinToString(", ", transform = languageName)),
                    )
            }
        state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) {
                current
            } else {
                current.copy(isDownloadingTranslationModel = downloading, statusMessage = status)
            }
        }
    }

    /**
     * While this video translates on the device after a Google failure, asks Google again every
     * [GOOGLE_RECHECK_INTERVAL_MS] during playback with the current row, and goes back to Google once it answers.
     */
    private suspend fun recheckGoogle(
        sourceLanguage: String,
        targetLanguage: String,
        soon: Boolean,
    ) {
        var early = soon
        while (true) {
            delay(if (early) GOOGLE_EARLY_CHECK_POLL_MS else GOOGLE_RECHECK_INTERVAL_MS)
            val current = state.value
            if (current.playbackPaused) continue
            val probe = current.segments.getOrNull(playbackCursor.value.currentIndex)?.originalText ?: continue
            if (googleTranslator.responds(sourceLanguage, targetLanguage, probe)) {
                tryGoogleTranslationAgain()
                return
            }
            early = false
        }
    }

    private fun showTranslationUnavailable(
        videoId: String,
        generation: Long,
        error: Exception,
    ) {
        val reason = translationFailureMessage(error, text(R.string.status_translation_unavailable_retry, emptyArray()))
        val status = text(R.string.status_original_captions_only, emptyArray())
        if (state.value.translatesWithGoogle()) rememberGoogleFailure()
        state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) return@update current
            // Restarts this video's translation on the device (the translation flow follows onDeviceFallback).
            if (current.translatesWithGoogle()) {
                return@update current.copy(
                    onDeviceFallback = true,
                    onlineTranslationFailureDetail = error.message,
                )
            }
            current.copy(
                isDownloadingTranslationModel = false,
                translationError = reason,
                statusMessage = status,
            )
        }
        if (error is GoogleSlowException) catchUpWithGoogle(videoId, generation, error)
    }

    /**
     * Google's request outlived the row's wait: once it answers, the video goes back to Google and its
     * lines replace the device's; if it fails, its error becomes the reason the top-right icon shows.
     * Meanwhile the reason lists what each Google address did so far.
     */
    private fun catchUpWithGoogle(
        videoId: String,
        generation: Long,
        slow: GoogleSlowException,
    ) {
        val progress =
            scope.launch {
                googleTranslator.problems.collect { soFar ->
                    if (soFar != null) showGoogleSlowDetail(videoId, generation, googleSlowDetail(slow.waitMs, soFar))
                }
            }
        slow.pending.invokeOnCompletion { cause ->
            progress.cancel()
            if (cause is CancellationException) return@invokeOnCompletion
            if (cause == null) googleFailedOnMobile = false
            state.update { current ->
                when {
                    !isCurrentLoad(current, videoId, generation) || !current.onDeviceFallback -> current
                    cause == null -> withGoogleAgain(current)
                    else -> current.copy(onlineTranslationFailureDetail = cause.message)
                }
            }
        }
    }

    private fun showGoogleSlowDetail(
        videoId: String,
        generation: Long,
        detail: String,
    ) {
        state.update { current ->
            val waiting = isCurrentLoad(current, videoId, generation) && current.onDeviceFallback
            if (waiting) current.copy(onlineTranslationFailureDetail = detail) else current
        }
    }

    private fun publishSubtitleWindow(
        videoId: String,
        generation: Long,
        rows: List<SubtitleSegment>,
        preparing: Boolean,
    ) {
        val currentState = state.value
        if (!isCurrentLoad(currentState, videoId, generation)) return
        // The window slides forward every few rows during playback. Keep the highlight on the same
        // row instead of recomputing it from timestamps, which can point at the previous sentence.
        val shift = windowShift(currentState.segments, rows)
        onWindowShift(shift)
        val nowMs = playbackTimeMs()
        val cursor = playbackCursor.value
        val index = activeSubtitleIndex(rows, nowMs)
        val keptIndex =
            when {
                shift == null -> null
                cursor.currentIndex < 0 -> -1
                else -> (cursor.currentIndex - shift).takeIf { it in rows.indices }
            }
        val nextIndex = keptIndex ?: index
        val nextWordIndex =
            when {
                keptIndex != null -> cursor.activeWordIndex
                currentState.wordHighlightEnabled -> activeWordIndex(rows, index, nowMs)
                else -> -1
            }
        playbackCursor.update { it.copy(currentIndex = nextIndex, activeWordIndex = nextWordIndex) }
        state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) return@update current
            current.copy(
                segments = rows,
                stage = if (preparing) LoadStage.TRANSLATING else LoadStage.READY,
                // Nothing to say once the lines are ready (owner, 2026-11-27): no "Subtitles ready" note.
                statusMessage =
                    when {
                        current.translationError != null -> text(R.string.status_original_captions_only, emptyArray())
                        preparing -> text(R.string.status_preparing_nearby_translations, emptyArray())
                        else -> null
                    },
            )
        }
    }

    private fun onWifiNow(): Boolean = application.onWifi()

    /** How long a row waits for Google on the current network. */
    private fun currentGoogleWaitMs(): Long = googleWaitMs(state.value.googleWait, onWifiNow())

    /**
     * Google failed even after its retries: this video translates on the device now (the translation
     * flow follows [DualSubUiState.onDeviceFallback]) and the top-right icon explains why.
     */
    private fun fallBackToOnDevice(error: Exception) {
        rememberGoogleFailure()
        state.update { it.copy(onDeviceFallback = true, onlineTranslationFailureDetail = error.message) }
    }

    /** On mobile data, the next load starts without Google until Google answers again (see [startsWithoutGoogle]). */
    private fun rememberGoogleFailure() {
        if (!onWifiNow()) googleFailedOnMobile = true
    }

    /**
     * Right after Google failed on mobile data, a load on mobile data starts without Google, and
     * [recheckGoogle] asks Google as soon as a row plays. On Wi-Fi every load tries Google first.
     */
    private fun startsWithoutGoogle(): Boolean {
        val skip = googleFailedOnMobile && state.value.translationEngine == TranslationEngine.GOOGLE_WEB && !onWifiNow()
        checkGoogleSoon = skip
        return skip
    }

    /** "On this device only" with a language ML Kit has no model for: say which translator can do it. */
    private fun requireOnDeviceModel(
        source: String,
        target: String,
    ) {
        if (!translator.supports(source, target)) throw onlineOnlyError(source, target)
    }

    private fun onlineOnlyError(
        source: String,
        target: String,
    ): IllegalArgumentException {
        val missing = if (translator.supports(source, source)) target else source
        return IllegalArgumentException(text(R.string.status_translation_needs_online, arrayOf(languageName(missing))))
    }
}
