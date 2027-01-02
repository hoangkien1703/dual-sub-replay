package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import androidx.compose.material3.MaterialTheme
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.AI_SUBTITLE_TRACK_ID
import com.kienhoang.dualsubreplay.data.MY_TRANSCRIPT_TRACK_ID
import com.kienhoang.dualsubreplay.data.SONG_LYRICS_TRACK_ID
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.DictationCheck
import com.kienhoang.dualsubreplay.data.soundReplayClip
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.translation.onDeviceTranslationUsesMlKit
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import com.kienhoang.dualsubreplay.ui.theme.brandColors
import com.kienhoang.dualsubreplay.ui.theme.brandTint
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
@Suppress("LongMethod")
fun DualSubApp(
    viewModel: AppViewModel,
    playerMode: PlayerExperienceMode = PlayerExperienceMode.TRANSCRIPT_PANEL,
    effectivePlayerMode: PlayerExperienceMode = playerMode,
    onPlayerModeChange: (PlayerExperienceMode) -> Unit = {},
    externalSettingsRequestId: Long = 0L,
    /** The no-captions button on the box over the video: opens Settings → AI assistant to add a Gemini key. */
    externalAiSettingsRequestId: Long = 0L,
    fullscreenLearningOverlay: (@Composable BoxScope.() -> Unit)? = null,
    onNavigationVisibilityChange: (Boolean) -> Unit = {},
    onExploreVisibilityChange: (Boolean) -> Unit = {},
    onExploreCurrentLineChange: (AiScreenLine?) -> Unit = {},
    exploreAiOverlay: (@Composable () -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.setAppVisible(true)
        onStopOrDispose { viewModel.setAppVisible(false) }
    }
    val savedWords by viewModel.vocabulary.words.collectAsStateWithLifecycle()
    val webController = rememberYouTubeWebController()
    val pronouncer = rememberWordPronouncer()
    BindPhraseActions(
        state,
        webController,
        pronouncer,
        viewModel::translateSubtitleText,
        meaningInSentence = { tap -> viewModel.meaningInContext(tap) },
        ankiCard = viewModel::ankiCard,
        translateFrom = viewModel::translateLineText,
        otherMeanings = viewModel::otherMeanings,
        translateAgain = viewModel::translateLineAgain,
        saveToPractice = rememberTapBarSave(viewModel),
    )
    BindLineSoundReplay(webController, state.activeVideoId.takeUnless { state.liveFallback })
    val betaSiteOffer by viewModel.betaSiteOffer.collectAsStateWithLifecycle()
    betaSiteOffer?.let { offer ->
        BetaSiteOfferDialog(offer, onTurnOn = viewModel::acceptBetaSiteOffer, onDismiss = viewModel::dismissBetaSiteOffer)
    }
    val studyRunner = rememberStudyPlaybackRunner(webController, state)
    DisposableEffect(studyRunner, viewModel) {
        studyRunner.liveState = { viewModel.currentStateSnapshot() }
        studyRunner.onReplayBoundary = viewModel::onReplayBoundary
        studyRunner.onSteeringChanged = viewModel::setStudySteering
        studyRunner.onReplayShowsLines = viewModel::setStudyReplayShowsLines
        onDispose {
            studyRunner.liveState = null
            studyRunner.onReplayBoundary = null
            studyRunner.onSteeringChanged = null
            studyRunner.onReplayShowsLines = null
            StudyOffScreen.steering = false
        }
    }
    var showVocabulary by remember { mutableStateOf(false) }
    var showExplore by remember { mutableStateOf(false) }
    var showProgress by remember { mutableStateOf(false) }
    // The no-captions card's "Add a free Gemini key" opens Settings → AI assistant.
    var aiSettingsRequestId by remember { mutableLongStateOf(0L) }
    // The word card's More → Word card settings opens Settings → Word learning.
    var wordSettingsRequestId by remember { mutableLongStateOf(0L) }
    // The gear on the Explore page opens Settings → Explore → Floating window (PiP).
    var exploreSettingsRequestId by remember { mutableLongStateOf(0L) }
    var exploreSection by remember { mutableStateOf<MoreSettingsSection?>(null) }
    val aiAssistantHost = LocalAiAssistant.current
    // Settings → Beta → Text on the video (off by default): off, no card offers to read the picture.
    val screenTextOn by ScreenTextSetting.enabled.collectAsStateWithLifecycle()
    val aiSubtitleActions =
        remember(viewModel, aiAssistantHost, screenTextOn) {
            val keyReady = { aiAssistantHost?.controller?.state?.value?.let(::geminiReady) == true }
            AiSubtitleActions(
                make = viewModel::makeAiSubtitles,
                openAiSettings = { aiSettingsRequestId++ },
                // Without a Gemini key and nothing free to try, it opens Settings → AI assistant.
                useTranscript = { if (!viewModel.useAiTranscript(keyReady())) aiSettingsRequestId++ },
                findLyrics = { viewModel.useAiTranscript(keyReady(), TranscriptAsk.FREE_LYRICS) },
                writeWithAi = { if (!viewModel.useAiTranscript(keyReady(), TranscriptAsk.AI_NOW)) aiSettingsRequestId++ },
                closeSuggestion = viewModel::closeAiTranscriptSuggestion,
                videoOpen = { viewModel.state.value.activeVideoId != null },
                readScreenText = if (screenTextOn) viewModel::readScreenText else null,
                screenTextChoice = viewModel::canChooseScreenText,
                listenToStream = if (LIVE_AUDIO_CAPTIONS_BUILT) ({ viewModel.listenWithAi() }) else null,
                liveAudioChoice = viewModel::canChooseLiveAudio,
                stopListening = viewModel::stopLiveAudioCaptions,
                myTranscriptSaved = viewModel::myTranscriptSaved,
            )
        }
    val myTranscripts =
        remember(viewModel) {
            MyTranscriptAccess(
                load = viewModel::savedMyTranscript,
                save = viewModel::saveMyTranscript,
                remove = viewModel::removeMyTranscript,
                setShift = viewModel::setMyTranscriptShift,
            )
        }
    val wholeTranscript =
        remember(viewModel) {
            WholeTranscriptAccess(viewModel.wholeTranscript, viewModel.transcriptExport) { viewModel.videoTitle(viewModel.state.value.activeVideoId) }
        }

    // Explore's Mods (beta) in the GitHub build: keeps the mod look and chips in step from app start.
    ExploreModsRuntime()
    DualSubTheme {
        val setupStep = setupStep(state.onboardingCompleted, state.guideCompleted, state.dailyGoalPromptCompleted)
        var welcomeScene by rememberSaveable { mutableStateOf<Int?>(null) }
        if (CloudWelcome(setupStep == SetupStep.LANGUAGES) { welcomeScene = it }) return@DualSubTheme
        if (setupStep != null) {
            SetupFlow(
                step = setupStep,
                scene = welcomeScene?.let { SetupScene(it, state.sourcePreference, state.targetLanguage) },
                learning = state.sourcePreference,
                native = state.targetLanguage,
                onLanguages = viewModel::completeOnboarding,
                onSkipLanguages = viewModel::skipOnboarding,
                guideCompleted = state.guideCompleted,
                initialNativeLanguage = remember(viewModel) { viewModel.defaultNativeLanguage() },
                onGuideDone = viewModel::finishGuide,
            )
            // The YouTube page opens as soon as setup ends: get it ready meanwhile (YouTubeWarmUp.kt).
            WarmUpYouTubeDuringSetup()
        } else {
            CompositionLocalProvider(
                LocalPlaybackCursor provides viewModel.playbackCursor,
                LocalLineLoop provides studyRunner.lineLoop,
                LocalDictation provides studyRunner.dictation,
                LocalShadowing provides studyRunner.shadowing,
                LocalLinePractice provides studyRunner.linePractice,
                LocalAiSubtitleActions provides aiSubtitleActions,
                LocalWholeTranscript provides wholeTranscript,
                LocalMyTranscripts provides myTranscripts,
            ) {
                DualSubExperience(
                    state = state,
                    webController = webController,
                    onVocabulary = { viewModel.selectLearningWord(null); webController.pause(); showVocabulary = true },
                    onExplore = {
                        viewModel.selectLearningWord(null)
                        webController.pause()
                        showExplore = true
                    },
                    onProgress = {
                        viewModel.selectLearningWord(null)
                        webController.pause()
                        showProgress = true
                    },
                    onAutoPronounceChange = viewModel::setAutoPronounce,
                    playerMode = playerMode,
                    effectivePlayerMode = effectivePlayerMode,
                    onPlayerModeChange = onPlayerModeChange,
                    externalSettingsRequestId = externalSettingsRequestId,
                    aiSettingsRequestId = aiSettingsRequestId + externalAiSettingsRequestId,
                    wordSettingsRequestId = wordSettingsRequestId,
                    exploreSettingsRequestId = exploreSettingsRequestId,
                    exploreSection = exploreSection,
                    fullscreenLearningOverlay = fullscreenLearningOverlay,
                    onNavigationVisibilityChange = onNavigationVisibilityChange,
                    onPageChanged = viewModel::onYouTubePageChanged,
                    onPlaybackSecond = studyRunner.afterSecond(viewModel::onWebAdPlaying, viewModel::onWebPlaybackSecond),
                    onPlaybackPaused = studyRunner.afterPaused(viewModel::onWebPlaybackPaused),
                    onShowSubtitles = { viewModel.reopenSubtitles() },
                    onHideSubtitles = viewModel::closeSubtitles,
                    onRetry = viewModel::retryCaptions,
                    onSourceChange = { choice ->
                        when (choice) {
                            SCREEN_TEXT_CHOICE -> viewModel.readScreenTextOverCaptions()
                            LIVE_AI_CHOICE -> viewModel.listenWithAi()
                            AI_TRANSCRIPT_CHOICE -> {
                                viewModel.leaveScreenText()
                                viewModel.leaveLiveAudio()
                                aiSubtitleActions.writeWithAi()
                            }
                            SONG_LYRICS_CHOICE -> {
                                viewModel.leaveScreenText()
                                viewModel.leaveLiveAudio()
                                aiSubtitleActions.findLyrics()
                            }
                            MY_TRANSCRIPT_CHOICE -> {
                                viewModel.leaveScreenText()
                                viewModel.leaveLiveAudio()
                                viewModel.useMyTranscript()
                            }
                            else -> viewModel.setSourcePreference(choice)
                        }
                    },
                    onTargetChange = viewModel::setTargetLanguage,
                    onThirdLineChange = viewModel::setThirdLine,
                    onCaptionVisibilityChange = viewModel::setCaptionVisibility,
                    onFontScaleChange = viewModel::setFontScale,
                    onPortraitPanelOffsetFractionChange = viewModel::setPortraitPanelOffsetFraction,
                    onResetPortraitPanelPosition = viewModel::resetPortraitPanelPosition,
                    onLandscapeSplitChange = viewModel::setLandscapeSplitEnabled,
                    onOriginalColorChange = viewModel::setOriginalSubtitleColor,
                    onTranslatedColorChange = viewModel::setTranslatedSubtitleColor,
                    onHighlightColorChange = viewModel::setHighlightColor,
                    onWordHighlightChange = viewModel::setWordHighlightEnabled,
                    onCustomColorsChange = viewModel::setCustomColorsEnabled,
                    onCaptionFormatChange = viewModel::setCaptionFormat,
                    onTranslationPositionChange = viewModel::setTranslationPosition,
                    onTranscriptFollowChange = viewModel::setTranscriptFollow,
                    lockOverlayToVideo = state.lockOverlayToVideo,
                    onLockOverlayToVideoChange = viewModel::setLockOverlayToVideo,
                    preloadModelsEnabled = state.preloadModelsEnabled,
                    onPreloadModelsChange = viewModel::setPreloadModelsEnabled,
                    naturalSubtitlesEnabled = state.naturalSubtitlesEnabled,
                    onNaturalSubtitlesChange = viewModel::setNaturalSubtitlesEnabled,
                    onHideSoundCuesChange = viewModel::setHideSoundCues,
                    onAiSentenceBreaksChange = viewModel::setAiSentenceBreaks,
                    wordLearningEnabled = state.wordLearningEnabled,
                    onWordLearningChange = viewModel::setWordLearningEnabled,
                    wordLearningTarget = state.wordLearningTarget,
                    onWordLearningTargetChange = viewModel::setWordLearningTarget,
                    wordLearningActiveOnly = state.wordLearningActiveOnly,
                    onWordLearningActiveOnlyChange = viewModel::setWordLearningActiveOnly,
                    tapToLearnEnabled = state.tapToLearnEnabled,
                    onTapToLearnChange = viewModel::setTapToLearnEnabled,
                    onWordClick = viewModel::selectLearningWord,
                    onResetSettings = viewModel::resetAllSettings,
                    tabActions = remember(viewModel) { browserTabActions(viewModel) },
                    onOpenVideo = { videoId -> viewModel.acceptSharedText("https://m.youtube.com/watch?v=$videoId") },
                    onOpenYouTubeUrl = viewModel::openYouTubePage,
                    exploreActions = viewModel.exploreActions,
                    onWebBrowserPageChanged = viewModel::onYouTubePageChanged,
                )
            }
        }
        // A setup link from the landing site or a chat asks before it changes anything.
        if (state.onboardingCompleted) PendingSetupDialog()
        LaunchedEffect(showExplore) { onExploreVisibilityChange(showExplore) }
        DisposableEffect(Unit) { onDispose { onExploreVisibilityChange(false) } }
        if (showExplore) {
            ExplorePage(
                state = state,
                actions = viewModel.exploreActions,
                pronouncer = pronouncer,
                aiOverlay = exploreAiOverlay,
                onCurrentLine = onExploreCurrentLineChange,
                onOpenWebBrowser = { viewModel.openNewTabAt(WEB_BROWSER_HOME_URL) },
                onTab = { viewModel.switchTab(it) },
                onOpenLink = { viewModel.openExploreLink(it) },
                onOpenVideo = { viewModel.acceptSharedText(VideoKeys.watchUrl(it)) },
                onOpenSettings = {
                    exploreSection = MoreSettingsSection.EXPLORE_PIP
                    exploreSettingsRequestId++
                },
                onPlayerSettings = { layout ->
                    exploreSection = if (layout) MoreSettingsSection.LAYOUT else null
                    exploreSettingsRequestId++
                },
                onDismiss = { showExplore = false },
            )
        }
        state.selectedLearningWord?.let { selection ->
            SelectedWordDialog(selection, state, savedWords, viewModel, webController, pronouncer) {
                viewModel.selectLearningWord(null)
                wordSettingsRequestId++
            }
        }
        if (showVocabulary) SavedWordsScreen(
            repository = viewModel.vocabulary,
            onOnline = { word ->
                pronouncer.stop()
                if (state.activeVideoId != word.videoId) {
                    word.videoId?.let { viewModel.acceptSharedText(VideoKeys.watchUrl(it)) }
                }
                webController.replayClip(word)
            },
            onPause = { webController.pause() },
            onDismiss = { showVocabulary = false },
        )
        if (showProgress) ProgressScreen(
            repository = viewModel.immersion,
            savedWords = savedWords,
            goalMinutes = state.dailyGoalMinutes,
            onGoalChange = viewModel::setDailyGoal,
            onDismiss = { showProgress = false },
        )
    }
}

