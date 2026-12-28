package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiAssistantViewModel
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal const val PLAYER_EXPERIENCE_MODE_PREFERENCE = "player_experience_mode"
internal const val AUTO_OVERLAY_FULLSCREEN_PREFERENCE = "auto_overlay_fullscreen"
internal const val AUTO_OVERLAY_LANDSCAPE_PREFERENCE = "auto_overlay_landscape"
internal const val AUTO_OVERLAY_SHORTS_PREFERENCE = "auto_overlay_shorts"
internal const val AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE = "auto_avoid_player_controls"
internal const val REMEMBER_OVERLAY_POSITION_PREFERENCE = "remember_overlay_position"
internal const val OVERLAY_VERTICAL_POSITION_PREFERENCE = "overlay_vertical_position"

// A new key since the fullscreen box got narrower (2026-10-26): sideways positions saved for
// the wide box would now park it far off to one side, so everyone starts centered once.
internal const val OVERLAY_HORIZONTAL_POSITION_PREFERENCE = "overlay_side_position"

internal const val MOVABLE_OVERLAY_PREFERENCE = "movable_subtitle_box"

/** Where the overlay and the CC button were dragged; forgotten when "Remember dragged position" turns off. */
internal val REMEMBERED_POSITION_PREFERENCES =
    listOf(
        OVERLAY_VERTICAL_POSITION_PREFERENCE,
        OVERLAY_HORIZONTAL_POSITION_PREFERENCE,
        COLLAPSED_CC_HORIZONTAL_POSITION_PREFERENCE,
        COLLAPSED_CC_VERTICAL_POSITION_PREFERENCE,
        FULLSCREEN_OVERLAY_VERTICAL_POSITION_PREFERENCE,
        FULLSCREEN_OVERLAY_HORIZONTAL_POSITION_PREFERENCE,
    )
internal const val DEFAULT_OVERLAY_VERTICAL_POSITION = 0.86f
internal const val FULLSCREEN_LANDSCAPE_DEFAULT_OVERLAY_VERTICAL_POSITION = 0.08f
internal const val DEFAULT_OVERLAY_HORIZONTAL_POSITION = 0.5f
internal const val FULLSCREEN_OVERLAY_ESTIMATED_HEIGHT_DP = 88

/** Like YouTube's captions, the fullscreen box is only as wide as its text, up to this much of the screen. */
internal const val FULLSCREEN_OVERLAY_MAX_WIDTH_FRACTION = 0.80f

/** The box on the video outside fullscreen also fits its text, up to the width it always had. */
internal const val OVERLAY_MAX_WIDTH_FRACTION = 0.90f
private const val OVERLAY_LINE_BUTTON_DP = 44
internal const val OVERLAY_MAX_WIDTH_DP = 720

/** Widest the fullscreen box's lines may be, leaving room for its padding and any shown buttons. */
internal fun fullscreenOverlayTextMaxWidthDp(
    screenWidthDp: Int,
    lineButtonsVisible: Boolean = false,
    widthFraction: Float = FULLSCREEN_OVERLAY_MAX_WIDTH_FRACTION,
): Int {
    // Round the maximum down. The two horizontal paddings can each round up to a whole pixel.
    val box = (screenWidthDp * widthFraction).toInt().coerceAtMost(OVERLAY_MAX_WIDTH_DP)
    val lineButtons = if (lineButtonsVisible) 2 * OVERLAY_LINE_BUTTON_DP else 0
    return (box - 28 - lineButtons).coerceAtLeast(80)
}

/** A YouTube Shorts page (youtube.com/shorts/ID), where the tall video fills the screen. */
internal fun isShortsPageUrl(url: String?): Boolean {
    val uri = url?.let { runCatching { java.net.URI(it) }.getOrNull() } ?: return false
    val host = uri.host?.lowercase() ?: return false
    if (host != "youtube.com" && !host.endsWith(".youtube.com")) return false
    return uri.path.orEmpty().startsWith("/shorts/")
}

/** Settings → Use overlay on Shorts: the panel steps aside while a Short plays, like in fullscreen. */
internal fun shouldUseAutomaticShortsOverlay(
    mode: PlayerExperienceMode,
    autoShorts: Boolean,
    url: String?,
): Boolean = mode == PlayerExperienceMode.TRANSCRIPT_PANEL && autoShorts && isShortsPageUrl(url)

internal const val PLAYER_CONTROLS_AVOIDANCE_LIFT_DP = 88

enum class PlayerExperienceMode(
    val storageValue: String,
) {
    TRANSCRIPT_PANEL("transcript_panel"),
    SCROLL_FRIENDLY_OVERLAY("scroll_friendly_overlay"),
}

internal fun storedPlayerExperienceMode(raw: String?): PlayerExperienceMode =
    PlayerExperienceMode.entries.firstOrNull { it.storageValue == raw }
        ?: PlayerExperienceMode.TRANSCRIPT_PANEL

internal fun normalizeOverlayVerticalPosition(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0f, 1f) else DEFAULT_OVERLAY_VERTICAL_POSITION

/**
 * The regular overlay keeps its lower default, while fullscreen landscape starts
 * near the top unless the user has moved it away from that default.
 */
internal fun fullscreenOverlayVerticalPosition(
    position: Float,
    orientation: Int,
): Float {
    val normalized = normalizeOverlayVerticalPosition(position)
    return if (
        orientation == Configuration.ORIENTATION_LANDSCAPE &&
        normalized == DEFAULT_OVERLAY_VERTICAL_POSITION
    ) {
        FULLSCREEN_LANDSCAPE_DEFAULT_OVERLAY_VERTICAL_POSITION
    } else {
        normalized
    }
}

/** 0 = higher, 1 = lower. */
internal fun overlayBottomPaddingDp(position: Float): Int {
    val normalized = normalizeOverlayVerticalPosition(position)
    return (180f - normalized * 160f).roundToInt()
}

internal fun overlayPositionAfterDrag(
    currentPosition: Float,
    deltaPx: Float,
    dragTravelPx: Float,
): Float {
    if (!deltaPx.isFinite() || !dragTravelPx.isFinite() || dragTravelPx <= 0f) {
        return normalizeOverlayVerticalPosition(currentPosition)
    }
    return normalizeOverlayVerticalPosition(currentPosition + deltaPx / dragTravelPx)
}

/** 0 = far left, 0.5 = centered, 1 = far right. */
internal fun normalizeOverlayHorizontalPosition(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0f, 1f) else DEFAULT_OVERLAY_HORIZONTAL_POSITION

/** -1 = far left … 0 = centered … 1 = far right. */
internal fun overlayHorizontalShiftFraction(position: Float): Float = normalizeOverlayHorizontalPosition(position) * 2f - 1f

