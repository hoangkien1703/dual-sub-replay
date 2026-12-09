package com.kienhoang.dualsubreplay.ui

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.LruCache
import android.webkit.CookieManager
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AI_KEYS_PREFERENCES
import com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_MODEL_PREFERENCE
import com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_THINKING_PREFERENCE
import com.kienhoang.dualsubreplay.assistant.AiHttpTransport
import com.kienhoang.dualsubreplay.assistant.AiKeyPacer
import com.kienhoang.dualsubreplay.assistant.AiKeyStore
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.assistant.AiTranslationThinking
import com.kienhoang.dualsubreplay.assistant.AiVideoSubtitleMaker
import com.kienhoang.dualsubreplay.assistant.KeystoreSecretCipher
import com.kienhoang.dualsubreplay.assistant.SharedPreferencesSecretStorage
import com.kienhoang.dualsubreplay.assistant.StoredGeminiKeys
import com.kienhoang.dualsubreplay.assistant.aiTranslationModel
import com.kienhoang.dualsubreplay.assistant.storedAiTranslationThinking
import com.kienhoang.dualsubreplay.data.AI_SUBTITLE_TRACK_ID
import com.kienhoang.dualsubreplay.data.AiSubtitleStore
import com.kienhoang.dualsubreplay.data.AiSubtitleTrack
import com.kienhoang.dualsubreplay.data.AutoCaptionWordTimes
import com.kienhoang.dualsubreplay.data.CaptionLanguage
import com.kienhoang.dualsubreplay.data.CaptionProvider
import com.kienhoang.dualsubreplay.data.CaptionTrackResult
import com.kienhoang.dualsubreplay.data.AI_SENTENCE_BREAKS_PREFERENCE
import com.kienhoang.dualsubreplay.data.AI_SENTENCE_BREAK_FIRST_RELOAD
import com.kienhoang.dualsubreplay.data.AI_SENTENCE_BREAK_TIMEOUT_MS
import com.kienhoang.dualsubreplay.data.AiSentenceBreakCache
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.applyAiSentenceBreaks
import com.kienhoang.dualsubreplay.data.punctuateTrack
import com.kienhoang.dualsubreplay.data.needsAiSentenceBreaks
import com.kienhoang.dualsubreplay.data.CaptionUnavailableException
import com.kienhoang.dualsubreplay.data.CrashReports
import com.kienhoang.dualsubreplay.data.ImmersionAccumulator
import com.kienhoang.dualsubreplay.data.ImmersionRepository
import com.kienhoang.dualsubreplay.data.ImmersionTimeTracker
import com.kienhoang.dualsubreplay.data.JapaneseDictionaryStore
import com.kienhoang.dualsubreplay.data.JapaneseMorphology
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.PageFirstCaptionProvider
import com.kienhoang.dualsubreplay.data.PageTranscriptProblem
import com.kienhoang.dualsubreplay.data.PageTranscriptSource
import com.kienhoang.dualsubreplay.data.PageTranslationSource
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.data.RecentCaptionTracks
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.SONG_LYRICS_TRACK_ID
import com.kienhoang.dualsubreplay.data.SavedTranscripts
import com.kienhoang.dualsubreplay.data.SavedWord
import com.kienhoang.dualsubreplay.data.SoundCues
import com.kienhoang.dualsubreplay.data.SubtitleMerger
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.SubtitleStore
import com.kienhoang.dualsubreplay.data.SyncedLyricsSource
import com.kienhoang.dualsubreplay.data.VideoDescriptions
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.screenTextFallbackLanguage
import com.kienhoang.dualsubreplay.data.screenTextScriptFor
import com.kienhoang.dualsubreplay.data.VocabularyRepository
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.YouTubeCaptionProvider
import com.kienhoang.dualsubreplay.data.YouTubeUrlParser
import com.kienhoang.dualsubreplay.data.createSiteCaptionProvider
import com.kienhoang.dualsubreplay.data.immersionLanguage
import com.kienhoang.dualsubreplay.data.initialDailyGoalPromptCompleted
import com.kienhoang.dualsubreplay.data.lyricsLanguage
import com.kienhoang.dualsubreplay.data.meansBilibiliSignInNeeded
import com.kienhoang.dualsubreplay.data.meansNoCaptionsAtAll
import com.kienhoang.dualsubreplay.data.retireLegacyDownloadJobs
import com.kienhoang.dualsubreplay.data.namedDecks
import com.kienhoang.dualsubreplay.data.savedWordFrom
import com.kienhoang.dualsubreplay.data.validClipRange
import com.kienhoang.dualsubreplay.data.storedDailyGoalMinutes
import com.kienhoang.dualsubreplay.data.storedPageTokenMode
import com.kienhoang.dualsubreplay.playback.VideoPositionStore
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_ONLY_PREFERENCE
import com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_PREFERENCE
import com.kienhoang.dualsubreplay.translation.AiSubtitleTranslator
import com.kienhoang.dualsubreplay.translation.AiTranslationModel
import com.kienhoang.dualsubreplay.translation.DEFAULT_TRANSLATION_ENGINE
import com.kienhoang.dualsubreplay.translation.GOOGLE_EARLY_CHECK_POLL_MS
import com.kienhoang.dualsubreplay.translation.GOOGLE_RECHECK_INTERVAL_MS
import com.kienhoang.dualsubreplay.translation.GOOGLE_TRANSLATE_ADDRESS_KEY
import com.kienhoang.dualsubreplay.translation.GOOGLE_WAIT_PREFERENCE
import com.kienhoang.dualsubreplay.translation.GoogleSlowException
import com.kienhoang.dualsubreplay.translation.GoogleWait
import com.kienhoang.dualsubreplay.translation.GoogleWebTranslator
import com.kienhoang.dualsubreplay.translation.OnDeviceTranslator
import com.kienhoang.dualsubreplay.translation.SubtitleTranslator
import com.kienhoang.dualsubreplay.translation.TRANSLATION_ENGINE_PREFERENCE
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.translation.aiSentences
import com.kienhoang.dualsubreplay.translation.awaitWithin
import com.kienhoang.dualsubreplay.translation.googleAddressMemory
import com.kienhoang.dualsubreplay.translation.googleSlowDetail
import com.kienhoang.dualsubreplay.translation.googleWaitMs
import com.kienhoang.dualsubreplay.translation.onWifi
import com.kienhoang.dualsubreplay.translation.storedGoogleWait
import com.kienhoang.dualsubreplay.translation.storedTranslationEngine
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.time.LocalDate

private const val LEFT_TAB_REPORT_MS = 5_000L

/** The language chosen as "learning" at onboarding; see [storedLearningLanguage]. */
private const val LEARNING_LANGUAGE_PREFERENCE = "learning_language"

/** After a switch away from Google, how long a row waits for YouTube's own translation before the device translates it. */
private const val YOUTUBE_TRANSLATION_WAIT_MS = 1_000L

/** Rows read to fill an AI request; 60 sentences need far fewer. */
private const val AI_FILL_MAX_ROWS = 240

/** Words in sentences whose meaning in context is kept for this app run. */
private const val CONTEXT_MEANING_CACHE_SIZE = 200

/** A word card waits this long for the AI before showing only the dictionary meaning. */
private const val CONTEXT_MEANING_TIMEOUT_MS = 20_000L

/** A whole line's words take longer to answer than one word; it runs in the background. */
private const val LINE_MEANINGS_TIMEOUT_MS = 45_000L

