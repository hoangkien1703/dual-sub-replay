package com.kienhoang.dualsubreplay.ui

import android.content.res.Configuration
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningPlayerRootTest {
    @Test
    fun storedPlayerModeFallsBackToTranscriptForUnknownValues() {
        assertEquals(
            PlayerExperienceMode.TRANSCRIPT_PANEL,
            storedPlayerExperienceMode(null),
        )
        assertEquals(
            PlayerExperienceMode.TRANSCRIPT_PANEL,
            storedPlayerExperienceMode("unknown"),
        )
        assertEquals(
            PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY,
            storedPlayerExperienceMode("scroll_friendly_overlay"),
        )
    }

    @Test
    fun overlayUsesTheActiveDualSubtitle() {
        val state = DualSubUiState(
            activeVideoId = "dQw4w9WgXcQ",
            segments = listOf(
                SubtitleSegment(1, 1_000, 2_000, "First line", "Dòng đầu tiên"),
                SubtitleSegment(2, 2_000, 3_000, "Second line", null),
            ),
            currentIndex = 1,
        )

        assertEquals(
            LearningOverlayContent(
                originalText = "Second line",
                translatedText = TestUiStrings.get(R.string.player_translating),
                statusText = null,
                segment = SubtitleSegment(2, 2_000, 3_000, "Second line", null),
            ),
            learningOverlayContent(state, TestUiStrings),
        )
    }

    @Test
    fun overlayWordHighlightFollowsTheToggle() {
        val words = listOf(
            com.kienhoang.dualsubreplay.data.SubtitleWord("Second", 2_000, 2_400),
            com.kienhoang.dualsubreplay.data.SubtitleWord("line", 2_400, 3_000),
        )
        val segment = SubtitleSegment(2, 2_000, 3_000, "Second line", null, words = words)
        val baseState = DualSubUiState(
            activeVideoId = "dQw4w9WgXcQ",
            segments = listOf(segment),
            currentIndex = 0,
            activeWordIndex = 1,
        )

        assertEquals(
            1,
            learningOverlayContent(baseState, TestUiStrings)?.activeWordIndex,
        )
        assertEquals(
            -1,
            learningOverlayContent(baseState.copy(wordHighlightEnabled = false), TestUiStrings)?.activeWordIndex,
        )
    }

    @Test
    fun overlayShowsLoadingOrErrorStatusWhenNoCaptionIsActive() {
        assertEquals(
            LearningOverlayContent(null, null, "Loading captions…"),
            learningOverlayContent(
                DualSubUiState(
                    activeVideoId = "dQw4w9WgXcQ",
                    statusMessage = "Loading captions…",
                ),
                TestUiStrings,
            ),
        )
        assertEquals(
            LearningOverlayContent(null, null, "Captions unavailable"),
            learningOverlayContent(
                DualSubUiState(
                    activeVideoId = "dQw4w9WgXcQ",
                    statusMessage = "Loading captions…",
                    errorMessage = "Captions unavailable",
                ),
                TestUiStrings,
            ),
        )
        assertNull(learningOverlayContent(DualSubUiState(), TestUiStrings))
    }

    @Test
    fun betweenTwoLinesTheBoxKeepsItsPreviousAndNextButtons() {
        val waiting =
            learningOverlayContent(
                DualSubUiState(
                    activeVideoId = "dQw4w9WgXcQ",
                    segments = listOf(SubtitleSegment(1, 1_000, 2_000, "Line")),
                    currentIndex = -1,
                ),
                TestUiStrings,
            )!!
        assertEquals(TestUiStrings.get(R.string.player_waiting_next_caption), waiting.statusText)
        assertTrue(waiting.hasLineButtons())
        val loading =
            learningOverlayContent(DualSubUiState(activeVideoId = "dQw4w9WgXcQ", statusMessage = "Loading captions…"), TestUiStrings)!!
        assertFalse(loading.hasLineButtons())
    }

    @Test
    fun aLongGapSaysWhenTheCaptionsReturn() {
        val state =
            DualSubUiState(activeVideoId = "dQw4w9WgXcQ", segments = listOf(SubtitleSegment(1, 4_780_200, 4_783_200, "Line")))
        val gap = learningOverlayContent(state.withCursor(PlaybackCursor(captionGapEndMs = 4_896_800)), TestUiStrings)!!
        assertEquals(TestUiStrings.get(R.string.player_no_captions_until, "1:21:36"), gap.statusText)
        assertTrue(gap.hasLineButtons())
    }

    @Test
    fun listeningPracticeShowsTheBoxLineAsDotsUntilTappedWhileTheVideoPlays() {
        val videoId = "dQw4w9WgXcQ"
        val segment = SubtitleSegment(4, 1_000, 3_000, "So a change in leader", "Vì vậy, một sự thay đổi")
        val playing =
            DualSubUiState(
                activeVideoId = videoId,
                segments = listOf(segment),
                currentIndex = 0,
                originalVisibility = CaptionVisibility.PAUSED,
                translatedVisibility = CaptionVisibility.PAUSED,
                playbackPaused = false,
            )
        val listening = ListeningPracticeState()

        val hidden = learningOverlayContent(playing, TestUiStrings, listening)!!
        assertNull(hidden.originalText)
        assertNull(hidden.translatedText)
        assertEquals("• • • • •", hidden.hiddenLine?.dots)
        assertFalse("Fullscreen shows the box, not the bubble", hidden.isEmpty())

        hidden.hiddenLine!!.onReveal()
        assertTrue(listening.isRevealed(DictationKey(videoId, 4)))
        val shown = learningOverlayContent(playing, TestUiStrings, listening)!!
        assertEquals("So a change in leader", shown.originalText)
        assertEquals("Vì vậy, một sự thay đổi", shown.translatedText)
        assertNull(shown.hiddenLine)

        // A line set to Never stays hidden after the tap.
        val noTranslation = playing.copy(translatedVisibility = CaptionVisibility.NEVER)
        assertNull(learningOverlayContent(noTranslation, TestUiStrings, listening)!!.translatedText)
        // Paused, a line set to show, or Listen first: the usual rules.
        val paused = learningOverlayContent(playing.copy(playbackPaused = true), TestUiStrings, ListeningPracticeState())!!
        assertEquals("So a change in leader", paused.originalText)
        assertNull(paused.hiddenLine)
        val listenFirst = playing.copy(studyPlayMode = StudyPlayMode.LISTEN_FIRST)
        assertNull(learningOverlayContent(listenFirst, TestUiStrings, ListeningPracticeState())!!.hiddenLine)
    }

    @Test
    fun portraitOverlayDefaultsNearTheBottomAndStaysBounded() {
        assertEquals(84, portraitLearningOverlayTopPaddingDp(0))
        assertEquals(181, portraitLearningOverlayTopPaddingDp(393))
        assertEquals(320, portraitLearningOverlayTopPaddingDp(1_000))
        assertTrue(
            portraitLearningOverlayTopPaddingDp(393, 1f) >
                portraitLearningOverlayTopPaddingDp(393, 0f),
        )
    }

    @Test
    fun overlayPositionSliderMapsHigherToLargerBottomPadding() {
        assertEquals(180, overlayBottomPaddingDp(0f))
        assertEquals(42, overlayBottomPaddingDp(DEFAULT_OVERLAY_VERTICAL_POSITION))
        assertEquals(20, overlayBottomPaddingDp(1f))
        assertEquals(DEFAULT_OVERLAY_VERTICAL_POSITION, normalizeOverlayVerticalPosition(Float.NaN))
    }

    @Test
    fun automaticLandscapeOverlayOnlyOverridesTranscriptMode() {
        assertTrue(
            shouldUseAutomaticLandscapeOverlay(
                PlayerExperienceMode.TRANSCRIPT_PANEL,
                autoLandscape = true,
                orientation = Configuration.ORIENTATION_LANDSCAPE,
            ),
        )
        assertFalse(
            shouldUseAutomaticLandscapeOverlay(
                PlayerExperienceMode.TRANSCRIPT_PANEL,
                autoLandscape = false,
                orientation = Configuration.ORIENTATION_LANDSCAPE,
            ),
        )
        assertFalse(
            shouldUseAutomaticLandscapeOverlay(
                PlayerExperienceMode.TRANSCRIPT_PANEL,
                autoLandscape = true,
                orientation = Configuration.ORIENTATION_PORTRAIT,
            ),
        )
        assertFalse(
            shouldUseAutomaticLandscapeOverlay(
                PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY,
                autoLandscape = true,
                orientation = Configuration.ORIENTATION_LANDSCAPE,
            ),
        )
    }

    @Test
    fun overlayDragAndPlayerControlAvoidanceStayBounded() {
        assertEquals(1f, overlayPositionAfterDrag(0.8f, 100f, 100f))
        assertEquals(0f, overlayPositionAfterDrag(0.2f, -100f, 100f))
        assertEquals(0.5f, overlayPositionAfterDrag(0.5f, Float.NaN, 100f))
        assertEquals(PLAYER_CONTROLS_AVOIDANCE_LIFT_DP, playerControlsAvoidanceLiftDp(true, true))
        assertEquals(0, playerControlsAvoidanceLiftDp(true, false))
        assertEquals(0, playerControlsAvoidanceLiftDp(false, true))
    }

    @Test
    fun horizontalOverlayPositionNormalizesAndStaysCenteredByDefault() {
        assertEquals(DEFAULT_OVERLAY_HORIZONTAL_POSITION, normalizeOverlayHorizontalPosition(Float.NaN))
        assertEquals(0f, normalizeOverlayHorizontalPosition(-3f))
        assertEquals(1f, normalizeOverlayHorizontalPosition(7f))
        assertEquals(-1f, overlayHorizontalShiftFraction(0f))
        assertEquals(0f, overlayHorizontalShiftFraction(0.5f))
        assertEquals(1f, overlayHorizontalShiftFraction(1f))
    }

    @Test
    fun horizontalOverlayShiftKeepsTheBoxFullyOnScreen() {
        // Degenerate sizes never shift the box.
        assertEquals(0, overlayHorizontalShiftPx(1f, 0, 0))
        assertEquals(0, overlayHorizontalShiftPx(1f, 400, 400))
        val halfFreeSpace = (800 - 300) / 2
        assertEquals(halfFreeSpace, overlayHorizontalShiftPx(1f, 800, 300))
        assertEquals(-halfFreeSpace, overlayHorizontalShiftPx(-1f, 800, 300))
        assertEquals(0, overlayHorizontalShiftPx(0f, 800, 300))
        // Out-of-range fractions are clamped instead of pushing the box off screen.
        assertEquals(halfFreeSpace, overlayHorizontalShiftPx(9f, 800, 300))
    }

    @Test
    fun fullscreenLandscapeStartsNearTheTopButKeepsDraggedPositions() {
        assertEquals(
            FULLSCREEN_LANDSCAPE_DEFAULT_OVERLAY_VERTICAL_POSITION,
            fullscreenOverlayVerticalPosition(
                DEFAULT_OVERLAY_VERTICAL_POSITION,
                Configuration.ORIENTATION_LANDSCAPE,
            ),
            0f,
        )
        assertEquals(
            DEFAULT_OVERLAY_VERTICAL_POSITION,
            fullscreenOverlayVerticalPosition(
                DEFAULT_OVERLAY_VERTICAL_POSITION,
                Configuration.ORIENTATION_PORTRAIT,
            ),
            0f,
        )
        assertEquals(
            0.37f,
            fullscreenOverlayVerticalPosition(0.37f, Configuration.ORIENTATION_LANDSCAPE),
            0f,
        )
        assertTrue(
            FULLSCREEN_LANDSCAPE_DEFAULT_OVERLAY_VERTICAL_POSITION <
                DEFAULT_OVERLAY_VERTICAL_POSITION,
        )
    }

    @Test
    fun fullscreenOverlayCanTravelFromTopToBottom() {
        val screenHeight = 800
        val top = fullscreenOverlayBottomPaddingDp(0f, screenHeight)
        val bottom = fullscreenOverlayBottomPaddingDp(1f, screenHeight)
        assertTrue("position 0 should reach the top", top >= screenHeight - FULLSCREEN_OVERLAY_ESTIMATED_HEIGHT_DP - 60)
        assertEquals(0, bottom)
        assertTrue(
            fullscreenOverlayBottomPaddingDp(0.4f, screenHeight) >
                fullscreenOverlayBottomPaddingDp(0.6f, screenHeight),
        )
        // Player-control avoidance lifts the box but clamps at the top edge.
        assertTrue(fullscreenOverlayBottomPaddingDp(1f, screenHeight, PLAYER_CONTROLS_AVOIDANCE_LIFT_DP) >= 0)
        assertEquals(
            fullscreenOverlayDragTravelDp(screenHeight),
            fullscreenOverlayBottomPaddingWithControlsDp(
                position = 0f,
                screenHeightDp = screenHeight,
                controlsLiftDp = PLAYER_CONTROLS_AVOIDANCE_LIFT_DP,
            ),
        )
    }

    @Test
    fun fullscreenDragTravelMatchesVisibleVerticalTravel() {
        assertEquals(712, fullscreenOverlayDragTravelDp(800))
        assertEquals(152, fullscreenOverlayDragTravelDp(240))
    }

    @Test
    fun captionSuppressionIsOriginCheckedAndReversible() {
        val hidden = webCaptionVisibilityScript(PageCaptions.HIDDEN)
        val restored = webCaptionVisibilityScript(PageCaptions.SHOWN)

        assertTrue(hidden.contains("window.location.protocol !== 'https:'"))
        assertTrue(hidden.contains("host.endsWith('.youtube.com')"))
        assertTrue(hidden.contains(YOUTUBE_CAPTION_STYLE_ID))
        assertTrue(hidden.contains("visibility: hidden !important"))
        assertTrue(restored.contains("existing.remove()"))
    }

    @Test
    fun portraitOverlayTopPaddingAllowsFullVerticalTravelWhenUnlocked() {
        val screenWidth = 360
        val screenHeight = 800

        val lockedTop = portraitLearningOverlayTopPaddingDp(screenWidth, position = 0f, screenHeightDp = screenHeight, lockToVideo = true)
        val lockedBottom = portraitLearningOverlayTopPaddingDp(screenWidth, position = 1f, screenHeightDp = screenHeight, lockToVideo = true)
        assertTrue(lockedTop >= 84)
        assertTrue(lockedBottom <= 320)

        val unlockedTop = portraitLearningOverlayTopPaddingDp(screenWidth, position = 0f, screenHeightDp = screenHeight, lockToVideo = false)
        val unlockedBottom = portraitLearningOverlayTopPaddingDp(screenWidth, position = 1f, screenHeightDp = screenHeight, lockToVideo = false)
        assertEquals(84, unlockedTop)
        assertTrue("Unlocked bottom padding should reach lower screen area, was $unlockedBottom", unlockedBottom > 600)
    }

    @Test
    fun portraitTravelMatchesPlacementAndReversesAtTheTabletCap() {
        for (locked in listOf(true, false)) {
            val range = portraitOverlayRange(393, 786, locked)
            val moved = overlayPositionAfterDrag(0.5f, -40f, range.travelDp)
            val start = portraitLearningOverlayTopPaddingDp(393, 0.5f, 786, locked)
            assertEquals(start - 40, portraitLearningOverlayTopPaddingDp(393, moved, 786, locked))
        }
        val tablet = portraitOverlayRange(1_000, 1_400, true)
        val up = overlayPositionAfterDrag(tablet.lastPosition, -20f, tablet.travelDp)
        assertEquals(300, portraitLearningOverlayTopPaddingDp(1_000, up, 1_400, true))
        assertEquals(0f, portraitOverlayRange(150, 300, true).travelDp, 0f)
    }
}