/** Pixel shift that keeps the whole box on screen while honoring the chosen side. */
internal fun overlayHorizontalShiftPx(
    shiftFraction: Float,
    parentWidthPx: Int,
    selfWidthPx: Int,
): Int {
    if (parentWidthPx <= 0 || selfWidthPx <= 0 || selfWidthPx >= parentWidthPx) return 0
    val freeSpace = (parentWidthPx - selfWidthPx) / 2f
    val fraction = if (shiftFraction.isFinite()) shiftFraction.coerceIn(-1f, 1f) else 0f
    return (fraction * freeSpace).roundToInt()
}

/**
 * Fullscreen lets the box travel across the entire screen height (issue #26),
 * so position 0 parks it at the very top instead of the fixed landscape range.
 */
internal fun fullscreenOverlayBottomPaddingDp(
    position: Float,
    screenHeightDp: Int,
    controlsLiftDp: Int = 0,
    fontScale: Float = 1f,
): Int {
    val usable = fullscreenOverlayDragTravelDp(screenHeightDp, fontScale)
    val normalized = normalizeOverlayVerticalPosition(position)
    return ((usable * (1f - normalized)) - controlsLiftDp)
        .roundToInt()
        .coerceIn(0, usable)
}

/** Larger text makes a taller box, so the top of the drag range drops with it (issue #88). */
internal fun fullscreenOverlayEstimatedHeightDp(fontScale: Float): Int =
    (FULLSCREEN_OVERLAY_ESTIMATED_HEIGHT_DP * normalizeFontScale(fontScale).coerceAtLeast(1f)).roundToInt()

internal fun fullscreenOverlayDragTravelDp(
    screenHeightDp: Int,
    fontScale: Float = 1f,
): Int = (screenHeightDp.coerceAtLeast(240) - fullscreenOverlayEstimatedHeightDp(fontScale)).coerceAtLeast(60)

internal fun fullscreenOverlayBottomPaddingWithControlsDp(
    position: Float,
    screenHeightDp: Int,
    controlsLiftDp: Int,
    fontScale: Float = 1f,
): Int =
    (fullscreenOverlayBottomPaddingDp(position, screenHeightDp, fontScale = fontScale) + controlsLiftDp)
        .coerceIn(0, fullscreenOverlayDragTravelDp(screenHeightDp, fontScale))

internal fun playerControlsAvoidanceLiftDp(
    enabled: Boolean,
    controlsVisible: Boolean,
): Int = if (enabled && controlsVisible) PLAYER_CONTROLS_AVOIDANCE_LIFT_DP else 0

internal fun shouldUseAutomaticLandscapeOverlay(
    mode: PlayerExperienceMode,
    autoLandscape: Boolean,
    orientation: Int,
): Boolean =
    mode == PlayerExperienceMode.TRANSCRIPT_PANEL &&
        autoLandscape &&
        orientation == Configuration.ORIENTATION_LANDSCAPE

private const val PORTRAIT_TOP_DP = 84f
private const val LOCKED_BOTTOM_DP = 320f

/** One normalized unit in dp. A wide tablet can reach the locked padding cap before position 1. */
internal data class OverlayDragRange(
    val travelDp: Float,
    val lastPosition: Float = 1f,
)

internal fun portraitOverlayRange(
    screenWidthDp: Int,
    screenHeightDp: Int,
    lockToVideo: Boolean,
): OverlayDragRange {
    if (!lockToVideo && screenHeightDp > 0) {
        return OverlayDragRange((screenHeightDp - 120f - PORTRAIT_TOP_DP).coerceAtLeast(0f))
    }
    val estimatedVideoBottom = 56f + screenWidthDp.coerceAtLeast(0) * 9f / 16f
    val travel = (estimatedVideoBottom - 80f - PORTRAIT_TOP_DP).coerceAtLeast(0f)
    val limit = LOCKED_BOTTOM_DP - PORTRAIT_TOP_DP
    return OverlayDragRange(travel, if (travel > limit) limit / travel else 1f)
}

internal fun portraitLearningOverlayTopPaddingDp(
    screenWidthDp: Int,
    position: Float = DEFAULT_OVERLAY_VERTICAL_POSITION,
    screenHeightDp: Int = 0,
    lockToVideo: Boolean = false,
): Int {
    val range = portraitOverlayRange(screenWidthDp, screenHeightDp, lockToVideo)
    val normalized = normalizeOverlayVerticalPosition(position).coerceAtMost(range.lastPosition)
    return (PORTRAIT_TOP_DP + range.travelDp * normalized).roundToInt()
}