@Composable
private fun SelectedWordDialog(
    selection: com.kienhoang.dualsubreplay.data.LearningWordSelection,
    state: DualSubUiState,
    savedWords: List<com.kienhoang.dualsubreplay.data.SavedWord>,
    viewModel: AppViewModel,
    webController: YouTubeWebController,
    pronouncer: WordPronouncer,
    onOpenSettings: () -> Unit,
) {
    val history = remember(selection) { androidx.compose.runtime.mutableStateListOf<String>() }
    val lookup: (String) -> Unit = { word ->
        if (history.size == 32) history.removeAt(0)
        history.add(word)
    }
    LearningCard(selection, state, savedWords, viewModel, webController, pronouncer, onOpenSettings, lookup) {
        viewModel.selectLearningWord(null)
    }
    history.lastOrNull()?.let { word ->
        val related = remember(word, selection) { dictionarySelection(word, selection.meaningLanguage) }
        LearningCard(related, state, savedWords, viewModel, webController, pronouncer, onOpenSettings, lookup) {
            history.removeAt(history.lastIndex)
        }
    }
}

@Composable
private fun LearningCard(
    selection: com.kienhoang.dualsubreplay.data.LearningWordSelection,
    state: DualSubUiState,
    savedWords: List<com.kienhoang.dualsubreplay.data.SavedWord>,
    viewModel: AppViewModel,
    webController: YouTubeWebController,
    pronouncer: WordPronouncer,
    onOpenSettings: () -> Unit,
    lookup: (String) -> Unit,
    dismiss: () -> Unit,
) {
    androidx.compose.runtime.key(selection) {
        androidx.compose.runtime.DisposableEffect(selection) {
            onDispose { pronouncer.stop() }
        }
        // The word's voice and its line's other words are fetched while the card is read (lion737, #81).
        androidx.compose.runtime.LaunchedEffect(selection) {
            val words = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { lineSpokenWords(selection) }
            pronouncer.prepare(words, selection.wordLanguage)
        }
        val context = LocalContext.current
        val existingWord = savedWords.firstOrNull { it.id == com.kienhoang.dualsubreplay.data.savedWordFrom(selection, "", false).id }
        val namedDecks = remember(savedWords) { com.kienhoang.dualsubreplay.data.namedDecks(savedWords) }
        var deck by remember(selection) {
            mutableStateOf(
                if (existingWord != null) existingWord.deck else rememberedDeck(context, selection.wordLanguage)?.takeIf { it in namedDecks },
            )
        }
        CompositionLocalProvider(
            LocalOnDeviceMeaning provides (
                !state.translatesWithGoogle() &&
                    onDeviceTranslationUsesMlKit(selection.wordLanguage, selection.meaningLanguage)
            ),
        ) {
            WordLearningDialog(
                selection = selection,
                existingWord = existingWord,
                deck = deck,
                namedDecks = namedDecks,
                onDeckChange = { deck = it },
                autoPronounce = state.autoPronounce,
                onTranslateWord = { viewModel.translateSelection(selection) },
                onMeaningInContext = { viewModel.meaningInContext(selection) },
                onSave = { meaning, online ->
                    viewModel.saveWord(selection, meaning, online, deck)
                    rememberDeck(context, selection.wordLanguage, deck)
                },
                onSpeak = {
                    webController.pause()
                    pronouncer.speak(spokenText(selection.token.text, selection.token.startIndex, selection.parts), selection.wordLanguage)
                },
                speechMessage = pronouncer.message,
                onSpeechSettings = if (pronouncer.showSpeechSettings) pronouncer::openSpeechSettings else null,
                onDismiss = dismiss,
                onLookup = lookup,
                savedWords = savedWords,
                onOpenSettings = onOpenSettings,
                onSpeakPart = { part ->
                    webController.pause()
                    pronouncer.speak(spokenWord(part.text, part.reading), selection.wordLanguage)
                },
            )
        }
    }
}

internal fun DualSubUiState.playerPanel(
    pinned: Boolean,
    nativeDialogVisible: Boolean,
    tvLayout: Boolean,
    orientation: Int,
    mode: PlayerExperienceMode,
): PlayerPanel {
    if (pinned || nativeDialogVisible || activeVideoId == null) return PlayerPanel.NONE
    if (tracksVisible() && subtitlePanelVisible) {
        val split =
            shouldUseLandscapeSplit(
                splitEnabled = landscapeSplitWanted(landscapeSplitEnabled, tvLayout),
                subtitlePanelVisible = subtitlePanelVisible,
                hasActiveVideo = true,
                orientation = orientation,
            )
        return if (split) PlayerPanel.SIDE else PlayerPanel.OVER_VIDEO
    }
    return if (mode == PlayerExperienceMode.TRANSCRIPT_PANEL) PlayerPanel.BUBBLE else PlayerPanel.NONE
}

