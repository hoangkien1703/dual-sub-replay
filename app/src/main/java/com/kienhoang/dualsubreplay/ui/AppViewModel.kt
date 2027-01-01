package com.kienhoang.dualsubreplay.ui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.webkit.CookieManager
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AI_KEYS_PREFERENCES
import com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_MODEL_PREFERENCE
import com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_THINKING_PREFERENCE
import com.kienhoang.dualsubreplay.assistant.AiHttpTransport
import com.kienhoang.dualsubreplay.assistant.AiKeyStore
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.assistant.AiTranslationThinking
import com.kienhoang.dualsubreplay.assistant.AiVideoSubtitleMaker
import com.kienhoang.dualsubreplay.assistant.SharedPreferencesSecretStorage
import com.kienhoang.dualsubreplay.assistant.StoredGeminiKeys
import com.kienhoang.dualsubreplay.assistant.aiKeyCipher
import com.kienhoang.dualsubreplay.assistant.aiTranslationModel
import com.kienhoang.dualsubreplay.data.AI_SENTENCE_BREAKS_PREFERENCE
import com.kienhoang.dualsubreplay.data.AI_SENTENCE_BREAK_TIMEOUT_MS
import com.kienhoang.dualsubreplay.data.AI_SUBTITLE_TRACK_ID
import com.kienhoang.dualsubreplay.data.AiSentenceBreakCache
import com.kienhoang.dualsubreplay.data.AiSubtitleStore
import com.kienhoang.dualsubreplay.data.AiSubtitleTrack
import com.kienhoang.dualsubreplay.data.AutoCaptionWordTimes
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.CaptionProvider
import com.kienhoang.dualsubreplay.data.CaptionTrackResult
import com.kienhoang.dualsubreplay.data.CrashReports
import com.kienhoang.dualsubreplay.data.FinishCaptionLines
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.ImmersionAccumulator
import com.kienhoang.dualsubreplay.data.ImmersionRepository
import com.kienhoang.dualsubreplay.data.ImmersionTimeTracker
import com.kienhoang.dualsubreplay.data.JapaneseDictionaryStore
import com.kienhoang.dualsubreplay.data.JapaneseMorphology
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.MY_TRANSCRIPT_TRACK_ID
import com.kienhoang.dualsubreplay.data.MyTranscriptStore
import com.kienhoang.dualsubreplay.data.PageFirstCaptionProvider
import com.kienhoang.dualsubreplay.data.PageTranscriptProblem
import com.kienhoang.dualsubreplay.data.PageTranscriptSource
import com.kienhoang.dualsubreplay.data.PageTranslationSource
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.RecentCaptionTracks
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.SONG_LYRICS_TRACK_ID
import com.kienhoang.dualsubreplay.data.SavedTranscripts
import com.kienhoang.dualsubreplay.data.SavedWord
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleStore
import com.kienhoang.dualsubreplay.data.SyncedLyricsSource
import com.kienhoang.dualsubreplay.data.VideoDescriptions
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.VocabularyRepository
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.YouTubeUrlParser
import com.kienhoang.dualsubreplay.data.applyAiSentenceBreaks
import com.kienhoang.dualsubreplay.data.captionDownloadProblem
import com.kienhoang.dualsubreplay.data.captionLineStep
import com.kienhoang.dualsubreplay.data.captionProblemCode
import com.kienhoang.dualsubreplay.data.createSiteCaptionProvider
import com.kienhoang.dualsubreplay.data.immersionLanguage
import com.kienhoang.dualsubreplay.data.isYouTubeVideoId
import com.kienhoang.dualsubreplay.data.lyricsLanguage
import com.kienhoang.dualsubreplay.data.meansBilibiliSignInNeeded
import com.kienhoang.dualsubreplay.data.meansNoCaptionsAtAll
import com.kienhoang.dualsubreplay.data.needsAiSentenceBreaks
import com.kienhoang.dualsubreplay.data.parseMyTranscript
import com.kienhoang.dualsubreplay.data.punctuateTrack
import com.kienhoang.dualsubreplay.data.retireLegacyDownloadJobs
import com.kienhoang.dualsubreplay.data.screenTextFallbackLanguage
import com.kienhoang.dualsubreplay.data.screenTextScriptFor
import com.kienhoang.dualsubreplay.data.storedDailyGoalMinutes
import com.kienhoang.dualsubreplay.data.youTubeCaptionDownload
import com.kienhoang.dualsubreplay.playback.VideoPositionStore
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import com.kienhoang.dualsubreplay.translation.GOOGLE_WAIT_PREFERENCE
import com.kienhoang.dualsubreplay.translation.GoogleWait
import com.kienhoang.dualsubreplay.translation.SubtitleTranslator
import com.kienhoang.dualsubreplay.translation.TRANSLATION_ENGINE_PREFERENCE
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.Collections

private val SHARED_HTTPS_URL = Regex("https://[^\\s]+")