/** Keeps one persistent YouTube WebView while changing only the learning presentation layer. */
@Composable
fun LearningPlayerRoot(viewModel: AppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val youtubeControlsVisible by youtubePlayerControlsVisible.collectAsStateWithLifecycle()
    val youtubeDialogVisible by youtubeNativeDialogVisible.collectAsStateWithLifecycle()
    val youtubeFullscreen by youtubeFullscreenActive.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val preferences =
        remember(context) {
            context.getSharedPreferences("dual_sub_preferences", 0)
        }

    var mode by remember {
        mutableStateOf(
            storedPlayerExperienceMode(
                preferences.getString(
                    PLAYER_EXPERIENCE_MODE_PREFERENCE,
                    PlayerExperienceMode.TRANSCRIPT_PANEL.storageValue,
                ),
            ),
        )
    }
    var autoOverlayFullscreen by remember {
        mutableStateOf(preferences.getBoolean(AUTO_OVERLAY_FULLSCREEN_PREFERENCE, true))
    }
    var autoOverlayLandscape by remember {
        mutableStateOf(preferences.getBoolean(AUTO_OVERLAY_LANDSCAPE_PREFERENCE, true))
    }
    var autoOverlayShorts by remember {
        mutableStateOf(preferences.getBoolean(AUTO_OVERLAY_SHORTS_PREFERENCE, true))
    }
    var autoAvoidPlayerControls by remember {
        mutableStateOf(preferences.getBoolean(AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE, true))
    }
    var rememberOverlayPosition by remember {
        mutableStateOf(preferences.getBoolean(REMEMBER_OVERLAY_POSITION_PREFERENCE, true))
    }
    var movableSubtitleBox by remember {
        mutableStateOf(preferences.getBoolean(MOVABLE_OVERLAY_PREFERENCE, true))
    }
    var subtitleBoxBackgroundKey by remember {
        mutableStateOf(
            storedSubtitleBoxBackgroundKey(
                preferences.getString(
                    SUBTITLE_BOX_BACKGROUND_PREFERENCE,
                    DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY,
                ),
            ),
        )
    }
    var overlayVerticalPosition by remember {
        mutableStateOf(
            if (rememberOverlayPosition) {
                normalizeOverlayVerticalPosition(
                    preferences.getFloat(
                        OVERLAY_VERTICAL_POSITION_PREFERENCE,
                        DEFAULT_OVERLAY_VERTICAL_POSITION,
                    ),
                )
            } else {
                DEFAULT_OVERLAY_VERTICAL_POSITION
            },
        )
    }
    var overlayHorizontalPosition by remember {
        mutableStateOf(
            if (rememberOverlayPosition) {
                normalizeOverlayHorizontalPosition(
                    preferences.getFloat(
                        OVERLAY_HORIZONTAL_POSITION_PREFERENCE,
                        DEFAULT_OVERLAY_HORIZONTAL_POSITION,
                    ),
                )
            } else {
                DEFAULT_OVERLAY_HORIZONTAL_POSITION
            },
        )
    }
    var fullscreenOverlayPlace by remember {
        mutableStateOf(
            if (rememberOverlayPosition) FullscreenOverlayPlace.stored(preferences) else FullscreenOverlayPlace(),
        )
    }
    var restoreTranscriptAfterAutomaticOverlay by remember { mutableStateOf(false) }
    var settingsRequestId by remember { mutableLongStateOf(0L) }
    var navigationOpen by remember { mutableStateOf(false) }

    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
                when (key) {
                    PLAYER_EXPERIENCE_MODE_PREFERENCE -> {
                        mode =
                            storedPlayerExperienceMode(
                                sharedPreferences.getString(key, PlayerExperienceMode.TRANSCRIPT_PANEL.storageValue),
                            )
                    }
                    AUTO_OVERLAY_FULLSCREEN_PREFERENCE -> {
                        autoOverlayFullscreen = sharedPreferences.getBoolean(key, true)
                    }
                    AUTO_OVERLAY_LANDSCAPE_PREFERENCE -> {
                        autoOverlayLandscape = sharedPreferences.getBoolean(key, true)
                    }
                    AUTO_OVERLAY_SHORTS_PREFERENCE -> {
                        autoOverlayShorts = sharedPreferences.getBoolean(key, true)
                    }
                    AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE -> {
                        autoAvoidPlayerControls = sharedPreferences.getBoolean(key, true)
                    }
                    REMEMBER_OVERLAY_POSITION_PREFERENCE -> {
                        rememberOverlayPosition = sharedPreferences.getBoolean(key, true)
                        if (!rememberOverlayPosition) {
                            overlayVerticalPosition = DEFAULT_OVERLAY_VERTICAL_POSITION
                            overlayHorizontalPosition = DEFAULT_OVERLAY_HORIZONTAL_POSITION
                            fullscreenOverlayPlace = FullscreenOverlayPlace()
                        }
                    }
                    FULLSCREEN_OVERLAY_VERTICAL_POSITION_PREFERENCE, FULLSCREEN_OVERLAY_HORIZONTAL_POSITION_PREFERENCE -> {
                        fullscreenOverlayPlace = FullscreenOverlayPlace.stored(sharedPreferences)
                    }
                    OVERLAY_VERTICAL_POSITION_PREFERENCE -> {
                        overlayVerticalPosition =
                            normalizeOverlayVerticalPosition(
                                sharedPreferences.getFloat(key, DEFAULT_OVERLAY_VERTICAL_POSITION),
                            )
                    }
                    OVERLAY_HORIZONTAL_POSITION_PREFERENCE -> {
                        overlayHorizontalPosition =
                            normalizeOverlayHorizontalPosition(
                                sharedPreferences.getFloat(key, DEFAULT_OVERLAY_HORIZONTAL_POSITION),
                            )
                    }
                    MOVABLE_OVERLAY_PREFERENCE -> {
                        movableSubtitleBox = sharedPreferences.getBoolean(key, true)
                    }
                    SUBTITLE_BOX_BACKGROUND_PREFERENCE -> {
                        subtitleBoxBackgroundKey =
                            storedSubtitleBoxBackgroundKey(
                                sharedPreferences.getString(key, DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY),
                            )
                    }
                }
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun selectMode(newMode: PlayerExperienceMode) {
        mode = newMode
        val editor =
            preferences
                .edit()
                .putString(PLAYER_EXPERIENCE_MODE_PREFERENCE, newMode.storageValue)
        // Picking a view is asking for the subtitles, so it also undoes an earlier close.
        if (newMode == PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY) {
            viewModel.reopenSubtitles(showPanel = false)
        } else {
            autoOverlayLandscape = false
            editor.putBoolean(AUTO_OVERLAY_LANDSCAPE_PREFERENCE, false)
            restoreTranscriptAfterAutomaticOverlay = false
            viewModel.reopenSubtitles()
        }
        editor.apply()
    }

    fun requestSubtitleSettings() {
        settingsRequestId += 1L
    }

    fun updateOverlayPosition(position: Float) {
        overlayVerticalPosition = normalizeOverlayVerticalPosition(position)
    }

    fun updateOverlayHorizontalPosition(position: Float) {
        overlayHorizontalPosition = normalizeOverlayHorizontalPosition(position)
    }

    fun commitOverlayPosition() {
        if (!rememberOverlayPosition) return
        preferences
            .edit()
            .putFloat(OVERLAY_VERTICAL_POSITION_PREFERENCE, overlayVerticalPosition)
            .putFloat(OVERLAY_HORIZONTAL_POSITION_PREFERENCE, overlayHorizontalPosition)
            .apply()
    }

    // A remote cannot reach the floating subtitle box: the TV layout always uses the panel.
    val tvLayout by rememberTvLayout()
    val automaticLandscapeOverlay =
        !tvLayout &&
            shouldUseAutomaticLandscapeOverlay(
                mode = mode,
                autoLandscape = autoOverlayLandscape,
                orientation = configuration.orientation,
            )
    val automaticFullscreenOverlay =
        mode == PlayerExperienceMode.TRANSCRIPT_PANEL && autoOverlayFullscreen && youtubeFullscreen
    val automaticShortsOverlay =
        !tvLayout && shouldUseAutomaticShortsOverlay(mode, autoOverlayShorts, state.browserUrl)
    val automaticPresentationOverlay = automaticLandscapeOverlay || automaticFullscreenOverlay || automaticShortsOverlay
    val effectiveMode =
        if (
            (mode == PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY && !tvLayout) || automaticPresentationOverlay
        ) {
            PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY
        } else {
            PlayerExperienceMode.TRANSCRIPT_PANEL
        }

    // Fullscreen, landscape and Shorts auto-overlay are temporary. Restore the transcript panel only after
    // every automatic overlay condition has ended, so landscape/fullscreen transitions do not flicker.
    LaunchedEffect(automaticPresentationOverlay, mode) {
        if (automaticPresentationOverlay) {
            if (mode == PlayerExperienceMode.TRANSCRIPT_PANEL && state.subtitlePanelVisible) {
                restoreTranscriptAfterAutomaticOverlay = true
            }
            if (state.subtitlePanelVisible) viewModel.hideSubtitlePanel()
        } else if (restoreTranscriptAfterAutomaticOverlay) {
            if (mode == PlayerExperienceMode.TRANSCRIPT_PANEL) viewModel.showSubtitlePanel()
            restoreTranscriptAfterAutomaticOverlay = false
        }
    }

    // The bubble on the video: the box comes back now, and the panel once fullscreen or landscape ends.
    fun reopenSubtitlesFromBubble() {
        viewModel.reopenSubtitles(showPanel = false)
        if (mode == PlayerExperienceMode.TRANSCRIPT_PANEL && automaticPresentationOverlay) {
            restoreTranscriptAfterAutomaticOverlay = true
        }
    }

    // Opening another video normally re-opens the transcript panel. While overlay presentation is
    // active, collapse it again so comments and recommendations remain directly scrollable.
    LaunchedEffect(effectiveMode, state.activeVideoId, state.subtitlePanelVisible) {
        if (
            effectiveMode == PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY &&
            state.activeVideoId != null &&
            state.subtitlePanelVisible
        ) {
            viewModel.hideSubtitlePanel()
        }
    }

    val aiViewModel: AiAssistantViewModel = viewModel()
    val aiAssistant = remember(aiViewModel) { AiAssistantHost(aiViewModel.controller) { aiViewModel.guide } }
    val keyReadyFlow = remember(aiAssistant) { aiAssistant.controller.state.mapState(::geminiReady) }
    val keyReady by keyReadyFlow.collectAsStateWithLifecycle()
    // A video with no captions: the box on the video offers a song's free lyrics, or AI subtitles, like the panel's card.
    val songFlow =
        remember(state.activeVideoId) {
            WebVideoBridge.playback.mapState { looksLikeSong(it?.takeIf { playback -> playback.videoId == state.activeVideoId }) }
        }
    val looksLikeASong by songFlow.collectAsStateWithLifecycle()
    // Settings → Music → Suggest synced lyrics off: the box offers AI subtitles, not a song's lyrics.
    val suggestLyrics by rememberSuggestLyrics()
    val song = suggestLyrics && looksLikeASong
    var aiSettingsRequestId by remember { mutableLongStateOf(0L) }

    fun openAiSettings() {
        aiSettingsRequestId += 1L
    }

    // Listening practice's revealed lines, shared by the panel, the box and fullscreen; kept while the panel closes or the phone turns.
    val listeningPractice = remember { ListeningPracticeState() }
    val overlayStudySettings by rememberStudySettings()
    val controlsLiftDp =
        playerControlsAvoidanceLiftDp(
            enabled = autoAvoidPlayerControls,
            controlsVisible = youtubeControlsVisible,
        )
    val bottomPadding = (overlayBottomPaddingDp(overlayVerticalPosition) + controlsLiftDp).dp
    val fullscreenVerticalPosition = fullscreenOverlayPlace.verticalPosition(overlayVerticalPosition, configuration.orientation)
    val fullscreenHorizontalPosition = fullscreenOverlayPlace.horizontalPosition(overlayHorizontalPosition)

    // Fullscreen keeps a place of its own once dragged there (Discussion #81, jhonecard, 2026-12-10).
    fun pinnedFullscreenPlace() =
        fullscreenOverlayPlace.pinned(overlayVerticalPosition, overlayHorizontalPosition, configuration.orientation)

    fun updateFullscreenOverlayPosition(position: Float) {
        fullscreenOverlayPlace = pinnedFullscreenPlace().copy(vertical = normalizeOverlayVerticalPosition(position))
    }

    fun updateFullscreenOverlayHorizontalPosition(position: Float) {
        fullscreenOverlayPlace = pinnedFullscreenPlace().copy(horizontal = normalizeOverlayHorizontalPosition(position))
    }

    fun commitFullscreenOverlayPosition() {
        if (!rememberOverlayPosition) return
        val editor = preferences.edit()
        fullscreenOverlayPlace.store(editor)
        editor.apply()
    }
    // Fullscreen landscape defaults close to the top and still keeps the whole box on-screen.
    val fullscreenBottomPadding =
        fullscreenOverlayBottomPaddingWithControlsDp(
            position = fullscreenVerticalPosition,
            screenHeightDp = configuration.screenHeightDp,
            controlsLiftDp = controlsLiftDp,
            fontScale = state.fullscreenTextScale(),
        ).dp
    val subtitleBoxBackgroundColor = subtitleBoxBackgroundColor(subtitleBoxBackgroundKey, LocalAppColorTheme.current)

    val videoWindow = rememberVideoWindow()
    val fullscreenLearningOverlay: @Composable BoxScope.() -> Unit = {
        HideFullscreenSystemBars()
        if (!youtubeDialogVisible && effectiveMode == PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY) {
            LearningOverlayLayer(
                state = state,
                viewModel = viewModel,
                aiAssistant = aiAssistant,
                listeningPractice = listeningPractice,
                keyReady = keyReady,
                song = song,
                overlayLineButtonsEnabled = overlayStudySettings.overlayLineButtons,
                isFullscreen = true,
                verticalPosition = fullscreenVerticalPosition,
                horizontalPosition = fullscreenHorizontalPosition,
                movableEnabled = movableSubtitleBox,
                backgroundColor = subtitleBoxBackgroundColor,
                orientation = configuration.orientation,
                overlayModifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 20.dp, end = 20.dp, bottom = fullscreenBottomPadding),
                onPositionChange = ::updateFullscreenOverlayPosition,
                onHorizontalPositionChange = ::updateFullscreenOverlayHorizontalPosition,
                onPositionChangeFinished = ::commitFullscreenOverlayPosition,
                onOpenAiSettings = ::openAiSettings,
                onSettings = ::requestSubtitleSettings,
                onReopenFromBubble = ::reopenSubtitlesFromBubble,
            )
        }
    }

    val phraseSelection = remember { PhraseSelectionController() }
    val translationEngineActions =
        remember(viewModel) {
            TranslationEngineActions(
                viewModel::setTranslationEngine,
                viewModel::tryGoogleTranslationAgain,
                viewModel::setGoogleWait,
                viewModel::setSubtitleTranslator,
                viewModel::setAiTranslationModel,
                viewModel::setAiTranslationThinking,
            )
        }
    val studySavedWords by viewModel.vocabulary.words.collectAsStateWithLifecycle()
    val studyTools = rememberStudyTools(state, studySavedWords)
    var exploreOpen by remember { mutableStateOf(false) }
    var exploreCurrentLine by remember { mutableStateOf<AiScreenLine?>(null) }
    CompositionLocalProvider(
        LocalVideoWindow provides videoWindow,
        LocalPlaybackCursor provides viewModel.playbackCursor,
        LocalPhraseSelection provides phraseSelection,
        LocalLanguageDownloads provides viewModel.languageDownloads,
        LocalTranslationEngineActions provides translationEngineActions,
        LocalAiAssistant provides aiAssistant.takeUnless { IS_PLAY_BUILD },
        LocalStudyTools provides studyTools,
        LocalListeningPractice provides listeningPractice,
        LocalTvLayout provides tvLayout,
        tvFocusShading(tvLayout),
    ) {
        Box(Modifier.fillMaxSize().clearPhraseSelectionOnTapElsewhere(phraseSelection)) {
            DualSubApp(
                viewModel = viewModel,
                playerMode = mode,
                effectivePlayerMode = effectiveMode,
                onPlayerModeChange = ::selectMode,
                externalSettingsRequestId = settingsRequestId,
                externalAiSettingsRequestId = aiSettingsRequestId,
                fullscreenLearningOverlay = fullscreenLearningOverlay,
                onNavigationVisibilityChange = { navigationOpen = it },
                onExploreVisibilityChange = { open ->
                    exploreOpen = open
                    if (!open) exploreCurrentLine = null
                },
                onExploreCurrentLineChange = { exploreCurrentLine = it },
                exploreAiOverlay =
                    if (!IS_PLAY_BUILD) {
                        {
                            AiAssistantOverlay(
                                host = aiAssistant,
                                state = state,
                                playerMode = mode,
                                fullscreen = false,
                                onTryGoogleAgain = viewModel::tryGoogleTranslationAgain,
                                onRetry = viewModel::retryCaptions,
                                overrideCurrentLine = exploreCurrentLine,
                            )
                        }
                    } else {
                        null
                    },
            )

            // In picture-in-picture only the Explore video shows; the YouTube overlay stays out of it.
            if (videoWindow.pinned) return@Box
            val videoOverlayShown =
                !youtubeDialogVisible && !navigationOpen && state.onboardingCompleted &&
                    state.guideCompleted && state.dailyGoalPromptCompleted &&
                    state.activeVideoId != null &&
                    effectiveMode == PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY
            // Drawn beside DualSubApp, so the bubble, the word tap bar and the selection handles need the
            // app theme; without it they show Material's default purple (owner screenshots, 2026-12-05).
            DualSubTheme {
                if (videoOverlayShown) {
                    val overlayModifier =
                        if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(start = 18.dp, end = 18.dp, bottom = bottomPadding)
                        } else {
                            val baseTop =
                                portraitLearningOverlayTopPaddingDp(
                                    screenWidthDp = configuration.screenWidthDp,
                                    position = overlayVerticalPosition,
                                    screenHeightDp = configuration.screenHeightDp,
                                    lockToVideo = state.lockOverlayToVideo,
                                )
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(
                                    start = 18.dp,
                                    end = 18.dp,
                                    top = (baseTop - controlsLiftDp).coerceAtLeast(72).dp,
                                )
                        }
                    LearningOverlayLayer(
                        state = state,
                        viewModel = viewModel,
                        aiAssistant = aiAssistant,
                        listeningPractice = listeningPractice,
                        keyReady = keyReady,
                        song = song,
                        overlayLineButtonsEnabled = overlayStudySettings.overlayLineButtons,
                        isFullscreen = false,
                        showClosedBubble = !youtubeFullscreen,
                        verticalPosition = overlayVerticalPosition,
                        horizontalPosition = overlayHorizontalPosition,
                        movableEnabled = movableSubtitleBox,
                        backgroundColor = subtitleBoxBackgroundColor,
                        orientation = configuration.orientation,
                        overlayModifier = overlayModifier,
                        onPositionChange = ::updateOverlayPosition,
                        onHorizontalPositionChange = ::updateOverlayHorizontalPosition,
                        onPositionChangeFinished = ::commitOverlayPosition,
                        onOpenAiSettings = ::openAiSettings,
                        onSettings = ::requestSubtitleSettings,
                        onReopenFromBubble = ::reopenSubtitlesFromBubble,
                    )
                }
            }

            // Last, so the panel covers the player and the subtitle overlay.
            // While Explore's full-screen dialog is open, Explore hosts the single overlay instance above its window.
            if (!IS_PLAY_BUILD) {
                BindAiAppActions(aiAssistant, viewModel, mode, ::selectMode)
                if (!exploreOpen) {
                    AiAssistantOverlay(
                        host = aiAssistant,
                        state = state,
                        playerMode = mode,
                        fullscreen = youtubeFullscreen,
                        onTryGoogleAgain = viewModel::tryGoogleTranslationAgain,
                        onRetry = viewModel::retryCaptions,
                    )
                }
            }
        }
    }
}