@Composable
private fun playerInsets(
    pinned: Boolean,
    orientation: Int,
): WindowInsets {
    if (pinned || orientation == Configuration.ORIENTATION_LANDSCAPE) return WindowInsets(0, 0, 0, 0)
    return WindowInsets.safeDrawing
}

@Composable
@Suppress("LongMethod")
private fun DualSubExperience(
    state: DualSubUiState,
    webController: YouTubeWebController,
    onVocabulary: () -> Unit,
    onExplore: () -> Unit,
    onProgress: () -> Unit,
    onAutoPronounceChange: (Boolean) -> Unit,
    playerMode: PlayerExperienceMode,
    effectivePlayerMode: PlayerExperienceMode = playerMode,
    onPlayerModeChange: (PlayerExperienceMode) -> Unit,
    externalSettingsRequestId: Long,
    aiSettingsRequestId: Long = 0L,
    wordSettingsRequestId: Long = 0L,
    exploreSettingsRequestId: Long = 0L,
    exploreSection: MoreSettingsSection? = MoreSettingsSection.EXPLORE_PIP,
    fullscreenLearningOverlay: (@Composable BoxScope.() -> Unit)?,
    onNavigationVisibilityChange: (Boolean) -> Unit,
    onPageChanged: (String) -> Unit,
    onPlaybackSecond: (String, Float, LiveCaptionSample?, String) -> Unit,
    onPlaybackPaused: (String, Boolean) -> Unit,
    onShowSubtitles: () -> Unit,
    onHideSubtitles: () -> Unit,
    onRetry: () -> Unit,
    onSourceChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    onThirdLineChange: (ThirdLineChoice) -> Unit = {},
    onCaptionVisibilityChange: (original: Boolean, visibility: CaptionVisibility) -> Unit = { _, _ -> },
    onFontScaleChange: (Float) -> Unit,
    onPortraitPanelOffsetFractionChange: (Float) -> Unit,
    onResetPortraitPanelPosition: () -> Unit,
    onLandscapeSplitChange: (Boolean) -> Unit,
    onOriginalColorChange: (String) -> Unit,
    onTranslatedColorChange: (String) -> Unit,
    onHighlightColorChange: (String) -> Unit,
    onWordHighlightChange: (Boolean) -> Unit,
    onCustomColorsChange: (Boolean) -> Unit,
    onCaptionFormatChange: (CaptionFormat) -> Unit,
    onTranslationPositionChange: (TranslationPosition) -> Unit = {},
    onTranscriptFollowChange: (TranscriptFollow) -> Unit = {},
    lockOverlayToVideo: Boolean = false,
    onLockOverlayToVideoChange: (Boolean) -> Unit = {},
    preloadModelsEnabled: Boolean = false,
    onPreloadModelsChange: (Boolean) -> Unit = {},
    naturalSubtitlesEnabled: Boolean = true,
    onNaturalSubtitlesChange: (Boolean) -> Unit = {},
    onHideSoundCuesChange: (Boolean) -> Unit = {},
    onAiSentenceBreaksChange: (Boolean) -> Unit = {},
    wordLearningEnabled: Boolean = true,
    onWordLearningChange: (Boolean) -> Unit = {},
    wordLearningTarget: String = DEFAULT_WORD_LEARNING_TARGET,
    onWordLearningTargetChange: (String) -> Unit = {},
    wordLearningActiveOnly: Boolean = true,
    onWordLearningActiveOnlyChange: (Boolean) -> Unit = {},
    tapToLearnEnabled: Boolean = true,
    onTapToLearnChange: (Boolean) -> Unit = {},
    onWordClick: (WordTap) -> Unit = {},
    onResetSettings: () -> Unit,
    tabActions: BrowserTabActions = BrowserTabActions(),
    onOpenVideo: (videoId: String) -> Unit = {},
    onOpenYouTubeUrl: (url: String) -> Unit = {},
    exploreActions: ExploreActions? = null,
    onWebBrowserPageChanged: (String) -> Unit = {},
) {
    // Slow replay on a second tap (Settings → Study tools): a tapped line again while it replays plays slower once.
    val slowReplayTaps = remember { SlowReplayTaps() }
    val studySettings by rememberStudySettings()
    val replayTappedLine: (SubtitleSegment) -> Unit = { segment ->
        replayLine(
            segment,
            webController,
            slowReplayTaps,
            studySettings.slowReplay,
            studySettings.slowReplaySpeed,
            SystemClock.elapsedRealtime(),
        )
    }
    // The assistant panel beside the app may pause, replay and change the speed of the page video.
    BindAiPlayerControls(webController)
    var showSettings by remember { mutableStateOf(false) }
    // Kept while the app runs, so the settings page reopens where it was (owner request 2026-10-31).
    val settingsPageMemory = remember { SettingsPageMemory() }
    var settingsJumpSection by remember { mutableStateOf<MoreSettingsSection?>(null) }
    val openLayoutSettings = {
        settingsJumpSection = MoreSettingsSection.LAYOUT
        showSettings = true
    }
    // Gear icons on the player open a small Subtitles popup (languages, Show while playing); the sidebar opens the full page.
    var showQuickSettings by remember { mutableStateOf(false) }
    // Opened from the gear popup: every line of the video, search and export (25kiuo, #81, 2026-11-17).
    var showWholeTranscript by remember { mutableStateOf(false) }
    val openWholeTranscript =
        rememberWholeTranscriptOpener {
            showQuickSettings = false
            showWholeTranscript = true
        }
    // Opened from the gear popup when Settings → Music → My transcripts is on (owner request 2026-12-18).
    var myTranscriptVideoId by remember { mutableStateOf<String?>(null) }
    val openMyTranscript =
        rememberMyTranscriptOpener(state.activeVideoId) {
            showQuickSettings = false
            myTranscriptVideoId = state.activeVideoId
        }
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val layoutPreferences =
        remember(context) {
            context.getSharedPreferences("dual_sub_preferences", 0)
        }
    var landscapeVideoFraction by remember {
        mutableFloatStateOf(
            normalizeLandscapeVideoFraction(
                layoutPreferences.getFloat(
                    LANDSCAPE_VIDEO_FRACTION_PREFERENCE,
                    DEFAULT_LANDSCAPE_VIDEO_FRACTION,
                ),
            ),
        )
    }
    var splitContainerWidthPx by remember { mutableFloatStateOf(0f) }
    val splitDragState =
        rememberDraggableState { delta ->
            if (splitContainerWidthPx <= 0f) return@rememberDraggableState
            landscapeVideoFraction =
                normalizeLandscapeVideoFraction(
                    landscapeVideoFraction + delta / splitContainerWidthPx,
                )
        }
    val nativeDialogVisible by youtubeNativeDialogVisible.collectAsStateWithLifecycle()
    val playerFrame by youtubePlayerFrame.collectAsStateWithLifecycle()
    val videoFullscreen by youtubeFullscreenActive.collectAsStateWithLifecycle()
    val pinned = LocalVideoWindow.current?.pinned == true
    // The TV layout opens on TV home and always keeps the panel beside the video.
    val tvLayout = LocalTvLayout.current
    var tvHomeShown by rememberSaveable { mutableStateOf(true) }
    val panel = state.playerPanel(pinned, nativeDialogVisible, tvLayout, configuration.orientation, effectivePlayerMode)
    val sideBySide = panel == PlayerPanel.SIDE
    val fullscreenPanel =
        state.fullscreenPanel(videoFullscreen, panel, tvLayout, configuration.orientation, effectivePlayerMode)
    val contentInsets = playerInsets(pinned, configuration.orientation)
    val liveCaptionCaptureEnabled = shouldCaptureCaptionsForPresentation(state, effectivePlayerMode)

    LaunchedEffect(externalSettingsRequestId) {
        if (externalSettingsRequestId > 0L) showQuickSettings = true
    }
    OnSettingsRequest(aiSettingsRequestId) {
        settingsJumpSection = MoreSettingsSection.AI_ASSISTANT
        showSettings = true
    }
    OnSettingsRequest(wordSettingsRequestId) {
        settingsJumpSection = MoreSettingsSection.WORD_LEARNING
        showSettings = true
    }
    OnSettingsRequest(exploreSettingsRequestId) {
        settingsJumpSection = exploreSection
        showSettings = true
    }
    // Settings → Beta → Bilibili, first time on: Bilibili opens in a new tab at once (owner pick 2026-11-17).
    OpenBetaSiteWhenFirstOn({ url -> tabActions.openSite(url, MAIN_TAB_ACCOUNT) }) { showSettings = false }
    val differentTabAccounts by rememberDifferentTabAccounts()
    val snackbars = remember { SnackbarHostState() }
    val pageTabActions = rememberPageTabActions(tabActions, state.browserTabs, snackbars)
    // Celebrations, effects and banners show only on the YouTube home page (docs/agents/ui-rules.md).
    val onHomePage = rememberHomePageShown(state, tvLayout, tvHomeShown)
    val holiday = rememberHolidayEffects(state.targetLanguage, state.sourcePreference, onHomePage)

    AppNavigation(
        onPractice = onVocabulary,
        onExplore = onExplore,
        onProgress = onProgress,
        onSettings = { showSettings = true },
        onVisibilityChange = onNavigationVisibilityChange,
        tabs = state.browserTabs,
        differentTabAccounts = differentTabAccounts,
        tabActions = tabActions,
    ) { menuButton ->
        Scaffold(contentWindowInsets = contentInsets, snackbarHost = { SnackbarHost(snackbars) }, topBar = bar@{
            if (pinned) return@bar
            // Ocean shades the top bar from its darkest colour down into the panel; other themes keep a flat bar.
            Surface(
                modifier = Modifier.background(topBarBrush()).testTag("main_top_bar"),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                TopBarCorners(
                    cutouts = rememberCutoutBoxes(),
                    modifier = Modifier.statusBarsPadding(),
                    // The holiday greeting runs across the whole bar, under the two buttons.
                    behind = { HolidayBannerSlot(holiday) },
                    start = { menuButton() },
                    end = {
                        // Translation problems show here instead of interrupting the video: in the
                        // assistant panel when the assistant is on, otherwise in their own icon.
                        val tryGoogleAgain = LocalTranslationEngineActions.current?.tryGoogleAgain ?: {}
                        TopBarAssistantOrIssueButton(state, appProblems(state, tryGoogleAgain, onRetry), tryGoogleAgain, onRetry)
                    },
                )
            }
        }) { innerPadding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .holidayTapToSkip(holiday),
            ) {
                var bubbleArrivalPulse by remember { mutableIntStateOf(0) }
                val hideWithBubblePulse = {
                    bubbleArrivalPulse += 1
                    onHideSubtitles()
                }
                val dividerAndSidePanel: @Composable RowScope.(WindowInsets) -> Unit = { edge ->
                    LandscapeSplitDivider(
                        videoFraction = landscapeVideoFraction,
                        dragState = splitDragState,
                        onDragStopped = {
                            layoutPreferences
                                .edit()
                                .putFloat(
                                    LANDSCAPE_VIDEO_FRACTION_PREFERENCE,
                                    landscapeVideoFraction,
                                ).apply()
                        },
                    )
                    SideSubtitlePanel(
                        state = state,
                        modifier =
                            Modifier
                                .weight(1f - landscapeVideoFraction)
                                .fillMaxHeight()
                                .windowInsetsPadding(edge)
                                .testTag("subtitle_timeline"),
                        onHide = hideWithBubblePulse,
                        onSettings = { showQuickSettings = true },
                        onLongPressSettings = openLayoutSettings,
                        onRetry = onRetry,
                        onWordClick = onWordClick,
                        onReplay = replayTappedLine,
                    )
                }
                // Single call site on purpose: branching around SingleYouTubePage would
                // leave composition and destroy the persistent WebView on every rotation.
                // Only closing every tab, or opening a tab of another Google account, replaces it.
                Row(
                    Modifier
                        .fillMaxSize()
                        .onSizeChanged { splitContainerWidthPx = it.width.toFloat() },
                ) {
                    val activeTab = state.browserTabs.active
                    val account = effectiveTabAccount(activeTab, differentTabAccounts)
                    if (isNonYouTubeTab(activeTab, exploreActions)) {
                        NonYouTubeTabPane(
                            activeTab = activeTab,
                            account = account,
                            state = state,
                            tabActions = tabActions,
                            exploreActions = exploreActions,
                            onWebBrowserPageChanged = onWebBrowserPageChanged,
                            webSettings =
                                WebVideoSettings(
                                    onSourceChange,
                                    onTargetChange,
                                    onCaptionVisibilityChange,
                                    onOpenAll = { showSettings = true },
                                ),
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    } else {
                        val openTab = checkNotNull(activeTab)
                        key(account) {
                            CompositionLocalProvider(LocalBrowserTabId provides openTab.id) {
                                SingleYouTubePage(
                                    initialUrl = state.browserUrl,
                                    navigationRequestId = state.browserNavigationRequestId,
                                    controller = webController,
                                    onPageChanged = onPageChanged,
                                    onPlaybackSecond = onPlaybackSecond,
                                    onPlaybackPaused = onPlaybackPaused,
                                    liveCaptionCaptureEnabled = liveCaptionCaptureEnabled,
                                    pageCaptions =
                                        pageCaptions(
                                            state,
                                            liveCaptionCaptureEnabled,
                                            effectivePlayerMode,
                                            fullscreen = videoFullscreen && fullscreenPanel != FullscreenPanel.SIDE,
                                        ),
                                    captionTrackTarget = captionTrackTarget(state),
                                    fullscreenOverlay = {
                                        fullscreenLearningOverlay?.invoke(this)
                                        if (fullscreenPanel == FullscreenPanel.BUBBLE) {
                                            FullscreenPanelBubble(bubbleArrivalPulse, onShowSubtitles)
                                        }
                                    },
                                    fullscreenPanel =
                                        if (fullscreenPanel == FullscreenPanel.SIDE) {
                                            // Nothing else is at that edge in fullscreen, so a camera there would cover the panel's X.
                                            { dividerAndSidePanel(WindowInsets.displayCutout.only(WindowInsetsSides.End)) }
                                        } else {
                                            null
                                        },
                                    fullscreenVideoFraction = landscapeVideoFraction,
                                    modifier =
                                        Modifier
                                            .weight(if (sideBySide) landscapeVideoFraction else 1f)
                                            .fillMaxHeight()
                                            .testTag("youtube_web_app"),
                                    account = account,
                                    tabActions = pageTabActions,
                                )
                            }
                        }
                    }

                    if (fullscreenPanel == FullscreenPanel.SIDE) {
                        // Behind fullscreen: keep the panel's place, so the page under it isn't laid out again.
                        Spacer(Modifier.width(12.dp))
                        Spacer(Modifier.weight(1f - landscapeVideoFraction))
                    } else if (sideBySide) {
                        dividerAndSidePanel(WindowInsets(0))
                    }
                }

                if (pinned) return@Box
                if (panel == PlayerPanel.OVER_VIDEO) {
                    val panelContent: @Composable (Modifier) -> Unit = { panelModifier ->
                        SubtitlePanel(
                            state = state,
                            modifier = panelModifier.testTag("subtitle_timeline"),
                            onHide = hideWithBubblePulse,
                            onSettings = { showQuickSettings = true },
                            onLongPressSettings = openLayoutSettings,
                            onRetry = onRetry,
                            onWordClick = onWordClick,
                            onReplay = replayTappedLine,
                        )
                    }
                    if (configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
                        PortraitSubtitlePanelLayout(
                            playerFrame = playerFrame,
                            offsetFraction = state.portraitPanelOffsetFraction,
                            content = panelContent,
                        )
                    } else {
                        panelContent(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .fillMaxHeight(0.60f),
                        )
                    }
                } else if (panel == PlayerPanel.BUBBLE) {
                    CompositionLocalProvider(LocalBubbleArrivalPulse provides bubbleArrivalPulse) {
                        MovableSubtitleFab(onClick = { if (state.tracksVisible()) onShowSubtitles() else showSettings = true })
                    }
                }
                // Holiday fireworks, snow or petals for a few seconds when the app opens (HolidayEffects.kt).
                HolidayOverlay(holiday, videoOpen = state.activeVideoId != null)
            }
        }
    }
    BindGameController(state, webController, enabled = !tvLayout, onCaptionVisibilityChange)
    TvLayer(
        state = state,
        webController = webController,
        homeShown = tvHomeShown,
        onHomeShownChange = { tvHomeShown = it },
        actions =
            TvLayerActions(onOpenVideo, tabActions, onShowSubtitles, onVocabulary, onProgress, onOpenYouTubeUrl) {
                showSettings = true
            },
    )
    if (showQuickSettings && !pinned) {
        QuickLanguageSettingsDialog(
            sourcePreference = sourceChoiceSelection(state),
            targetLanguage = state.targetLanguage,
            recentTargetLanguages = state.recentTargetLanguages,
            availableSourceLanguages = state.availableSourceLanguages,
            onSourceChange = onSourceChange,
            onTargetChange = onTargetChange,
            thirdLine = state.thirdLine,
            onThirdLineChange = onThirdLineChange,
            originalVisibility = state.originalVisibility,
            translatedVisibility = state.translatedVisibility,
            onCaptionVisibilityChange = onCaptionVisibilityChange,
            onOpenAllSettings = {
                showQuickSettings = false
                showSettings = true
            },
            onOpenWholeTranscript = openWholeTranscript,
            onOpenMyTranscript = openMyTranscript,
            onDismiss = { showQuickSettings = false },
        )
    }
    MyTranscriptScreens(
        activeVideoId = state.activeVideoId,
        dialogVideoId = myTranscriptVideoId,
        onCloseDialog = { myTranscriptVideoId = null },
    )
    if (showWholeTranscript) {
        PlayerWholeTranscript(
            state = state,
            onJump = { segment -> webController.replayFrom(segment.startMs / 1_000f) },
            onSelectWord = onWordClick,
        ) {
            showWholeTranscript = false
        }
    }
    if (showSettings) {
        val webVideo = state.browserTabs.active?.webBrowser == true
        SubtitleSettingsDialog(
            webVideo = webVideo,
            autoPronounce = state.autoPronounce,
            onAutoPronounceChange = onAutoPronounceChange,
            sourcePreference = if (webVideo) state.sourcePreference else sourceChoiceSelection(state),
            targetLanguage = state.targetLanguage,
            recentTargetLanguages = state.recentTargetLanguages,
            availableSourceLanguages = state.availableSourceLanguages,
            fontScale = state.fontScale,
            portraitPanelOffsetFraction = state.portraitPanelOffsetFraction,
            onPortraitPanelOffsetFractionChange = onPortraitPanelOffsetFractionChange,
            onResetPortraitPanelPosition = onResetPortraitPanelPosition,
            landscapeSplitEnabled = state.landscapeSplitEnabled,
            playerMode = playerMode,
            originalColorKey = state.originalColorKey,
            translatedColorKey = state.translatedColorKey,
            highlightColorKey = state.highlightColorKey,
            wordHighlightEnabled = state.wordHighlightEnabled,
            customColorsEnabled = state.customColorsEnabled,
            captionFormat = state.captionFormat,
            translationPosition = state.translationPosition,
            onTranslationPositionChange = onTranslationPositionChange,
            transcriptFollow = state.transcriptFollow,
            onTranscriptFollowChange = onTranscriptFollowChange,
            lockOverlayToVideo = state.lockOverlayToVideo,
            onLockOverlayToVideoChange = onLockOverlayToVideoChange,
            preloadModelsEnabled = state.preloadModelsEnabled,
            onPreloadModelsChange = onPreloadModelsChange,
            naturalSubtitlesEnabled = state.naturalSubtitlesEnabled,
            onNaturalSubtitlesChange = onNaturalSubtitlesChange,
            hideSoundCues = state.hideSoundCues,
            onHideSoundCuesChange = onHideSoundCuesChange,
            aiSentenceBreaks = state.aiSentenceBreaks,
            onAiSentenceBreaksChange = onAiSentenceBreaksChange,
            onlineTranslation = state.onlineTranslationSettings(),
            wordLearningEnabled = state.wordLearningEnabled,
            onWordLearningChange = onWordLearningChange,
            wordLearningTarget = state.wordLearningTarget,
            onWordLearningTargetChange = onWordLearningTargetChange,
            wordLearningActiveOnly = state.wordLearningActiveOnly,
            onWordLearningActiveOnlyChange = onWordLearningActiveOnlyChange,
            tapToLearnEnabled = state.tapToLearnEnabled,
            onTapToLearnChange = onTapToLearnChange,
            onSourceChange = onSourceChange,
            onTargetChange = onTargetChange,
            thirdLine = state.thirdLine,
            onThirdLineChange = onThirdLineChange,
            onFontScaleChange = onFontScaleChange,
            onLandscapeSplitChange = onLandscapeSplitChange,
            onPlayerModeChange = onPlayerModeChange,
            onOriginalColorChange = onOriginalColorChange,
            onTranslatedColorChange = onTranslatedColorChange,
            onHighlightColorChange = onHighlightColorChange,
            onWordHighlightChange = onWordHighlightChange,
            onCustomColorsChange = onCustomColorsChange,
            onCaptionFormatChange = onCaptionFormatChange,
            onResetSettings = {
                showSettings = false
                settingsJumpSection = null
                onResetSettings()
            },
            pageMemory = settingsPageMemory,
            jumpToSection = settingsJumpSection,
            onDismiss = {
                showSettings = false
                settingsJumpSection = null
            },
        )
    }
}

