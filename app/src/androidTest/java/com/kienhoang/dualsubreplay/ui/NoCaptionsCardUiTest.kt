package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiProvider
import com.kienhoang.dualsubreplay.assistant.AiSavedKey
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The panel for a video YouTube has no captions for (owner pick 2026-11-08), in each of its states. */
class NoCaptionsCardUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var made = 0
    private var lyricsAsked = 0
    private var settingsOpened = 0
    private var stoppedListening = 0
    private val actions =
        AiSubtitleActions(
            make = { made++ },
            openAiSettings = { settingsOpened++ },
            findLyrics = { lyricsAsked++ },
            stopListening = { stoppedListening++ },
        )
    private val videoId = "yjsAuMiLc_A"

    private val noCaptions =
        DualSubUiState(
            activeVideoId = videoId,
            liveFallback = true,
            noCaptions = true,
            fullTranscriptProblem =
                "Full transcript: YouTube lists no captions for this video.\n" +
                    "App download: This video does not provide a public caption track.",
        )

    /** Saves the panel as drawn; a whole-screen capture can run before the frame is on screen and come out blank. */
    private fun saveEvidence(name: String) = saveUiEvidence(name, composeRule.onNodeWithTag(PANEL).captureToImage())

    /** Draws [content] the way the app's subtitle panel does: on its Surface, so text gets the panel's colour. */
    @Composable
    private fun AppPanel(content: @Composable () -> Unit) {
        Surface(
            modifier = Modifier.fillMaxWidth().systemBarsPadding().testTag(PANEL),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Box(Modifier.padding(16.dp)) { content() }
        }
    }

    private fun showPanel(state: DualSubUiState) {
        composeRule.setContent {
            DualSubTheme {
                CompositionLocalProvider(LocalAiSubtitleActions provides actions) {
                    AppPanel {
                        Box(Modifier.fillMaxWidth().height(420.dp)) {
                            LiveSubtitlePanel(state, onRetry = {}, onWordClick = {})
                        }
                    }
                }
            }
        }
    }

    private fun showCard(
        status: AiSubtitleStatus?,
        geminiReady: Boolean,
        song: Boolean = false,
    ) {
        composeRule.setContent {
            DualSubTheme {
                AppPanel { NoCaptionsCard(status, geminiReady, actions, song) }
            }
        }
    }

    /** Draws the box over the video the way the player does, on a dark stand-in for the video. */
    private fun showOverlay(
        state: DualSubUiState,
        geminiReady: Boolean,
        onAction: () -> Unit = {},
    ) {
        composeRule.setContent {
            DualSubTheme {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .systemBarsPadding()
                        .height(240.dp)
                        .background(Color(0xFF263238))
                        .testTag(PANEL),
                ) {
                    val action = noCaptionsOverlayAction(state, geminiReady)
                    LearningSubtitleOverlay(
                        content = learningOverlayContent(state)!!.copy(noCaptionsAction = action),
                        fontScale = 1f,
                        orientation = Configuration.ORIENTATION_PORTRAIT,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 18.dp),
                        onSettings = {},
                        onRetryTranscript =
                            if (action != null) {
                                onAction
                            } else if (showsOverlayRetry(state)) {
                                ({})
                            } else {
                                null
                            },
                        onClose = {},
                    )
                }
            }
        }
    }

    @Test
    fun theBoxOverTheVideoSaysThereAreNoCaptionsAndOffersAKey() {
        var tapped = 0
        showOverlay(noCaptions.copy(statusMessage = "Waiting for YouTube captions and their language."), geminiReady = false) { tapped++ }
        composeRule.onNodeWithText("not even automatic ones", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Waiting for YouTube captions", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Live subtitles", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Retry full transcript").assertDoesNotExist()
        composeRule.onNodeWithText("Add a free Gemini key", useUnmergedTree = true).assertIsDisplayed()
        saveEvidence("overlay-no-captions-add-key")
        composeRule.onNodeWithTag("overlay_no_captions_action").performClick()
        assertEquals(1, tapped)
    }

    @Test
    fun theBoxOverTheVideoMakesAiSubtitlesWithAKey() {
        showOverlay(noCaptions, geminiReady = true)
        composeRule.onNodeWithText("Make subtitles with AI", useUnmergedTree = true).assertIsDisplayed()
        saveEvidence("overlay-no-captions-make")
    }

    @Test
    fun theBoxOverTheVideoShowsHowFarAiSubtitlesAre() {
        showOverlay(
            noCaptions.copy(aiSubtitles = AiSubtitleStatus(videoId, working = true, doneMs = 300_000, totalMs = 564_000)),
            geminiReady = true,
        )
        composeRule.onNodeWithText("Making subtitles with AI… 5:00 of 9:24").assertIsDisplayed()
        composeRule.onNodeWithTag("overlay_no_captions_action").assertDoesNotExist()
        saveEvidence("overlay-no-captions-making")
    }

    @Test
    fun withoutAGeminiKeyTheButtonOpensAiSettings() {
        showPanel(noCaptions)
        composeRule.onNodeWithText("No subtitles on YouTube").assertIsDisplayed()
        composeRule.onNodeWithText("not even automatic ones", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Waiting for YouTube captions", substring = true).assertDoesNotExist()
        saveEvidence("no-captions-add-key")
        composeRule.onNodeWithTag("ai_subtitles_add_key").performClick()
        assertEquals(1, settingsOpened)
        assertEquals(0, made)
    }

    @Test
    fun withAGeminiKeyTheButtonMakesSubtitles() {
        showCard(status = null, geminiReady = true)
        composeRule.onNodeWithText("Make subtitles with AI").assertIsDisplayed()
        saveEvidence("no-captions-make")
        composeRule.onNodeWithTag("ai_subtitles_make").performClick()
        assertEquals(1, made)
    }

    @Test
    fun aSongWithoutCaptionsLooksForFreeLyricsFirst() {
        // A lyric video with the words burned in (owner's report 2026-11-25): no AI until free lyrics fail.
        showCard(status = null, geminiReady = true, song = true)
        composeRule.onNodeWithText("Get real lyrics").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_subtitles_make").assertDoesNotExist()
        saveEvidence("no-captions-song")
        composeRule.onNodeWithTag("ai_subtitles_find_lyrics").performClick()
        assertEquals(1, lyricsAsked)
        assertEquals(0, made)
    }

    @Test
    fun aSongWithNoFreeLyricsOffersAiOnATap() {
        showCard(AiSubtitleStatus(videoId, working = false, problem = AiSubtitleProblem.NO_FREE_LYRICS), geminiReady = true, song = true)
        composeRule.onNodeWithText("No free synced lyrics match this video.").assertIsDisplayed()
        composeRule.onNodeWithText("Write lyrics with AI").assertIsDisplayed()
        saveEvidence("no-captions-song-no-lyrics")
        composeRule.onNodeWithTag("ai_subtitles_make").performClick()
        assertEquals(1, made)
    }

    @Test
    fun progressShowsHowMuchIsDone() {
        showCard(AiSubtitleStatus(videoId, working = true, doneMs = 300_000, totalMs = 564_000), geminiReady = true)
        composeRule.onNodeWithText("Making subtitles with AI… 5:00 of 9:24").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_subtitles_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_subtitles_make").assertDoesNotExist()
        saveEvidence("no-captions-making")
    }

    @Test
    fun aProblemOffersTryAgain() {
        showCard(AiSubtitleStatus(videoId, working = false, problem = AiSubtitleProblem.LIMIT), geminiReady = true)
        composeRule.onNodeWithTag("ai_subtitles_problem").assertIsDisplayed()
        composeRule.onNodeWithText("Try again").assertIsDisplayed()
        saveEvidence("no-captions-problem")
    }

    @Test
    fun otherFailuresStillShowLiveSubtitles() {
        showPanel(noCaptions.copy(noCaptions = false))
        composeRule.onNodeWithTag("no_captions_card").assertDoesNotExist()
    }

    @Test
    fun aLiveStreamWithoutCaptionsOffersNoAiButton() {
        showPanel(
            noCaptions.copy(
                liveStream = true,
                fullTranscriptProblem =
                    "Full transcript: YouTube lists no captions for this video.\n" +
                        "Page check: player details 0 tracks, captions menu 0, downloaded 0",
            ),
        )
        composeRule.onNodeWithText("No captions on this live stream").assertIsDisplayed()
        composeRule.onNodeWithTag("live_no_captions_card").assertIsDisplayed()
        composeRule.onNodeWithTag("ai_subtitles_add_key").assertDoesNotExist()
        composeRule.onNodeWithTag("ai_subtitles_make").assertDoesNotExist()
        saveEvidence("no-captions-live-stream")
    }

    @Test
    fun liveStreamCaptionsWinOverTheNoCaptionsCard() {
        // ABC News Live sends TV-style captions inside the video: no track, but the player draws them.
        showPanel(
            noCaptions.copy(
                liveStream = true,
                liveOriginal = "Daily on ABC news live.",
                liveTranslated = "Hằng ngày trên ABC News Live.",
                resolvedSourceLanguage = "en",
                targetLanguage = "vi",
            ),
        )
        composeRule.onNodeWithTag("live_no_captions_card").assertDoesNotExist()
        composeRule.onNodeWithTag("no_captions_card").assertDoesNotExist()
        composeRule.onNodeWithText("Hằng ngày trên ABC News Live.").assertIsDisplayed()
        saveEvidence("live-stream-captions")
    }

    @Test
    fun thePanelOffersToReadTheTextOnTheVideo() {
        var read = 0
        composeRule.setContent {
            DualSubTheme {
                CompositionLocalProvider(
                    LocalAiSubtitleActions provides AiSubtitleActions(make = {}, openAiSettings = {}, readScreenText = { read++ }),
                ) {
                    AppPanel {
                        Box(Modifier.fillMaxWidth().height(420.dp)) {
                            LiveSubtitlePanel(noCaptions, onRetry = {}, onWordClick = {})
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithText("Read the text on the video", useUnmergedTree = true).assertIsDisplayed()
        saveEvidence("no-captions-read-screen-text")
        composeRule.onNodeWithTag("read_screen_text").performClick()
        assertEquals(1, read)
    }

    @Test
    fun whileReadingThePanelWaitsForTextAndThenShowsTheLine() {
        val reading = noCaptions.copy(screenText = ScreenTextStatus(videoId, ScreenTextPhase.READING))
        showPanel(reading)
        composeRule.onNodeWithText("Text on the video").assertIsDisplayed()
        composeRule.onNodeWithText("Reading the text on the video…").assertIsDisplayed()
        composeRule.onNodeWithText("No subtitles on YouTube").assertDoesNotExist()
        composeRule.onNodeWithText("Retry full transcript").assertDoesNotExist()
        saveEvidence("screen-text-reading")
    }

    @Test
    fun theBoxOverTheVideoOffersToReadTheText() {
        composeRule.setContent {
            DualSubTheme {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .systemBarsPadding()
                        .height(260.dp)
                        .background(Color(0xFF263238))
                        .testTag(PANEL),
                ) {
                    LearningSubtitleOverlay(
                        content =
                            learningOverlayContent(noCaptions)!!.copy(
                                noCaptionsAction = NoCaptionsOverlayAction.ADD_GEMINI_KEY,
                                onReadScreenText = {},
                            ),
                        fontScale = 1f,
                        orientation = Configuration.ORIENTATION_PORTRAIT,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 18.dp),
                        onSettings = {},
                        onRetryTranscript = {},
                        onClose = {},
                    )
                }
            }
        }
        composeRule.onNodeWithText("Read the text on the video", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Add a free Gemini key", useUnmergedTree = true).assertIsDisplayed()
        saveEvidence("overlay-read-screen-text")
    }

    @Test
    fun aLiveStreamWithoutCaptionsOffersAiLiveCaptionsWithAKey() {
        var listened = 0
        showLiveOffer(geminiKey = true, problem = null) { listened++ }
        composeRule.onNodeWithTag("live_no_captions_card").assertIsDisplayed()
        composeRule.onNodeWithTag("live_audio_listen").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("live_audio_add_key").assertDoesNotExist()
        assertEquals(1, listened)
        saveEvidence("no-captions-live-ai-captions")
    }

    @Test
    fun aLiveStreamWithoutAKeyOffersLiveCaptionsOnThisPhone() {
        // Owner pick 2026-12-14: one Start live captions; with no Gemini key the phone writes them.
        var listened = 0
        showLiveOffer(geminiKey = false, problem = null) { listened++ }
        composeRule.onNodeWithTag("live_audio_add_key").assertDoesNotExist()
        composeRule.onNodeWithTag("live_audio_note_device").assertIsDisplayed()
        composeRule.onNodeWithText("Start live captions").assertIsDisplayed()
        composeRule.onNodeWithTag("live_audio_listen").performClick()
        assertEquals(1, listened)
        saveEvidence("no-captions-live-captions-on-this-phone")
    }

    @Test
    fun geminiPickedInSettingsWithoutAKeyAsksForOne() {
        useLiveCaptionsEngine(LiveCaptionsEngineChoice.GEMINI)
        showLiveOffer(geminiKey = false, problem = null) {}
        composeRule.onNodeWithTag("live_audio_listen").assertDoesNotExist()
        composeRule.onNodeWithTag("live_audio_add_key").assertIsDisplayed().performClick()
        assertEquals(1, settingsOpened)
        saveEvidence("no-captions-live-ai-captions-add-key")
    }

    @Test
    fun liveCaptionsOnThisPhoneThatStoppedSaySo() {
        showLiveOffer(geminiKey = false, problem = AiSubtitleProblem.FAILED, problemEngine = LiveCaptionsEngine.DEVICE) {}
        composeRule.onNodeWithText("Speech recognition on this phone stopped.").assertIsDisplayed()
        composeRule.onNodeWithTag("live_audio_listen").assertIsDisplayed()
        saveEvidence("live-captions-on-this-phone-stopped")
    }

    @Test
    fun aiLiveCaptionsThatStoppedSayWhyAndOfferATry() {
        showLiveOffer(geminiKey = true, problem = AiSubtitleProblem.VIDEO_UNAVAILABLE) {}
        composeRule.onNodeWithText("can't use live transcription", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("live_audio_listen").assertIsDisplayed()
        saveEvidence("no-captions-live-ai-captions-problem")
    }

    @Test
    fun theLivePanelShowsGeminiListeningWithoutAStopButton() {
        showPanel(
            noCaptions.copy(
                liveStream = true,
                liveAudio = LiveAudioCaptionStatus(videoId, LiveAudioPhase.LISTENING),
            ),
        )
        composeRule.onNodeWithText("Live captions").assertIsDisplayed()
        composeRule.onNodeWithText("Listening to the video…").assertIsDisplayed()
        // Owner ask 2026-12-12: no Stop button; pausing the video pauses them, the panel's X ends them.
        composeRule.onNodeWithText("Stop AI captions").assertDoesNotExist()
        composeRule.onNodeWithTag("live_audio_paused").assertDoesNotExist()
        composeRule.onNodeWithTag("live_no_captions_card").assertDoesNotExist()
        saveEvidence("live-ai-captions-listening")
    }

    @Test
    fun aiLiveCaptionsSayReconnectingWhileGeminiIsBusyAndKeepTheirSentences() {
        showPanel(
            noCaptions.copy(
                noCaptions = false,
                liveStream = true,
                liveAudio = LiveAudioCaptionStatus(videoId, LiveAudioPhase.LISTENING, retrying = true),
                liveOriginal = "Good morning everyone.",
                liveTranslated = "Chào buổi sáng mọi người.",
                resolvedSourceLanguage = "en",
                targetLanguage = "vi",
                liveSentences =
                    listOf(
                        LiveSentenceLine(1, "Welcome back to the stream.", "Chào mừng trở lại buổi phát trực tiếp.", mediaTimeMs = 12_000L),
                    ),
            ),
        )
        // Owner ask 2026-12-12: a busy Gemini is tried again quietly, no error screen.
        composeRule.onNodeWithTag("live_audio_retrying").assertIsDisplayed()
        composeRule.onNodeWithTag("live_audio_stopped").assertDoesNotExist()
        composeRule.onNodeWithText("Welcome back to the stream.").assertIsDisplayed()
        saveEvidence("live-ai-captions-reconnecting")
    }

    @Test
    fun aiLiveCaptionsSayPausedWhileTheVideoIsPausedAndKeepTheirSentences() {
        showPanel(
            noCaptions.copy(
                noCaptions = false,
                liveStream = true,
                playbackPaused = true,
                liveAudio = LiveAudioCaptionStatus(videoId, LiveAudioPhase.LISTENING),
                liveOriginal = "Good morning everyone.",
                liveTranslated = "Chào buổi sáng mọi người.",
                resolvedSourceLanguage = "en",
                targetLanguage = "vi",
                liveSentences =
                    listOf(
                        LiveSentenceLine(1, "Welcome back to the stream.", "Chào mừng trở lại buổi phát trực tiếp.", mediaTimeMs = 12_000L),
                        LiveSentenceLine(2, "Good morning everyone.", "Chào buổi sáng mọi người.", mediaTimeMs = 18_000L),
                    ),
            ),
        )
        composeRule.onNodeWithTag("live_audio_paused").assertIsDisplayed()
        composeRule.onNodeWithText("Listening to the video…").assertDoesNotExist()
        composeRule.onNodeWithText("Welcome back to the stream.").assertIsDisplayed()
        saveEvidence("live-ai-captions-paused")
    }

    @Test
    fun aiLiveCaptionsThatStoppedShowWhyAndTheWayBackToCaptions() {
        showPanel(
            noCaptions.copy(
                noCaptions = false,
                liveAudio =
                    LiveAudioCaptionStatus(
                        videoId,
                        LiveAudioPhase.PROBLEM,
                        AiSubtitleProblem.NO_SPEECH,
                        detail = "page sound: no recorder",
                    ),
            ),
        )
        composeRule.onNodeWithTag("live_audio_stopped").assertIsDisplayed()
        composeRule.onNodeWithText("Live captions").assertIsDisplayed()
        composeRule.onNodeWithText("page sound: no recorder").assertIsDisplayed()
        composeRule.onNodeWithTag("live_audio_back").assertIsDisplayed().performClick()
        assertEquals(1, stoppedListening)
        saveEvidence("live-ai-captions-stopped")
    }

    @Test
    fun liveTranscriptShowsTheLiveLineOnceAboveEarlierSentencesWithDvrSeek() {
        var soughtMs = -1L
        val state =
            noCaptions.copy(
                noCaptions = false,
                liveStream = true,
                liveAudio = LiveAudioCaptionStatus(videoId, LiveAudioPhase.LISTENING),
                liveOriginal = "Good morning everyone. Today we are",
                liveTranslated = "Chào buổi sáng mọi người.",
                liveTentativeStart = "Good morning everyone. ".length,
                resolvedSourceLanguage = "en",
                targetLanguage = "vi",
                liveSentences =
                    listOf(
                        LiveSentenceLine(1, "Welcome back to the stream.", "Chào mừng trở lại buổi phát trực tiếp.", mediaTimeMs = 12_000L),
                        LiveSentenceLine(2, "Good morning everyone.", "Chào buổi sáng mọi người.", mediaTimeMs = 18_000L),
                    ),
            )
        composeRule.setContent {
            DualSubTheme {
                CompositionLocalProvider(LocalAiSubtitleActions provides actions) {
                    AppPanel {
                        Box(Modifier.fillMaxWidth().height(420.dp)) {
                            LiveSubtitlePanel(state, onRetry = {}, onWordClick = {}, onSeekMs = { soughtMs = it })
                        }
                    }
                }
            }
        }
        saveEvidence("live-ai-captions-transcript")
        // Owner asks 2026-12-12: no Copy button; the heading stays so the list reads newest first;
        // the sentence on the live line shows only there.
        composeRule.onNodeWithText("Earlier sentences").assertIsDisplayed()
        composeRule.onNodeWithText("Copy").assertDoesNotExist()
        composeRule.onNodeWithText("Welcome back to the stream.").assertIsDisplayed()
        composeRule.onAllNodesWithText("Good morning everyone.").assertCountEquals(0)
        val replayButtons = composeRule.onAllNodesWithContentDescription("Replay this paragraph", useUnmergedTree = true)
        replayButtons.assertCountEquals(1)
        replayButtons[0].performClick()
        assertEquals(12_000L, soughtMs)
    }

    @Test
    fun liveTranscriptLooksReadableOnLightTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val prefs = instrumentation.targetContext.getSharedPreferences("dual_sub_preferences", 0)
        val previous = prefs.getString(APP_COLOR_THEME_PREFERENCE, null)
        val editor = prefs.edit()
        editor.putString(APP_COLOR_THEME_PREFERENCE, "light")
        editor.commit()
        try {
            composeRule.setContent {
                DualSubTheme {
                    CompositionLocalProvider(LocalAiSubtitleActions provides actions) {
                        AppPanel {
                            Box(Modifier.fillMaxWidth().height(420.dp)) {
                                LiveSubtitlePanel(
                                    noCaptions.copy(
                                        noCaptions = false,
                                        liveStream = true,
                                        liveAudio = LiveAudioCaptionStatus(videoId, LiveAudioPhase.LISTENING),
                                        liveOriginal = "Good morning everyone. Today we are",
                                        liveTranslated = "Chào buổi sáng mọi người.",
                                        liveTentativeStart = "Good morning everyone. ".length,
                                        resolvedSourceLanguage = "en",
                                        targetLanguage = "vi",
                                        liveSentences =
                                            listOf(
                                                LiveSentenceLine(
                                                    1,
                                                    "Welcome back to the stream.",
                                                    "Chào mừng trở lại buổi phát trực tiếp.",
                                                    mediaTimeMs = 12_000L,
                                                ),
                                                LiveSentenceLine(
                                                    2,
                                                    "Good morning everyone.",
                                                    "Chào buổi sáng mọi người.",
                                                    mediaTimeMs = 18_000L,
                                                ),
                                            ),
                                    ),
                                    onRetry = {},
                                    onWordClick = {},
                                    onSeekMs = {},
                                )
                            }
                        }
                    }
                }
            }
            composeRule.onNodeWithText("Welcome back to the stream.").assertIsDisplayed()
            saveEvidence("live-ai-captions-transcript-light")
        } finally {
            val restore = prefs.edit()
            if (previous == null) restore.remove(APP_COLOR_THEME_PREFERENCE) else restore.putString(APP_COLOR_THEME_PREFERENCE, previous)
            restore.commit()
        }
    }

    @Test
    fun theBoxOverTheVideoShowsLiveWordByWordTentativeCaptions() {
        showOverlay(
            noCaptions.copy(
                noCaptions = false,
                liveStream = true,
                liveAudio = LiveAudioCaptionStatus(videoId, LiveAudioPhase.LISTENING),
                liveOriginal = "Good morning everyone. Today we are",
                liveTranslated = "Chào buổi sáng mọi người.",
                liveTentativeStart = "Good morning everyone. ".length,
                resolvedSourceLanguage = "en",
                targetLanguage = "vi",
            ),
            geminiReady = true,
        )
        composeRule.onNodeWithText("Good morning everyone. Today we are").assertIsDisplayed()
        composeRule.onNodeWithText("Chào buổi sáng mọi người.").assertIsDisplayed()
        saveEvidence("overlay-live-word-by-word")
    }

    /** The live stream card with the AI live captions offer, as the panel shows it in the GitHub build. */
    private fun showLiveOffer(
        geminiKey: Boolean,
        problem: AiSubtitleProblem?,
        problemEngine: LiveCaptionsEngine = LiveCaptionsEngine.GEMINI,
        listen: () -> Unit,
    ) {
        val keys = if (geminiKey) mapOf(AiProvider.GEMINI to listOf(AiSavedKey("test", "1234"))) else emptyMap()
        val assistant = MutableStateFlow(AiAssistantUiState(keys = keys))
        composeRule.setContent {
            DualSubTheme {
                AppPanel {
                    LiveStreamNoCaptionsCard {
                        LiveAudioCaptionOffer(
                            assistant,
                            listen = listen,
                            openAiSettings = { settingsOpened++ },
                            problem = problem,
                            problemEngine = problemEngine,
                        )
                    }
                }
            }
        }
    }

    private fun useLiveCaptionsEngine(choice: LiveCaptionsEngineChoice) {
        studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext)
            .edit()
            .putString(LIVE_CAPTIONS_ENGINE_PREFERENCE, choice.key)
            .commit()
    }

    @After
    fun resetLiveCaptionsEngine() {
        studyPreferences(InstrumentationRegistry.getInstrumentation().targetContext)
            .edit()
            .remove(LIVE_CAPTIONS_ENGINE_PREFERENCE)
            .commit()
    }

    private companion object {
        const val PANEL = "no_captions_test_panel"
    }
}