class AppViewModel internal constructor(
    application: Application,
    private val captionProvider: CaptionProvider,
    private val pageTranscripts: PageTranscriptSource = PageTranscriptSource.Shared,
    private val pageTranslations: PageTranslationSource = PageTranslationSource.Shared,
) : AndroidViewModel(application) {
    constructor(application: Application) : this(
        application,
        // Survives Android closing the app in the background, so returning skips the caption download.
        // The YouTube page fetches the track first; the app's own lookup runs alongside as the fallback.
        RecentCaptionTracks(
            createSiteCaptionProvider(
                // Creator-written lines borrow word times from the same language's auto-generated track.
                youtube = AutoCaptionWordTimes(PageFirstCaptionProvider(PageTranscriptSource.Shared, youTubeCaptionDownload())),
                // Bilibili beta (GitHub builds): asked with the web view's cookies, so a sign-in on Bilibili's page counts.
                cookies = { url -> CookieManager.getInstance().getCookie(url) },
            ),
            File(application.cacheDir, "recent-caption-tracks"),
        ),
    )

    private val preferences = application.getSharedPreferences("dual_sub_preferences", 0)
    private val settings = AppSettingsStore(preferences)
    private val aiTransport by lazy { AiHttpTransport() }

    /** Subtitles Gemini made for videos without captions (owner pick 2026-11-08). */
    private val aiSubtitleStore = AiSubtitleStore(File(application.cacheDir, "ai-subtitles"))

    /** Songs' free synced lyrics, saved apart from the AI transcripts so each can be picked (owner pick 2026-11-25). */
    private val songLyricsStore = AiSubtitleStore(File(application.cacheDir, "song-lyrics"))
    private val savedTranscripts = SavedTranscripts(aiSubtitleStore, songLyricsStore)

    /** The learner's own transcripts, one per video, kept in files (not the cache) as they wrote them. */
    private val myTranscripts = MyTranscriptStore(File(application.filesDir, "my-transcripts"))

    /** Free synced lyrics for songs, asked before Gemini (owner pick 2026-11-17). */
    private val syncedLyrics = SyncedLyricsSource()
    private val geminiSubtitles by lazy {
        AiVideoSubtitleMaker(
            StoredGeminiKeys(
                AiKeyStore(
                    SharedPreferencesSecretStorage(application.getSharedPreferences(AI_KEYS_PREFERENCES, 0)),
                    aiKeyCipher(),
                ),
            ),
            aiTransport,
        )
    }

    internal val vocabulary = VocabularyRepository.get(application)
    internal val immersion = ImmersionRepository.get(application)

    init {
        // Before the saved tabs are read: a Bilibili tab stays only while its Beta switch is on.
        BetaSites.read(preferences)
        ScreenTextSetting.read(preferences)
        // Japanese word analysis downloads its dictionary here the first time Japanese is shown.
        JapaneseMorphology.useStore(JapaneseDictionaryStore(File(application.filesDir, "japanese-dictionary")))
        // Chinese word analysis reads data packaged in the APK.
        LearnerData.useAssets(application.assets)
        // Settings → Word colors → the word types whose color is off.
        HiddenWordTypes.attach(preferences)
    }

    private val immersionTracker = ImmersionTimeTracker()
    private val immersionAccumulator = ImmersionAccumulator()
    private var loadingJob: Job? = null
    private var loadGeneration = 0L
    private var latestPlaybackSecondMs = 0L

    /** The open video's latest playing time, for the box's ⏮ and ⏭ between two lines. */
    fun playbackTimeMs(): Long = latestPlaybackSecondMs

    private val playbackRequests = MutableStateFlow(CaptionPlaybackRequest())
    private var playbackKnown = false
    private var appVisible = true
    private var studySteering = false
    private val liveCaptionTracker = LiveCaptionTracker()
    private val rollUpCaptions = RollUpCaptionAssembler()
    private val captionHighlightResolver = CaptionHighlightResolver()
    private var liveCaptionProgress: LiveCaptionProgress? = null
    private var playbackSessionId: String? = null
    private val liveTranslationGate = LiveTranslationGate()
    private var liveTranslationJob: Job? = null

    /** The AI live captions' sentence translations, by sentence number and target language. */
    private val liveSentenceTranslations = HashMap<String, String>()
    private var rejectedLiveRevision: Long? = null

    private val tabStore = BrowserTabStore(preferences, preferences.getString("last_browser_url", null), CrashReports.takeSafeStart())
    private val videoPositions = VideoPositionStore.get(application)

    private val _state =
        MutableStateFlow(
            settings.loadInitialState(
                browserUrl = tabStore.value.active?.url?.let { urlAtSavedPosition(it, videoPositions) } ?: YOUTUBE_HOME_URL,
                browserTabs = tabStore.value,
            ),
        )
    val state: StateFlow<DualSubUiState> = _state.asStateFlow()

    private val _playbackCursor = MutableStateFlow(PlaybackCursor())

    /** High-frequency playback cursor (`currentIndex`, `activeWordIndex`, live caption text). */
    val playbackCursor: StateFlow<PlaybackCursor> = _playbackCursor.asStateFlow()

    /** Full UI state merged with [playbackCursor] for imperative readers (study playback, AI actions). */
    internal fun currentStateSnapshot(): DualSubUiState = _state.value.withCursor(_playbackCursor.value)

    /** The playing video's whole transcript for the Whole transcript sheet; null with live subtitles or between videos. */
    private val openTranscript = MutableStateFlow<WholeTranscript?>(null)
    internal val wholeTranscript: StateFlow<WholeTranscript?> = openTranscript.asStateFlow()

    /** Saves the whole transcript to a file the learner picked; runs on after the sheet closes. */
    internal val transcriptExport = TranscriptExporter(viewModelScope, application.contentResolver)

    private val translations =
        SubtitleTranslationPipeline(
            application = application,
            bergamotModelDirectory = File(application.filesDir, "translation-models"),
            scope = viewModelScope,
            state = _state,
            playbackCursor = _playbackCursor,
            playbackRequests = playbackRequests,
            openTranscript = openTranscript,
            pageTranslations = pageTranslations,
            aiTransport = { aiTransport },
            playbackTimeMs = { latestPlaybackSecondMs },
            isCurrentLoad = ::isCurrentLoad,
            onWindowShift = { shift ->
                if (shift == null) {
                    liveCaptionTracker.reset()
                    captionHighlightResolver.reset()
                } else if (shift > 0) {
                    liveCaptionTracker.shift(shift)
                    captionHighlightResolver.shift(shift)
                }
            },
            text = { id, args -> text(id, *args) },
            languageName = ::languageName,
        )

    /** Settings → Translation → Languages on this device. */
    internal val languageDownloads =
        LanguageDownloadsController(
            scope = viewModelScope,
            packs =
                LanguagePacksWithJapaneseDictionary(
                    models =
                        object : LanguagePacks {
                            override suspend fun available() = translations.translator.downloadableLanguages()

                            override suspend fun downloaded() = translations.translator.downloadedLanguages()

                            override suspend fun download(code: String) = translations.translator.downloadLanguage(code)

                            override suspend fun remove(code: String) = translations.translator.removeLanguage(code)
                        },
                    dictionaryInstalled = JapaneseMorphology::isDictionaryInstalled,
                    installDictionary = JapaneseMorphology::installDictionary,
                    removeDictionary = JapaneseMorphology::removeDictionary,
                ),
        )

    private val browserTabs =
        BrowserTabController(
            tabStore = tabStore,
            settings = settings,
            videoPositions = videoPositions,
            state = _state,
            onOpenVideo = ::openVideo,
            onClearVideo = ::clearActiveVideo,
            onTabsChanged = { tabs -> WebTabIcons.prune(application, activeWebTabIconKeys(tabs)) },
        )

    private val wordLearning =
        WordLearningController(
            application = application,
            scope = viewModelScope,
            state = state,
            vocabulary = vocabulary,
            lineCorrections = translations.lineCorrections,
            aiTransport = { aiTransport },
            translateText = translations::translateSelection,
            translateWordsForLinks = translations::translateWordsForLinks,
            askOtherMeanings = translations::otherMeanings,
            videoTitle = ::videoTitle,
        )

    private val aiSubtitles =
        AiSubtitleRunner(
            scope = viewModelScope,
            store = aiSubtitleStore,
            askPart = { videoId, startMs, endMs -> geminiSubtitles.part(videoId, startMs, endMs) },
            durationOf = { videoId ->
                WebVideoBridge.playback.value
                    ?.takeIf { it.videoId == videoId }
                    ?.videoLengthMs
            },
            onStatus = { status -> _state.update { it.copy(aiSubtitles = status) } },
            onReady = { videoId -> if (_state.value.activeVideoId == videoId) loadVideo(videoId, showPanel = true) },
            playbackMs = { latestPlaybackSecondMs },
        )

    private val visibilityListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ORIGINAL_VISIBILITY || key == TRANSLATED_VISIBILITY || key == STUDY_PLAY_MODE_PREFERENCE || key == null) {
                _state.update(settings::readVisibilityState)
            }
            if (key == PAGE_TOKEN_CAPTIONS_PREFERENCE || key == PAGE_TOKEN_NEEDED_PREFERENCE || key == null) {
                settings.readPageTokenMode(pageTranscripts)
            }
            if (key in BETA_SETTING_KEYS || key == null) {
                BetaSites.read(preferences)
                ScreenTextSetting.read(preferences)
                // Text on the video turned off in Settings: the captions come back.
                if (screenTextOff() && ScreenTextBridge.request.value != null && !leaveScreenText()) ScreenTextBridge.stop()
            }
            if (key == FULLSCREEN_FONT_SCALE_PREFERENCE || key == null) {
                _state.update { it.copy(fullscreenFontScale = storedFullscreenFontScale(preferences)) }
            }
        }

    override fun onCleared() {
        flushImmersion()
        loadingJob?.cancel()
        aiSubtitles.stop()
        ScreenTextBridge.stop()
        LiveAudioCaptionBridge.stop()
        preferences.unregisterOnSharedPreferenceChangeListener(visibilityListener)
        super.onCleared()
    }

    internal fun onWebPlaybackPaused(
        videoId: String,
        paused: Boolean,
    ) {
        if (_state.value.activeVideoId != videoId) return
        if (paused && !_state.value.playbackPaused) flushImmersion()
        _state.update { it.copy(playbackPaused = paused, pausedSeek = it.pausedSeek.takeIf { paused }) }
        updatePlaybackRequest()
    }

    /** Listen first's replay with subtitles started or ended (see [StudyPlaybackDriver.showsLinesWhilePlaying]). */
    internal fun setStudyReplayShowsLines(shows: Boolean) {
        _state.update { if (it.studyReplayShowsLines == shows) it else it.copy(studyReplayShowsLines = shows) }
    }

    /**
     * The play modes or the loop steer the video (see `studySteersPlayback`): off screen the lines
     * around the playing time keep coming, or a repeat or loop would lose its line (25kiuo, #81,
     * 2026-11-12).
     */
    internal fun setStudySteering(steering: Boolean) {
        studySteering = steering
        updatePlaybackRequest()
    }

    internal fun setAppVisible(visible: Boolean) {
        appVisible = visible
        if (!visible) {
            immersionTracker.reset()
            flushImmersion()
        }
        updatePlaybackRequest()
    }

    /** Credits watched time to the language being learned; see [ImmersionTimeTracker]. */
    private fun trackImmersion(
        current: DualSubUiState,
        videoId: String,
        timeMs: Long,
        seek: Boolean,
    ) {
        val now = SystemClock.elapsedRealtime()
        val language = immersionLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        val playing = appVisible && !current.playbackPaused && !seek && language != null
        val credited = immersionTracker.onTick(now, timeMs, playing)
        if (language != null && credited > 0) immersionAccumulator.add(LocalDate.now(), language, videoId, credited)
        if (immersionAccumulator.shouldFlush(now)) flushImmersion()
    }

    private fun flushImmersion() {
        immersion.record(immersionAccumulator.drain(SystemClock.elapsedRealtime()))
    }

    private fun updatePlaybackRequest(seek: Boolean = false) {
        playbackRequests.update {
            CaptionPlaybackRequest(
                // Translation scheduling needs seconds, while karaoke keeps its 33 ms clock.
                timeMs =
                    if (seek || !it.enabled || latestPlaybackSecondMs / 1000 != it.timeMs / 1000) {
                        latestPlaybackSecondMs
                    } else {
                        it.timeMs
                    },
                paused = _state.value.playbackPaused,
                enabled = (appVisible || studySteering) && playbackKnown && _state.value.activeVideoId != null,
                seekGeneration = it.seekGeneration + if (seek) 1 else 0,
                translationAttempt = it.translationAttempt,
            )
        }
    }

    init {
        viewModelScope.launch { application.internetOnline().onInternetBack { retryAfterInternetBack() } }
    }

    init {
        settings.remove(KARAOKE_TIMING_MODE_PREFERENCE)
        WebTabIcons.prune(application, activeWebTabIconKeys(tabStore.value))
        preferences.registerOnSharedPreferenceChangeListener(visibilityListener)
        settings.readPageTokenMode(pageTranscripts)
        pageTranscripts.onTokenLearned = { needed -> settings.putBoolean(PAGE_TOKEN_NEEDED_PREFERENCE, needed) }
        viewModelScope.launch {
            try {
                vocabulary.refresh()
                retireLegacyDownloadJobs(application)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                // The saved-words screen reports storage failures with a retry on reopen.
            }
        }
        if (_state.value.preloadModelsEnabled) {
            val source = _state.value.sourcePreference.takeUnless { it == "auto" } ?: "en"
            translations.warmTranslationModel(sourceLanguage = source, targetLanguage = _state.value.targetLanguage)
        }
        // The page got the full transcript after live subtitles took over: load it.
        viewModelScope.launch {
            pageTranscripts.lateTranscripts.collect { videoId ->
                val current = _state.value
                if (current.activeVideoId == videoId && current.liveFallback && !current.retryingTranscript &&
                    !ScreenTextBridge.replacesCaptions(videoId) && !LiveAudioCaptionBridge.replacesCaptions(videoId)
                ) {
                    loadVideo(videoId, showPanel = current.subtitlePanelVisible)
                }
            }
        }
        // The page found, after live subtitles took over, that the video has no captions at all.
        viewModelScope.launch {
            pageTranscripts.lateNoCaptions.collect(::showLateNoCaptions)
        }
        viewModelScope.launch {
            ScreenTextBridge.status.collect { status ->
                _state.update { it.copy(screenText = status) }
                // The picture's text was picked over the captions but can't be read: the captions come back.
                val videoId = status?.videoId?.takeIf { status.replacesCaptions && status.phase == ScreenTextPhase.UNAVAILABLE }
                if (videoId != null && _state.value.activeVideoId == videoId) {
                    loadVideo(videoId, showPanel = _state.value.subtitlePanelVisible)
                }
            }
        }
        viewModelScope.launch {
            LiveAudioCaptionBridge.status.collect { status -> _state.update { it.copy(liveAudio = status) } }
        }
        // Push AI live words straight to the overlay and panel as soon as Gemini sends them (no 100 ms poll wait).
        viewModelScope.launch {
            LiveAudioCaptionBridge.line.collect { line ->
                val current = _state.value
                if (line != null && current.liveFallback && current.activeVideoId == line.videoId) {
                    LiveAudioCaptionBridge.liveSample(line.videoId)?.let { updateLiveSubtitle(line.videoId, it, seek = false) }
                }
            }
        }
        // Each finished sentence of the AI live captions is translated once (owner pick 2026-12-12).
        viewModelScope.launch {
            combine(
                LiveAudioCaptionBridge.sentences,
                _state.map { it.activeVideoId to it.targetLanguage }.distinctUntilChanged(),
            ) { sentences, (videoId, target) -> Triple(sentences.filter { it.videoId == videoId }, videoId, target) }
                // A translation under way finishes even when the next sentence comes (it used to be dropped and stay "Translating…").
                .conflate()
                .collect { (sentences, videoId, target) -> translateLiveSentences(sentences, videoId, target) }
        }
        // A live stream is known as soon as the page player says so, so the panel can offer AI live captions at once.
        viewModelScope.launch {
            pageTranscripts.liveVideos.collect { videoId -> _state.update { it.copy(pageLiveVideoId = videoId) } }
        }
        // The remote switch turns reading off at once: the captions come back.
        viewModelScope.launch {
            RemoteSwitchState.switches.collect { switches ->
                if (switches.screenTextOff && ScreenTextBridge.request.value != null && !leaveScreenText()) ScreenTextBridge.stop()
            }
        }
    }

    private val betaSiteOfferFlow = MutableStateFlow<BetaSiteOffer?>(null)

    /** A shared link to a Beta site that is off, waiting for "Turn on" or the X; null otherwise. */
    internal val betaSiteOffer: StateFlow<BetaSiteOffer?> = betaSiteOfferFlow.asStateFlow()

    /** The learner turned the offered Beta site on: the link they shared opens now. */
    internal fun acceptBetaSiteOffer() {
        val offer = betaSiteOfferFlow.value ?: return
        betaSiteOfferFlow.value = null
        turnOnBetaSite(preferences, offer.site)
        acceptSharedText(offer.url)
    }

    internal fun dismissBetaSiteOffer() {
        betaSiteOfferFlow.value = null
    }

    fun acceptSharedText(text: String) {
        val youtubeId = YouTubeUrlParser.extractVideoId(text)
        // A card's "DualSub Replay 1:23" link starts the video at its line.
        val start = YouTubeUrlParser.extractStartSeconds(text)?.let { "&t=${it}s" }.orEmpty()
        val watchUrl = youtubeId?.let { mobileWatchUrl(it) + start } ?: sharedBilibiliUrl(text)
        if (watchUrl == null) {
            // A link to a Beta site that is off asks to turn it on instead of doing nothing.
            offBetaSiteLink(text)?.let { betaSiteOfferFlow.value = it }
            return
        }
        // A b23.tv short link names no video yet: the page reports it once Bilibili has redirected.
        val videoId = youtubeId ?: VideoKeys.fromUrl(watchUrl)
        browserTabs.navigateToUrl(watchUrl)
        if (videoId != null) openVideo(videoId)
    }

    /** The first Bilibili address in shared [text] (Bilibili's share text puts a title before it), while its Beta site is on. */
    private fun sharedBilibiliUrl(text: String): String? =
        SHARED_HTTPS_URL.findAll(text).map { it.value.trimEnd('.', ',', ')', '】') }.firstOrNull { url ->
            classifyMainFrameUrl(url) == EmbeddedNavigationDecision.BILIBILI_WEB
        }

    fun onYouTubePageChanged(url: String) = browserTabs.onPageChanged(url)

    /** An ad plays before [videoId] starts: its first lines are translated meanwhile, so they are ready after it. */
    internal fun onWebAdPlaying(videoId: String) {
        if (playbackKnown || _state.value.activeVideoId != videoId) return
        playbackKnown = true
        updatePlaybackRequest()
    }

    internal fun onWebPlaybackSecond(
        videoId: String,
        second: Float,
        liveCaption: LiveCaptionSample? = null,
        sessionId: String = "",
    ) {
        val current = _state.value
        if (current.activeVideoId != videoId || !second.isFinite()) return
        val timeMs = (second.coerceAtLeast(0f) * 1_000).toLong()
        val normalizedSessionId = sessionId.takeIf(String::isNotBlank)
        val sessionChanged =
            normalizedSessionId != null &&
                playbackSessionId?.let { it != normalizedSessionId } == true
        if (normalizedSessionId != null) playbackSessionId = normalizedSessionId
        if (sessionChanged) {
            val scrub = current.playbackPaused && !current.liveFallback && isPageScrub(sessionId)
            _state.update { it.copy(pausedSeek = if (scrub) PausedSeek(sessionId, timeMs) else null) }
        }
        val seek =
            sessionChanged ||
                timeMs + LIVE_CAPTION_BACKWARD_SEEK_RESET_MS < latestPlaybackSecondMs ||
                timeMs > latestPlaybackSecondMs + 2_000L
        if (seek) {
            liveCaptionTracker.reset()
            captionHighlightResolver.reset()
            liveCaptionProgress = null
        }
        trackImmersion(current, videoId, timeMs, seek)
        latestPlaybackSecondMs = timeMs
        playbackKnown = true
        updatePlaybackRequest(seek)
        if (current.liveFallback) {
            val wholeLine = liveCaption?.rollUp == true || liveCaption?.screenText == true || liveCaption?.aiAudio == true
            updateLiveFallbackPlayback(videoId, rollUpCaptions.transform(liveCaption, timeMs, seek), seek, wholeLine)
        } else {
            // Captions arrived after all: they replace the text read from the picture. AI live captions
            // picked for a video keep the live path (liveFallback) until they're left, so they aren't here.
            if (ScreenTextBridge.request.value != null) ScreenTextBridge.stop()
            updateTranscriptPlayback(current, liveCaption, timeMs)
        }
    }

    private fun updateLiveFallbackPlayback(
        videoId: String,
        liveCaption: LiveCaptionSample?,
        seek: Boolean,
        rollUp: Boolean,
    ) {
        val current = _state.value
        updateLiveSubtitle(videoId, liveCaption, seek)
        val accepted =
            liveCaption?.takeIf {
                liveTranslationGate.key != null &&
                    liveTranslationKey(it, videoId, current.targetLanguage, current.hideSoundCues) == liveTranslationGate.key &&
                    it.revision != rejectedLiveRevision
            }
        // A roll-up sentence is shown once it is finished, so there is no word to follow.
        liveCaptionProgress = accepted?.takeUnless { rollUp }?.let { reconcileLiveCaptionProgress(liveCaptionProgress, it) }
        val nextWord = if (current.wordHighlightEnabled) liveCaptionProgress?.activeWordIndex ?: -1 else -1
        _playbackCursor.update { if (it.activeWordIndex == nextWord) it else it.copy(activeWordIndex = nextWord) }
        // Live streams list no caption tracks; the no-captions card must not offer AI subtitles for them.
        val liveStream = pageTranscripts.isLive(videoId)
        if (current.liveStream != liveStream) {
            _state.update { it.copy(liveStream = liveStream) }
        }
    }

    private fun updateTranscriptPlayback(
        current: DualSubUiState,
        liveCaption: LiveCaptionSample?,
        timeMs: Long,
    ) {
        val timedIndex = activeSubtitleIndex(current.segments, timeMs)
        val referenceIndex = if (timedIndex >= 0) timedIndex else nearestSegmentIndex(current.segments, timeMs)
        val livePosition =
            if (shouldCaptureLiveCaptions(current.generatedCaptions, current.wordHighlightEnabled)) {
                val sample =
                    liveCaption?.takeIf {
                        (it.videoId == null || it.videoId == current.activeVideoId) &&
                            (
                                it.languageCode == null ||
                                    it.languageCode.substringBefore('-') == current.resolvedSourceLanguage?.substringBefore('-')
                            )
                    }
                liveCaptionTracker.resolve(sample, current.segments, referenceIndex, timeMs)
            } else {
                null
            }
        val timedWordIndex = activeWordIndex(current.segments, timedIndex, timeMs)
        val position =
            captionHighlightResolver.resolve(
                generatedCaptions = current.generatedCaptions,
                wordHighlightEnabled = current.wordHighlightEnabled,
                timedSegmentIndex = timedIndex,
                timedWordIndex = timedWordIndex,
                livePosition = livePosition,
                playbackTimeMs = timeMs,
            )
        val index = position?.segmentIndex ?: -1
        val wordIndex = position?.wordIndex ?: -1
        val cursor = _playbackCursor.value
        val gapEndMs = if (index < 0) openTranscript.value?.longGapEndAfter(timeMs) else null
        if (index != cursor.currentIndex || wordIndex != cursor.activeWordIndex || gapEndMs != cursor.captionGapEndMs) {
            val indexChanged = index != cursor.currentIndex
            _playbackCursor.update { it.copy(currentIndex = index, activeWordIndex = wordIndex, captionGapEndMs = gapEndMs) }
            if (indexChanged && index >= 0) {
                wordLearning.prepareMeaningsAhead(index)
                wordLearning.prepareWordLinks(index)
            }
        }
    }

    private fun updateLiveSubtitle(
        videoId: String,
        sample: LiveCaptionSample?,
        seek: Boolean,
    ) {
        if (seek) rejectedLiveRevision = sample?.revision
        val key =
            liveTranslationKey(
                sample?.takeUnless { it.revision == rejectedLiveRevision },
                videoId,
                _state.value.targetLanguage,
                _state.value.hideSoundCues,
            )
        val streamingWords = key != null && sample?.aiAudio == true
        val tentativeStart = sample?.tentativeStart?.takeIf { key != null && it < key.text.length }
        if (!liveTranslationGate.update(key, seek)) {
            if (streamingWords) showGrowingLiveState(tentativeStart)
            return
        }
        liveTranslationJob?.cancel()
        val ticket = liveTranslationGate.generation
        // Live word-by-word captions show the translations of the finished sentences on the line.
        val liveTranslated = if (streamingWords) lineTranslation(key?.text, _state.value.liveSentences) else null
        _playbackCursor.update {
            it.copy(liveOriginal = key?.text, liveTranslated = liveTranslated, liveTentativeStart = tentativeStart)
        }
        val resolvedLang = key?.language?.takeUnless { it == AUTO_LIVE_LANGUAGE }
        _state.update {
            it.copy(
                resolvedSourceLanguage = resolvedLang ?: if (key == null) null else it.resolvedSourceLanguage,
                statusMessage =
                    when {
                        streamingWords -> text(R.string.status_current_captions_only)
                        key != null -> text(R.string.status_translating_live_captions)
                        it.readsScreenText() -> text(R.string.screen_text_reading)
                        it.listensToLiveAudio() -> text(R.string.live_audio_listening)
                        // A Bilibili video (beta) keeps its own card's words, never "Waiting for YouTube captions" (25kiuo, #81).
                        VideoKeys.isBilibili(videoId) -> it.statusMessage
                        else -> text(R.string.status_waiting_for_captions)
                    },
            )
        }
        if (key == null) return
        if (key.language != AUTO_LIVE_LANGUAGE && !TranslationLanguages.isSupported(key.language)) {
            _state.update {
                it.copy(statusMessage = text(R.string.status_live_translation_not_supported, languageName(key.language)))
            }
            return
        }
        if (streamingWords) return
        launchDebouncedLiveTranslation(videoId, key, ticket)
    }

    private fun launchDebouncedLiveTranslation(
        videoId: String,
        key: LiveTranslationKey,
        ticket: Long,
    ) {
        liveTranslationJob =
            viewModelScope.launch {
                try {
                    val translated =
                        debouncedLiveTranslation(
                            key,
                            isCurrent = {
                                liveTranslationGate.accepts(ticket, key) && _state.value.liveFallback &&
                                    _state.value.activeVideoId == videoId
                            },
                            translate = translations::translateText,
                        ) ?: return@launch
                    if (liveTranslationGate.accepts(ticket, key) && _state.value.liveFallback && _state.value.activeVideoId == videoId) {
                        _playbackCursor.update { it.copy(liveTranslated = translated) }
                        _state.update { it.copy(statusMessage = text(R.string.status_current_captions_only)) }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    if (liveTranslationGate.accepts(ticket, key)) {
                        _state.update { it.copy(statusMessage = text(R.string.status_live_translation_unavailable)) }
                    }
                }
            }
    }

    /**
     * [language] is "auto", a language code, or a track from the video's list ([trackChoiceCode]).
     * A track is kept for this video only; its language becomes the preference for later videos.
     */
    fun setSourcePreference(language: String) {
        // A web tab has its own player. Do not validate against or reload the previous YouTube video.
        val tab = _state.value.browserTabs.active
        if (tab?.webBrowser == true) {
            if (language != "auto" && !TranslationLanguages.isSupported(language)) return
            settings.putString("preferred_caption_language", language)
            _state.update { it.copy(sourcePreference = language, pickedTrack = null) }
            return
        }
        // Any pick in the list ends "Text on the video" and live AI captions; picking the same captions again just brings them back.
        leaveScreenText()
        leaveLiveAudio()
        val current = _state.value
        val track = pickedCaptionTrack(language, current.availableSourceLanguages)
        if (language.startsWith(TRACK_CHOICE_PREFIX) && track == null) return
        val normalized =
            track?.let { TranslationLanguages.normalize(it.code) }
                ?: language.takeIf { it == "auto" }
                ?: TranslationLanguages.normalize(language)
        if (!shouldAcceptSourcePreference(normalized, current.availableSourceLanguages)) return
        if (track != null) {
            if (current.sourcePreference == normalized && current.loadedTrackId == track.trackId) return
        } else if (current.sourcePreference == normalized) {
            return
        }
        settings.putString("preferred_caption_language", normalized)
        liveTranslationJob?.cancel()
        liveTranslationGate.reset()
        _state.update { it.copy(sourcePreference = normalized, pickedTrack = track?.trackId) }
        val videoId = _state.value.activeVideoId ?: return
        loadVideo(videoId, showPanel = true)
    }

    /** Fetches [videoId]'s captions in the picked track or chosen original language, or Auto's pick when none is chosen. */
    private suspend fun fetchCaptionTrack(videoId: String): CaptionTrackResult {
        // The learner's own transcript (Settings → Music → My transcripts) when picked, or with nothing picked.
        val myTranscriptsOn = preferences.getBoolean(MY_TRANSCRIPTS_PREFERENCE, DEFAULT_MY_TRANSCRIPTS)
        val mine = if (myTranscriptsOn) myTranscripts.read(videoId) else null
        _state.update { if (it.activeVideoId == videoId) it.copy(myTranscriptSaved = mine != null) else it }
        val picked = _state.value.pickedTrack.takeUnless { it == MY_TRANSCRIPT_TRACK_ID && mine == null }
        if (mine != null && (picked == null || picked == MY_TRANSCRIPT_TRACK_ID)) {
            return mine.asCaptionTrack(aiSubtitleLanguage(mine.language), MY_TRANSCRIPT_TRACK_ID)
        }
        // A transcript Gemini made for this video earlier, or the song's free lyrics, when picked;
        // with nothing picked, the AI transcript and then the lyrics, as YouTube's captions are often worse.
        val saved = savedTranscripts.forPick(videoId, picked)
        if (saved != null) {
            val (trackId, track) = saved
            val named = aiSubtitleLanguage(track.language)
            // Lyrics saved before v1.9.34 were named after the captions or the learning language.
            val language = if (trackId == SONG_LYRICS_TRACK_ID) lyricsLanguage(track.cues().map { it.text }, named) else named
            return track.asCaptionTrack(language, trackId)
        }
        return captionProvider.fetch(
            videoId,
            preferredCaptionLanguages(_state.value.sourcePreference),
            settings.learningLanguage(),
            picked?.takeUnless { it == AI_SUBTITLE_TRACK_ID || it == SONG_LYRICS_TRACK_ID || it == MY_TRANSCRIPT_TRACK_ID },
        )
    }

    /** The video's own YouTube tracks, without the AI transcript or song lyrics. */
    private fun youtubeTracksOf(state: DualSubUiState): List<CaptionLanguage> =
        state.availableSourceLanguages.filter {
            it.trackId != AI_SUBTITLE_TRACK_ID && it.trackId != SONG_LYRICS_TRACK_ID && it.trackId != MY_TRANSCRIPT_TRACK_ID
        }

    /** The language Gemini named, or the learning language when it named none the app knows. */
    private fun aiSubtitleLanguage(named: String): String =
        TranslationLanguages.normalize(named).takeIf { named.isNotBlank() && TranslationLanguages.isSupported(it) }
            ?: settings.learningLanguage()
            ?: "en"

    /** The no-captions card's button: Gemini makes subtitles for the open video, starting with the playing part. */
    fun makeAiSubtitles() {
        if (IS_PLAY_BUILD) return
        // Gemini reads YouTube links only.
        val videoId = _state.value.activeVideoId?.takeUnless(VideoKeys::isBilibili) ?: return
        // A song without captions may have free synced lyrics: those come first, unless none matched already.
        val suggestLyrics = preferences.getBoolean(SUGGEST_LYRICS_PREFERENCE, DEFAULT_SUGGEST_LYRICS)
        if (suggestLyrics && looksLikeSong(WebVideoBridge.playback.value?.takeIf { it.videoId == videoId })) {
            useAiTranscript(geminiReady = true, if (_state.value.noFreeLyrics()) TranscriptAsk.AI_NOW else TranscriptAsk.LYRICS_THEN_AI)
            return
        }
        aiSubtitles.start(videoId, latestPlaybackSecondMs)
    }

    /**
     * The no-captions card's "Read the text on the video" (owner OK 2026-12-08,
     * docs/specs/2026-12-08-read-text-on-the-video.md): the text burned into the open video's picture
     * becomes its live subtitle line, read on the phone.
     */
    fun readScreenText() = startScreenText(replacesCaptions = false)

    /**
     * "AI live real-time (Gemini)" (GitHub build only, owner picks 2026-12-12, docs/specs/2026-12-11-live-ai-captions-from-page-sound.md):
     * from the panel's "Start AI live captions" on a live stream, or from the Original language list on
     * any video. Uses `gemini-transcribe-live-1` (true word-by-word, lower quota burn) and the app's
     * translation; Gemini 4 Live Translate was removed (owner 2026-12-12).
     */
    fun listenWithAi() {
        if (!LIVE_AUDIO_CAPTIONS_BUILT) return
        val current = _state.value
        val videoId = current.activeVideoId?.takeUnless(VideoKeys::isBilibili) ?: return
        if (LiveAudioCaptionBridge.listening(videoId)) return
        val picked = current.sourcePreference.takeUnless { it == "auto" || it.startsWith(TRACK_CHOICE_PREFIX) }
        val request = LiveAudioRequest(videoId, picked)
        ScreenTextBridge.stop()
        if (!LiveAudioCaptionBridge.replacesCaptions(videoId)) takeOverCaptions()
        LiveAudioCaptionBridge.start(request)
    }

    /** The Original language list offers "AI live real-time (Gemini)" while a video is open (GitHub build only). */
    fun canChooseLiveAudio(): Boolean =
        LIVE_AUDIO_CAPTIONS_BUILT && _state.value.activeVideoId?.let { !VideoKeys.isBilibili(it) } == true

    /** The panel's "Back to captions": nothing more goes to Gemini, and the video's captions come back. */
    fun stopLiveAudioCaptions() {
        leaveLiveAudio()
    }

    /** Leaves the AI live captions, loading the video's captions again; false when they weren't picked. */
    fun leaveLiveAudio(): Boolean {
        val videoId = _state.value.activeVideoId
        if (!LiveAudioCaptionBridge.replacesCaptions(videoId)) return false
        LiveAudioCaptionBridge.stop()
        videoId?.let { loadVideo(it, showPanel = _state.value.subtitlePanelVisible) }
        return true
    }

    /** Updates the tentative-word boundary when the displayed live words stay unchanged. */
    private fun showGrowingLiveState(tentativeStart: Int?) {
        _playbackCursor.update { current ->
            if (current.liveTentativeStart == tentativeStart) current else current.copy(liveTentativeStart = tentativeStart)
        }
    }

    /**
     * Shows the live captions' finished [sentences] of [videoId] with their translations into [target],
     * translating each once, newest first, so the line under the video is never more than a sentence behind.
     */
    private suspend fun translateLiveSentences(
        sentences: List<LiveAudioSentence>,
        videoId: String?,
        target: String,
    ) {
        fun publish() {
            val lines =
                sentences.map {
                    LiveSentenceLine(it.number, it.text, liveSentenceTranslations[liveSentenceKey(it.number, target)], it.mediaTimeMs)
                }
            _state.update { if (it.liveSentences == lines) it else it.copy(liveSentences = lines) }
            if (LiveAudioCaptionBridge.listening(videoId)) {
                _playbackCursor.update {
                    val onLine = it.liveOriginal?.let { line -> lineTranslation(line, lines) }
                    if (it.liveOriginal == null || it.liveTranslated == onLine) it else it.copy(liveTranslated = onLine)
                }
            }
        }
        val kept = sentences.map { liveSentenceKey(it.number, target) }.toSet()
        liveSentenceTranslations.keys.retainAll(kept)
        publish()
        if (videoId == null) return
        for (sentence in sentences.asReversed().take(LIVE_SENTENCES_TRANSLATED)) {
            val cacheKey = liveSentenceKey(sentence.number, target)
            if (cacheKey in liveSentenceTranslations) continue
            val sample =
                LiveCaptionSample(sentence.text, sentence.number, sentence.mediaTimeMs, true, videoId, sentence.language, aiAudio = true)
            val key = liveTranslationKey(sample, videoId, target, _state.value.hideSoundCues) ?: continue
            if (key.language != AUTO_LIVE_LANGUAGE && !TranslationLanguages.isSupported(key.language)) continue
            val translated =
                try {
                    translations.translateText(key.language, key.target, key.text)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // This sentence stays untranslated in the list; the next one tries again.
                    continue
                }
            liveSentenceTranslations[cacheKey] = translated
            publish()
        }
    }

    /** The open video's own captions step aside: the live line path takes over, empty, for text the app writes itself. */
    private fun takeOverCaptions() {
        loadGeneration++
        loadingJob?.cancel()
        _state.value.activeVideoId?.let { if (aiSubtitles.isRunning(it)) aiSubtitles.stop() }
        liveCaptionTracker.reset()
        liveCaptionProgress = null
        rejectedLiveRevision = null
        liveTranslationGate.reset()
        liveTranslationJob?.cancel()
        _playbackCursor.value = PlaybackCursor()
        _state.update {
            it.copy(
                liveFallback = true,
                liveOriginal = null,
                liveTranslated = null,
                liveTentativeStart = null,
                retryingTranscript = false,
                fullTranscriptProblem = null,
                noCaptions = false,
                captionsNeedSignIn = false,
                segments = emptyList(),
                currentIndex = -1,
                activeWordIndex = -1,
                stage = LoadStage.READY,
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    private fun startScreenText(replacesCaptions: Boolean) {
        if (screenTextOff()) return
        val current = _state.value
        val videoId = current.activeVideoId?.takeUnless(VideoKeys::isBilibili) ?: return
        LiveAudioCaptionBridge.stop()
        val title = videoTitle(videoId).orEmpty()
        ScreenTextBridge.start(
            ScreenTextRequest(
                videoId = videoId,
                script = screenTextScriptFor(title, current.resolvedSourceLanguage ?: current.sourcePreference),
                fallbackLanguage = screenTextFallbackLanguage(current.resolvedSourceLanguage ?: current.sourcePreference),
                replacesCaptions = replacesCaptions,
            ),
        )
    }

    /** The Original language list offers "Text on the video" for an open YouTube video this phone can read. */
    fun canChooseScreenText(): Boolean {
        val current = _state.value
        return current.activeVideoId?.takeUnless(VideoKeys::isBilibili) != null && !current.screenTextUnavailable() &&
            !screenTextOff()
    }

    /**
     * "Text on the video" in the Original language list (owner OK 2026-12-08): the subtitles burned into
     * the picture are read in place of the video's own captions, which are often automatic and worse.
     * It lasts for this video only; picking a track, Auto or another video brings the captions back.
     */
    fun readScreenTextOverCaptions() {
        val current = _state.value
        val videoId = current.activeVideoId?.takeUnless(VideoKeys::isBilibili) ?: return
        if (ScreenTextBridge.replacesCaptions(videoId) || screenTextOff()) return
        LiveAudioCaptionBridge.stop()
        takeOverCaptions()
        startScreenText(replacesCaptions = true)
    }

    /** Leaves "Text on the video" picked over the captions, loading the captions again; false when it wasn't. */
    fun leaveScreenText(): Boolean {
        val videoId = _state.value.activeVideoId
        if (!ScreenTextBridge.replacesCaptions(videoId)) return false
        ScreenTextBridge.stop()
        videoId?.let { loadVideo(it, showPanel = _state.value.subtitlePanelVisible) }
        return true
    }

    /**
     * A better transcript for the open video (owner picks 2026-11-17, 2026-11-24 and 2026-11-25). A
     * saved one loads at once. [ask] says which: "Get real lyrics" and "Song lyrics (LRCLIB)" in the
     * Original language list look only for free synced lyrics and never use AI; "Make subtitles with
     * AI" for a song tries free lyrics first, then Gemini; "AI transcript (Gemini)" in the list and
     * "Write lyrics with AI" go to Gemini at once (for a playlist with some songs' lyrics, Gemini
     * writes only the rest). Gemini writes from the playing part while the current lines keep
     * showing, and replaces them as soon as its first part is in. YouTube's tracks are kept with it,
     * so the list can go back. Returns false when AI is asked for without a Gemini key and nothing
     * is saved, so the caller opens Settings → AI assistant.
     */
    internal fun useAiTranscript(
        geminiReady: Boolean,
        ask: TranscriptAsk = TranscriptAsk.LYRICS_THEN_AI,
    ): Boolean {
        if (IS_PLAY_BUILD) return true
        val current = _state.value
        val videoId = current.activeVideoId ?: return true
        val playing = WebVideoBridge.playback.value?.takeIf { it.videoId == videoId }
        if (ask == TranscriptAsk.FREE_LYRICS) {
            useSongLyrics(videoId, playing, current)
            return true
        }
        val freeLyricsFirst = looksLikeSong(playing) && ask != TranscriptAsk.AI_NOW
        if (!freeLyricsFirst && !geminiReady && savedTranscripts.aiTranscript(videoId) == null) return false
        _state.update {
            it.copy(pickedTrack = AI_SUBTITLE_TRACK_ID, aiTranscriptSuggestionClosed = it.aiTranscriptSuggestionClosed - videoId)
        }
        if (aiSubtitles.isRunning(videoId)) return true
        val youtubeTracks = youtubeTracksOf(current)
        viewModelScope.launch {
            val savedAi = withContext(Dispatchers.IO) { savedTranscripts.aiTranscript(videoId) }
            val lyrics = if (savedAi == null) withContext(Dispatchers.IO) { savedTranscripts.songLyrics(videoId) } else null
            if (_state.value.activeVideoId != videoId) return@launch
            when {
                savedAi != null -> loadVideo(videoId, showPanel = true)
                // A playlist with some songs' lyrics: Gemini writes only the rest.
                lyrics != null && lyrics.lyricChapters.isNotEmpty() && geminiReady ->
                    fillCompilationGaps(videoId, lyrics, youtubeTracks)
                freeLyricsFirst && lyrics != null -> showSongLyrics(videoId)
                freeLyricsFirst && playing?.durationMs != null &&
                    findFreeLyrics(videoId, playing, current, youtubeTracks, geminiReady) -> Unit
                _state.value.activeVideoId != videoId -> Unit
                geminiReady -> aiSubtitles.start(videoId, latestPlaybackSecondMs, youtubeTracks)
                else ->
                    _state.update {
                        it.copy(aiSubtitles = AiSubtitleStatus(videoId, working = false, problem = AiSubtitleProblem.NO_FREE_LYRICS))
                    }
            }
        }
        return true
    }

    /**
     * The song's free synced lyrics, saved or looked up now, never AI. Gemini stops writing (its
     * parts so far stay saved for "AI transcript"). When none match, the lines shown stay and the
     * panel says so.
     */
    private fun useSongLyrics(
        videoId: String,
        playing: WebVideoPlayback?,
        current: DualSubUiState,
    ) {
        if (aiSubtitles.isRunning(videoId)) aiSubtitles.stop()
        _state.update { it.copy(aiTranscriptSuggestionClosed = it.aiTranscriptSuggestionClosed - videoId) }
        val youtubeTracks = youtubeTracksOf(current)
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { savedTranscripts.songLyrics(videoId) }
            if (_state.value.activeVideoId != videoId) return@launch
            if (saved != null) {
                showSongLyrics(videoId)
                return@launch
            }
            val found = playing?.durationMs != null && findFreeLyrics(videoId, playing, current, youtubeTracks, aiForGaps = false)
            if (found) return@launch
            if (_state.value.activeVideoId != videoId) return@launch
            _state.update {
                it.copy(aiSubtitles = AiSubtitleStatus(videoId, working = false, problem = AiSubtitleProblem.NO_FREE_LYRICS))
            }
            // Picked over an unfinished AI transcript: Gemini carries on with it.
            if (_state.value.loadedTrackId == AI_SUBTITLE_TRACK_ID) aiSubtitles.resumeIfUnfinished(videoId, latestPlaybackSecondMs)
        }
    }

    private fun showSongLyrics(videoId: String) {
        _state.update { it.copy(pickedTrack = SONG_LYRICS_TRACK_ID) }
        loadVideo(videoId, showPanel = true)
    }

    /**
     * Free synced lyrics from LRCLIB for the song, or for each song of a playlist (placed by its
     * description's times, or by matching them against YouTube's auto-generated captions): saves and
     * shows them as the song lyrics. Parts no song covers get Gemini only when [aiForGaps], as the
     * AI transcript; otherwise the panel says how many songs were found. False when nothing was found.
     */
    private suspend fun findFreeLyrics(
        videoId: String,
        playing: WebVideoPlayback,
        current: DualSubUiState,
        youtubeTracks: List<CaptionLanguage>,
        aiForGaps: Boolean,
    ): Boolean {
        val duration = playing.videoLengthMs ?: return false
        _state.update { it.copy(aiSubtitles = AiSubtitleStatus(videoId, working = true, lookingForLyrics = true)) }
        val ownTrack =
            current.loadedTrackId == AI_SUBTITLE_TRACK_ID ||
                current.loadedTrackId == SONG_LYRICS_TRACK_ID ||
                current.loadedTrackId == MY_TRANSCRIPT_TRACK_ID
        val captions = openTranscript.value?.takeIf { !ownTrack && !current.liveFallback }?.timedLines()
        val video =
            VideoForLyrics(
                playing.title,
                playing.channel,
                duration,
                VideoDescriptions.of(videoId).orEmpty(),
                captions,
                latestPlaybackSecondMs,
            )
        val lookup = FreeLyricsLookup(syncedLyrics::search)
        val found =
            withContext(Dispatchers.Default) {
                lookup.find(video) { checked, total ->
                    _state.update { state ->
                        if (state.aiSubtitles?.lookingForLyrics != true || state.activeVideoId != videoId) return@update state
                        state.copy(
                            aiSubtitles = state.aiSubtitles.copy(lyricsChecked = checked.coerceAtMost(total - 1), lyricsTotal = total),
                        )
                    }
                }
            }
        _state.update { state -> if (state.aiSubtitles?.lookingForLyrics == true) state.copy(aiSubtitles = null) else state }
        if (_state.value.activeVideoId != videoId) return true
        val guess = current.resolvedSourceLanguage ?: settings.learningLanguage() ?: "en"
        val track =
            found.track(videoId, guess, duration, youtubeTracks, aiForGaps)?.let { lyrics ->
                lyrics.copy(language = lyricsLanguage(lyrics.cues().map { it.text }, guess))
            }
        ProblemLog.record(ProblemArea.CAPTIONS, "Free synced lyrics: ${found.summary()}")
        if (track == null) return false
        withContext(Dispatchers.IO) { songLyricsStore.write(track.copy(complete = true)) }
        // Without Gemini a playlist's gaps stay empty, so the lyrics show as they are.
        if (!track.complete) {
            fillCompilationGaps(videoId, track, youtubeTracks)
            return true
        }
        showSongLyrics(videoId)
        if (found is FreeLyrics.Playlist && found.songs.size < found.total) {
            val status =
                AiSubtitleStatus(
                    videoId,
                    working = false,
                    problem = AiSubtitleProblem.SOME_FREE_LYRICS,
                    lyricsFound = found.songs.size,
                    lyricsTotal = found.total,
                )
            _state.update { it.copy(aiSubtitles = status) }
        }
        return true
    }

    /**
     * A compilation with only some songs' lyrics: saved as the AI transcript, whose parts between
     * the songs Gemini writes.
     */
    private suspend fun fillCompilationGaps(
        videoId: String,
        lyrics: AiSubtitleTrack,
        youtubeTracks: List<CaptionLanguage>,
    ) {
        if (_state.value.activeVideoId != videoId) return
        val tracks = youtubeTracks.ifEmpty { lyrics.youtubeTracks }
        withContext(Dispatchers.IO) { aiSubtitleStore.write(lyrics.copy(complete = false, youtubeTracks = tracks)) }
        _state.update { it.copy(pickedTrack = AI_SUBTITLE_TRACK_ID, aiSubtitles = null) }
        aiSubtitles.start(videoId, latestPlaybackSecondMs, tracks)
        // Shown song lyrics stay until Gemini's first part is in; otherwise the songs show at once.
        if (_state.value.loadedTrackId != SONG_LYRICS_TRACK_ID) loadVideo(videoId, showPanel = true)
    }

    /** [videoId]'s own transcript as the learner saved it, or null (read from disk off the main thread). */
    internal suspend fun savedMyTranscript(videoId: String): SavedMyTranscript? =
        withContext(Dispatchers.IO) {
            if (!myTranscripts.has(videoId)) return@withContext null
            SavedMyTranscript(myTranscripts.text(videoId).orEmpty(), myTranscripts.shiftMs(videoId))
        }

    /** My transcript's Timing: shows [videoId]'s own lines [shiftMs] later (earlier below zero). */
    fun setMyTranscriptShift(
        videoId: String,
        shiftMs: Long,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { myTranscripts.setShift(videoId, shiftMs) }
            if (_state.value.activeVideoId == videoId && _state.value.loadedTrackId == MY_TRANSCRIPT_TRACK_ID) {
                loadVideo(videoId, showPanel = true)
            }
        }
    }

    /**
     * Saves [text] as the open video's own transcript and shows it (Settings → Music → My transcripts).
     * False when nothing in it can be read as lines.
     */
    fun saveMyTranscript(
        videoId: String,
        text: String,
    ): Boolean {
        val current = _state.value
        if (!isYouTubeVideoId(videoId) || current.activeVideoId != videoId) return false
        val duration = WebVideoBridge.playback.value?.takeIf { it.videoId == videoId }?.videoLengthMs
        val parsed = parseMyTranscript(text, duration) ?: return false
        val guess = current.resolvedSourceLanguage ?: settings.learningLanguage() ?: "en"
        val track =
            AiSubtitleTrack(
                videoId = videoId,
                language = lyricsLanguage(parsed.cues.map { it.text }, guess),
                parts = mapOf(0L to parsed.cues),
                endMs = parsed.cues.last().endMs,
                complete = true,
                youtubeTracks = youtubeTracksOf(current),
            )
        if (aiSubtitles.isRunning(videoId)) aiSubtitles.stop()
        _state.update { it.copy(pickedTrack = MY_TRANSCRIPT_TRACK_ID, myTranscriptSaved = true) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { myTranscripts.write(track, text) }
            if (_state.value.activeVideoId == videoId) loadVideo(videoId, showPanel = true)
        }
        return true
    }

    /** Deletes the open video's own transcript; the video's captions come back. */
    fun removeMyTranscript(videoId: String) {
        _state.update {
            if (it.activeVideoId != videoId) return@update it
            it.copy(myTranscriptSaved = false, pickedTrack = it.pickedTrack.takeUnless { picked -> picked == MY_TRANSCRIPT_TRACK_ID })
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { myTranscripts.remove(videoId) }
            if (_state.value.activeVideoId == videoId) loadVideo(videoId, showPanel = true)
        }
    }

    /** True while the open video has a saved transcript of the learner's own (and My transcripts is on). */
    fun myTranscriptSaved(): Boolean = _state.value.myTranscriptSaved

    /** "My transcript" in the Original language list: the open video's saved transcript. */
    fun useMyTranscript() {
        val videoId = _state.value.activeVideoId ?: return
        if (!_state.value.myTranscriptSaved) return
        if (aiSubtitles.isRunning(videoId)) aiSubtitles.stop()
        _state.update { it.copy(pickedTrack = MY_TRANSCRIPT_TRACK_ID) }
        loadVideo(videoId, showPanel = true)
    }

    /** The song card's X: no more AI transcript offers (or problems) for the open video this session. */
    fun closeAiTranscriptSuggestion() {
        val videoId = _state.value.activeVideoId ?: return
        _state.update { it.copy(aiTranscriptSuggestionClosed = it.aiTranscriptSuggestionClosed + videoId) }
    }

    fun setTargetLanguage(language: String) {
        val normalized = TranslationLanguages.targetCode(language)
        if (!TranslationLanguages.isSupported(normalized) || _state.value.targetLanguage == normalized) return
        val recent = rememberRecentLanguage(_state.value.recentTargetLanguages, _state.value.targetLanguage, normalized)
        settings.saveTargetLanguage(normalized, recent)
        liveTranslationJob?.cancel()
        liveTranslationGate.reset()
        _playbackCursor.update { it.copy(liveTranslated = null) }
        _state.update { it.copy(targetLanguage = normalized, recentTargetLanguages = recent) }
    }

    /** Subtitle text → Third subtitle line, and its language; the open video's third lines follow at once. */
    fun setThirdLine(choice: ThirdLineChoice) {
        val language = choice.language?.let(TranslationLanguages::targetCode)?.takeIf(TranslationLanguages::isSupported)
        settings.saveThirdLine(choice.enabled, language)
        _state.update { it.copy(thirdLineEnabled = choice.enabled, thirdLanguage = language) }
    }

    fun completeOnboarding(
        nativeLanguage: String,
        learningLanguage: String,
    ) {
        val languages = normalizedOnboardingLanguages(nativeLanguage, learningLanguage) ?: return
        val (native, learning) = languages
        settings.saveOnboarding(nativeLanguage = native, learningLanguage = learning)
        _state.update { it.copy(sourcePreference = learning, targetLanguage = native) }
        if (_state.value.preloadModelsEnabled) translations.warmTranslationModel(sourceLanguage = learning, targetLanguage = native)
        finishOnboarding()
    }

    /**
     * Skip on the language screen keeps the native language it showed (the phone's, or the one the user
     * picked); with none, English. Learning stays on auto.
     */
    fun skipOnboarding(nativeLanguage: String?) {
        settings.saveSkippedOnboarding(nativeLanguage)
        _state.update { it.copy(targetLanguage = settings.savedTargetLanguage()) }
        finishOnboarding()
    }

    /** "Your native language" picked in advance on the first-launch screen. */
    fun defaultNativeLanguage(): String = settings.defaultNativeLanguage()

    private fun finishOnboarding() {
        settings.putBoolean("onboarding_completed", true)
        _state.update { it.copy(onboardingCompleted = true) }
    }

    fun completeGuide() {
        settings.saveGuideCompleted()
        _state.update { it.copy(guideCompleted = true) }
    }

    /** Finishes the guide and its daily goal page together; a null goal means the goal page was skipped. */
    fun finishGuide(goalMinutes: Int?) {
        completeGuide()
        completeDailyGoalPrompt(goalMinutes)
    }

    fun setDailyGoal(minutes: Int) {
        val goal = storedDailyGoalMinutes(minutes)
        settings.putInt(DAILY_GOAL_MINUTES_PREFERENCE, goal)
        _state.update { it.copy(dailyGoalMinutes = goal) }
    }

    /** Finishes the first-launch goal step; a null goal means the user skipped it. */
    fun completeDailyGoalPrompt(minutes: Int?) {
        if (minutes != null) setDailyGoal(minutes)
        settings.putBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, true)
        _state.update { it.copy(dailyGoalPromptCompleted = true) }
    }

    fun setFontScale(scale: Float) {
        val safeScale = normalizeFontScale(scale)
        settings.putFloat("font_scale", safeScale)
        _state.update { it.copy(fontScale = safeScale) }
    }

    fun setPortraitPanelOffsetFraction(offsetFraction: Float) {
        val normalized = normalizePortraitPanelOffsetFraction(offsetFraction)
        settings.putFloat(PORTRAIT_PANEL_OFFSET_PREFERENCE, normalized)
        _state.update { it.copy(portraitPanelOffsetFraction = normalized) }
    }

    fun resetPortraitPanelPosition() {
        settings.remove(PORTRAIT_PANEL_OFFSET_PREFERENCE)
        _state.update { it.copy(portraitPanelOffsetFraction = DEFAULT_PORTRAIT_PANEL_OFFSET_FRACTION) }
    }

    fun setLandscapeSplitEnabled(enabled: Boolean) {
        settings.putBoolean("landscape_split_enabled", enabled)
        _state.update { it.copy(landscapeSplitEnabled = enabled) }
    }

    fun setOriginalSubtitleColor(key: String) =
        setSubtitleColorKey(SUBTITLE_ORIGINAL_COLOR_PREFERENCE, key, DEFAULT_ORIGINAL_COLOR_KEY)

    fun setTranslatedSubtitleColor(key: String) =
        setSubtitleColorKey(SUBTITLE_TRANSLATED_COLOR_PREFERENCE, key, DEFAULT_TRANSLATED_COLOR_KEY)

    fun setHighlightColor(key: String) =
        setSubtitleColorKey(SUBTITLE_HIGHLIGHT_COLOR_PREFERENCE, key, DEFAULT_HIGHLIGHT_COLOR_KEY)

    fun setWordHighlightEnabled(enabled: Boolean) {
        settings.putBoolean(WORD_HIGHLIGHT_ENABLED_PREFERENCE, enabled)
        liveCaptionTracker.reset()
        captionHighlightResolver.reset()
        liveCaptionProgress = null
        _playbackCursor.update { it.copy(activeWordIndex = -1) }
        _state.update { it.copy(wordHighlightEnabled = enabled) }
    }

    fun setCustomColorsEnabled(enabled: Boolean) {
        settings.putBoolean(CUSTOM_SUBTITLE_COLORS_ENABLED_PREFERENCE, enabled)
        _state.update { it.copy(customColorsEnabled = enabled) }
    }

    fun setCaptionFormat(format: CaptionFormat) {
        if (_state.value.captionFormat == format) return
        settings.putString(CAPTION_FORMAT_PREFERENCE, format.storageValue)
        _state.update { it.copy(captionFormat = format) }
        liveCaptionTracker.reset()
        captionHighlightResolver.reset()
        liveCaptionProgress = null
    }

    fun setTranslationPosition(position: TranslationPosition) {
        settings.putString(TRANSLATION_POSITION_PREFERENCE, position.storageValue)
        _state.update { it.copy(translationPosition = position) }
    }

    fun setTranscriptFollow(follow: TranscriptFollow) {
        settings.putString(TRANSCRIPT_FOLLOW_PREFERENCE, follow.storageValue)
        _state.update { it.copy(transcriptFollow = follow) }
    }

    fun setLockOverlayToVideo(locked: Boolean) {
        settings.putBoolean(LOCK_OVERLAY_TO_VIDEO_PREFERENCE, locked)
        _state.update { it.copy(lockOverlayToVideo = locked) }
    }

    /** When original or translated captions show; the settings page writes the same preferences. */
    fun setCaptionVisibility(
        original: Boolean,
        visibility: CaptionVisibility,
    ) {
        settings.putString(if (original) ORIGINAL_VISIBILITY else TRANSLATED_VISIBILITY, visibility.name)
        _state.update { if (original) it.copy(originalVisibility = visibility) else it.copy(translatedVisibility = visibility) }
    }

    /** Opens a YouTube page in the app's one YouTube view, for example a search the assistant offered. */
    fun openYouTubePage(url: String) {
        if (!isYouTubeWebUrl(url)) return
        browserTabs.navigateToUrl(url)
    }

    fun setPreloadModelsEnabled(enabled: Boolean) {
        settings.putBoolean(PRELOAD_MODELS_ENABLED_PREFERENCE, enabled)
        _state.update { it.copy(preloadModelsEnabled = enabled) }
        if (enabled) {
            val source = _state.value.sourcePreference.takeUnless { it == "auto" } ?: "en"
            translations.warmTranslationModel(sourceLanguage = source, targetLanguage = _state.value.targetLanguage)
        }
    }

    fun setNaturalSubtitlesEnabled(enabled: Boolean) {
        settings.putBoolean(NATURAL_SUBTITLES_PREFERENCE, enabled)
        _state.update { it.copy(naturalSubtitlesEnabled = enabled) }
        reloadActiveVideo()
    }

    fun setAiSentenceBreaks(enabled: Boolean) {
        settings.putBoolean(AI_SENTENCE_BREAKS_PREFERENCE, enabled)
        _state.update { it.copy(aiSentenceBreaks = enabled) }
        aiSentenceBreakTried.clear()
        reloadActiveVideo()
    }

    fun setHideSoundCues(enabled: Boolean) {
        settings.putBoolean(HIDE_SOUND_CUES_PREFERENCE, enabled)
        _state.update { it.copy(hideSoundCues = enabled) }
        reloadActiveVideo()
    }

    private fun reloadActiveVideo() {
        val current = _state.value
        val videoId = current.activeVideoId ?: return
        loadVideo(videoId = videoId, showPanel = current.subtitlePanelVisible)
    }

    fun setWordLearningEnabled(enabled: Boolean) {
        settings.putBoolean(WORD_LEARNING_ENABLED_PREFERENCE, enabled)
        _state.update { it.copy(wordLearningEnabled = enabled) }
    }

    fun setWordLearningTarget(target: String) {
        settings.putString(WORD_LEARNING_TARGET_PREFERENCE, target)
        _state.update { it.copy(wordLearningTarget = target) }
    }

    fun setTapToLearnEnabled(enabled: Boolean) {
        settings.putBoolean(TAP_TO_LEARN_PREFERENCE, enabled)
        _state.update { it.copy(tapToLearnEnabled = enabled) }
    }

    fun setWordLearningActiveOnly(enabled: Boolean) {
        settings.putBoolean(WORD_LEARNING_ACTIVE_ONLY_PREFERENCE, enabled)
        _state.update { it.copy(wordLearningActiveOnly = enabled) }
    }

    /** Explore's local videos: Gemini hears a clip only on a tap, and lines go through the chosen translator. */
    internal val exploreActions =
        ExploreActions(
            onThirdLineChange = ::setThirdLine,
            onCaptionVisibilityChange = ::setCaptionVisibility,
            transcribe = { wav, lengthMs -> geminiSubtitles.audioPart(wav, lengthMs) },
            translate = { source, target, lines -> translations.translateWordsForLinks(source, target, lines) },
            selectWord = { selection -> _state.update { it.copy(selectedLearningWord = selection) } },
            translateText = translations::translateSelection,
            meaningInContext = { selection, segments -> wordLearning.meaningInContext(selection, segments) },
            saveSelection = { selection, meaning -> wordLearning.saveFromSelection(selection, meaning, videoExample = false) },
        )

    fun selectLearningWord(tap: WordTap?) {
        _state.update { it.copy(selectedLearningWord = tap?.let(wordLearning::learningSelectionOf)) }
    }

    internal fun ankiCard(
        tap: WordTap,
        meaning: String,
    ): SavedWord = wordLearning.ankiCard(tap, meaning)

    internal suspend fun saveFromTapBar(
        tap: WordTap,
        meaning: String,
        videoExample: Boolean,
    ): SavedWord = wordLearning.saveFromTapBar(tap, meaning, videoExample)

    internal suspend fun meaningInContext(tap: WordTap): ContextMeaning = wordLearning.meaningInContext(tap)

    fun setAutoPronounce(enabled: Boolean) {
        settings.putBoolean("auto_pronounce", enabled)
        _state.update { it.copy(autoPronounce = enabled) }
    }

    internal suspend fun translateSubtitleText(
        text: String,
        translated: Boolean,
    ): String = wordLearning.translateSubtitleText(text, translated)

    internal suspend fun translateLineText(
        text: String,
        language: String,
    ): String = wordLearning.translateLineText(text, language)

    internal suspend fun otherMeanings(
        word: String,
        translated: Boolean,
        lineLanguage: String?,
    ): List<String> = wordLearning.otherMeanings(word, translated, lineLanguage)

    internal suspend fun translateLineAgain(segment: SubtitleSegment): TranslateAgainResult = wordLearning.translateLineAgain(segment)

    internal suspend fun translateSelection(selection: LearningWordSelection): String = wordLearning.translateSelection(selection)

    internal suspend fun meaningInContext(selection: LearningWordSelection): ContextMeaning = wordLearning.meaningInContext(selection)

    internal suspend fun saveWord(
        selection: LearningWordSelection,
        meaning: String,
        online: Boolean,
        deck: String? = null,
    ): SavedWord = wordLearning.saveWord(selection, meaning, online, deck)

    /** The title of [videoId] while the page plays it (the page reports title and address together); null otherwise. */
    internal fun videoTitle(videoId: String?): String? =
        WebVideoBridge.playback.value
            ?.takeIf { videoId != null && it.videoId == videoId }
            ?.title
            ?.ifBlank { null }

    suspend fun translateWord(word: String): String = wordLearning.translateWord(word)

    /** Settings → Translation → Google Translate (online). Reloads the current video's translations. */
    fun setTranslationEngine(engine: TranslationEngine) {
        if (IS_PLAY_BUILD && engine != TranslationEngine.ON_DEVICE) return
        settings.putString(TRANSLATION_ENGINE_PREFERENCE, engine.storageValue)
        // Choosing an engine tries Google first again, even on mobile data.
        translations.clearGoogleMobileFailure()
        val changed = _state.value.translationEngine != engine || _state.value.onDeviceFallback
        _state.update { it.copy(translationEngine = engine) }
        if (changed) reloadActiveVideo()
    }

    /** Settings → Translation → Wait for Google; the next row Google translates uses it. */
    fun setGoogleWait(wait: GoogleWait) {
        settings.putString(GOOGLE_WAIT_PREFERENCE, wait.storageValue)
        _state.update { it.copy(googleWait = wait) }
    }

    /**
     * Settings → Translation → Translate subtitles with: saves the engine and the AI settings together
     * and reloads the current video's translations once.
     */
    fun setSubtitleTranslator(translator: SubtitleTranslator) {
        if (IS_PLAY_BUILD && translator != SubtitleTranslator.ON_DEVICE) return
        val before = _state.value.onlineTranslationSettings().translator
        settings.saveSubtitleTranslator(translator)
        // Choosing an engine tries Google first again, even on mobile data.
        translations.clearGoogleMobileFailure()
        val changed = before != translator || _state.value.onDeviceFallback
        _state.update {
            it.copy(
                translationEngine = translator.engine,
                aiTranslation = translator.usesAi,
                aiTranslationOnly = translator == SubtitleTranslator.AI_ONLY,
            )
        }
        if (changed) reloadActiveVideo()
    }

    /** Settings → Translation → AI model for translation. Reloads the current video's translations. */
    fun setAiTranslationModel(model: String) {
        settings.putString(AI_TRANSLATION_MODEL_PREFERENCE, model)
        val changed = _state.value.aiTranslationModel != model
        _state.update { it.copy(aiTranslationModel = model) }
        if (changed && _state.value.aiTranslation && _state.value.translatesWithGoogle()) reloadActiveVideo()
    }

    /** Settings → Translation → AI thinking for translation. Reloads the current video's translations. */
    fun setAiTranslationThinking(thinking: AiTranslationThinking) {
        settings.putString(AI_TRANSLATION_THINKING_PREFERENCE, thinking.key)
        val changed = _state.value.aiTranslationThinking != thinking
        _state.update { it.copy(aiTranslationThinking = thinking) }
        if (changed && _state.value.aiTranslation && _state.value.translatesWithGoogle()) reloadActiveVideo()
    }

    /** The problem details' "Try Google again", and the periodic check once Google answers again. */
    fun tryGoogleTranslationAgain() = translations.tryGoogleTranslationAgain()

    private fun setSubtitleColorKey(
        preferenceKey: String,
        key: String,
        fallback: String,
    ) {
        val normalized = storedSubtitleColorKey(key, fallback)
        val currentKey =
            when (preferenceKey) {
                SUBTITLE_ORIGINAL_COLOR_PREFERENCE -> _state.value.originalColorKey
                SUBTITLE_TRANSLATED_COLOR_PREFERENCE -> _state.value.translatedColorKey
                else -> _state.value.highlightColorKey
            }
        if (currentKey == normalized) return
        settings.putString(preferenceKey, normalized)
        _state.update { state ->
            when (preferenceKey) {
                SUBTITLE_ORIGINAL_COLOR_PREFERENCE -> state.copy(originalColorKey = normalized)
                SUBTITLE_TRANSLATED_COLOR_PREFERENCE -> state.copy(translatedColorKey = normalized)
                else -> state.copy(highlightColorKey = normalized)
            }
        }
    }

    /**
     * Restores every user-facing setting to its factory default (issue #22).
     * The browser URL is deliberately kept so the session is not disturbed.
     */
    fun resetAllSettings() {
        settings.clearAllResettable()
        latestPlaybackSecondMs = 0L
        liveCaptionTracker.reset()
        captionHighlightResolver.reset()
        liveCaptionProgress = null
        _playbackCursor.update { it.copy(activeWordIndex = -1) }
        _state.update(settings::resetStateDefaults)
        reloadActiveVideo()
    }

    /**
     * Retries what failed. While the original captions are showing and only translation stopped,
     * translation starts again from the stored captions; otherwise the video's captions reload.
     */
    fun retryCaptions() {
        val current = _state.value
        val videoId = current.activeVideoId ?: return
        if (onlyTranslationFailed(current)) {
            restartTranslation()
            return
        }
        loadVideo(videoId, showPanel = true)
    }

    /** Translation starts again from the stored captions. */
    private fun restartTranslation() {
        _state.update {
            it.copy(translationError = null, statusMessage = null)
        }
        playbackRequests.update { it.copy(translationAttempt = it.translationAttempt + 1) }
    }

    /**
     * The internet came back: what failed while the phone was offline loads again by itself, without
     * opening a subtitle panel the person closed, and Google is asked again at once instead of in 2 minutes.
     */
    private fun retryAfterInternetBack() {
        val current = _state.value
        val videoId = current.activeVideoId ?: return
        when (internetBackRetry(current)) {
            InternetBackRetry.TRANSLATION -> restartTranslation()
            InternetBackRetry.CAPTIONS -> loadVideo(videoId, showPanel = current.subtitlePanelVisible)
            InternetBackRetry.GOOGLE -> tryGoogleTranslationAgain()
            InternetBackRetry.NONE -> Unit
        }
    }

    fun onYouTubePageTitle(
        url: String,
        title: String?,
    ) = browserTabs.onPageTitle(url, title)

    fun openNewTab(account: Int = MAIN_TAB_ACCOUNT): Boolean = browserTabs.openNewTab(account)

    fun openStartPageTab(account: Int = MAIN_TAB_ACCOUNT): Boolean = browserTabs.openStartPageTab(account)

    fun openFromStartPageYouTube(url: String = YOUTUBE_HOME_URL): Boolean = browserTabs.openFromStartPageYouTube(url)

    fun openFromStartPageWeb(url: String = WEB_BROWSER_HOME_URL): Boolean = browserTabs.openFromStartPageWeb(url)

    fun openFromWebBrowserInYouTube(
        url: String,
        positionMs: Long = 0L,
        closeCurrentWebTab: Boolean = false,
    ): Boolean = browserTabs.openFromWebBrowserInYouTube(url, positionMs, closeCurrentWebTab)

    fun openNewTabAt(
        url: String,
        account: Int = MAIN_TAB_ACCOUNT,
    ): Boolean = browserTabs.openNewTabAt(url, account)

    fun openExploreLink(url: String) = browserTabs.openWebBrowserTab(url)

    fun openInNewTab(url: String): Boolean = browserTabs.openInNewTab(url)

    fun switchTab(id: Long) = browserTabs.switchTab(id)

    fun closeTab(id: Long) = browserTabs.closeTab(id)

    fun moveTab(
        fromIndex: Int,
        toIndex: Int,
    ) = browserTabs.moveTab(fromIndex, toIndex)

    /** Shows the panel again after an automatic hide (fullscreen, landscape), unless the person closed it. */
    fun showSubtitlePanel() = _state.update { it.withPanelShown() }

    fun hideSubtitlePanel() = _state.update { it.copy(subtitlePanelVisible = false) }

    /**
     * The person closed the subtitles: they stay closed on later videos and across fullscreen. AI live
     * captions keep listening while the video plays, so the bubble brings back every sentence (owner ask 2026-12-12).
     */
    fun closeSubtitles() = _state.update { it.copy(subtitlesClosedByUser = true, subtitlePanelVisible = false) }

    /** The person asked for the subtitles again (the bubble, a mode pick); [showPanel] is false while an overlay shows them. */
    fun reopenSubtitles(showPanel: Boolean = true) =
        _state.update { it.copy(subtitlesClosedByUser = false, subtitlePanelVisible = showPanel) }

    private fun openVideo(videoId: String) {
        if (_state.value.activeVideoId == videoId) return
        loadVideo(videoId, showPanel = true)
    }

    private fun clearActiveVideo() {
        if (_state.value.activeVideoId == null) return
        ScreenTextBridge.stop()
        LiveAudioCaptionBridge.stop()
        immersionTracker.reset()
        flushImmersion()
        loadGeneration += 1
        loadingJob?.cancel()
        liveTranslationJob?.cancel()
        liveTranslationGate.reset()
        latestPlaybackSecondMs = 0L
        liveCaptionTracker.reset()
        captionHighlightResolver.reset()
        liveCaptionProgress = null
        playbackSessionId = null
        playbackKnown = false
        playbackRequests.value = CaptionPlaybackRequest()
        _playbackCursor.value = PlaybackCursor()
        _state.update {
            it.copy(
                activeVideoId = null,
                liveFallback = false,
                liveOriginal = null,
                liveTranslated = null,
                liveTentativeStart = null,
                retryingTranscript = false,
                subtitlePanelVisible = !it.subtitlesClosedByUser,
                availableSourceLanguages = emptyList(),
                pickedTrack = null,
                myTranscriptSaved = false,
                loadedTrackId = "",
                loadedLyrics = false,
                resolvedSourceLanguage = null,
                generatedCaptions = false,
                segments = emptyList(),
                currentIndex = -1,
                activeWordIndex = -1,
                stage = LoadStage.IDLE,
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    /**
     * Before [videoId] loads: another video's AI subtitles stop, and its playback position is forgotten.
     * No track counts as loaded until this load finishes: a captionless video kept the last video's AI
     * transcript as loaded, so the list showed it selected and Make subtitles with AI did nothing (2026-11-17).
     */
    private fun leaveOtherVideo(videoId: String) {
        _state.update { it.copy(loadedTrackId = "", loadedLyrics = false) }
        if (aiSubtitles.videoId != null && aiSubtitles.videoId != videoId) aiSubtitles.stop()
        // Fix sentence breaks with AI stops asking for a video that is no longer open.
        if (_state.value.activeVideoId != videoId) aiSentenceBreakJob?.cancel()
        captionLineJob?.cancel()
        // Reloading the same video (language change, retry) keeps tracking the
        // current position so subtitles resume exactly where playback is.
        if (shouldResetPlaybackClock(_state.value.activeVideoId, videoId)) {
            latestPlaybackSecondMs = 0L
            playbackKnown = false
            playbackSessionId = null
            captionHighlightResolver.reset()
        }
    }

    private fun loadVideo(
        videoId: String,
        showPanel: Boolean,
    ) {
        val generation = ++loadGeneration
        replayRefresh.reset()
        loadingJob?.cancel()
        leaveOtherVideo(videoId)
        if (_state.value.activeVideoId != videoId) {
            ScreenTextBridge.stop()
            LiveAudioCaptionBridge.stop()
        }
        // A settings change while the picture's text or the AI live captions replace the captions applies to the next line.
        if (ScreenTextBridge.replacesCaptions(videoId) || LiveAudioCaptionBridge.replacesCaptions(videoId)) {
            rejectedLiveRevision = null
            liveTranslationGate.reset()
            liveTranslationJob?.cancel()
            return
        }
        liveCaptionTracker.reset()
        liveCaptionProgress = null
        val preserveLive = _state.value.liveFallback && _state.value.activeVideoId == videoId
        if (!preserveLive) {
            rejectedLiveRevision = null
            liveTranslationGate.reset()
            liveTranslationJob?.cancel()
        }
        playbackRequests.value = CaptionPlaybackRequest()
        _playbackCursor.update { cursor ->
            if (preserveLive) {
                cursor.copy(currentIndex = -1, activeWordIndex = -1, captionGapEndMs = null)
            } else {
                PlaybackCursor()
            }
        }
        _state.update {
            it.copy(
                liveFallback = preserveLive,
                liveOriginal = null,
                liveTranslated = null,
                retryingTranscript = preserveLive,
                fullTranscriptProblem = if (preserveLive) it.fullTranscriptProblem else null,
                noCaptions = preserveLive && it.noCaptions,
                captionsNeedSignIn = preserveLive && it.captionsNeedSignIn,
                activeVideoId = videoId,
                playbackPaused = if (playbackKnown) it.playbackPaused else true,
                pausedSeek = it.pausedSeek.takeIf { _ -> playbackKnown },
                subtitlePanelVisible = showPanel && !it.subtitlesClosedByUser,
                availableSourceLanguages = emptyList(),
                pickedTrack = if (it.activeVideoId == videoId) it.pickedTrack else null,
                myTranscriptSaved = it.activeVideoId == videoId && it.myTranscriptSaved,
                resolvedSourceLanguage = if (preserveLive) it.resolvedSourceLanguage else null,
                generatedCaptions = false,
                segments = emptyList(),
                currentIndex = -1,
                activeWordIndex = -1,
                stage = LoadStage.LOADING_CAPTIONS,
                statusMessage = if (preserveLive) it.statusMessage else text(R.string.status_finding_caption_track),
                errorMessage = null,
            )
        }
        translations.resetGoogleFallbackForLoad()
        updatePlaybackRequest()
        loadingJob =
            viewModelScope.launch {
                var rawStore: SubtitleStore? = null
                try {
                    val natural = _state.value.naturalSubtitlesEnabled
                    val track =
                        withContext(Dispatchers.IO) {
                            translations.persistCaptionTrack(fetchCaptionTrack(videoId), natural, ::withAiSentenceBreaks) { rawStore = it }
                        }
                    if (!isCurrentLoad(_state.value, videoId, generation)) return@launch
                    applyLoadedTrack(videoId, generation, track)
                    pendingAiSentenceBreaks?.takeIf { it.videoId == videoId }?.let(::startAiSentenceBreaks)
                    finishCaptionLines?.let { finish ->
                        captionLineJob = viewModelScope.launch { finish.run(::playbackTimeMs) { reloadForAiSentenceBreaks(videoId) } }
                    }
                    translations.followStoredTranslation(
                        checkNotNull(rawStore),
                        videoId,
                        generation,
                        track.languageCode,
                        track.isGenerated,
                        natural,
                    )
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    showLiveFallback(videoId, generation, error)
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) { rawStore?.close() }
                }
            }
    }

    private fun applyLoadedTrack(
        videoId: String,
        generation: Long,
        track: CaptionTrackResult,
    ) {
        liveTranslationGate.reset()
        liveTranslationJob?.cancel()
        _playbackCursor.update { it.copy(liveOriginal = null, liveTranslated = null) }
        _state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) return@update current
            current.copy(
                liveFallback = false,
                liveOriginal = null,
                liveTranslated = null,
                retryingTranscript = false,
                fullTranscriptProblem = null,
                noCaptions = false,
                captionsNeedSignIn = false,
                resolvedSourceLanguage = track.languageCode,
                sourcePreference = resolvedSourcePreference(current.sourcePreference, track.languageCode),
                availableSourceLanguages = track.availableLanguages,
                loadedTrackId = track.trackId,
                loadedLyrics = track.lyrics,
                generatedCaptions = track.isGenerated,
                segments = emptyList(),
                stage = LoadStage.TRANSLATING,
                statusMessage = translationStartingMessage(current.targetLanguage),
            )
        }
        // Another track picked over the AI transcript: Gemini stops; its parts stay saved.
        val otherPicked = _state.value.pickedTrack.let { it != null && it != AI_SUBTITLE_TRACK_ID }
        if (track.trackId == AI_SUBTITLE_TRACK_ID) {
            aiSubtitles.resumeIfUnfinished(videoId, latestPlaybackSecondMs)
        } else if (otherPicked && aiSubtitles.isRunning(videoId)) {
            aiSubtitles.stop()
        }
    }

    /** Why the open video's track could not load, kept so a later page finding can say it again. */
    private var liveFallbackError: Pair<String, Exception>? = null

    /**
     * The page, still watching, found no caption track at all: "waiting for captions" becomes the
     * no-captions card (and its line on the video), unless the player shows captions meanwhile.
     */
    private fun showLateNoCaptions(videoId: String) {
        val error = liveFallbackError?.takeIf { it.first == videoId }?.second ?: return
        val shown = _state.value
        if (shown.activeVideoId != videoId || !shown.liveFallback || shown.retryingTranscript || shown.noCaptions) return
        if (ScreenTextBridge.replacesCaptions(videoId) || LiveAudioCaptionBridge.replacesCaptions(videoId)) return
        val problem = fullTranscriptProblem(videoId, error)
        _state.update { current ->
            if (current.activeVideoId != videoId || !current.liveFallback || current.retryingTranscript) return@update current
            current.copy(noCaptions = true, fullTranscriptProblem = problem)
        }
    }

    /** The track could not load: live subtitles from the page take over, or the no-captions card shows. */
    private fun showLiveFallback(
        videoId: String,
        generation: Long,
        error: Exception,
    ) {
        if (VideoKeys.isBilibili(videoId)) {
            showBilibiliProblem(videoId, generation, error)
            return
        }
        liveFallbackError = videoId to error
        val hasLiveText = _playbackCursor.value.liveOriginal != null
        _state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) return@update current
            current.copy(
                stage = LoadStage.READY,
                liveFallback = true,
                retryingTranscript = false,
                fullTranscriptProblem = fullTranscriptProblem(videoId, error),
                noCaptions = meansNoCaptionsAtAll(error, pageTranscripts.problem(videoId)),
                statusMessage = if (hasLiveText) current.statusMessage else text(R.string.status_waiting_for_captions),
                errorMessage = null,
            )
        }
    }

    /**
     * A Bilibili video (beta) has no live captions to fall back on: its own card shows, in Bilibili's
     * words, with the error below it unless it only says to sign in.
     */
    private fun showBilibiliProblem(
        videoId: String,
        generation: Long,
        error: Exception,
    ) {
        val signIn = error.meansBilibiliSignInNeeded()
        ProblemLog.record(ProblemArea.CAPTIONS, "bilibili ${error.javaClass.simpleName}")
        _state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) return@update current
            current.copy(
                stage = LoadStage.READY,
                liveFallback = true,
                retryingTranscript = false,
                fullTranscriptProblem = if (signIn) null else error.message?.takeIf(String::isNotBlank) ?: error.javaClass.simpleName,
                noCaptions = true,
                captionsNeedSignIn = signIn,
                statusMessage = text(if (signIn) R.string.bilibili_sign_in_title else R.string.bilibili_no_subtitles_title),
                errorMessage = null,
            )
        }
    }

    /** A track the AI still has to punctuate, found while it loaded. */
    private class PendingAiSentenceBreaks(
        val videoId: String,
        val key: String,
        val languageCode: String,
        val cues: List<RawCaptionCue>,
        val rows: List<String?>,
    )

    private val aiSentenceBreakCache by lazy { AiSentenceBreakCache(File(getApplication<Application>().filesDir, "ai-sentence-breaks")) }
    private var pendingAiSentenceBreaks: PendingAiSentenceBreaks? = null
    private var aiSentenceBreakJob: Job? = null
    private var aiSentenceBreakKey: String? = null

    /** This build's own step for caption lines, if it has one, and what is left of it for the loaded track. */
    private val captionLines by lazy { captionLineStep(getApplication()) }

    @Volatile
    private var finishCaptionLines: FinishCaptionLines? = null
    private var captionLineJob: Job? = null

    /** Tracks the AI was asked about in this app run, so a reload after its answer never asks again. */
    private val aiSentenceBreakTried: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    /**
     * [cues] with the punctuation the AI already wrote for them, while Fix sentence breaks with AI is
     * on and the track is auto-generated and unpunctuated. Rows still missing are left for
     * [startAiSentenceBreaks].
     */
    private fun withAiSentenceBreaks(
        track: CaptionTrackResult,
        cues: List<RawCaptionCue>,
    ): List<RawCaptionCue> {
        pendingAiSentenceBreaks = null
        finishCaptionLines = null
        val videoId = _state.value.activeVideoId
        if (!_state.value.aiSentenceBreaks || videoId == null || !needsAiSentenceBreaks(track.languageCode, track.isGenerated, cues)) {
            val step = captionLines ?: return cues
            val prepared =
                step.prepare(track.languageCode, track.isGenerated, cues, playbackTimeMs()) { _state.value.activeVideoId != videoId }
            finishCaptionLines = prepared.finish
            return prepared.cues
        }
        val key = aiSentenceBreakCache.keyFor(track.languageCode, cues)
        val rows = aiSentenceBreakCache.readForTrack(key, cues) ?: List(cues.size) { null }
        if (rows.any { it == null } && key !in aiSentenceBreakTried) {
            pendingAiSentenceBreaks = PendingAiSentenceBreaks(videoId, key, track.languageCode, cues, rows)
        }
        return applyAiSentenceBreaks(cues, rows)
    }

    /**
     * Asks the AI translation's service to punctuate the track's unfinished parts, one request per
     * AI sentence break chunk through [AiKeyPacer] as background requests, saving each
     * answer. The open video loads its captions again once the first parts are in, and once more at
     * the end, so the new sentence breaks show without waiting for a long video to finish.
     */
    private fun startAiSentenceBreaks(pending: PendingAiSentenceBreaks) {
        if (aiSentenceBreakKey == pending.key && aiSentenceBreakJob?.isActive == true) return
        aiSentenceBreakJob?.cancel()
        aiSentenceBreakKey = pending.key
        aiSentenceBreakTried += pending.key
        val application = getApplication<Application>()
        aiSentenceBreakJob =
            viewModelScope.launch {
                val model =
                    withContext(Dispatchers.IO) {
                        application.aiTranslationModel(_state.value.aiTranslationModel, AiTranslationThinking.OFF, aiTransport)
                    } ?: run {
                        aiSentenceBreakTried -= pending.key
                        return@launch
                    }
                val rows = pending.rows.toMutableList()
                val language = TranslationLanguages.englishTargetName(pending.languageCode)
                var lastReload = 0
                val answered =
                    punctuateTrack(
                        pending.cues,
                        rows,
                        language,
                        ask = { system, user ->
                            try {
                                withTimeoutOrNull(AI_SENTENCE_BREAK_TIMEOUT_MS) { model.ask(system, user) }
                            } catch (_: IOException) {
                                null
                            }
                        },
                        positionMs = ::playbackTimeMs,
                        onCurrentPart = { done ->
                            lastReload = done
                            reloadForAiSentenceBreaks(pending.videoId)
                        },
                    ) {
                        withContext(Dispatchers.IO) { aiSentenceBreakCache.write(pending.key, rows) }
                    }
                if (answered > lastReload) reloadForAiSentenceBreaks(pending.videoId)
            }.also { job ->
                // Stopped for another video: coming back carries on where the saved parts end.
                job.invokeOnCompletion { cause -> if (cause is CancellationException) aiSentenceBreakTried -= pending.key }
            }
    }

    /** Loads the open video's captions again with the AI's punctuation; another video or no video leaves it be. */
    private fun reloadForAiSentenceBreaks(videoId: String) {
        val current = _state.value
        if (current.activeVideoId != videoId || current.liveFallback) return
        if (replayRefresh.defer(videoId, loadGeneration)) return
        loadVideo(videoId = videoId, showPanel = current.subtitlePanelVisible)
    }

    private val replayRefresh = ReplayRefresh()

    internal fun onReplayBoundary(holding: Boolean): Boolean {
        val current = _state.value
        val video = current.activeVideoId ?: return false
        if (!replayRefresh.update(holding, video, loadGeneration) || current.liveFallback) return false
        loadVideo(video, current.subtitlePanelVisible)
        return true
    }

    private fun translationStartingMessage(targetLanguage: String): String =
        text(R.string.status_preparing_translation, languageName(targetLanguage))

    /**
     * The application context showing the in-app language. Android 13+ applies it to the
     * application itself; older versions need the wrapped context, which the plain one would miss.
     */
    private fun localizedContext(): Context = AppLanguageSettings.wrap(getApplication<Application>())

    /** A status, error, or other user-facing message the view model writes into its state. */
    private fun text(
        @StringRes id: Int,
        vararg args: Any,
    ): String = localizedContext().getString(id, *args)

    /** Why the page and the app's own download both gave no full transcript of [videoId]. */
    private fun fullTranscriptProblem(
        videoId: String,
        downloadError: Exception,
    ): String {
        val pageProblem = pageTranscripts.problem(videoId)
        // Only step names, counts and the error's kind: never the video, its title or its captions.
        ProblemLog.record(
            ProblemArea.CAPTIONS,
            captionProblemCode(pageProblem, pageTranscripts.problemDetail(videoId), downloadError.captionDownloadProblem()),
        )
        val page =
            when (pageProblem) {
                PageTranscriptProblem.NO_ANSWER -> text(R.string.status_transcript_page_no_answer)
                PageTranscriptProblem.NO_TRACKS -> text(R.string.status_transcript_page_no_tracks)
                PageTranscriptProblem.NO_PLAYER -> text(R.string.status_transcript_page_no_player)
                PageTranscriptProblem.WAITING_FOR_CAPTIONS -> text(R.string.status_transcript_page_waiting)
                PageTranscriptProblem.UNREADABLE -> text(R.string.status_transcript_page_unreadable)
                null -> null
            }
        // The error's own message is English diagnostic text, like Google's failure detail.
        val detail = downloadError.message?.takeIf(String::isNotBlank) ?: downloadError.javaClass.simpleName
        // Where the page looked, also English diagnostic text, so a phone test shows which step failed.
        val pageDetail = pageTranscripts.problemDetail(videoId)?.let { text(R.string.status_transcript_page_detail, it) }
        return listOfNotNull(page, pageDetail, text(R.string.status_transcript_download_failed, detail)).joinToString("\n")
    }

    /** A language's name in the interface language, for use inside [text] messages. */
    private fun languageName(code: String): String = languageDisplayName(code, localizedContext().interfaceLocale())

    private fun mobileWatchUrl(videoId: String): String = "https://m.youtube.com/watch?v=$videoId"

    private fun isCurrentLoad(
        state: DualSubUiState,
        videoId: String,
        generation: Long,
    ): Boolean = generation == loadGeneration && state.activeVideoId == videoId
}

private fun liveSentenceKey(
    number: Long,
    target: String,
) = "$number|$target"

/** The newest AI live caption sentences translated; older ones keep their translations or stay untranslated. */
private const val LIVE_SENTENCES_TRANSLATED = 30