private fun isNonYouTubeTab(
    activeTab: BrowserTab?,
    exploreActions: ExploreActions?,
): Boolean = activeTab == null || (activeTab.startPage && WEB_BROWSER_BUILT) || (activeTab.webBrowser && exploreActions != null)

@Composable
private fun NonYouTubeTabPane(
    activeTab: BrowserTab?,
    account: Int,
    state: DualSubUiState,
    tabActions: BrowserTabActions,
    exploreActions: ExploreActions?,
    onWebBrowserPageChanged: (String) -> Unit,
    webSettings: WebVideoSettings,
    modifier: Modifier = Modifier,
) {
    if (activeTab == null || activeTab.startPage || exploreActions == null) {
        if (WEB_BROWSER_BUILT) {
            NewTabStartPage(
                onOpenYouTube = tabActions.chooseYouTube,
                onOpenWeb = tabActions.chooseWeb,
                modifier = modifier,
            )
        } else {
            EmptyTabsPage(
                onOpenNewTab = { tabActions.openNew(MAIN_TAB_ACCOUNT) },
                modifier = modifier,
                onOpenSite = { url -> tabActions.openSite(url, MAIN_TAB_ACCOUNT) },
            )
        }
    } else {
        key(activeTab.id, account) {
            WebBrowserScreen(
                initialUrl = state.browserUrl,
                navigationRequestId = state.browserNavigationRequestId,
                state = state,
                exploreActions = exploreActions,
                account = account,
                onPageChanged = onWebBrowserPageChanged,
                onPageTitle = tabActions.pageTitle,
                settings = webSettings,
                onOpenInMainYouTube = tabActions.openFromWebInYouTube,
                modifier = modifier,
            )
        }
    }
}