@Composable
private fun LearningOverlayLayer(
    state: DualSubUiState,
    viewModel: AppViewModel,
    aiAssistant: AiAssistantHost,
    listeningPractice: ListeningPracticeState,
    keyReady: Boolean,
    song: Boolean,
    overlayLineButtonsEnabled: Boolean,
    isFullscreen: Boolean,
    verticalPosition: Float,
    horizontalPosition: Float,
    movableEnabled: Boolean,
    backgroundColor: Color,
    orientation: Int,
    overlayModifier: Modifier,
    onPositionChange: (Float) -> Unit,
    onHorizontalPositionChange: (Float) -> Unit,
    onPositionChangeFinished: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onSettings: () -> Unit,
    onReopenFromBubble: () -> Unit,
    showClosedBubble: Boolean = true,
) {
    val cursor by viewModel.playbackCursor.collectAsStateWithLifecycle()
    val lineHold = remember { TappedLineHold() }
    val overlayState = heldOverlayState(state, cursor, lineHold)
    var bubbleArrivalPulse by remember { mutableIntStateOf(0) }
    if (overlayState.subtitlesClosedByUser) {
        if (shouldShowClosedOverlayBubble(overlayState.subtitlesClosedByUser, isFullscreen, showClosedBubble)) {
            CompositionLocalProvider(LocalBubbleArrivalPulse provides bubbleArrivalPulse) {
                MovableSubtitleFab(
                    onClick = onReopenFromBubble,
                    modifier = Modifier.fillMaxSize(),
                    autoDimAfterMillis = if (isFullscreen) 1_000L else null,
                    isFullscreen = isFullscreen,
                )
            }
        }
        return
    }
    val noCaptionsAction = if (IS_PLAY_BUILD) null else noCaptionsOverlayAction(overlayState, keyReady, song)
    val noFreeLyricsText = stringResource(R.string.ai_transcript_no_free_lyrics)
    val easyLines = rememberEasyLines(state)
    val content =
        learningOverlayContent(overlayState, listeningPractice)?.withoutEasyTranslation(easyLines)?.let { base ->
            val status = if (keyReady && overlayState.noFreeLyrics()) noFreeLyricsText else base.statusText
            base.copy(
                noCaptionsAction = noCaptionsAction,
                statusText = status,
                onReadScreenText = if (canReadScreenText(overlayState)) viewModel::readScreenText else null,
            )
        } ?: return
    if (isFullscreen && content.isEmpty()) {
        MovableSubtitleFab(
            onClick = onReopenFromBubble,
            modifier = Modifier.fillMaxSize(),
            autoDimAfterMillis = 1_000L,
            isFullscreen = true,
        )
        return
    }
    val overlayButton: (() -> Unit)? =
        when (noCaptionsAction) {
            NoCaptionsOverlayAction.GET_REAL_LYRICS -> {
                { viewModel.useAiTranscript(keyReady, TranscriptAsk.FREE_LYRICS) }
            }
            NoCaptionsOverlayAction.MAKE_AI_SUBTITLES -> viewModel::makeAiSubtitles
            NoCaptionsOverlayAction.ADD_GEMINI_KEY -> onOpenAiSettings
            null -> if (showsOverlayRetry(overlayState)) viewModel::retryCaptions else null
        }
    val lineButtons =
        if (overlayLineButtonsEnabled) {
            overlayLineButtons(overlayState.segments, content.segment, viewModel::playbackTimeMs) { seconds ->
                aiAssistant.player.replayFrom(seconds)
            }
        } else {
            null
        }
    CompositionLocalProvider(LocalTappedLineHold provides lineHold) {
        LearningSubtitleOverlay(
            content = content,
            fontScale = if (isFullscreen) overlayState.fullscreenTextScale() else overlayState.fontScale,
            position = verticalPosition,
            orientation = orientation,
            movableEnabled = movableEnabled,
            horizontalPosition = horizontalPosition,
            isFullscreen = isFullscreen,
            originalColor = effectiveOriginalColor(overlayState),
            translatedColor = effectiveTranslatedColor(overlayState),
            highlightColor = effectiveHighlightColor(overlayState),
            backgroundColor = backgroundColor,
            wordLearningEnabled = overlayState.wordLearningEnabled,
            wordLearningTarget = overlayState.wordLearningTarget,
            tapToLearnEnabled = overlayState.tapToLearnEnabled,
            originalLanguageCode = overlayState.resolvedSourceLanguage ?: overlayState.sourcePreference,
            targetLanguageCode = overlayState.targetLanguage,
            lockToVideo = overlayState.lockOverlayToVideo,
            translationPosition = overlayState.translationPosition,
            onWordClick = viewModel::selectLearningWord,
            modifier = overlayModifier,
            onPositionChange = onPositionChange,
            onHorizontalPositionChange = onHorizontalPositionChange,
            onPositionChangeFinished = onPositionChangeFinished,
            onRetryTranscript = overlayButton,
            lineButtons = lineButtons,
            onSettings = onSettings,
            onClose = {
                bubbleArrivalPulse += 1
                viewModel.closeSubtitles()
            },
        )
    }
}