/** How long a tapped word waits for the line's running request before it is asked on its own. */
private const val LINE_MEANING_WAIT_MS = 2_000L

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
                youtube = AutoCaptionWordTimes(PageFirstCaptionProvider(PageTranscriptSource.Shared, YouTubeCaptionProvider())),
                // Bilibili beta (GitHub builds): asked with the web view's cookies, so a sign-in on Bilibili's page counts.
                cookies = { url -> CookieManager.getInstance().getCookie(url) },
            ),
            File(application.cacheDir, "recent-caption-tracks"),
        ),
    )

    private val preferences = application.getSharedPreferences("dual_sub_preferences", 0)
    private val translator =
        OnDeviceTranslator(
            cacheDirectory = File(application.cacheDir, "subtitle-translations"),
        )
    private val googleTranslator =
        GoogleWebTranslator(
            cacheDirectory = File(application.cacheDir, "google-translations"),
            addressMemory = application.googleAddressMemory(GOOGLE_TRANSLATE_ADDRESS_KEY),
        )
    private val aiTranslator = AiSubtitleTranslator(File(application.cacheDir, "ai-translations"))
    private val lineCorrections = LineCorrections(File(application.filesDir, "line-corrections.tsv"))
    private val aiTransport by lazy { AiHttpTransport() }

    /** Subtitles Gemini made for videos without captions (owner pick 2026-11-08). */
    private val aiSubtitleStore = AiSubtitleStore(File(application.cacheDir, "ai-subtitles"))

    /** Songs' free synced lyrics, saved apart from the AI transcripts so each can be picked (owner pick 2026-11-25). */
    private val songLyricsStore = AiSubtitleStore(File(application.cacheDir, "song-lyrics"))
    private val savedTranscripts = SavedTranscripts(aiSubtitleStore, songLyricsStore)

    /** Free synced lyrics for songs, asked before Gemini (owner pick 2026-11-17). */
    private val syncedLyrics = SyncedLyricsSource()
    private val geminiSubtitles by lazy {
        AiVideoSubtitleMaker(
            StoredGeminiKeys(
                AiKeyStore(
                    SharedPreferencesSecretStorage(application.getSharedPreferences(AI_KEYS_PREFERENCES, 0)),
                    KeystoreSecretCipher(),
                ),
            ),
            aiTransport,
        )
    }
    private val aiSubtitles =
        AiSubtitleRunner(
            scope = viewModelScope,
            store = aiSubtitleStore,
            askPart = { videoId, startMs, endMs -> geminiSubtitles.part(videoId, startMs, endMs) },
            durationOf = { videoId ->
                WebVideoBridge.playback.value
                    ?.takeIf { it.videoId == videoId }
                    ?.durationMs
            },
            onStatus = { status -> _state.update { it.copy(aiSubtitles = status) } },
            onReady = { videoId -> if (_state.value.activeVideoId == videoId) loadVideo(videoId, showPanel = true) },
            playbackMs = { latestPlaybackSecondMs },
        )

    /** Google failed or was too slow on mobile data and has not answered since. */
    @Volatile private var googleFailedOnMobile = false

    /** This load started without Google, so its first check of Google comes as soon as a row plays. */
    private var checkGoogleSoon = false

    /** The language pair whose on-device model was last downloaded ahead of time on Wi-Fi. */
    private var warmedPair: Pair<String, String>? = null

    internal val vocabulary = VocabularyRepository.get(application)
    internal val immersion = ImmersionRepository.get(application)

    init {
        // Before the saved tabs are read: a Bilibili tab stays only while its Beta switch is on.
        BetaSites.read(preferences)
        // Japanese word analysis downloads its dictionary here the first time Japanese is shown.
        JapaneseMorphology.useStore(JapaneseDictionaryStore(File(application.filesDir, "japanese-dictionary")))
        // Chinese word analysis reads data packaged in the APK.
        LearnerData.useAssets(application.assets)
        // Settings → Word colors → the word types whose color is off.
        HiddenWordTypes.attach(preferences)
    }

    /** Settings → Translation → Languages on this device. */
    internal val languageDownloads =
        LanguageDownloadsController(
            scope = viewModelScope,
            packs =
                LanguagePacksWithJapaneseDictionary(
                    models =
                        object : LanguagePacks {
                            override suspend fun available() = translator.downloadableLanguages()

                            override suspend fun downloaded() = translator.downloadedLanguages()

                            override suspend fun download(code: String) = translator.downloadLanguage(code)

                            override suspend fun remove(code: String) = translator.removeLanguage(code)
                        },
                    dictionaryInstalled = JapaneseMorphology::isDictionaryInstalled,
                    installDictionary = JapaneseMorphology::installDictionary,
                    removeDictionary = JapaneseMorphology::removeDictionary,
                ),
        )

    private val immersionTracker = ImmersionTimeTracker()
    private val immersionAccumulator = ImmersionAccumulator()
    private var loadingJob: Job? = null
    private var translationWarmupJob: Job? = null
    private var loadGeneration = 0L
    private var latestPlaybackSecondMs = 0L

    /** The open video's latest playing time, for the box's ⏮ and ⏭ between two lines. */
    fun playbackTimeMs(): Long = latestPlaybackSecondMs
    private val subtitleDirectory by lazy {
        File(application.cacheDir, "subtitle-transcripts").apply {
            // Cached transcripts belong to this ViewModel; discard leftovers after process death.
            deleteRecursively()
            mkdirs()
        }
    }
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
    private var rejectedLiveRevision: Long? = null

    private var leftTabUrl: String? = null
    private var leftTabUrlUntil = 0L
    private val tabStore = BrowserTabStore(preferences, preferences.getString("last_browser_url", null), CrashReports.takeSafeStart())
    private val videoPositions = VideoPositionStore.get(application)

    private val _state =
        MutableStateFlow(
            DualSubUiState(
                browserUrl = tabStore.value.active?.url?.let(::urlAtSavedPosition) ?: YOUTUBE_HOME_URL,
                browserTabs = tabStore.value,
                originalVisibility = storedCaptionVisibility(preferences.getString(ORIGINAL_VISIBILITY, null)),
                translatedVisibility = storedCaptionVisibility(preferences.getString(TRANSLATED_VISIBILITY, null)),
                studyPlayMode = storedStudyPlayMode(preferences.getString(STUDY_PLAY_MODE_PREFERENCE, null)),
                thirdLineEnabled = preferences.getBoolean(THIRD_LINE_ENABLED_PREFERENCE, false),
                thirdLanguage = storedThirdLanguage(preferences.getString(THIRD_LANGUAGE_PREFERENCE, null)),
                fontScale = normalizeFontScale(preferences.getFloat("font_scale", 1f)),
                portraitPanelOffsetFraction =
                    normalizePortraitPanelOffsetFraction(
                        preferences.getFloat(
                            PORTRAIT_PANEL_OFFSET_PREFERENCE,
                            DEFAULT_PORTRAIT_PANEL_OFFSET_FRACTION,
                        ),
                    ),
                sourcePreference =
                    storedSourcePreference(
                        preferences.getString("preferred_caption_language", "auto"),
                    ),
                targetLanguage =
                    preferences
                        .getString("target_language", "vi")
                        ?.takeIf(TranslationLanguages::isSupported)
                        ?: "vi",
                recentTargetLanguages =
                    parseRecentLanguages(preferences.getString(RECENT_TARGET_LANGUAGES_PREFERENCE, null)),
                onboardingCompleted = preferences.getBoolean("onboarding_completed", false),
                guideCompleted =
                    initialGuideCompleted(
                        preferenceExists = preferences.contains(GUIDE_COMPLETED_PREFERENCE),
                        preferenceValue = preferences.getBoolean(GUIDE_COMPLETED_PREFERENCE, false),
                        onboardingCompleted = preferences.getBoolean("onboarding_completed", false),
                    ),
                dailyGoalPromptCompleted =
                    initialDailyGoalPromptCompleted(
                        preferenceExists = preferences.contains(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE),
                        preferenceValue = preferences.getBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, false),
                        guideCompleted =
                            initialGuideCompleted(
                                preferenceExists = preferences.contains(GUIDE_COMPLETED_PREFERENCE),
                                preferenceValue = preferences.getBoolean(GUIDE_COMPLETED_PREFERENCE, false),
                                onboardingCompleted = preferences.getBoolean("onboarding_completed", false),
                            ),
                    ),
                dailyGoalMinutes = storedDailyGoalMinutes(preferences.getInt(DAILY_GOAL_MINUTES_PREFERENCE, 0)),
                landscapeSplitEnabled = preferences.getBoolean("landscape_split_enabled", true),
                originalColorKey =
                    storedSubtitleColorKey(
                        preferences.getString(SUBTITLE_ORIGINAL_COLOR_PREFERENCE, null),
                        DEFAULT_ORIGINAL_COLOR_KEY,
                    ),
                translatedColorKey =
                    storedSubtitleColorKey(
                        preferences.getString(SUBTITLE_TRANSLATED_COLOR_PREFERENCE, null),
                        DEFAULT_TRANSLATED_COLOR_KEY,
                    ),
                highlightColorKey =
                    storedSubtitleColorKey(
                        preferences.getString(SUBTITLE_HIGHLIGHT_COLOR_PREFERENCE, null),
                        DEFAULT_HIGHLIGHT_COLOR_KEY,
                    ),
                wordHighlightEnabled =
                    storedFeatureEnabled(
                        preferences.getBoolean(WORD_HIGHLIGHT_ENABLED_PREFERENCE, true),
                    ),
                customColorsEnabled =
                    storedFeatureEnabled(
                        preferences.getBoolean(CUSTOM_SUBTITLE_COLORS_ENABLED_PREFERENCE, true),
                    ),
                captionFormat =
                    storedCaptionFormat(
                        preferences.getString(CAPTION_FORMAT_PREFERENCE, null),
                        preferences.getBoolean(SPLIT_LONG_SENTENCES_PREFERENCE, true),
                    ),
                translationPosition = storedTranslationPosition(preferences.getString(TRANSLATION_POSITION_PREFERENCE, null)),
                transcriptFollow = storedTranscriptFollow(preferences.getString(TRANSCRIPT_FOLLOW_PREFERENCE, null)),
                lockOverlayToVideo =
                    storedFeatureEnabled(
                        preferences.getBoolean(LOCK_OVERLAY_TO_VIDEO_PREFERENCE, false),
                    ),
                // Off by default (owner decision 2026-12-07): a language downloads only when it is needed.
                preloadModelsEnabled = preferences.getBoolean(PRELOAD_MODELS_ENABLED_PREFERENCE, false),
                naturalSubtitlesEnabled =
                    storedFeatureEnabled(
                        preferences.getBoolean(NATURAL_SUBTITLES_PREFERENCE, true),
                    ),
                hideSoundCues = preferences.getBoolean(HIDE_SOUND_CUES_PREFERENCE, false),
                aiSentenceBreaks = preferences.getBoolean(AI_SENTENCE_BREAKS_PREFERENCE, false),
                wordLearningEnabled =
                    storedFeatureEnabled(
                        preferences.getBoolean(WORD_LEARNING_ENABLED_PREFERENCE, true),
                    ),
                wordLearningTarget =
                    preferences.getString(
                        WORD_LEARNING_TARGET_PREFERENCE,
                        DEFAULT_WORD_LEARNING_TARGET,
                    ) ?: DEFAULT_WORD_LEARNING_TARGET,
                wordLearningActiveOnly =
                    storedFeatureEnabled(
                        preferences.getBoolean(WORD_LEARNING_ACTIVE_ONLY_PREFERENCE, true),
                    ),
                autoPronounce = preferences.getBoolean("auto_pronounce", true),
                tapToLearnEnabled =
                    storedFeatureEnabled(
                        preferences.getBoolean(TAP_TO_LEARN_PREFERENCE, true),
                    ),
                translationEngine = storedTranslationEngine(preferences.getString(TRANSLATION_ENGINE_PREFERENCE, null)),
                googleWait = storedGoogleWait(preferences.getString(GOOGLE_WAIT_PREFERENCE, null)),
                aiTranslation = preferences.getBoolean(AI_TRANSLATION_PREFERENCE, false),
                aiTranslationOnly = preferences.getBoolean(AI_TRANSLATION_ONLY_PREFERENCE, false),
                aiTranslationModel = preferences.getString(AI_TRANSLATION_MODEL_PREFERENCE, null).orEmpty(),
                aiTranslationThinking = storedAiTranslationThinking(preferences.getString(AI_TRANSLATION_THINKING_PREFERENCE, null)),
            ),
        )
    val state: StateFlow<DualSubUiState> = _state.asStateFlow()

    /** The playing video's whole transcript for the Whole transcript sheet; null with live subtitles or between videos. */
    private val openTranscript = MutableStateFlow<WholeTranscript?>(null)
    internal val wholeTranscript: StateFlow<WholeTranscript?> = openTranscript.asStateFlow()

    /** Saves the whole transcript to a file the learner picked; runs on after the sheet closes. */
    internal val transcriptExport = TranscriptExporter(viewModelScope, application.contentResolver)

    private val thirdLineTranslation =
        ThirdLineTranslation(_state, playbackRequests, googleTranslator, translator, ::currentGoogleWaitMs, ::isCurrentLoad)

    private val visibilityListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == ORIGINAL_VISIBILITY || key == TRANSLATED_VISIBILITY || key == STUDY_PLAY_MODE_PREFERENCE || key == null) {
                _state.update {
                    it.copy(
                        originalVisibility = storedCaptionVisibility(preferences.getString(ORIGINAL_VISIBILITY, null)),
                        translatedVisibility = storedCaptionVisibility(preferences.getString(TRANSLATED_VISIBILITY, null)),
                        studyPlayMode = storedStudyPlayMode(preferences.getString(STUDY_PLAY_MODE_PREFERENCE, null)),
                    )
                }
            }
            if (key == PAGE_TOKEN_CAPTIONS_PREFERENCE || key == PAGE_TOKEN_NEEDED_PREFERENCE || key == null) readPageTokenMode()
            if (key in BETA_SETTING_KEYS || key == null) BetaSites.read(preferences)
        }

    private fun readPageTokenMode() {
        pageTranscripts.pageTokenMode = storedPageTokenMode(preferences.all[PAGE_TOKEN_CAPTIONS_PREFERENCE])
        pageTranscripts.tokenRemembered = preferences.getBoolean(PAGE_TOKEN_NEEDED_PREFERENCE, false)
    }

    override fun onCleared() {
        flushImmersion()
        loadingJob?.cancel()
        aiSubtitles.stop()
        ScreenTextBridge.stop()
        preferences.unregisterOnSharedPreferenceChangeListener(visibilityListener)
        super.onCleared()
    }

    internal fun onWebPlaybackPaused(
        videoId: String,
        paused: Boolean,
    ) {
        if (_state.value.activeVideoId != videoId) return
        if (paused && !_state.value.playbackPaused) flushImmersion()
        _state.update { it.copy(playbackPaused = paused) }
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
        preferences.edit().remove(KARAOKE_TIMING_MODE_PREFERENCE).apply()
        preferences.registerOnSharedPreferenceChangeListener(visibilityListener)
        readPageTokenMode()
        pageTranscripts.onTokenLearned = { needed -> preferences.edit().putBoolean(PAGE_TOKEN_NEEDED_PREFERENCE, needed).apply() }
        viewModelScope.launch {
            try {
                vocabulary.refresh()
                retireLegacyDownloadJobs(application)
            } catch (
                cancel: CancellationException,
            ) {
                throw cancel
            } catch (_: Exception) {
                // The saved-words screen reports storage failures with a retry on reopen.
            }
        }
        if (_state.value.preloadModelsEnabled) {
            val source = _state.value.sourcePreference.takeUnless { it == "auto" } ?: "en"
            warmTranslationModel(sourceLanguage = source, targetLanguage = _state.value.targetLanguage)
        }
        // The page got the full transcript after live subtitles took over: load it.
        viewModelScope.launch {
            pageTranscripts.lateTranscripts.collect { videoId ->
                val current = _state.value
                if (current.activeVideoId == videoId && current.liveFallback && !current.retryingTranscript &&
                    !ScreenTextBridge.replacesCaptions(videoId)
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
                if (videoId != null && _state.value.activeVideoId == videoId) loadVideo(videoId, showPanel = _state.value.subtitlePanelVisible)
            }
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
        ensureOpenTab(watchUrl)
        preferences.edit().putString("last_browser_url", watchUrl).apply()
        _state.update {
            it.copy(
                browserUrl = watchUrl,
                browserNavigationRequestId = it.browserNavigationRequestId + 1,
            )
        }
        if (videoId != null) openVideo(videoId)
    }

    /** The first Bilibili address in shared [text] (Bilibili's share text puts a title before it), while its Beta site is on. */
    private fun sharedBilibiliUrl(text: String): String? =
        Regex("https://[^\\s]+").findAll(text).map { it.value.trimEnd('.', ',', ')', '】') }.firstOrNull { url ->
            classifyMainFrameUrl(url) == EmbeddedNavigationDecision.BILIBILI_WEB
        }

    fun onYouTubePageChanged(url: String) {
        if (!isVideoSiteUrl(url)) return
        if (_state.value.browserTabs.active == null) return
        if (isLeftTabReport(url)) return
        changeTabs { it.withActiveUrl(url) }
        if (url != _state.value.browserUrl) {
            preferences.edit().putString("last_browser_url", url).apply()
            _state.update { it.copy(browserUrl = url) }
        }

        val videoId = browseVideoSelection(url)?.videoId
        if (videoId == null) {
            clearActiveVideo()
        } else {
            openVideo(videoId)
        }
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
            val wholeLine = liveCaption?.rollUp == true || liveCaption?.screenText == true
            updateLiveFallbackPlayback(videoId, rollUpCaptions.transform(liveCaption, timeMs, seek), seek, wholeLine)
        } else {
            // Captions arrived after all: they replace the text read from the picture.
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
        _state.update {
            it.copy(
                activeWordIndex = if (it.wordHighlightEnabled) liveCaptionProgress?.activeWordIndex ?: -1 else -1,
                // Live streams list no caption tracks; the no-captions card must not offer AI subtitles for them.
                liveStream = pageTranscripts.isLive(videoId),
            )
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
        if (index != current.currentIndex || wordIndex != current.activeWordIndex) {
            _state.update { it.copy(currentIndex = index, activeWordIndex = wordIndex) }
            if (index != current.currentIndex && index >= 0) {
                prepareMeaningsAhead(index)
                prepareWordLinks(index)
            }
        }
    }

    /**
     * Settings → Word colors with the translation line colored: finds which words of the translation
     * carry each original word of the lines about to play (spec 2026-12-07-better-word-colors). The
     * words go through the chosen translator in one request per few lines; with Match words with AI on
     * (off by default) the AI is also asked about the playing line.
     */
    private fun prepareWordLinks(index: Int) {
        val current = _state.value
        if (!current.wordLearningEnabled || current.wordLearningTarget == "original" || current.liveFallback) return
        val source =
            com.kienhoang.dualsubreplay.data
                .learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        wordLinks.prepare(current.segments, index, source, current.targetLanguage)
        if (!readAiWordMatching(getApplication())) return
        val segment = current.segments.getOrNull(index) ?: return
        val tokens = LanguageAwareTokenizer.tokenize(segment.originalText, source)
        if (!needsWordLinks(segment, tokens, current.targetLanguage)) return
        val context = meaningContext(segment, translated = false, current.segments) ?: return
        val translation = context.translation ?: return
        sentenceRowTranslations.remember(
            translation,
            current.segments
                .filter { it.id == segment.id || (segment.sentence != null && it.sentence?.text == segment.sentence.text) }
                .mapNotNull { it.translatedText },
        )
        lineMeanings.prepare(context, source, current.targetLanguage)
    }

    private val wordLinks =
        WordLinkPreparer(
            scope = viewModelScope,
            tokens = { text, language -> LanguageAwareTokenizer.tokenize(text, language) },
            translateWords = ::translateWordsForLinks,
        )

    private val sentenceRowTranslations = SentenceRowTranslations()

    /**
     * [words] one by one through the translator the learner picked, in one request; null when it
     * cannot. A failure here never moves the video off Google: the words just stay without links.
     */
    private suspend fun translateWordsForLinks(
        source: String,
        target: String,
        words: List<String>,
    ): List<String?>? =
        try {
            when {
                _state.value.translatesWithGoogle() -> googleTranslator.translateAll(source, target, words)
                translator.supports(source, target) -> {
                    val found = arrayOfNulls<String>(words.size)
                    translator.translateAll(source, target, words) { index, text -> found[index] = text }
                    found.toList()
                }
                else -> null
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }

    /**
     * Settings → Word learning → Prepare meanings ahead (off by default: it spends the AI key on lines
     * nobody taps): asks for the meanings of the words of the line that starts playing.
     */
    private fun prepareMeaningsAhead(index: Int) {
        val application = getApplication<Application>()
        if (!readMeaningInContext(application) || !readPrepareMeanings(application)) return
        val current = _state.value
        if (current.liveFallback) return
        val segment = current.segments.getOrNull(index) ?: return
        val context = meaningContext(segment, translated = false, current.segments) ?: return
        val source =
            com.kienhoang.dualsubreplay.data
                .learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        lineMeanings.prepare(context, source, current.targetLanguage)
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
        if (!liveTranslationGate.update(key, seek)) return
        liveTranslationJob?.cancel()
        val ticket = liveTranslationGate.generation
        _state.update {
            it.copy(
                liveOriginal = key?.text,
                liveTranslated = null,
                resolvedSourceLanguage = key?.language,
                statusMessage =
                    when {
                        key != null -> text(R.string.status_translating_live_captions)
                        it.readsScreenText() -> text(R.string.screen_text_reading)
                        // A Bilibili video (beta) keeps its own card's words, never "Waiting for YouTube captions" (25kiuo, #81).
                        VideoKeys.isBilibili(videoId) -> it.statusMessage
                        else -> text(R.string.status_waiting_for_captions)
                    },
            )
        }
        if (key == null) return
        if (!TranslationLanguages.isSupported(key.language)) {
            _state.update {
                it.copy(
                    statusMessage = text(R.string.status_live_translation_not_supported, languageName(key.language)),
                )
            }
            return
        }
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
                            translate = ::translateText,
                        ) ?: return@launch
                    if (liveTranslationGate.accepts(ticket, key) && _state.value.liveFallback && _state.value.activeVideoId == videoId) {
                        _state.update {
                            it.copy(
                                liveTranslated = translated,
                                statusMessage = text(R.string.status_current_captions_only),
                            )
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (liveTranslationGate.accepts(ticket, key)) {
                        _state.update {
                            it.copy(
                                statusMessage = text(R.string.status_live_translation_unavailable),
                            )
                        }
                    }
                }
            }
    }

    /**
     * [language] is "auto", a language code, or a track from the video's list ([trackChoiceCode]).
     * A track is kept for this video only; its language becomes the preference for later videos.
     */
    fun setSourcePreference(language: String) {
        // Any pick in the list ends "Text on the video"; picking the same captions again just brings them back.
        leaveScreenText()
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
        preferences.edit().putString("preferred_caption_language", normalized).apply()
        liveTranslationJob?.cancel()
        liveTranslationGate.reset()
        _state.update { it.copy(sourcePreference = normalized, pickedTrack = track?.trackId) }
        val videoId = _state.value.activeVideoId ?: return
        loadVideo(videoId, showPanel = true)
    }

    /** Fetches [videoId]'s captions in the picked track or chosen original language, or Auto's pick when none is chosen. */
    private suspend fun fetchCaptionTrack(videoId: String): CaptionTrackResult {
        val picked = _state.value.pickedTrack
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
            learningLanguage(),
            picked?.takeUnless { it == AI_SUBTITLE_TRACK_ID || it == SONG_LYRICS_TRACK_ID },
        )
    }

    /** The video's own YouTube tracks, without the AI transcript or song lyrics. */
    private fun youtubeTracksOf(state: DualSubUiState): List<CaptionLanguage> =
        state.availableSourceLanguages.filter { it.trackId != AI_SUBTITLE_TRACK_ID && it.trackId != SONG_LYRICS_TRACK_ID }

    private fun savedAiTranscript(videoId: String): AiSubtitleTrack? = savedTranscripts.aiTranscript(videoId)

    private fun savedSongLyrics(videoId: String): AiSubtitleTrack? = savedTranscripts.songLyrics(videoId)

    /** The language Gemini named, or the learning language when it named none the app knows. */
    private fun aiSubtitleLanguage(named: String): String =
        TranslationLanguages.normalize(named).takeIf { named.isNotBlank() && TranslationLanguages.isSupported(it) }
            ?: learningLanguage()
            ?: "en"

    /** The no-captions card's button: Gemini makes subtitles for the open video, starting with the playing part. */
    fun makeAiSubtitles() {
        // Gemini reads YouTube links only.
        val videoId = _state.value.activeVideoId?.takeUnless(VideoKeys::isBilibili) ?: return
        // A song without captions may have free synced lyrics: those come first, unless none matched already.
        if (looksLikeSong(WebVideoBridge.playback.value?.takeIf { it.videoId == videoId })) {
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

    private fun startScreenText(replacesCaptions: Boolean) {
        if (RemoteSwitchState.switches.value.screenTextOff) return
        val current = _state.value
        val videoId = current.activeVideoId?.takeUnless(VideoKeys::isBilibili) ?: return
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
            !RemoteSwitchState.switches.value.screenTextOff
    }

    /**
     * "Text on the video" in the Original language list (owner OK 2026-12-08): the subtitles burned into
     * the picture are read in place of the video's own captions, which are often automatic and worse.
     * It lasts for this video only; picking a track, Auto or another video brings the captions back.
     */
    fun readScreenTextOverCaptions() {
        val current = _state.value
        val videoId = current.activeVideoId?.takeUnless(VideoKeys::isBilibili) ?: return
        if (ScreenTextBridge.replacesCaptions(videoId) || RemoteSwitchState.switches.value.screenTextOff) return
        loadGeneration++
        loadingJob?.cancel()
        if (aiSubtitles.isRunning(videoId)) aiSubtitles.stop()
        liveCaptionTracker.reset()
        liveCaptionProgress = null
        rejectedLiveRevision = null
        liveTranslationGate.reset()
        liveTranslationJob?.cancel()
        _state.update {
            it.copy(
                liveFallback = true,
                liveOriginal = null,
                liveTranslated = null,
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
        val current = _state.value
        val videoId = current.activeVideoId ?: return true
        val playing = WebVideoBridge.playback.value?.takeIf { it.videoId == videoId }
        if (ask == TranscriptAsk.FREE_LYRICS) {
            useSongLyrics(videoId, playing, current)
            return true
        }
        val freeLyricsFirst = looksLikeSong(playing) && ask != TranscriptAsk.AI_NOW
        if (!freeLyricsFirst && !geminiReady && savedAiTranscript(videoId) == null) return false
        _state.update {
            it.copy(pickedTrack = AI_SUBTITLE_TRACK_ID, aiTranscriptSuggestionClosed = it.aiTranscriptSuggestionClosed - videoId)
        }
        if (aiSubtitles.isRunning(videoId)) return true
        val youtubeTracks = youtubeTracksOf(current)
        viewModelScope.launch {
            val savedAi = withContext(Dispatchers.IO) { savedAiTranscript(videoId) }
            val lyrics = if (savedAi == null) withContext(Dispatchers.IO) { savedSongLyrics(videoId) } else null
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
            val saved = withContext(Dispatchers.IO) { savedSongLyrics(videoId) }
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
        val duration = playing.durationMs ?: return false
        _state.update { it.copy(aiSubtitles = AiSubtitleStatus(videoId, working = true, lookingForLyrics = true)) }
        val ownTrack = current.loadedTrackId == AI_SUBTITLE_TRACK_ID || current.loadedTrackId == SONG_LYRICS_TRACK_ID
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
        val guess = current.resolvedSourceLanguage ?: learningLanguage() ?: "en"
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

    /** The song card's X: no more AI transcript offers (or problems) for the open video this session. */
    fun closeAiTranscriptSuggestion() {
        val videoId = _state.value.activeVideoId ?: return
        _state.update { it.copy(aiTranscriptSuggestionClosed = it.aiTranscriptSuggestionClosed + videoId) }
    }

    private fun learningLanguage(): String? =
        storedLearningLanguage(
            preferences.getString(LEARNING_LANGUAGE_PREFERENCE, null),
            preferences.getString("preferred_caption_language", null),
        )

    fun setTargetLanguage(language: String) {
        val normalized = TranslationLanguages.targetCode(language)
        if (!TranslationLanguages.isSupported(normalized) || _state.value.targetLanguage == normalized) return
        val recent = rememberRecentLanguage(_state.value.recentTargetLanguages, _state.value.targetLanguage, normalized)
        preferences
            .edit()
            .putString("target_language", normalized)
            .putString(RECENT_TARGET_LANGUAGES_PREFERENCE, encodeRecentLanguages(recent))
            .apply()
        liveTranslationJob?.cancel()
        liveTranslationGate.reset()
        _state.update { it.copy(targetLanguage = normalized, recentTargetLanguages = recent, liveTranslated = null) }
    }

    /** Subtitle text → Third subtitle line, and its language; the open video's third lines follow at once. */
    fun setThirdLine(choice: ThirdLineChoice) {
        val language = choice.language?.let(TranslationLanguages::targetCode)?.takeIf(TranslationLanguages::isSupported)
        preferences
            .edit()
            .putBoolean(THIRD_LINE_ENABLED_PREFERENCE, choice.enabled)
            .putString(THIRD_LANGUAGE_PREFERENCE, language.orEmpty())
            .apply()
        _state.update { it.copy(thirdLineEnabled = choice.enabled, thirdLanguage = language) }
    }

    fun completeOnboarding(
        nativeLanguage: String,
        learningLanguage: String,
    ) {
        val languages = normalizedOnboardingLanguages(nativeLanguage, learningLanguage) ?: return
        val (native, learning) = languages
        preferences
            .edit()
            .putString("preferred_caption_language", learning)
            .putString(LEARNING_LANGUAGE_PREFERENCE, learning)
            .apply()
        preferences.edit().putString("target_language", native).apply()
        _state.update { it.copy(sourcePreference = learning, targetLanguage = native) }
        if (_state.value.preloadModelsEnabled) warmTranslationModel(sourceLanguage = learning, targetLanguage = native)
        finishOnboarding()
    }

    fun skipOnboarding() = finishOnboarding()

    private fun finishOnboarding() {
        preferences.edit().putBoolean("onboarding_completed", true).apply()
        _state.update { it.copy(onboardingCompleted = true) }
    }

    private fun warmTranslationModel(
        sourceLanguage: String,
        targetLanguage: String,
    ) {
        translationWarmupJob?.cancel()
        translationWarmupJob =
            viewModelScope.launch {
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

    fun completeGuide() {
        val editor = preferences.edit().putBoolean(GUIDE_COMPLETED_PREFERENCE, true)
        // The goal step follows the guide, even if the app closes before it is answered.
        if (!preferences.contains(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE)) {
            editor.putBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, false)
        }
        editor.apply()
        _state.update { it.copy(guideCompleted = true) }
    }

    fun setDailyGoal(minutes: Int) {
        val goal = storedDailyGoalMinutes(minutes)
        preferences.edit().putInt(DAILY_GOAL_MINUTES_PREFERENCE, goal).apply()
        _state.update { it.copy(dailyGoalMinutes = goal) }
    }

    /** Finishes the first-launch goal step; a null goal means the user skipped it. */
    fun completeDailyGoalPrompt(minutes: Int?) {
        if (minutes != null) setDailyGoal(minutes)
        preferences.edit().putBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, true).apply()
        _state.update { it.copy(dailyGoalPromptCompleted = true) }
    }

    fun setFontScale(scale: Float) {
        val safeScale = normalizeFontScale(scale)
        preferences.edit().putFloat("font_scale", safeScale).apply()
        _state.update { it.copy(fontScale = safeScale) }
    }

    fun setPortraitPanelOffsetFraction(offsetFraction: Float) {
        val normalized = normalizePortraitPanelOffsetFraction(offsetFraction)
        preferences.edit().putFloat(PORTRAIT_PANEL_OFFSET_PREFERENCE, normalized).apply()
        _state.update { it.copy(portraitPanelOffsetFraction = normalized) }
    }

    fun resetPortraitPanelPosition() {
        preferences.edit().remove(PORTRAIT_PANEL_OFFSET_PREFERENCE).apply()
        _state.update {
            it.copy(portraitPanelOffsetFraction = DEFAULT_PORTRAIT_PANEL_OFFSET_FRACTION)
        }
    }

    fun setLandscapeSplitEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("landscape_split_enabled", enabled).apply()
        _state.update { it.copy(landscapeSplitEnabled = enabled) }
    }

    fun setOriginalSubtitleColor(key: String) =
        setSubtitleColorKey(
            preferenceKey = SUBTITLE_ORIGINAL_COLOR_PREFERENCE,
            key = key,
            fallback = DEFAULT_ORIGINAL_COLOR_KEY,
        )

    fun setTranslatedSubtitleColor(key: String) =
        setSubtitleColorKey(
            preferenceKey = SUBTITLE_TRANSLATED_COLOR_PREFERENCE,
            key = key,
            fallback = DEFAULT_TRANSLATED_COLOR_KEY,
        )

    fun setHighlightColor(key: String) =
        setSubtitleColorKey(
            preferenceKey = SUBTITLE_HIGHLIGHT_COLOR_PREFERENCE,
            key = key,
            fallback = DEFAULT_HIGHLIGHT_COLOR_KEY,
        )

    fun setWordHighlightEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(WORD_HIGHLIGHT_ENABLED_PREFERENCE, enabled).apply()
        liveCaptionTracker.reset()
        captionHighlightResolver.reset()
        liveCaptionProgress = null
        _state.update { it.copy(wordHighlightEnabled = enabled, activeWordIndex = -1) }
    }

    fun setCustomColorsEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(CUSTOM_SUBTITLE_COLORS_ENABLED_PREFERENCE, enabled).apply()
        _state.update { it.copy(customColorsEnabled = enabled) }
    }

    fun setCaptionFormat(format: CaptionFormat) {
        if (_state.value.captionFormat == format) return
        preferences.edit().putString(CAPTION_FORMAT_PREFERENCE, format.storageValue).apply()
        _state.update { it.copy(captionFormat = format) }
        liveCaptionTracker.reset()
        captionHighlightResolver.reset()
        liveCaptionProgress = null
    }

    fun setTranslationPosition(position: TranslationPosition) {
        preferences.edit().putString(TRANSLATION_POSITION_PREFERENCE, position.storageValue).apply()
        _state.update { it.copy(translationPosition = position) }
    }

    fun setTranscriptFollow(follow: TranscriptFollow) {
        preferences.edit().putString(TRANSCRIPT_FOLLOW_PREFERENCE, follow.storageValue).apply()
        _state.update { it.copy(transcriptFollow = follow) }
    }

    fun setLockOverlayToVideo(locked: Boolean) {
        preferences.edit().putBoolean(LOCK_OVERLAY_TO_VIDEO_PREFERENCE, locked).apply()
        _state.update { it.copy(lockOverlayToVideo = locked) }
    }

    /** When original or translated captions show; the settings page writes the same preferences. */
    fun setCaptionVisibility(
        original: Boolean,
        visibility: CaptionVisibility,
    ) {
        preferences.edit().putString(if (original) ORIGINAL_VISIBILITY else TRANSLATED_VISIBILITY, visibility.name).apply()
        _state.update { if (original) it.copy(originalVisibility = visibility) else it.copy(translatedVisibility = visibility) }
    }

    /** Opens a YouTube page in the app's one YouTube view, for example a search the assistant offered. */
    fun openYouTubePage(url: String) {
        if (!isYouTubeWebUrl(url)) return
        ensureOpenTab(url)
        preferences.edit().putString("last_browser_url", url).apply()
        _state.update { it.copy(browserUrl = url, browserNavigationRequestId = it.browserNavigationRequestId + 1) }
    }

    fun setPreloadModelsEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(PRELOAD_MODELS_ENABLED_PREFERENCE, enabled).apply()
        _state.update { it.copy(preloadModelsEnabled = enabled) }
        if (enabled) {
            val source = _state.value.sourcePreference.takeUnless { it == "auto" } ?: "en"
            warmTranslationModel(sourceLanguage = source, targetLanguage = _state.value.targetLanguage)
        }
    }

    fun setNaturalSubtitlesEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(NATURAL_SUBTITLES_PREFERENCE, enabled).apply()
        _state.update { it.copy(naturalSubtitlesEnabled = enabled) }
        val videoId = _state.value.activeVideoId
        if (videoId != null) {
            loadVideo(videoId = videoId, showPanel = _state.value.subtitlePanelVisible)
        }
    }

    fun setAiSentenceBreaks(enabled: Boolean) {
        preferences.edit().putBoolean(AI_SENTENCE_BREAKS_PREFERENCE, enabled).apply()
        _state.update { it.copy(aiSentenceBreaks = enabled) }
        aiSentenceBreakTried.clear()
        val videoId = _state.value.activeVideoId
        if (videoId != null) {
            loadVideo(videoId = videoId, showPanel = _state.value.subtitlePanelVisible)
        }
    }

    fun setHideSoundCues(enabled: Boolean) {
        preferences.edit().putBoolean(HIDE_SOUND_CUES_PREFERENCE, enabled).apply()
        _state.update { it.copy(hideSoundCues = enabled) }
        val videoId = _state.value.activeVideoId
        if (videoId != null) {
            loadVideo(videoId = videoId, showPanel = _state.value.subtitlePanelVisible)
        }
    }

    fun setWordLearningEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(WORD_LEARNING_ENABLED_PREFERENCE, enabled).apply()
        _state.update { it.copy(wordLearningEnabled = enabled) }
    }

    fun setWordLearningTarget(target: String) {
        preferences.edit().putString(WORD_LEARNING_TARGET_PREFERENCE, target).apply()
        _state.update { it.copy(wordLearningTarget = target) }
    }

    fun setTapToLearnEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(TAP_TO_LEARN_PREFERENCE, enabled).apply()
        _state.update { it.copy(tapToLearnEnabled = enabled) }
    }

    fun setWordLearningActiveOnly(enabled: Boolean) {
        preferences.edit().putBoolean(WORD_LEARNING_ACTIVE_ONLY_PREFERENCE, enabled).apply()
        _state.update { it.copy(wordLearningActiveOnly = enabled) }
    }

    fun selectLearningWord(tap: WordTap?) {
        _state.update { it.copy(selectedLearningWord = tap?.let(::learningSelectionOf)) }
    }

    /** The word card's selection for [tap], in the languages and video now playing. */
    private fun learningSelectionOf(tap: WordTap): LearningWordSelection {
        val current = _state.value
        val source =
            com.kienhoang.dualsubreplay.data
                .learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        val selection =
            com.kienhoang.dualsubreplay.data.learningSelection(
                if (current.liveFallback) tap.copy(segment = null) else tap,
                source,
                current.targetLanguage,
                current.activeVideoId.takeUnless { current.liveFallback },
            )
        if (tap.language != null) return selection.withSecondLineAsThird(current)
        return current.withThirdLineOnScreen(selection)
    }

    /**
     * The card the tap bar's Add to Anki sends for [tap] with [meaning]: the one the word card sends
     * for the same words (lion737, Discussion #81, 2026-11-19: one tap instead of opening the word card).
     */
    internal fun ankiCard(
        tap: WordTap,
        meaning: String,
    ): SavedWord = savedWordFrom(learningSelectionOf(tap), meaning, online = false)

    /**
     * Saves a tap bar selection to Practice with [meaning] (a game controller's L1, lion737, #81,
     * 2026-12-09), as the word card's Save does: a word saved before keeps its deck and video example;
     * a new one gets the video example while [videoExample] is on and the line can be clipped, and
     * the deck the word card last used for its language when that deck still exists.
     */
    internal suspend fun saveFromTapBar(
        tap: WordTap,
        meaning: String,
        videoExample: Boolean,
    ): SavedWord {
        val selection = learningSelectionOf(tap)
        val words = vocabulary.words.value
        val existing = words.firstOrNull { it.id == savedWordFrom(selection, "", false).id }
        val canClip = validClipRange(selection.videoId, selection.segment?.startMs ?: -1, selection.segment?.endMs ?: -1)
        val deck =
            if (existing != null) {
                existing.deck
            } else {
                rememberedDeck(getApplication(), selection.wordLanguage)?.takeIf { it in namedDecks(words) }
            }
        return saveWord(selection, meaning, (existing?.online ?: videoExample) && canClip, deck)
    }

    /** [meaningInContext] for a selection in the bar above a subtitle line, before any word card opens. */
    internal suspend fun meaningInContext(tap: WordTap): ContextMeaning = meaningInContext(learningSelectionOf(tap))

    fun setAutoPronounce(enabled: Boolean) {
        preferences.edit().putBoolean("auto_pronounce", enabled).apply()
        _state.update { it.copy(autoPronounce = enabled) }
    }

    /** Translates [text] from a subtitle line: original lines into the target language, translated lines back. */
    internal suspend fun translateSubtitleText(
        text: String,
        translated: Boolean,
    ): String {
        val current = _state.value
        val source =
            com.kienhoang.dualsubreplay.data
                .learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        return if (translated) {
            translateText(current.targetLanguage, source, text)
        } else {
            translateText(source, current.targetLanguage, text)
        }
    }

    /** Translates [text] from a line in [language] of its own (the third line) into the target language. */
    internal suspend fun translateLineText(
        text: String,
        language: String,
    ): String = translateText(language, _state.value.targetLanguage, text)

    /**
     * Translate again (Settings → Word learning → Translate again with AI, off by default): asks the
     * AI for a new translation of [segment]'s whole sentence, with the lines around it, and keeps it
     * in place of the translator's from now on. Runs only on the learner's tap.
     */
    internal suspend fun translateLineAgain(segment: SubtitleSegment): TranslateAgainResult {
        val application = getApplication<Application>()
        val current = _state.value
        val context = meaningContext(segment, false, current.segments) ?: return TranslateAgainResult.FAILED
        val model =
            withContext(Dispatchers.IO) {
                // The learner is waiting: it goes ahead of background requests.
                application.aiTranslationModel(current.aiTranslationModel, AiTranslationThinking.OFF, aiTransport, urgent = true)
            } ?: return TranslateAgainResult.NO_KEY
        val source =
            com.kienhoang.dualsubreplay.data
                .learningSourceLanguage(current.resolvedSourceLanguage, current.sourcePreference)
        val (system, user) = translateAgainRequest(context, source, current.targetLanguage)
        val reply =
            try {
                withTimeoutOrNull(TRANSLATE_AGAIN_TIMEOUT_MS) { model.ask(system, user) }
            } catch (_: IOException) {
                null
            }
        val better = cleanTranslateAgainReply(reply, context.sentence, context.translation) ?: return TranslateAgainResult.FAILED
        lineCorrections.put(current.targetLanguage, rowTranslationTexts(segment).first(), better)
        return TranslateAgainResult.DONE
    }

    internal suspend fun translateSelection(selection: LearningWordSelection): String =
        translateText(selection.wordLanguage, selection.meaningLanguage, selection.meaningQuery())

    /** Answers already given for a word in a sentence, so tapping it again costs no request. */
    private val contextMeanings = LruCache<String, String>(CONTEXT_MEANING_CACHE_SIZE)

    /**
     * The tapped word's meaning in its sentence, from the AI assistant's service, while Settings →
     * Word learning → Meaning in this sentence (AI) is on (see WordMeaningInContext.kt).
     */
    internal suspend fun meaningInContext(selection: LearningWordSelection): ContextMeaning {
        val application = getApplication<Application>()
        if (!readMeaningInContext(application)) return ContextMeaning.None
        val context = meaningContext(selection, _state.value.segments) ?: return ContextMeaning.None
        val word = selection.token.text.trim()
        val key = contextMeaningKey(word, context, selection.wordLanguage, selection.meaningLanguage)
        contextMeanings.get(key)?.let { return ContextMeaning.Found(it) }
        // A word tapped in an original line: once one request has answered every word of that line,
        // its other words show at once (lion737, #81, 2026-11-15). A request already running for the
        // line (the first tap's, or Prepare meanings ahead) is waited for briefly; after that the word
        // is asked on its own, ahead of background requests (lion737, #81, 2026-11-20: 22 s).
        val wholeLine = !selection.isPhrase && !selection.translated
        if (wholeLine) {
            lineMeanings
                .awaitWord(word, context, selection.wordLanguage, selection.meaningLanguage, LINE_MEANING_WAIT_MS)
                ?.let { return ContextMeaning.Found(it) }
        }
        // The bar above the line and the word card ask for the same selection: one request serves both,
        // and it finishes even when the bar closes first.
        val request =
            contextMeaningRequests[key] ?: viewModelScope
                .async {
                    try {
                        askMeaningInContext(selection, context)
                    } finally {
                        contextMeaningRequests.remove(key)
                    }
                }.also { contextMeaningRequests[key] = it }
        val found = request.await()
        if (found is ContextMeaning.Found) {
            contextMeanings.put(key, found.text)
            // The tapped word is answered first, then the line's other words in a second request.
            if (wholeLine) lineMeanings.prepare(context, selection.wordLanguage, selection.meaningLanguage, urgent = true)
        }
        return found
    }

    /** Whole-line requests that fill [contextMeanings] (see LineMeanings.kt). */
    private val lineMeanings =
        LineMeanings(
            scope = viewModelScope,
            cached = contextMeanings::get,
            store = { key, meaning ->
                contextMeanings.put(key, meaning)
                // The answers say which words of the translation render each word: they color it too.
                sentenceRowTranslations.linkMeaning(key, meaning)
            },
            words = { sentence, language -> LanguageAwareTokenizer.tokenize(sentence, language).map { it.text } },
            ask = { system, user, urgent, onText ->
                val model =
                    withContext(Dispatchers.IO) {
                        getApplication<Application>()
                            .aiTranslationModel(_state.value.aiTranslationModel, AiTranslationThinking.OFF, aiTransport, urgent)
                    }
                try {
                    model?.let { withTimeoutOrNull(LINE_MEANINGS_TIMEOUT_MS) { it.ask(system, user, onText) }.orEmpty() }
                } catch (_: IOException) {
                    ""
                }
            },
        )

    /** Requests for the meaning in a sentence still waiting for their answer, by [contextMeanings] key (main thread only). */
    private val contextMeaningRequests = HashMap<String, kotlinx.coroutines.Deferred<ContextMeaning>>()

    private suspend fun askMeaningInContext(
        selection: LearningWordSelection,
        context: MeaningContext,
    ): ContextMeaning {
        val application = getApplication<Application>()
        val model =
            withContext(Dispatchers.IO) {
                // The learner is waiting for this word: it goes ahead of background requests.
                application.aiTranslationModel(_state.value.aiTranslationModel, AiTranslationThinking.OFF, aiTransport, urgent = true)
            } ?: return ContextMeaning.NoKey
        val word = selection.token.text.trim()
        val (system, user) = contextMeaningRequest(word, context, selection.wordLanguage, selection.meaningLanguage, selection.isPhrase)
        val reply =
            try {
                withTimeoutOrNull(CONTEXT_MEANING_TIMEOUT_MS) { model.ask(system, user) }
            } catch (_: java.io.IOException) {
                null
            }
        return cleanContextMeaning(reply, selection.isPhrase)?.let(ContextMeaning::Found) ?: ContextMeaning.None
    }

    internal suspend fun saveWord(
        selection: LearningWordSelection,
        meaning: String,
        online: Boolean,
        deck: String? = null,
    ): SavedWord =
        vocabulary.save(
            savedWordFrom(_state.value.withThirdLineOnScreen(selection), meaning, online, videoTitle(selection.videoId)).copy(deck = deck),
        )

    /** The title of [videoId] while the page plays it (the page reports title and address together); null otherwise. */
    internal fun videoTitle(videoId: String?): String? =
        WebVideoBridge.playback.value
            ?.takeIf { videoId != null && it.videoId == videoId }
            ?.title
            ?.ifBlank { null }

    suspend fun translateWord(word: String): String {
        val current = _state.value
        val source = current.resolvedSourceLanguage ?: current.sourcePreference.takeUnless { it == "auto" } ?: "en"
        return translateText(source, current.targetLanguage, word)
    }

    /** One text through the chosen engine. Subtitle rows use [runStoredTranslation]'s session instead. */
    private suspend fun translateText(
        source: String,
        target: String,
        text: String,
    ): String {
        val onDevice = translator.supports(source, target)
        // A language without an on-device model stays with Google, even after Google failed once.
        val online = _state.value.translatesWithGoogle() || (!onDevice && _state.value.translationEngine == TranslationEngine.GOOGLE_WEB)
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
        return IllegalArgumentException(text(R.string.status_translation_needs_online, languageName(missing)))
    }

    /** Settings → Translation → Google Translate (online). Reloads the current video's translations. */
    fun setTranslationEngine(engine: TranslationEngine) {
        preferences.edit().putString(TRANSLATION_ENGINE_PREFERENCE, engine.storageValue).apply()
        // Choosing an engine tries Google first again, even on mobile data.
        googleFailedOnMobile = false
        val changed = _state.value.translationEngine != engine || _state.value.onDeviceFallback
        _state.update { it.copy(translationEngine = engine) }
        val videoId = _state.value.activeVideoId
        if (changed && videoId != null) loadVideo(videoId = videoId, showPanel = _state.value.subtitlePanelVisible)
    }

    /** Settings → Translation → Wait for Google; the next row Google translates uses it. */
    fun setGoogleWait(wait: GoogleWait) {
        preferences.edit().putString(GOOGLE_WAIT_PREFERENCE, wait.storageValue).apply()
        _state.update { it.copy(googleWait = wait) }
    }

    /**
     * Settings → Translation → Translate subtitles with: saves the engine and the AI settings together
     * and reloads the current video's translations once.
     */
    fun setSubtitleTranslator(translator: SubtitleTranslator) {
        val before = _state.value.onlineTranslationSettings().translator
        preferences
            .edit()
            .putString(TRANSLATION_ENGINE_PREFERENCE, translator.engine.storageValue)
            .putBoolean(AI_TRANSLATION_PREFERENCE, translator.usesAi)
            .putBoolean(AI_TRANSLATION_ONLY_PREFERENCE, translator == SubtitleTranslator.AI_ONLY)
            .apply()
        // Choosing an engine tries Google first again, even on mobile data.
        googleFailedOnMobile = false
        val changed = before != translator || _state.value.onDeviceFallback
        _state.update {
            it.copy(
                translationEngine = translator.engine,
                aiTranslation = translator.usesAi,
                aiTranslationOnly = translator == SubtitleTranslator.AI_ONLY,
            )
        }
        val videoId = _state.value.activeVideoId
        if (changed && videoId != null) loadVideo(videoId = videoId, showPanel = _state.value.subtitlePanelVisible)
    }

    /** Settings → Translation → AI model for translation. Reloads the current video's translations. */
    fun setAiTranslationModel(model: String) {
        preferences.edit().putString(AI_TRANSLATION_MODEL_PREFERENCE, model).apply()
        val changed = _state.value.aiTranslationModel != model
        _state.update { it.copy(aiTranslationModel = model) }
        val videoId = _state.value.activeVideoId
        if (changed && videoId != null && _state.value.aiTranslation && _state.value.translatesWithGoogle()) {
            loadVideo(videoId = videoId, showPanel = _state.value.subtitlePanelVisible)
        }
    }

    /** Settings → Translation → AI thinking for translation. Reloads the current video's translations. */
    fun setAiTranslationThinking(thinking: AiTranslationThinking) {
        preferences.edit().putString(AI_TRANSLATION_THINKING_PREFERENCE, thinking.key).apply()
        val changed = _state.value.aiTranslationThinking != thinking
        _state.update { it.copy(aiTranslationThinking = thinking) }
        val videoId = _state.value.activeVideoId
        if (changed && videoId != null && _state.value.aiTranslation && _state.value.translatesWithGoogle()) {
            loadVideo(videoId = videoId, showPanel = _state.value.subtitlePanelVisible)
        }
    }

    private fun onWifiNow(): Boolean = getApplication<Application>().onWifi()

    /** How long a row waits for Google on the current network. */
    private fun currentGoogleWaitMs(): Long = googleWaitMs(_state.value.googleWait, onWifiNow())

    /**
     * Google failed even after its retries: this video translates on the device now (the translation
     * flow follows [DualSubUiState.onDeviceFallback]) and the top-right icon explains why.
     */
    private fun fallBackToOnDevice(error: Exception) {
        rememberGoogleFailure()
        _state.update { it.copy(onDeviceFallback = true, onlineTranslationFailureDetail = error.message) }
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
        val skip = googleFailedOnMobile && _state.value.translationEngine == TranslationEngine.GOOGLE_WEB && !onWifiNow()
        checkGoogleSoon = skip
        return skip
    }

    /** Every load, of this video again or the next one, tries Google first, unless [startsWithoutGoogle]. */
    private fun resetGoogleFallbackForLoad() {
        val withoutGoogle = startsWithoutGoogle()
        _state.update {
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
        viewModelScope.launch { AiKeyPacer.Shared.wakeAll() }
        _state.update(::withGoogleAgain)
    }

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
        preferences.edit().putString(preferenceKey, normalized).apply()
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
        val editor = preferences.edit()
        RESETTABLE_SETTING_KEYS.forEach(editor::remove)
        editor.apply()
        _state.update { it.copy(autoPronounce = true) }
        latestPlaybackSecondMs = 0L
        liveCaptionTracker.reset()
        captionHighlightResolver.reset()
        liveCaptionProgress = null
        _state.update { current ->
            current.copy(
                sourcePreference = "auto",
                targetLanguage = "vi",
                recentTargetLanguages = emptyList(),
                thirdLineEnabled = false,
                thirdLanguage = null,
                fontScale = 1f,
                portraitPanelOffsetFraction = DEFAULT_PORTRAIT_PANEL_OFFSET_FRACTION,
                landscapeSplitEnabled = true,
                originalColorKey = DEFAULT_ORIGINAL_COLOR_KEY,
                translatedColorKey = DEFAULT_TRANSLATED_COLOR_KEY,
                highlightColorKey = DEFAULT_HIGHLIGHT_COLOR_KEY,
                wordHighlightEnabled = true,
                customColorsEnabled = true,
                originalVisibility = CaptionVisibility.ALWAYS,
                translatedVisibility = CaptionVisibility.ALWAYS,
                studyPlayMode = StudyPlayMode.NORMAL,
                captionFormat = CaptionFormat.SHORT_PHRASES,
                translationPosition = TranslationPosition.BELOW,
                transcriptFollow = TranscriptFollow.PAGE,
                lockOverlayToVideo = false,
                preloadModelsEnabled = false,
                naturalSubtitlesEnabled = true,
                hideSoundCues = false,
                aiSentenceBreaks = false,
                wordLearningEnabled = true,
                wordLearningTarget = DEFAULT_WORD_LEARNING_TARGET,
                wordLearningActiveOnly = true,
                tapToLearnEnabled = true,
                selectedLearningWord = null,
                translationEngine = DEFAULT_TRANSLATION_ENGINE,
                googleWait = GoogleWait.AUTO,
                aiTranslation = false,
                aiTranslationOnly = false,
                aiTranslationModel = "",
                aiTranslationThinking = AiTranslationThinking.OFF,
                onDeviceFallback = false,
                youTubeTranslationFallback = false,
                onlineTranslationFailureDetail = null,
            )
        }
        _state.value.activeVideoId?.let { loadVideo(it, showPanel = _state.value.subtitlePanelVisible) }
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
            it.copy(translationError = null, statusMessage = text(R.string.status_preparing_nearby_translations))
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

    /** The page's title, shown as the open tab's name in the menu. */
    fun onYouTubePageTitle(
        url: String,
        title: String?,
    ) {
        if (isLeftTabReport(url)) return
        val name = browserTabTitle(title)
        changeTabs { it.withActiveTitle(name) }
    }

    /** Menu → Tabs → + New tab: YouTube's home page in a new tab, signed in with [account]. */
    fun openNewTab(account: Int = MAIN_TAB_ACCOUNT): Boolean = openNewTabAt(YOUTUBE_HOME_URL, account)

    /** A new tab at [url] (New tab → Bilibili, or a Beta site's first opening), opened at once. */
    fun openNewTabAt(
        url: String,
        account: Int = MAIN_TAB_ACCOUNT,
    ): Boolean {
        if (!isVideoSiteUrl(url)) return false
        val opened = rememberActiveTabPosition().opened(url, account) ?: return false
        changeTabs { opened }
        showActiveTab()
        return true
    }

    /** Long-press a video → Open in new tab: the tab waits in the menu; the open page stays. */
    fun openInNewTab(url: String): Boolean {
        if (!isVideoSiteUrl(url)) return false
        val current = _state.value.browserTabs
        val opened = current.opened(url, current.active?.account ?: MAIN_TAB_ACCOUNT, activate = false) ?: return false
        changeTabs { opened }
        return true
    }

    fun switchTab(id: Long) {
        if (id == _state.value.browserTabs.activeId) return
        changeTabs { rememberActiveTabPosition().switchedTo(id) }
        showActiveTab()
    }

    fun closeTab(id: Long) {
        val wasActive = id == _state.value.browserTabs.activeId
        changeTabs { it.closed(id) }
        if (wasActive) showActiveTab()
    }

    /** Reorders open tabs in the menu without switching or reloading the active page. */
    fun moveTab(
        fromIndex: Int,
        toIndex: Int,
    ) {
        changeTabs { it.moved(fromIndex, toIndex) }
    }

    /** Just after a tab switch the page may still report the tab it is leaving. */
    private fun isLeftTabReport(url: String): Boolean = url == leftTabUrl && SystemClock.elapsedRealtime() < leftTabUrlUntil

    private fun changeTabs(change: (BrowserTabs) -> BrowserTabs) {
        tabStore.update(change)
        if (_state.value.browserTabs != tabStore.value) _state.update { it.copy(browserTabs = tabStore.value) }
    }

    /** The open tab's video starts where it was left when the tab is opened again. */
    private fun rememberActiveTabPosition(): BrowserTabs {
        val tabs = _state.value.browserTabs
        val active = tabs.active ?: return tabs
        val playback = WebVideoBridge.playback.value
        val videoId = YouTubeUrlParser.extractVideoId(active.url)
        if (playback == null || videoId == null || playback.videoId != videoId) return tabs
        if (!playback.ad) videoPositions.remember(videoId, playback.positionMs, System.currentTimeMillis())
        return tabs.withActiveUrl(watchUrlAt(active.url, playback.positionMs))
    }

    /**
     * A tab's video opens where the app last saw it, not at an old `t=` in the tab's address
     * (YouTube keeps a link's start time in the address, so it stays there after the video moved on).
     */
    private fun urlAtSavedPosition(url: String): String {
        val videoId = YouTubeUrlParser.extractVideoId(url) ?: return url
        val saved = videoPositions.positionOf(videoId) ?: return url
        return watchUrlAt(url, saved)
    }

    /** Loads the open tab in the YouTube page, or, with every tab closed, stops the video's subtitles. */
    private fun showActiveTab() {
        val tab = _state.value.browserTabs.active
        if (tab == null) {
            clearActiveVideo()
            return
        }
        leftTabUrl = _state.value.browserUrl.takeIf { it != tab.url }
        leftTabUrlUntil = SystemClock.elapsedRealtime() + LEFT_TAB_REPORT_MS
        preferences.edit().putString("last_browser_url", tab.url).apply()
        val url = urlAtSavedPosition(tab.url)
        _state.update { it.copy(browserUrl = url, browserNavigationRequestId = it.browserNavigationRequestId + 1) }
        val videoId = browseVideoSelection(tab.url)?.videoId
        if (videoId == null) clearActiveVideo() else openVideo(videoId)
    }

    /** A page opened from outside the menu (a shared link, the assistant) needs a tab when all were closed. */
    private fun ensureOpenTab(url: String) {
        if (_state.value.browserTabs.active == null) changeTabs { it.opened(url) ?: it }
    }

    /** Shows the panel again after an automatic hide (fullscreen, landscape), unless the person closed it. */
    fun showSubtitlePanel() = _state.update { it.withPanelShown() }

    fun hideSubtitlePanel() = _state.update { it.copy(subtitlePanelVisible = false) }

    /** The person closed the subtitles: they stay closed on later videos and across fullscreen. */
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
        _state.update {
            it.copy(
                activeVideoId = null,
                liveFallback = false,
                liveOriginal = null,
                liveTranslated = null,
                retryingTranscript = false,
                subtitlePanelVisible = !it.subtitlesClosedByUser,
                availableSourceLanguages = emptyList(),
                pickedTrack = null,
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
        loadingJob?.cancel()
        leaveOtherVideo(videoId)
        if (_state.value.activeVideoId != videoId) ScreenTextBridge.stop()
        // A settings change while the picture's text replaces the captions applies to its next line.
        if (ScreenTextBridge.replacesCaptions(videoId)) {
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
        _state.update {
            it.copy(
                liveFallback = preserveLive,
                liveOriginal = if (preserveLive) it.liveOriginal else null,
                liveTranslated = if (preserveLive) it.liveTranslated else null,
                retryingTranscript = preserveLive,
                fullTranscriptProblem = if (preserveLive) it.fullTranscriptProblem else null,
                noCaptions = preserveLive && it.noCaptions,
                captionsNeedSignIn = preserveLive && it.captionsNeedSignIn,
                activeVideoId = videoId,
                playbackPaused = if (playbackKnown) it.playbackPaused else true,
                subtitlePanelVisible = showPanel && !it.subtitlesClosedByUser,
                availableSourceLanguages = emptyList(),
                pickedTrack = if (it.activeVideoId == videoId) it.pickedTrack else null,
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
        resetGoogleFallbackForLoad()
        updatePlaybackRequest()
        loadingJob =
            viewModelScope.launch {
                var rawStore: SubtitleStore? = null
                try {
                    val natural = _state.value.naturalSubtitlesEnabled
                    val track = withContext(Dispatchers.IO) { persistCaptionTrack(fetchCaptionTrack(videoId), natural) { rawStore = it } }
                    if (!isCurrentLoad(_state.value, videoId, generation)) return@launch
                    liveTranslationGate.reset()
                    liveTranslationJob?.cancel()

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
                            sourcePreference =
                                resolvedSourcePreference(
                                    current.sourcePreference,
                                    track.languageCode,
                                ),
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
                    pendingAiSentenceBreaks?.takeIf { it.videoId == videoId }?.let(::startAiSentenceBreaks)
                    followStoredTranslation(checkNotNull(rawStore), videoId, generation, track.languageCode, track.isGenerated, natural)
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    showLiveFallback(videoId, generation, error)
                } finally {
                    withContext(NonCancellable + Dispatchers.IO) { rawStore?.close() }
                }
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
        if (ScreenTextBridge.replacesCaptions(videoId)) return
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
        _state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) return@update current
            current.copy(
                stage = LoadStage.READY,
                liveFallback = true,
                retryingTranscript = false,
                fullTranscriptProblem = fullTranscriptProblem(videoId, error),
                noCaptions = meansNoCaptionsAtAll(error, pageTranscripts.problem(videoId)),
                statusMessage = if (current.liveOriginal != null) current.statusMessage else text(R.string.status_waiting_for_captions),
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

    /** Tracks the AI was asked about in this app run, so a reload after its answer never asks again. */
    private val aiSentenceBreakTried: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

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
        val videoId = _state.value.activeVideoId
        if (!_state.value.aiSentenceBreaks || videoId == null || !needsAiSentenceBreaks(track.languageCode, track.isGenerated, cues)) {
            return cues
        }
        val key = aiSentenceBreakCache.keyFor(track.languageCode, cues)
        val rows = aiSentenceBreakCache.read(key, cues.size) ?: List(cues.size) { null }
        if (rows.any { it == null } && key !in aiSentenceBreakTried) {
            pendingAiSentenceBreaks = PendingAiSentenceBreaks(videoId, key, track.languageCode, cues, rows)
        }
        return applyAiSentenceBreaks(cues, rows)
    }

    /**
     * Asks the AI translation's service to punctuate the track's unfinished parts, one request per
     * [AI_SENTENCE_BREAK_CHUNK_WORDS] words through [AiKeyPacer] as background requests, saving each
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
                    } ?: return@launch
                val rows = pending.rows.toMutableList()
                val language = TranslationLanguages.englishTargetName(pending.languageCode)
                val answered =
                    punctuateTrack(pending.cues, rows, language, ask = { system, user ->
                        try {
                            withTimeoutOrNull(AI_SENTENCE_BREAK_TIMEOUT_MS) { model.ask(system, user) }
                        } catch (_: IOException) {
                            null
                        }
                    }) { done ->
                        withContext(Dispatchers.IO) { aiSentenceBreakCache.write(pending.key, rows) }
                        if (done == AI_SENTENCE_BREAK_FIRST_RELOAD) reloadForAiSentenceBreaks(pending.videoId)
                    }
                if (answered > 0 && answered != AI_SENTENCE_BREAK_FIRST_RELOAD) reloadForAiSentenceBreaks(pending.videoId)
            }.also { job ->
                // Stopped for another video: coming back carries on where the saved parts end.
                job.invokeOnCompletion { cause -> if (cause is CancellationException) aiSentenceBreakTried -= pending.key }
            }
    }

    /** Loads the open video's captions again with the AI's punctuation; another video or no video leaves it be. */
    private fun reloadForAiSentenceBreaks(videoId: String) {
        val current = _state.value
        if (current.activeVideoId != videoId || current.liveFallback) return
        loadVideo(videoId = videoId, showPanel = current.subtitlePanelVisible)
    }

    private suspend fun persistCaptionTrack(
        track: CaptionTrackResult,
        natural: Boolean,
        onStored: (SubtitleStore) -> Unit,
    ): CaptionTrackResult {
        currentCoroutineContext().ensureActive()
        // A track of nothing but sound descriptions keeps them rather than failing as empty.
        val cues = if (_state.value.hideSoundCues) SoundCues.filter(track.cues).ifEmpty { track.cues } else track.cues
        val merged = SubtitleMerger.merge(withAiSentenceBreaks(track, cues), enhancedNaturalFlow = natural)
        if (merged.isEmpty()) throw CaptionUnavailableException("This caption track contains no readable text.")
        onStored(SubtitleStore.create(subtitleDirectory, merged))
        // Do not retain every raw cue across the long-lived translation coroutine.
        return track.copy(cues = emptyList())
    }

    /**
     * Translates the stored track again whenever the format, target language or on-device fallback changes.
     * Every load tries Google again ([loadVideo] clears the fallback), except on mobile data right after
     * Google failed there.
     */
    private suspend fun followStoredTranslation(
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
        _state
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
        var displayStore: SubtitleStore? = null
        liveCaptionTracker.reset()
        captionHighlightResolver.reset()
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
                displayStore =
                    prepareCaptionDisplayStore(
                        source = rawStore,
                        directory = subtitleDirectory,
                        format = format,
                        natural = natural,
                    )
            }
            val store = checkNotNull(displayStore)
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
            _state.update { current ->
                if (!isCurrentLoad(current, videoId, generation)) {
                    current
                } else {
                    current.copy(
                        stage = LoadStage.ERROR,
                        isDownloadingTranslationModel = false,
                        statusMessage = null,
                        errorMessage = error.message ?: text(R.string.status_subtitles_load_failed),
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
            if (_state.value.translatesWithGoogle()) {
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
        _state.update {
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
                    statusMessage = text(R.string.status_preparing_subtitles),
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
            if (_state.value.aiTranslation) {
                withContext(
                    Dispatchers.IO,
                ) {
                    getApplication<Application>().aiTranslationModel(
                        _state.value.aiTranslationModel,
                        _state.value.aiTranslationThinking,
                        aiTransport,
                    )
                }
            } else {
                null
            }
        if (ai != null) {
            launch {
                aiTranslator.problem.collect { problem ->
                    _state.update { if (isCurrentLoad(it, videoId, generation)) it.copy(aiTranslationProblem = problem) else it }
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
                TranslationUpgrades(aiTranslator.updates) { text -> aiTranslator.shownTranslation(model, source, target, text) }
            }
        val aiWindow = ai?.let { model -> AiWindowTranslation(this, aiTranslator, model, languages) { aiFillTexts(store) } }
        val aiOnly = aiWindow != null && _state.value.aiTranslationOnly

        // Google is down or slow: the AI's running request may still bring [text], so the video stays on it.
        suspend fun aiInstead(
            error: IOException,
            text: String,
        ): String = aiWindow?.await(text) ?: throw error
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
        }, upgrades) { text ->
            // AI only waits for the AI; a line Google leaves blank on every address is translated on the device.
            aiWindow?.cached(text)
                ?: (if (aiOnly) aiWindow?.await(text) else null)
                ?: try {
                    awaitWithin(googleRequests, waitMs) { googleTranslator.translate(source, target, text) }
                } catch (error: IOException) {
                    if (aiOnly) throw error
                    aiInstead(error, text)
                }
                ?: translateOnDevice(videoId, generation, source, target, text)
        }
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
        val fallback = _state.value.onDeviceFallback
        val soon = checkGoogleSoon.also { checkGoogleSoon = false }
        if (fallback) launch { recheckGoogle(sourceLanguage, targetLanguage, soon) }
        val fromYouTube = if (fallback) async { youTubeTranslations(store, videoId, generation, source, targetLanguage) } else null
        val youTubeInTime = fromYouTube?.let { answer -> async { withTimeoutOrNull(YOUTUBE_TRANSLATION_WAIT_MS) { answer.await() } } }
        if (!translator.supports(sourceLanguage, targetLanguage)) {
            // No on-device model (Azerbaijani, Kazakh...): after a Google failure rows take YouTube's own
            // translation, else ask Google again; "On this device only" cannot translate them at all.
            if (fromYouTube == null || youTubeInTime == null) throw onlineOnlyError(sourceLanguage, targetLanguage)
            follow { text ->
                googleTranslator.cachedTranslation(sourceLanguage, targetLanguage, text)
                    ?: (if (fromYouTube.isCompleted) fromYouTube.await() else youTubeInTime.await())?.get(text)
                    ?: googleTranslator.translate(sourceLanguage, targetLanguage, text).orEmpty()
            }
            return@coroutineScope
        }
        translator.withSession(sourceLanguage, targetLanguage, onDownloadingChange = { downloading, languages ->
            showTranslationModelDownload(videoId, generation, downloading, languages)
        }) { translate ->
            if (fromYouTube == null || youTubeInTime == null) {
                follow(translate)
            } else {
                follow { text ->
                    googleTranslator.cachedTranslation(sourceLanguage, targetLanguage, text)
                        ?: (if (fromYouTube.isCompleted) fromYouTube.await() else youTubeInTime.await())?.get(text)
                        ?: translate(text)
                }
            }
        }
    }

    /** On Wi-Fi, while Google works, the on-device model downloads, so a later switch on mobile data needs no download. */
    private fun warmModelOnWifi(
        source: String,
        target: String,
    ) {
        if (!_state.value.preloadModelsEnabled || warmedPair == source to target || !onWifiNow()) return
        warmedPair = source to target
        warmTranslationModel(sourceLanguage = source, targetLanguage = target)
    }

    /** One text Google left blank, translated on the device without moving the video off Google. */
    private suspend fun translateOnDevice(
        videoId: String,
        generation: Long,
        source: String,
        target: String,
        text: String,
    ): String {
        // Without an on-device model the line Google left blank stays blank.
        if (!translator.supports(source, target)) return ""
        val onDownloadingChange = { downloading: Boolean, languages: List<String> ->
            showTranslationModelDownload(videoId, generation, downloading, languages)
        }
        return translator.withSession(source, target, onDownloadingChange) { translate -> translate(text) }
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
            } catch (error: IOException) {
                emptyList()
            }
        val shownCues = if (cues != null && _state.value.hideSoundCues) SoundCues.filter(cues) else cues
        val translations = if (shownCues == null) emptyMap() else youTubeRowTranslations(rows, shownCues, targetLanguage)
        _state.update { current ->
            if (!isCurrentLoad(
                    current,
                    videoId,
                    generation,
                )
            ) {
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
                !downloading -> text(R.string.status_preparing_nearby_translations)
                languages.isEmpty() -> text(R.string.status_downloading_translation_model)
                else -> text(R.string.status_downloading_translation_language, languages.joinToString(", ", transform = ::languageName))
            }
        _state.update { current ->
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
            val current = _state.value
            if (current.playbackPaused) continue
            val probe = current.segments.getOrNull(current.currentIndex)?.originalText ?: continue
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
        val reason = translationFailureMessage(error, text(R.string.status_translation_unavailable_retry))
        val status = text(R.string.status_original_captions_only)
        if (_state.value.translatesWithGoogle()) rememberGoogleFailure()
        _state.update { current ->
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
            viewModelScope.launch {
                googleTranslator.problems.collect { soFar ->
                    if (soFar != null) showGoogleSlowDetail(videoId, generation, googleSlowDetail(slow.waitMs, soFar))
                }
            }
        slow.pending.invokeOnCompletion { cause ->
            progress.cancel()
            if (cause is CancellationException) return@invokeOnCompletion
            if (cause == null) googleFailedOnMobile = false
            _state.update { current ->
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
        _state.update { current ->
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
        // The window slides forward every few rows during playback. Keep the highlight on the same
        // row instead of recomputing it from timestamps, which can point at the previous sentence.
        val shift = windowShift(_state.value.segments, rows)
        if (shift == null) {
            liveCaptionTracker.reset()
            captionHighlightResolver.reset()
        } else if (shift > 0) {
            liveCaptionTracker.shift(shift)
            captionHighlightResolver.shift(shift)
        }
        _state.update { current ->
            if (!isCurrentLoad(current, videoId, generation)) return@update current
            val index = activeSubtitleIndex(rows, latestPlaybackSecondMs)
            val keptIndex =
                when {
                    shift == null -> null
                    current.currentIndex < 0 -> -1
                    else -> (current.currentIndex - shift).takeIf { it in rows.indices }
                }
            current.copy(
                segments = rows,
                currentIndex = keptIndex ?: index,
                activeWordIndex =
                    when {
                        keptIndex != null -> current.activeWordIndex
                        current.wordHighlightEnabled -> activeWordIndex(rows, index, latestPlaybackSecondMs)
                        else -> -1
                    },
                stage = if (preparing) LoadStage.TRANSLATING else LoadStage.READY,
                // Nothing to say once the lines are ready (owner, 2026-11-27): no "Subtitles ready" note.
                statusMessage =
                    when {
                        current.translationError != null -> text(R.string.status_original_captions_only)
                        preparing -> text(R.string.status_preparing_nearby_translations)
                        else -> null
                    },
            )
        }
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
        // Only the step names and the error's kind: never the video, its title or its captions.
        ProblemLog.record(ProblemArea.CAPTIONS, "page ${pageProblem?.name ?: "none"}; download ${downloadError.javaClass.simpleName}")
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