/** Runs [open] for each new [requestId] above 0, such as the no-captions card's "Add a free Gemini key" or the word card's Word card settings. */
@Composable
private fun OnSettingsRequest(
    requestId: Long,
    open: () -> Unit,
) {
    LaunchedEffect(requestId) {
        if (requestId > 0L) open()
    }
}

@Composable
private fun SubtitlePanel(
    state: DualSubUiState,
    modifier: Modifier,
    onHide: () -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onWordClick: (WordTap) -> Unit = {},
    onReplay: (SubtitleSegment) -> Unit,
    onLongPressSettings: () -> Unit = onSettings,
) {
    var panelOffsetY by remember { mutableFloatStateOf(0f) }
    var panelHeightPx by remember { mutableFloatStateOf(0f) }
    // The panel rises into place when it opens or comes back, instead of popping in.
    val rise = remember { Animatable(0f) }
    LaunchedEffect(rise) { rise.animateTo(1f, tween(PANEL_RISE_MILLIS, easing = LinearOutSlowInEasing)) }
    val minimumDismissDistancePx = with(LocalDensity.current) { 72.dp.toPx() }
    val scope = rememberCoroutineScope()
    val minimize = rememberSubtitleMinimizeState()
    val minimizeAndHide = { minimize.minimize(scope, onHide) }
    val dragState = rememberDraggableState { delta ->
        val maximum = panelHeightPx.takeIf { it > 0f } ?: Float.MAX_VALUE
        panelOffsetY = (panelOffsetY + delta).coerceIn(0f, maximum)
    }
    val headerDragModifier = Modifier
        .testTag("subtitle_panel_drag_handle")
        .draggable(
            state = dragState,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity ->
                val hide = shouldHideSubtitlePanel(
                    dragOffsetPx = panelOffsetY,
                    panelHeightPx = panelHeightPx,
                    velocityPxPerSecond = velocity,
                    minimumDistancePx = minimumDismissDistancePx,
                )
                if (hide) {
                    minimizeAndHide()
                } else {
                    scope.launch {
                        animate(
                            initialValue = panelOffsetY,
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 220),
                        ) { value, _ -> panelOffsetY = value }
                    }
                }
            },
        )

    Surface(
        modifier = modifier
            .onSizeChanged { panelHeightPx = it.height.toFloat() }
            .offset { IntOffset(0, panelOffsetY.roundToInt()) }
            .subtitleMinimizeEffect(minimize)
            .graphicsLayer {
                alpha = rise.value
                translationY = (1f - rise.value) * size.height * PANEL_RISE_SHARE
            }
            .shadow(18.dp, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        tonalElevation = 8.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(headerDragModifier) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.outline,
                    ) {}
                }

                SubtitlePanelHeader(
                    title = sourceDescription(state),
                    onSettings = onSettings,
                    onLongPressSettings = onLongPressSettings,
                    onHide = minimizeAndHide,
                    note = { PanelTitleNote(state) },
                    actions = { ComprehensionChip() },
                )
            }
            // Flat subtitle lines need no line under the header.
            if (!LocalFlatSubtitleLines.current) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Box(Modifier.fillMaxWidth().weight(1f)) {
                when {
                    state.liveFallback ->
                        LiveSubtitlePanel(
                            state,
                            onRetry,
                            onWordClick,
                            onSeekMs = { ms -> onReplay(SubtitleSegment(0, ms, ms, "", null)) },
                        )
                    state.errorMessage != null -> CompactErrorPanel(state.errorMessage, onRetry)
                    state.segments.isEmpty() -> CaptionsLoadingPanel(state)
                    else -> TimelineWithAiTranscriptBanner(state, onWordClick, onReplay)
                }
            }
        }
    }
}

/** Same caption label, gear and close target for YouTube and files on the phone. */
@Composable
internal fun SubtitlePanelHeader(
    title: String,
    onSettings: () -> Unit,
    onLongPressSettings: () -> Unit,
    onHide: () -> Unit,
    note: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Default.ClosedCaption,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            // The logo's gradient (owner pick 2026-11-21); the plain accent for other accents.
            modifier = Modifier.size(20.dp).brandTint(brandColors()),
        )
        Spacer(Modifier.size(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Only while something is happening (loading, a problem): no note once the lines are ready.
            note()
        }
        actions()
        PanelSettingsButton(onClick = onSettings, onLongClick = onLongPressSettings, size = 48.dp, iconSize = 24.dp)
        IconButton(onClick = onHide, modifier = Modifier.testTag("subtitle_panel_close")) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.player_hide_dual_subtitles),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** The transcript, with the song lyrics card or the AI transcript's progress above it when there is one. */
@Composable
private fun TimelineWithAiTranscriptBanner(
    state: DualSubUiState,
    onWordClick: (WordTap) -> Unit,
    onReplay: (SubtitleSegment) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        AiTranscriptBanner(state)
        Box(Modifier.fillMaxWidth().weight(1f)) { TranslatedSubtitleTimeline(state, onWordClick, onReplay) }
    }
}

internal fun shouldHideSubtitlePanel(
    dragOffsetPx: Float,
    panelHeightPx: Float,
    velocityPxPerSecond: Float,
    minimumDistancePx: Float,
): Boolean {
    val distanceThreshold = max(minimumDistancePx, panelHeightPx * 0.18f)
    return dragOffsetPx >= distanceThreshold || velocityPxPerSecond >= 1_500f
}

/**
 * Landscape split keeps the persistent WebView beside the dual-subtitle panel.
 * The divider is user-resizable and the chosen video width is remembered.
 */
internal fun shouldUseLandscapeSplit(
    splitEnabled: Boolean,
    subtitlePanelVisible: Boolean,
    hasActiveVideo: Boolean,
    orientation: Int,
): Boolean = splitEnabled &&
    subtitlePanelVisible &&
    hasActiveVideo &&
    orientation == Configuration.ORIENTATION_LANDSCAPE

internal const val LANDSCAPE_VIDEO_FRACTION_PREFERENCE = "landscape_video_fraction"
internal const val DEFAULT_LANDSCAPE_VIDEO_FRACTION = 0.75f
internal const val MIN_LANDSCAPE_VIDEO_FRACTION = 0.65f
internal const val MAX_LANDSCAPE_VIDEO_FRACTION = 0.85f

internal fun normalizeLandscapeVideoFraction(value: Float): Float =
    if (value.isFinite()) {
        value.coerceIn(MIN_LANDSCAPE_VIDEO_FRACTION, MAX_LANDSCAPE_VIDEO_FRACTION)
    } else {
        DEFAULT_LANDSCAPE_VIDEO_FRACTION
    }