private fun overlayLineButtons(
    segments: List<SubtitleSegment>,
    line: SubtitleSegment?,
    playbackTimeMs: () -> Long,
    replayFrom: (Float) -> Unit,
): OverlayLineButtons =
    OverlayLineButtons(
        onPrevious = {
            val target = if (line != null) lineBefore(segments, line) else lineBeforeTime(segments, playbackTimeMs())
            target?.let { replayFrom(it.startMs / 1_000f) }
        },
        onNext = {
            val target = if (line != null) lineAfter(segments, line) else lineAfterTime(segments, playbackTimeMs())
            target?.let { replayFrom(it.startMs / 1_000f) }
        },
    )

@Composable
private fun HideFullscreenSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        val controller = ViewCompat.getWindowInsetsController(view)
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { }
    }
}

@Composable
internal fun LearningSubtitleOverlay(
    content: LearningOverlayContent,
    fontScale: Float,
    position: Float = DEFAULT_OVERLAY_VERTICAL_POSITION,
    modifier: Modifier = Modifier,
    orientation: Int = Configuration.ORIENTATION_PORTRAIT,
    movableEnabled: Boolean = true,
    horizontalPosition: Float = DEFAULT_OVERLAY_HORIZONTAL_POSITION,
    isFullscreen: Boolean = false,
    originalColor: Color = Color.White,
    translatedColor: Color = Color(0xFF75E7C1),
    highlightColor: Color = Color(0xFF75E7C1),
    backgroundColor: Color = subtitleBoxBackgroundColor(DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY),
    wordLearningEnabled: Boolean = false,
    wordLearningTarget: String = "original",
    tapToLearnEnabled: Boolean = true,
    originalLanguageCode: String? = null,
    targetLanguageCode: String? = null,
    lockToVideo: Boolean = false,
    translationPosition: TranslationPosition = TranslationPosition.BELOW,
    onWordClick: (WordTap) -> Unit = {},
    onPositionChange: (Float) -> Unit = {},
    onHorizontalPositionChange: (Float) -> Unit = {},
    onPositionChangeFinished: () -> Unit = {},
    onSettings: () -> Unit,
    onRetryTranscript: (() -> Unit)? = null,
    lineButtons: OverlayLineButtons? = null,
    onClose: () -> Unit,
) {
    if (content.isEmpty() && content.thirdText == null) {
        Box(modifier) { TextButton(onClick = onSettings) { Text(stringResource(R.string.player_subtitle_settings)) } }
        return
    }

    val contrast = rememberOverlayContrast()
    val backdrop = contrast.applyTo(backgroundColor)
    val shadow =
        if (contrast.shadow) {
            val px = LocalDensity.current.density
            androidx.compose.ui.graphics.Shadow(Color.Black, androidx.compose.ui.geometry.Offset(0f, px), 2f * px)
        } else {
            null
        }
    var overlayActionsVisible by remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val range =
        when {
            isFullscreen -> OverlayDragRange(fullscreenOverlayDragTravelDp(configuration.screenHeightDp, fontScale).toFloat())
            orientation == Configuration.ORIENTATION_LANDSCAPE ->
                OverlayDragRange((overlayBottomPaddingDp(0f) - overlayBottomPaddingDp(1f)).toFloat())
            else -> portraitOverlayRange(configuration.screenWidthDp, configuration.screenHeightDp, lockToVideo)
        }
    val dragTravelPx = with(density) { range.travelDp.dp.toPx() }
    val lastPosition by rememberUpdatedState(range.lastPosition)
    val currentPosition by rememberUpdatedState(position)
    val currentOnPositionChange by rememberUpdatedState(onPositionChange)
    val currentOnHorizontalPositionChange by rememberUpdatedState(onHorizontalPositionChange)
    val currentOnPositionChangeFinished by rememberUpdatedState(onPositionChangeFinished)

    // Free horizontal movement (issue #26): the box shifts sideways inside its
    // parent while staying fully visible, and the offset survives recreation.
    var selfWidthPx by remember { mutableIntStateOf(0) }
    var parentWidthPx by remember { mutableIntStateOf(0) }
    val horizontalShiftPx =
        overlayHorizontalShiftPx(
            shiftFraction = overlayHorizontalShiftFraction(horizontalPosition),
            parentWidthPx = parentWidthPx,
            selfWidthPx = selfWidthPx,
        )
    val horizontalDragTravelPx =
        (parentWidthPx - selfWidthPx).coerceAtLeast(1).toFloat()
    val currentHorizontalPosition by rememberUpdatedState(horizontalPosition)

    val currentDragTravelPx by rememberUpdatedState(dragTravelPx)
    val currentHorizontalDragTravelPx by rememberUpdatedState(horizontalDragTravelPx)
    val minimizeScope = rememberCoroutineScope()
    val minimize = rememberSubtitleMinimizeState(isFullscreen = isFullscreen)

    LaunchedEffect(overlayActionsVisible) {
        if (!overlayActionsVisible) return@LaunchedEffect
        delay(2_500)
        overlayActionsVisible = false
    }

    Surface(
        modifier =
            modifier
                .then(if (isFullscreen) Modifier else Modifier.widthIn(max = OVERLAY_MAX_WIDTH_DP.dp))
                .testTag("learning_subtitle_overlay")
                .onGloballyPositioned { coordinates ->
                    selfWidthPx = coordinates.size.width
                    parentWidthPx = (coordinates.parentLayoutCoordinates?.size?.width ?: 0)
                }.absoluteOffset { IntOffset(horizontalShiftPx, 0) }
                .subtitleMinimizeEffect(minimize)
                // One gesture moves both ways at once, so the box follows the finger diagonally.
                .pointerInput(movableEnabled) {
                    if (!movableEnabled) return@pointerInput
                    // Several moves can arrive before the parent recomposes with the new position.
                    var x = 0f
                    var y = 0f
                    detectDragGestures(
                        onDragStart = {
                            x = currentHorizontalPosition
                            y = currentPosition.coerceAtMost(lastPosition)
                        },
                        onDragEnd = { currentOnPositionChangeFinished() },
                        onDragCancel = { currentOnPositionChangeFinished() },
                    ) { change, dragAmount ->
                        change.consume()
                        if (dragAmount.y != 0f && currentDragTravelPx > 0f) {
                            y = overlayPositionAfterDrag(y, dragAmount.y, currentDragTravelPx).coerceAtMost(lastPosition)
                            currentOnPositionChange(y)
                        }
                        if (dragAmount.x != 0f) {
                            x = normalizeOverlayHorizontalPosition(x + dragAmount.x / currentHorizontalDragTravelPx)
                            currentOnHorizontalPositionChange(x)
                        }
                    }
                }.clickable { overlayActionsVisible = !overlayActionsVisible },
        shape = RoundedCornerShape(10.dp),
        color = backdrop,
        contentColor = Color(0xFFF3FAFA),
        tonalElevation = if (backdrop.alpha == 0f) 0.dp else 4.dp,
        shadowElevation = if (contrast.opacity < 0) 6.dp else (6 * backdrop.alpha).dp,
    ) {
        Row(
            modifier =
                Modifier
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = 8.dp,
                        bottom = 8.dp,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lineButtons != null && content.hasLineButtons()) {
                OverlayLineButton(
                    Icons.Default.SkipPrevious,
                    R.string.study_overlay_previous_line,
                    "overlay_previous_line",
                    lineButtons.onPrevious,
                )
            }
            // Fullscreen or not, the box is as wide as its line and the words sit in the middle, like YouTube's captions.
            Column(
                modifier =
                    Modifier.weight(1f, fill = false).widthIn(
                        max =
                            fullscreenOverlayTextMaxWidthDp(
                                screenWidthDp = configuration.screenWidthDp,
                                lineButtonsVisible = lineButtons != null && content.hasLineButtons(),
                                widthFraction = if (isFullscreen) FULLSCREEN_OVERLAY_MAX_WIDTH_FRACTION else OVERLAY_MAX_WIDTH_FRACTION,
                            ).dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val originalLine: (@Composable () -> Unit)? =
                    content.originalText?.let { original ->
                        {
                            val shouldHighlightPos =
                                wordLearningEnabled && (wordLearningTarget == "original" || wordLearningTarget == "both")
                            val annotated =
                                rememberAnnotatedSubtitleText(
                                    text = original,
                                    words = content.words,
                                    activeWordIndex = content.activeWordIndex,
                                    baseColor = originalColor,
                                    highlightColor = highlightColor,
                                    wordLearningEnabled = shouldHighlightPos,
                                    languageCode = originalLanguageCode,
                                    markNewWords = true,
                                    tentativeStart = content.tentativeStart,
                                )
                            val readingGuides = rememberSubtitleReadingGuides(original, originalLanguageCode)
                            if (tapToLearnEnabled) {
                                SelectableSubtitleText(
                                    text = original,
                                    annotated = annotated,
                                    style =
                                        TextStyle(
                                            shadow = shadow,
                                            fontSize = (17f * fontScale).sp,
                                            lineHeight = (21f * fontScale).sp,
                                            fontWeight = FontWeight.Medium,
                                            color = originalColor,
                                        ),
                                    languageCode = originalLanguageCode,
                                    segment = content.segment,
                                    translated = false,
                                    highlightColor = highlightColor,
                                    onWordClick = onWordClick,
                                    onBlankTap = { overlayActionsVisible = !overlayActionsVisible },
                                    overflow = TextOverflow.Ellipsis,
                                    centered = true,
                                    controllerWords = true,
                                    readingGuides = readingGuides,
                                )
                            } else {
                                var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                                val textStyle =
                                    LocalTextStyle.current
                                        .inLineDirection()
                                        .withSubtitleFont()
                                        .copy(
                                            shadow = shadow,
                                            fontSize = (17f * fontScale).sp,
                                            lineHeight = (21f * fontScale).sp,
                                            fontWeight = FontWeight.Medium,
                                            color = originalColor,
                                        ).withRubyLineHeight(readingGuides.isNotEmpty())
                                Text(
                                    text = annotated,
                                    modifier = Modifier.drawSubtitleReadingGuides(readingGuides, textLayout, textStyle),
                                    style = textStyle,
                                    textAlign = TextAlign.Center,
                                    maxLines = Int.MAX_VALUE,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { textLayout = it },
                                )
                            }
                        }
                    }
                val translationLine: (@Composable () -> Unit)? =
                    content.translatedText?.let { translated ->
                        {
                            val shouldHighlightPos =
                                wordLearningEnabled && (wordLearningTarget == "translation" || wordLearningTarget == "both")
                            val revision = tokenizerRevision()
                            val origTokens: List<AnalyzedToken>? =
                                remember(content.segment?.originalText, originalLanguageCode, revision) {
                                    content.segment?.originalText?.let { LanguageAwareTokenizer.tokenize(it, originalLanguageCode) }
                                }
                            val annotated =
                                if (shouldHighlightPos) {
                                    rememberAnnotatedSubtitleText(
                                        text = translated,
                                        words = emptyList(),
                                        activeWordIndex = -1,
                                        baseColor = translatedColor,
                                        highlightColor = highlightColor,
                                        wordLearningEnabled = true,
                                        languageCode = targetLanguageCode,
                                        alignedOriginalTokens = origTokens,
                                    )
                                } else {
                                    AnnotatedString(translated)
                                }
                            if (tapToLearnEnabled) {
                                SelectableSubtitleText(
                                    text = translated,
                                    annotated = annotated,
                                    style =
                                        TextStyle(
                                            shadow = shadow,
                                            fontSize = (14f * fontScale).sp,
                                            lineHeight = (18f * fontScale).sp,
                                            color = translatedColor,
                                        ),
                                    languageCode = targetLanguageCode,
                                    segment = content.segment,
                                    translated = true,
                                    highlightColor = highlightColor,
                                    onWordClick = onWordClick,
                                    onBlankTap = { overlayActionsVisible = !overlayActionsVisible },
                                    alignedOriginalTokens = origTokens,
                                    overflow = TextOverflow.Ellipsis,
                                    centered = true,
                                )
                            } else {
                                Text(
                                    text = annotated,
                                    style =
                                        LocalTextStyle.current
                                            .inLineDirection()
                                            .withSubtitleFont()
                                            .copy(shadow = shadow),
                                    textAlign = TextAlign.Center,
                                    fontSize = (14f * fontScale).sp,
                                    lineHeight = (18f * fontScale).sp,
                                    color = translatedColor,
                                    maxLines = Int.MAX_VALUE,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                subtitleLineOrder(originalLine, translationLine, translationPosition).forEachIndexed { index, line ->
                    if (index > 0) Spacer(Modifier.size(2.dp))
                    line()
                }
                content.hiddenLine?.let { hidden -> OverlayHiddenLine(hidden, fontScale, originalColor) }
                content.thirdText?.let { third ->
                    Spacer(Modifier.size(2.dp))
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalTextStyle provides LocalTextStyle.current.copy(shadow = shadow),
                    ) {
                        ThirdLineText(third, fontScale, translatedColor, textAlign = TextAlign.Center)
                    }
                }
                OverlayStatusAndButton(content, onRetryTranscript)
            }
            if (lineButtons != null && content.hasLineButtons()) {
                OverlayLineButton(
                    Icons.Default.SkipNext,
                    R.string.study_overlay_next_line,
                    "overlay_next_line",
                    lineButtons.onNext,
                )
            }
        }
        OverlayTools(
            visible = overlayActionsVisible,
            onSettings = onSettings,
            onClose = {
                overlayActionsVisible = false
                minimize.minimize(minimizeScope, onClose)
            },
            color = overlayToolsColor(backgroundColor),
        )
    }
}

/** Study tools → Previous and Next buttons on the subtitle box: what ⏮ and ⏭ do. */
internal class OverlayLineButtons(
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
)

/** ⏮ or ⏭ beside the line in the box on the video, big enough to hit while the video plays. */
@Composable
private fun OverlayLineButton(
    icon: ImageVector,
    @StringRes description: Int,
    tag: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(OVERLAY_LINE_BUTTON_DP.dp).testTag(tag)) {
        Icon(icon, contentDescription = stringResource(description), modifier = Modifier.size(30.dp))
    }
}

/** Listening practice on the box: the playing line as dots, like the panel's rows; a tap shows it. */
@Composable
private fun OverlayHiddenLine(
    hidden: HiddenOverlayLine,
    fontScale: Float,
    color: Color,
) {
    val description = stringResource(R.string.dictation_hidden_line)
    Box(
        Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = stringResource(R.string.listening_show_line), role = Role.Button, onClick = hidden.onReveal)
            .semantics { contentDescription = description }
            .testTag("overlay_hidden_line")
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = hidden.dots, color = color, fontSize = (17f * fontScale).sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
    }
}

/**
 * The box's status line and its one button: Retry full transcript above the status, or, for a
 * video with no captions, the AI subtitles button under the line that says so.
 */
@Composable
private fun OverlayStatusAndButton(
    content: LearningOverlayContent,
    onButton: (() -> Unit)?,
) {
    val noCaptions = content.noCaptionsAction
    if (noCaptions == null && onButton != null) {
        OverlayTextButton(onButton) { Text(stringResource(R.string.player_retry_full_transcript)) }
    }
    content.statusText?.let { status ->
        Text(
            text = status,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFC9D9DB),
            // Three lines fit the no-captions explanation in every interface language.
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
    content.onReadScreenText?.let { read ->
        OverlayTextButton(read, Modifier.testTag("overlay_read_screen_text")) {
            Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.screen_text_read))
        }
    }
    if (noCaptions == null || onButton == null) return
    OverlayTextButton(onButton, Modifier.testTag("overlay_no_captions_action")) {
        val label =
            when (noCaptions) {
                NoCaptionsOverlayAction.GET_REAL_LYRICS -> R.string.ai_transcript_make
                NoCaptionsOverlayAction.MAKE_AI_SUBTITLES -> R.string.ai_subtitles_make
                NoCaptionsOverlayAction.ADD_GEMINI_KEY -> R.string.ai_subtitles_add_key
            }
        if (noCaptions != NoCaptionsOverlayAction.ADD_GEMINI_KEY) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
        }
        Text(stringResource(label))
    }
}

/** The overlay stays dark on every app theme, so its buttons take a light subtitle color. */
@Composable
private fun OverlayTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.textButtonColors(contentColor = subtitleColor(DEFAULT_TRANSLATED_COLOR_KEY)),
        content = label,
    )
}