@Composable
private fun LandscapeSplitDivider(
    videoFraction: Float,
    dragState: androidx.compose.foundation.gestures.DraggableState,
    onDragStopped: () -> Unit,
) {
    val splitState = stringResource(R.string.player_video_split_state, (videoFraction * 100).roundToInt())
    Box(
        modifier = Modifier
            .width(12.dp)
            .fillMaxHeight()
            .semantics {
                stateDescription = splitState
            }
            .testTag("landscape_split_divider")
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStopped = { onDragStopped() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(3.dp).height(64.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.outline,
        ) {}
    }
}

internal const val SIDE_PANEL_SWIPE_VELOCITY_THRESHOLD = 1_500f

/** The top bar's corner buttons (menu, AI assistant): wide, so a tap near the corner reaches them. */
internal val TOP_BAR_BUTTON_WIDTH = 72.dp
internal val TOP_BAR_BUTTON_HEIGHT = 48.dp

internal fun shouldCollapseSidePanel(
    dragOffsetPx: Float,
    velocityPxPerSecond: Float,
    minimumDistancePx: Float,
): Boolean = dragOffsetPx >= minimumDistancePx ||
    velocityPxPerSecond >= SIDE_PANEL_SWIPE_VELOCITY_THRESHOLD

@Composable
internal fun SideSubtitlePanel(
    state: DualSubUiState,
    modifier: Modifier,
    onHide: () -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onWordClick: (WordTap) -> Unit = {},
    onReplay: (SubtitleSegment) -> Unit,
    onLongPressSettings: () -> Unit = onSettings,
) {
    var panelOffsetX by remember { mutableFloatStateOf(0f) }
    var panelWidthPx by remember { mutableFloatStateOf(0f) }
    val minimumDismissDistancePx = with(LocalDensity.current) { 72.dp.toPx() }
    val scope = rememberCoroutineScope()
    val minimize = rememberSubtitleMinimizeState()
    val dragState = rememberDraggableState { delta ->
        val maximum = panelWidthPx.takeIf { it > 0f } ?: Float.MAX_VALUE
        panelOffsetX = (panelOffsetX + delta).coerceIn(0f, maximum)
    }
    val headerDragModifier = Modifier.draggable(
        state = dragState,
        orientation = Orientation.Horizontal,
        onDragStopped = { velocity ->
            if (shouldCollapseSidePanel(panelOffsetX, velocity, minimumDismissDistancePx)) {
                minimize.minimize(scope, onHide)
            } else {
                scope.launch {
                    animate(panelOffsetX, 0f, animationSpec = tween(220)) { value, _ -> panelOffsetX = value }
                }
            }
        },
    )

    Surface(
        modifier = modifier
            .onSizeChanged { panelWidthPx = it.width.toFloat() }
            .offset { IntOffset(panelOffsetX.roundToInt(), 0) }
            .subtitleMinimizeEffect(minimize),
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        tonalElevation = 8.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(headerDragModifier) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(44.dp).padding(start = 10.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.ClosedCaption,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        // The logo's gradient (owner pick 2026-11-21); the plain accent for other accents.
                        modifier = Modifier.size(20.dp).brandTint(brandColors()),
                    )
                    Spacer(Modifier.size(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = sourceDescription(state),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // Only while something is happening (loading, a problem): no note once the lines are ready.
                        PanelTitleNote(state)
                    }
                    ComprehensionChip()
                    PanelSettingsButton(onClick = onSettings, onLongClick = onLongPressSettings, size = 36.dp, iconSize = 20.dp)
                    IconButton(
                        onClick = { minimize.minimize(scope, onHide) },
                        modifier = Modifier.size(36.dp).testTag("subtitle_panel_close"),
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.player_hide_dual_subtitles),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            // Flat subtitle lines need no line under the header.
            if (!LocalFlatSubtitleLines.current) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when {
                state.liveFallback ->
                    LiveSubtitlePanel(
                        state,
                        onRetry,
                        onWordClick,
                        onSeekMs = { ms -> onReplay(SubtitleSegment(0, ms, ms, "", null)) },
                    )
                state.errorMessage != null -> CompactErrorPanel(state.errorMessage, onRetry)
                state.segments.isEmpty() -> CaptionsLoadingPanel(state)
                else -> TimelineWithAiTranscriptBanner(state, onWordClick, onReplay)
            }
        }
    }
}

@Composable
internal fun SubtitleTimeline(
    state: DualSubUiState,
    onWordClick: (WordTap) -> Unit = {},
    onReplay: (SubtitleSegment) -> Unit,
    dictation: DictationState? = null,
) {
    val cursor = currentPlaybackCursor(state)
    val currentIndex = cursor.currentIndex
    val timelineState = state.withCursor(cursor)
    // When the panel is recreated after being closed, start the lazy list at the
    // current transcript row instead of item 0. This prevents long videos from
    // visibly walking through hundreds of rows before catching up.
    val initialItemIndex = currentIndex.coerceIn(0, state.segments.lastIndex.coerceAtLeast(0))
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialItemIndex)
    val browsing = rememberLearnerBrowsing(listState)
    val centre = state.transcriptFollow == TranscriptFollow.CENTER
    val followScroll = remember { FollowScroll() }
    FollowPlayingRow(listState, timelineState, browsing, centre, followScroll)

    KeepActiveRowOnScreen(listState, currentIndex)
    PrepareUpcomingTokens(
        segments = state.segments,
        currentIndex = currentIndex,
        languageCode = state.resolvedSourceLanguage ?: state.sourcePreference,
        enabled = state.wordLearningEnabled || state.tapToLearnEnabled,
    )

    // TV layout: OK on a line opens its words (no touch to select them), and text is larger.
    val tvLayout = LocalTvLayout.current
    val hiding = rememberPanelLineHiding(timelineState, dictation, tvLayout)
    val showOriginal = if (hiding.active) state.originalVisibility != CaptionVisibility.NEVER else state.showOriginal()
    val showTranslation = if (hiding.active) state.translatedVisibility != CaptionVisibility.NEVER else state.showTranslation()
    val easyLines = rememberEasyLines(state)
    val sourceLanguage = state.resolvedSourceLanguage ?: state.sourcePreference
    val activeWordIndex = if (state.wordHighlightEnabled) cursor.activeWordIndex else -1
    var tvLine by remember { mutableStateOf<SubtitleSegment?>(null) }
    // Study tools → Loop button on the playing line (off by default); not on TV, where OK opens a line's words.
    val lineLoop = LocalLineLoop.current?.takeIf { !tvLayout && rememberStudySettings().value.loopButton }
    val activeRowFocus = remember { FocusRequester() }
    val fontScale = if (tvLayout) state.fontScale * TV_TEXT_SCALE else state.fontScale
    BindTvPanelFocus(tvLayout, activeRowFocus, currentIndex)
    val onLight = appThemeIsLight()
    val originalColor = effectiveOriginalColor(state, onLight)
    val translatedColor = effectiveTranslatedColor(state, onLight)
    val highlightColor = effectiveHighlightColor(state, onLight)
    Box(Modifier.fillMaxSize().onFocusChanged { if (tvLayout) TvRemoteKeys.panelFocused = it.hasFocus }) {
        CompositionLocalProvider(LocalFollowScroll provides followScroll) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                itemsIndexed(state.segments, key = { _, segment -> segment.id }) { index, segment ->
                    val active = index == currentIndex
                    val hidden = hiding.hidden(segment.id)
                    val reveal = hiding.revealAction(segment.id)
                    val translated = showTranslation && segment.id !in easyLines
                    CompactSubtitleCard(
                        hiddenHint =
                            when {
                                !hidden -> null
                                hiding.hinted(segment.id) -> DictationCheck.hintText(segment.originalText, sourceLanguage)
                                else -> DictationCheck.hiddenDots(segment.originalText, sourceLanguage)
                            },
                        onRevealHidden = reveal.takeIf { !tvLayout },
                        onHideLine = hiding.hideAction(segment.id).takeIf { !tvLayout },
                        segment = segment,
                        showOriginal = showOriginal,
                        showTranslation = translated,
                        translationPosition = state.translationPosition,
                        active = active,
                        fontScale = fontScale,
                        onReplay = panelRowTap(tvLayout, reveal, openTvWords = { tvLine = segment }, replay = { onReplay(segment) }),
                        focusModifier = if (active) Modifier.focusRequester(activeRowFocus) else Modifier,
                        // Only the active row draws the spoken word. Giving the others a constant lets them
                        // skip recomposition each time the highlighted word moves.
                        activeWordIndex = if (active) activeWordIndex else -1,
                        originalColor = originalColor,
                        translatedColor = translatedColor,
                        highlightColor = highlightColor,
                        wordLearningEnabled = state.wordLearningEnabled,
                        wordLearningTarget = state.wordLearningTarget,
                        wordLearningActiveOnly = state.wordLearningActiveOnly,
                        tapToLearnEnabled = state.tapToLearnEnabled,
                        resolvedSourceLanguage = sourceLanguage,
                        targetLanguage = state.targetLanguage,
                        isDownloadingTranslationModel = state.isDownloadingTranslationModel,
                        translationUnavailable = state.translationError != null,
                        onWordClick = onWordClick,
                        thirdText = if (translated) state.thirdLineFor(segment) else null,
                        thirdLanguage = state.thirdLines.language,
                        loop =
                            lineLoop?.let { loop ->
                                val looping = loop.lineId == segment.id
                                if (active || looping) LineLoopButton(looping) { loop.toggle(segment.id) } else null
                            },
                    )
                }
            }
        }
        JumpBackPill(
            listState = listState,
            target = currentIndex,
            startMs = state.segments.getOrNull(currentIndex)?.startMs,
            modifier = Modifier.align(Alignment.BottomCenter),
            browsing = browsing,
            centre = centre,
        )
    }
    tvLine?.let { TvLineWords(it, state.resolvedSourceLanguage ?: state.sourcePreference, onReplay, onWordClick) { tvLine = null } }
}

/**
 * Which panel rows are hidden: Dictation hides each line until Check or Show (on TV, with no box to
 * type in, it acts like Listen first); Listening practice until a tap on its dots (on TV, OK on the row).
 */
private class PanelLineHiding(
    private val videoId: String?,
    private val dictation: DictationState?,
    private val listening: ListeningPracticeState?,
) {
    val active: Boolean get() = dictation != null || listening != null

    fun hidden(lineId: Long): Boolean {
        val key = DictationKey(videoId, lineId)
        return dictation?.isRevealed(key) == false || listening?.isRevealed(key) == false
    }

    /** True when Dictation's Hint shows the first letters of the hidden line. */
    fun hinted(lineId: Long): Boolean = dictation?.isHinted(DictationKey(videoId, lineId)) == true

    /** What shows a hidden line, or null when a tap can't (Dictation, or the line already shows). */
    fun revealAction(lineId: Long): (() -> Unit)? {
        val key = DictationKey(videoId, lineId)
        return listening?.takeIf { !it.isRevealed(key) }?.let { practice -> { practice.reveal(key) } }
    }

    /** What turns a line the learner showed back into dots, or null when it is hidden (or not Listening practice). */
    fun hideAction(lineId: Long): (() -> Unit)? {
        val key = DictationKey(videoId, lineId)
        return listening?.takeIf { it.isRevealed(key) }?.let { practice -> { practice.hide(key) } }
    }
}

@Composable
private fun rememberPanelLineHiding(
    state: DualSubUiState,
    dictation: DictationState?,
    tvLayout: Boolean,
): PanelLineHiding {
    val listeningState = LocalListeningPractice.current ?: remember { ListeningPracticeState() }
    val dictating = dictation?.takeIf { !tvLayout && state.dictationInPanel() }
    val listening = listeningState.takeIf { dictating == null && state.listeningInPanel() }
    return PanelLineHiding(state.activeVideoId, dictating, listening)
}

/** A tap on a panel row: on TV, OK shows a hidden line or opens a shown line's words; on a phone it replays the line. */
private fun panelRowTap(
    tvLayout: Boolean,
    reveal: (() -> Unit)?,
    openTvWords: () -> Unit,
    replay: () -> Unit,
): () -> Unit =
    when {
        tvLayout && reveal != null -> reveal
        tvLayout -> openTvWords
        else -> replay
    }

/**
 * Scrolls the transcript with playback: in the middle ([TranscriptFollow.CENTER]) every line
 * change, or (the default) only after a seek or once the playing row reaches the bottom.
 */
@Composable
private fun FollowPlayingRow(
    listState: LazyListState,
    state: DualSubUiState,
    browsing: MutableState<Boolean>,
    centre: Boolean,
    followScroll: FollowScroll,
) {
    val previousIndex = remember(state.activeVideoId) { mutableIntStateOf(-1) }
    val seek = state.pausedSeek.takeIf { state.playbackPaused }
    val pending = remember(listState, state.activeVideoId, seek) { mutableStateOf(seek != null) }
    LaunchedEffect(pending) {
        if (seek != null) {
            listState.interactionSource.interactions.first { it is DragInteraction.Start }
            pending.value = false
        }
    }
    val target = seek?.scrollTarget(state.segments, state.currentIndex) ?: state.currentIndex
    LaunchedEffect(target, state.segments.firstOrNull()?.id, centre, seek) {
        if (target < 0) return@LaunchedEffect
        // IDs remain global when the local window shifts or jumps hours ahead.
        val globalIndex = state.segments.getOrNull(target)?.id?.toInt() ?: return@LaunchedEffect
        val lastIndex = previousIndex.intValue
        previousIndex.intValue = globalIndex
        if (seek != null) {
            // A new list drag wins even if this time is still outside the loaded window.
            if (!pending.value) return@LaunchedEffect
            snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > target }
            if (!pending.value) return@LaunchedEffect
            pending.value = false
            browsing.value = false
            if (centre) listState.centreRow(target, animate = false) else listState.scrollToItem(target)
            return@LaunchedEffect
        }
        if (listState.isScrollInProgress) {
            snapshotFlow { listState.isScrollInProgress }.first { !it }
        }
        if (listState.isScrollInProgress) return@LaunchedEffect
        val visibleItemIndices = snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.map { it.index }
        }.first { it.isNotEmpty() }

        when {
            // First placement after opening/reopening should always be an instant
            // jump. Animating from row 0 is expensive and looks like a full-list
            // scroll on long videos.
            lastIndex < 0 && centre -> listState.centreRow(target, animate = false)
            lastIndex < 0 -> {
                listState.scrollToItem(target)
            }
            // Lyrics style: the playing line stays in the middle, except while the learner browses.
            centre -> {
                if (!browsing.value) {
                    val animate = abs(globalIndex - lastIndex) <= SUBTITLE_INSTANT_SCROLL_DISTANCE
                    followScroll.during { listState.centreRow(target, animate) }
                }
            }
            shouldFollowPlaybackSeek(lastIndex, globalIndex) -> {
                if (abs(globalIndex - lastIndex) > SUBTITLE_INSTANT_SCROLL_DISTANCE) {
                    listState.scrollToItem(target)
                } else {
                    followScroll.during { listState.animateScrollToItem(target) }
                }
            }
            // Give a manual look back the same grace period as the Now playing pill. A seek
            // still wins above. Let the next line turn the page, never the timer itself.
            !browsing.value && shouldPromoteActiveSubtitle(target, visibleItemIndices) -> {
                followScroll.during { listState.animateScrollToItem(target) }
            }
        }
    }
}

/**
 * Lets the remote's ▼ on the video move focus to the playing line while the panel is shown. While
 * the video plays with focus in the panel, focus follows the playing line, so the panel's scrolling
 * never drops it.
 */
@Composable
private fun BindTvPanelFocus(
    tvLayout: Boolean,
    activeRowFocus: FocusRequester,
    currentIndex: Int,
) {
    if (!tvLayout) return
    DisposableEffect(activeRowFocus) {
        val focus = { runCatching { activeRowFocus.requestFocus() }.isSuccess }
        TvRemoteKeys.focusPanel = focus
        onDispose {
            if (TvRemoteKeys.focusPanel === focus) TvRemoteKeys.focusPanel = null
            TvRemoteKeys.panelFocused = false
        }
    }
    LaunchedEffect(currentIndex) {
        if (TvRemoteKeys.panelFocused) runCatching { activeRowFocus.requestFocus() }
    }
}

/**
 * Keeps the active row on screen when the layout changes under it rather than through a scroll:
 * the panel shrinking, or a pause revealing translations that make the rows above it taller.
 */
@Composable
private fun KeepActiveRowOnScreen(
    listState: LazyListState,
    target: Int,
) {
    LaunchedEffect(listState, target) {
        if (target < 0) return@LaunchedEffect
        var previousViewportHeight = 0
        var activeWasVisible = false
        var activeFitted = false
        snapshotFlow { listState.layoutInfo }.collect { layout ->
            val viewportHeight = layout.viewportSize.height
            val viewportShrank = previousViewportHeight > 0 && viewportHeight < previousViewportHeight
            previousViewportHeight = viewportHeight
            val viewportEnd = layout.viewportEndOffset - layout.afterContentPadding
            val active = layout.visibleItemsInfo.firstOrNull { it.index == target }
            val revealDelta = active?.let { revealScrollDelta(it.offset, it.size, 0, viewportEnd) }
            val scrolling = listState.isScrollInProgress
            // After a correction, act again only if the row fits now. A correction that could not
            // fit it must not answer its own layout change, or the list scrolls forever and the
            // main thread never gets back to drawing.
            when {
                !scrolling && activeFitted && revealDelta != null && revealDelta != 0 -> {
                    listState.scrollBy(revealDelta.toFloat())
                    activeFitted = listState.activeRowFits(target)
                }
                !scrolling && activeFitted && active == null -> {
                    val pushedDown = target > (layout.visibleItemsInfo.lastOrNull()?.index ?: -1)
                    listState.bringBackActiveRow(target, pushedDown, viewportEnd)
                    activeFitted = listState.activeRowFits(target)
                }
                !scrolling && viewportShrank && activeWasVisible && active == null -> {
                    listState.scrollToItem(target)
                    activeWasVisible = true
                }
                else -> {
                    activeWasVisible = active != null
                    activeFitted = revealDelta == 0
                }
            }
        }
    }
}

/**
 * The active row was pushed out in one frame. scrollToItem remeasures at once, so the row's size is
 * known before the next frame draws. A row pushed down then moves into the bottom slot, so the rows
 * above it stay readable.
 */
private suspend fun LazyListState.bringBackActiveRow(
    target: Int,
    pushedDown: Boolean,
    viewportEnd: Int,
) {
    scrollToItem(target)
    val row = layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
    if (pushedDown && row != null && row.size < viewportEnd) {
        val delta = bottomSlotScrollDelta(row.offset, row.size, viewportEnd)
        if (delta != 0) scrollBy(delta.toFloat())
    }
}

/**
 * Pixels to scroll so a row at [offset] with [size] ends at [viewportEnd]; negative moves it down.
 * It starts from where the row really is: scrollToItem puts a row at the top, except among the last
 * rows of the transcript, which cannot scroll that far and are already in the bottom slot.
 */
internal fun bottomSlotScrollDelta(
    offset: Int,
    size: Int,
    viewportEnd: Int,
): Int = offset + size - viewportEnd

/** Whether row [target] is laid out and wholly inside the list's viewport. */
private fun LazyListState.activeRowFits(target: Int): Boolean {
    val layout = layoutInfo
    val row = layout.visibleItemsInfo.firstOrNull { it.index == target } ?: return false
    return revealScrollDelta(row.offset, row.size, 0, layout.viewportEndOffset - layout.afterContentPadding) == 0
}

/**
 * Keeps earlier paragraphs on screen until the active paragraph reaches the
 * bottom-most visible slot. Seeking past the viewport also promotes the active
 * paragraph so playback can recover without leaving it off-screen.
 */
internal fun shouldPromoteActiveSubtitle(
    currentIndex: Int,
    visibleItemIndices: List<Int>,
): Boolean {
    if (currentIndex < 0 || visibleItemIndices.isEmpty()) return false
    return currentIndex >= visibleItemIndices.last()
}

/**
 * Pixels to scroll so a row at [offset] with [size] fits between [viewportStart] and [viewportEnd]:
 * 0 when it already fits, positive to scroll forward. The smallest move wins, so a row clipped at
 * the bottom ends in the bottom slot. A row taller than the viewport aligns its top.
 */
internal fun revealScrollDelta(
    offset: Int,
    size: Int,
    viewportStart: Int,
    viewportEnd: Int,
): Int =
    when {
        offset < viewportStart || size > viewportEnd - viewportStart -> offset - viewportStart
        offset + size > viewportEnd -> offset + size - viewportEnd
        else -> 0
    }

internal const val SUBTITLE_INSTANT_SCROLL_DISTANCE = 40

/**
 * Detects a playback jump (seek bar drag, rewind, replay tap) so the timeline
 * follows the active paragraph immediately instead of waiting for it to reach
 * the bottom of the panel.
 */
internal fun shouldFollowPlaybackSeek(previousIndex: Int, currentIndex: Int): Boolean {
    if (previousIndex < 0 || currentIndex < 0) return false
    return currentIndex < previousIndex || currentIndex - previousIndex > 1
}

/**
 * The captions still load. A live stream the page player already named offers AI live captions above
 * the wait, so nobody waits for YouTube's captions to start them (owner ask 2026-12-12, GitHub build only).
 */
@Composable
private fun CaptionsLoadingPanel(state: DualSubUiState) {
    val message = state.statusMessage ?: stringResource(R.string.player_loading_captions)
    val live = LIVE_AUDIO_CAPTIONS_BUILT && state.activeVideoId != null && state.pageLiveVideoId == state.activeVideoId
    if (!live) {
        CaptionsLoadingPlaceholder(message, state.activeVideoId)
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        Text(stringResource(R.string.live_audio_title), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(8.dp))
        LiveAudioPanelOffer()
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The transcript; translation problems show in the top-right icon ([TranslationIssueButton]). */
@Composable
internal fun TranslatedSubtitleTimeline(
    state: DualSubUiState,
    onWordClick: (WordTap) -> Unit,
    onReplay: (SubtitleSegment) -> Unit,
) {
    val dictation = (LocalDictation.current ?: remember { DictationState() }).takeIf { state.dictationInPanel() && !LocalTvLayout.current }
    val shadowing = LocalShadowing.current?.takeIf { state.shadowingInPanel() }
    if (shadowing != null) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f)) { SubtitleTimeline(state, onWordClick = onWordClick, onReplay = onReplay) }
            ShadowingStatusBar(shadowing)
        }
        return
    }
    if (dictation == null) {
        SubtitleTimeline(state, onWordClick = onWordClick, onReplay = onReplay)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            SubtitleTimeline(state, onWordClick = onWordClick, onReplay = onReplay, dictation = dictation)
        }
        val line = rememberDictationLine(state)
        val next = line?.let { current -> state.segments.getOrNull(state.segments.indexOfFirst { it.id == current.id } + 1) }
        DictationBox(
            dictation = dictation,
            videoId = state.activeVideoId,
            line = line,
            nextLine = next,
            languageCode = state.resolvedSourceLanguage ?: state.sourcePreference,
            onPlayLine = onReplay,
        )
    }
}

@Composable
private fun CompactErrorPanel(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onRetry) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.size(5.dp))
                Text(stringResource(R.string.player_retry_captions))
            }
        }
    }
}

internal data class LanguageChoice(val code: String, val label: String)

@Composable
internal fun LanguagePickerDialog(
    title: String,
    choices: List<LanguageChoice>,
    selectedCode: String,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onChoice: (LanguageChoice) -> Unit,
    onDismiss: () -> Unit,
    testTagPrefix: String,
    recentCodes: List<String> = emptyList(),
) {
    val interfaceLocale = currentInterfaceLocale()
    val shownChoices =
        remember(choices, interfaceLocale) {
            choices.map { it to localizedLanguageLabel(it.code, it.label, interfaceLocale) }
        }
    val filteredChoices = shownChoices.filter { (choice, shown) -> languageChoiceMatches(choice, shown, searchQuery) }
    // Recent picks sit above the A-Z list for a quick switch; a search shows only the matches.
    val recentChoices =
        if (searchQuery.isBlank()) {
            recentCodes.mapNotNull { code ->
                shownChoices.firstOrNull { TranslationLanguages.targetCode(it.first.code) == TranslationLanguages.targetCode(code) }
            }
        } else {
            emptyList()
        }
    val selectedLabel = stringResource(R.string.player_language_selected)
    // On a TV the remote starts on the list: a focused search field would open the keyboard at once.
    val tvLayout = LocalTvLayout.current
    val firstRowFocus = remember { FocusRequester() }
    if (tvLayout) LaunchedEffect(Unit) { runCatching { firstRowFocus.requestFocus() } }

    @Composable
    fun ChoiceRow(
        choice: LanguageChoice,
        shown: String,
        tag: String,
        first: Boolean = false,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (tvLayout && first) Modifier.focusRequester(firstRowFocus) else Modifier)
                .tvFocusRing()
                .clickable { onChoice(choice) }
                .testTag(tag)
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown, modifier = Modifier.weight(1f))
            if (TranslationLanguages.targetCode(choice.code) == TranslationLanguages.targetCode(selectedCode)) {
                Text(selectedLabel, style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    @Composable
    fun GroupHeading(text: String) {
        Text(
            text,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    // A TV remote reaches the Back button more easily than a corner X.
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { if (tvLayout) Text(title) else DialogTitle(title, onClose = onDismiss) },
        text = {
            Column {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.fillMaxWidth().arrowsLeave().testTag("language_search"),
                    label = { Text(stringResource(R.string.player_search_languages)) },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                val listMaxHeight = minOf(360.dp, LocalConfiguration.current.screenHeightDp.dp * 0.45f)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = listMaxHeight)) {
                    if (recentChoices.isNotEmpty()) {
                        item(key = "recent_heading") { GroupHeading(stringResource(R.string.player_recent_languages)) }
                        itemsIndexed(recentChoices, key = { _, item -> "recent_${item.first.code}" }) { index, (choice, shown) ->
                            ChoiceRow(choice, shown, "language_recent_${testTagPrefix}_${choice.code}", first = index == 0)
                        }
                        item(key = "all_heading") { GroupHeading(stringResource(R.string.player_all_languages)) }
                    }
                    itemsIndexed(filteredChoices, key = { _, item -> item.first.code }) { index, (choice, shown) ->
                        ChoiceRow(choice, shown, "language_option_${testTagPrefix}_${choice.code}", first = index == 0 && recentChoices.isEmpty())
                    }
                    if (filteredChoices.isEmpty()) {
                        item(key = "no_match") {
                            Text(
                                stringResource(R.string.player_no_languages_found),
                                Modifier.padding(horizontal = 8.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { if (tvLayout) TextButton(onClick = onDismiss) { Text(stringResource(R.string.player_back)) } },
    )
}

/** Matches the shown (possibly localized) name, the English name, or the code, so either language finds it. */
internal fun languageChoiceMatches(
    choice: LanguageChoice,
    shownLabel: String,
    query: String,
): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    return listOfNotNull(shownLabel, choice.label, TranslationLanguages.find(choice.code)?.name, choice.code)
        .any { it.contains(needle, ignoreCase = true) }
}

/** A catalog language name in the interface language; any other label, such as a YouTube track name, stays as is. */
internal fun localizedLanguageLabel(
    code: String,
    label: String,
    interfaceLocale: Locale,
): String = if (label == TranslationLanguages.find(code)?.name) languageDisplayName(code, interfaceLocale) else label

@Composable
private fun sourceDescription(state: DualSubUiState): String {
    val interfaceLocale = currentInterfaceLocale()
    val source = state.resolvedSourceLanguage?.let { resolved ->
        if (state.loadedTrackId == MY_TRANSCRIPT_TRACK_ID) {
            return@let stringResource(R.string.my_transcript_track_label, languageDisplayName(resolved, interfaceLocale))
        }
        if (state.loadedTrackId == AI_SUBTITLE_TRACK_ID || state.loadedTrackId == SONG_LYRICS_TRACK_ID) {
            val label = if (state.loadedLyrics) R.string.ai_transcript_lyrics_track_label else R.string.ai_subtitles_track_label
            return@let stringResource(label, languageDisplayName(resolved, interfaceLocale))
        }
        val tracks = state.availableSourceLanguages
        val loaded = tracks.firstOrNull { state.loadedTrackId.isNotBlank() && it.trackId == state.loadedTrackId }
        val named = loaded ?: tracks.firstOrNull { TranslationLanguages.normalize(it.code) == TranslationLanguages.normalize(resolved) }
        // The track's own code tells Traditional Chinese from Simplified.
        panelSourceName(loaded?.code ?: resolved, named?.name, interfaceLocale)
    } ?: stringResource(R.string.player_finding_captions)
    return stringResource(R.string.player_source_to_target, source, languageDisplayName(state.targetLanguage, interfaceLocale))
}

/**
 * The video's language in the panel's title: just its name in the interface language, so "English → Vietnamese" fits
 * (owner pick 2026-12-24). Which caption track plays, with its country or "auto-generated", is in the language picker.
 * A language the app has no name for keeps YouTube's [trackName], without what follows in brackets.
 */
internal fun panelSourceName(
    code: String,
    trackName: String?,
    interfaceLocale: Locale,
): String {
    val youTubeName = trackName?.substringBefore(" (")?.trim().orEmpty()
    val unnamed = TranslationLanguages.find(code) == null
    return if (unnamed && youTubeName.isNotEmpty()) youTubeName else languageDisplayName(code, interfaceLocale)
}

/** Lets a card sent before its line had played to the end replay that line, so its sound is recorded (see [LineAudioBridge.replayForSound]). */
@Composable
private fun BindLineSoundReplay(
    webController: YouTubeWebController,
    videoId: String?,
) {
    val playing by rememberUpdatedState(videoId)
    DisposableEffect(webController) {
        val token =
            LineAudioBridge.bindReplay { word ->
                val clip = soundReplayClip(word)?.takeIf { it.videoId != null && it.videoId == playing }
                // Silent: the recorder still hears a muted page video (lion737, #81; checked on the emulator 2026-11-16).
                clip?.let { webController.replayClip(it, muted = true) }
                clip != null
            }
        onDispose { LineAudioBridge.unbindReplay(token) }
    }
}

private const val PANEL_RISE_MILLIS = 240
private const val PANEL_RISE_SHARE = 0.3f
