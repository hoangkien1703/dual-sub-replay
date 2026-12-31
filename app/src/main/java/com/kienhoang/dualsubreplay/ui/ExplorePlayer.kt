package com.kienhoang.dualsubreplay.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.LocalTranscriptSource
import com.kienhoang.dualsubreplay.data.LocalVideo
import com.kienhoang.dualsubreplay.data.LocalVideoStore
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.resumePosition
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.ui.theme.Button
import com.kienhoang.dualsubreplay.ui.theme.FilterChip
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** How often the playing line follows the video. */
private const val PLAYER_TICK_MS = 200L

/** How often the stopping point is saved while the video plays. */
private const val SAVE_POSITION_EVERY_MS = 5_000L

/** A line stays on the video this long after its end, so short gaps don't blink. */
private const val LINE_HOLD_MS = 400L

/** How long the custom player controls stay visible after a tap while playing. */
private const val CONTROLS_AUTO_HIDE_MS = 3_500L

/** Playback speed cycle for local video shadowing. */
private val LOCAL_SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f)

private val CONTROLS_LIFT = 64.dp
private const val SPOKEN = "spoken"
private const val TARGET = "target"

@Composable
private fun rememberExploreSession(
    state: DualSubUiState,
    video: LocalVideo,
    store: LocalVideoStore,
    actions: ExploreActions,
): ExploreSession {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val learner = state.sourcePreference.takeIf { it != AUTO_LIVE_LANGUAGE && TranslationLanguages.isSupported(it) }
    val session =
        remember(video.id) {
            ExploreSession(context, video, store, actions, scope, learner, state.targetLanguage)
        }
    LaunchedEffect(session) { session.load() }
    return session
}

/** The playing local video, its subtitle tools and its lines. */
@Composable
internal fun ColumnScope.ExploreVideo(
    state: DualSubUiState,
    actions: ExploreActions,
    store: LocalVideoStore,
    video: LocalVideo,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onPosition: (positionMs: Long, durationMs: Long) -> Unit,
    onBack: () -> Unit,
    onPlayerSettings: (layout: Boolean) -> Unit,
    pronouncer: WordPronouncer? = null,
    onCurrentLine: (AiScreenLine?) -> Unit = {},
) {
    val context = LocalContext.current
    val activePronouncer = pronouncer ?: rememberWordPronouncer()
    val phraseSelection = remember(video.id) { PhraseSelectionController() }
    var tapBarHeld by remember(video.id) { mutableStateOf(false) }
    val session = rememberExploreSession(state, video, store, actions)
    var player by remember { mutableStateOf<LocalVideoView?>(null) }
    var positionMs by remember(video.id) { mutableLongStateOf(resumePosition(video)) }
    val segments = remember(session.transcript, session.translations) { session.segments() }
    val active = activeLine(segments, shiftedPositionMs(positionMs, session.subtitleOffsetMs))
    val activeSegment = segments.getOrNull(active)
    val study = remember(video.id) { ExploreStudy() }
    val layout = remember(video.id) { VideoLayout(context, video.id) }
    val seek: (Long) -> Unit = { time ->
        player?.seekTo((time - session.subtitleOffsetMs).coerceAtLeast(0).toInt())
        player?.start()
    }
    val learnerSeek: (Long) -> Unit = { time ->
        study.learnerSeek(time)
        seek(time)
    }
    var playing by remember { mutableStateOf(false) }
    val transport =
        remember(video.id) {
            StudyTransport({ player?.pause() }, { player?.start() }, { player?.isPlaying == true })
        }
    BindLocalPhraseActions(
        phraseSelection,
        transport,
        playing,
        session.spoken,
        session.target,
        segments,
        state.autoPronounce,
        actions,
        activePronouncer,
    ) { tapBarHeld = it }
    BindExploreAiContext(video.id, video.name, player, activeSegment, session.spoken, session.target, onCurrentLine)
    val held = tapBarHeld || state.selectedLearningWord != null || rememberAiPanelOpen()
    StudyPlaybackEffect(study, segments, shiftedPositionMs(positionMs, session.subtitleOffsetMs), !playing, held, transport, seek)
    // In picture-in-picture (Settings → Explore → Floating window) the video fills the small window.
    val pinned = LocalVideoWindow.current?.pinned == true
    val big = fullscreen || pinned
    val pipOptions by rememberPipCaptions()
    val shownLine = if (study.hidden) activeSegment?.copy(translatedText = null) else activeSegment
    val screen = LocalConfiguration.current
    val height = layout.size.playerHeight(layout.height, screen.screenHeightDp, screen.screenWidthDp)
    val maxHeight = (screen.screenHeightDp * .56f).coerceAtLeast(100f)
    if (!big) {
        ExploreHeader(video.name, onBack) {
            VideoMenu(layout, study, segments, active, learnerSeek)
        }
    }
    CompositionLocalProvider(LocalPhraseSelection provides phraseSelection) {
        LocalVideoStack(study, big, phraseSelection) {
            LocalVideoPlayer(
                layout = layout,
                video = video,
                line = shownLine,
                hasSubtitles = segments.isNotEmpty(),
                fullscreen = big,
                pinned = pinned,
                pipLines = localPipLines(state, shownLine, pipOptions),
                pipOptions = pipOptions,
                loopLine = study.loop.lineId != null,
                onToggleLoopLine = { study.toggleLoop(segments, shiftedPositionMs(positionMs, session.subtitleOffsetMs)) },
                modifier = if (big || !study.panel) Modifier.weight(1f) else Modifier.height(height.coerceIn(100f, maxHeight).dp),
                onPlayer = { player = it },
                onTick = { position, duration ->
                    playing = player?.isPlaying == true
                    positionMs = position
                    session.positionMs = position
                    if (duration > 0) session.durationMs = duration
                },
                onSave = onPosition,
                onToggleFullscreen = onToggleFullscreen,
            )
            if (!big && study.panel) {
                ExploreVideoPanel(
                    state,
                    session,
                    layout,
                    study,
                    actions,
                    segments,
                    active,
                    height,
                    screen.screenHeightDp,
                    playing,
                    onPlayerSettings,
                    learnerSeek,
                ) { tap ->
                    val source = session.spoken ?: return@ExploreVideoPanel
                    player?.pause()
                    actions.selectWord(localWordSelection(tap, source, session.target))
                }
            }
        }
    }
}

/** Keep the native video mounted when the list shrinks into the same logo bubble as YouTube. */
@Composable
private fun ColumnScope.LocalVideoStack(
    study: ExploreStudy,
    big: Boolean,
    selection: PhraseSelectionController,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.weight(1f).fillMaxWidth().clearPhraseSelectionOnTapElsewhere(selection)) {
        Column(Modifier.fillMaxSize(), content = content)
        if (!big && !study.panel) {
            CompositionLocalProvider(LocalBubbleArrivalPulse provides 1) {
                MovableSubtitleFab(onClick = { study.panel = true })
            }
        }
    }
}

@Composable
private fun ColumnScope.ExploreVideoPanel(
    state: DualSubUiState,
    session: ExploreSession,
    layout: VideoLayout,
    study: ExploreStudy,
    actions: ExploreActions,
    segments: List<SubtitleSegment>,
    active: Int,
    height: Float,
    screenHeightDp: Int,
    playing: Boolean,
    onPlayerSettings: (Boolean) -> Unit,
    onSeek: (Long) -> Unit,
    onWord: (WordTap) -> Unit,
) {
    PlayerDivider(layout, height, screenHeightDp)
    if (session.transcript == null) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ExploreTools(session)
            NoLocalSubtitles()
        }
        return
    }
    val minimize = rememberSubtitleMinimizeState()
    val scope = rememberCoroutineScope()
    Column(Modifier.weight(1f).fillMaxWidth().subtitleMinimizeEffect(minimize)) {
        LocalSubtitleHeader(state, session, actions, onPlayerSettings) {
            minimize.minimize(scope) { study.panel = false }
        }
        if (session.translationFailed) RetrySubtitles(session::translateMissing)
        if (segments.isEmpty()) {
            NoLocalSubtitles()
        } else {
            LocalTimeline(state, session, study, actions, segments, active, playing, onSeek, onWord)
        }
    }
}

@Composable
private fun ColumnScope.LocalTimeline(
    state: DualSubUiState,
    session: ExploreSession,
    study: ExploreStudy,
    actions: ExploreActions,
    segments: List<SubtitleSegment>,
    active: Int,
    playing: Boolean,
    onSeek: (Long) -> Unit,
    onWord: (WordTap) -> Unit,
) {
    val source = session.spoken?.let(TranslationLanguages::normalize)
    study.selection?.let { line -> StudySelection(line, source, session.target, onWord) { study.selection = null } }
    val third = thirdStudyLines(state, source, session.target, segments, active, actions)
    val thirdLines =
        remember(third, segments, state.thirdLanguage) {
            val rows =
                if (third.isEmpty()) {
                    emptyMap()
                } else {
                    segments
                        .mapNotNull { line ->
                            third[line.originalText]?.let { line.id to it }
                        }.toMap()
                }
            ThirdLines(session.video.id, state.thirdLanguage, rows)
        }
    val local =
        state.localTimelineState(
            session.video.id,
            segments,
            active,
            source,
            session.target,
            playing,
            study,
            thirdLines,
        )
    CompositionLocalProvider(LocalPlaybackCursor provides null, LocalLineLoop provides study.loop) {
        Box(Modifier.weight(1f).fillMaxWidth().testTag("explore_lines")) {
            SubtitleTimeline(local, onWordClick = onWord, onReplay = { onSeek(it.startMs) })
        }
    }
}

/** Share reading preferences without using the page's cursor, seek, translation status or loop. */
internal fun DualSubUiState.localTimelineState(
    id: String,
    lines: List<SubtitleSegment>,
    active: Int,
    source: String?,
    target: String,
    playing: Boolean,
    study: ExploreStudy,
    third: ThirdLines,
): DualSubUiState =
    copy(
        activeVideoId = id,
        segments = lines,
        currentIndex = active,
        activeWordIndex = -1,
        liveFallback = false,
        playbackPaused = !playing,
        pausedSeek = null,
        studyPlayMode = study.mode,
        studyReplayShowsLines = false,
        sourcePreference = source ?: AUTO_LIVE_LANGUAGE,
        resolvedSourceLanguage = source,
        targetLanguage = target,
        thirdLines = third,
        translatedVisibility = if (study.hidden) CaptionVisibility.NEVER else translatedVisibility,
        fontScale = fontScale * study.scale,
        wordLearningEnabled = wordLearningEnabled && source != null,
        tapToLearnEnabled = tapToLearnEnabled && source != null,
        isDownloadingTranslationModel = false,
        translationError = null,
    )

@Composable
private fun NoLocalSubtitles() {
    Text(
        stringResource(R.string.explore_no_subtitles),
        Modifier.padding(16.dp).testTag("explore_no_subtitles"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The line playing at [positionMs], or -1. */
internal fun activeLine(
    segments: List<SubtitleSegment>,
    positionMs: Long,
): Int =
    segments.indexOfLast { it.startMs <= positionMs }.takeIf { index ->
        index >= 0 && positionMs <= segments[index].endMs + LINE_HOLD_MS
    } ?: -1

@Composable
private fun LocalVideoPlayer(
    layout: VideoLayout,
    video: LocalVideo,
    line: SubtitleSegment?,
    hasSubtitles: Boolean,
    fullscreen: Boolean,
    pinned: Boolean,
    pipLines: List<String>,
    pipOptions: PipCaptions,
    loopLine: Boolean,
    onToggleLoopLine: () -> Unit,
    modifier: Modifier,
    onPlayer: (LocalVideoView) -> Unit,
    onTick: (positionMs: Long, durationMs: Long) -> Unit,
    onSave: (positionMs: Long, durationMs: Long) -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    var failed by remember(video.id) { mutableStateOf(false) }
    var isPlaying by remember(video.id) { mutableStateOf(false) }
    var positionMs by remember(video.id) { mutableLongStateOf(resumePosition(video)) }
    var durationMs by remember(video.id) { mutableLongStateOf(video.durationMs) }
    var showOverlayInPortrait by remember(video.id) { mutableStateOf(false) }
    var controlsShowing by remember(video.id) { mutableStateOf(true) }
    var controlsNonce by remember(video.id) { mutableLongStateOf(0L) }
    val view =
        rememberLocalVideoView(
            video = video,
            initialSpeed = layout.speed,
            onError = { failed = true },
            onSize = { width, height -> layout.size = layout.size.updated(width, height) },
            onPrepared = { mp, dur, plays ->
                layout.soundOnly = isSoundOnly(mp)
                failed = false
                if (dur > 0L) durationMs = dur
                isPlaying = plays
            },
            onCompleted = {
                isPlaying = false
                controlsShowing = true
            },
        )
    LocalVideoLifecycle(
        view = view,
        onPlayer = onPlayer,
        onSave = onSave,
        onPaused = { isPlaying = false },
        onTick = { pos, dur, playing ->
            positionMs = pos
            if (dur > 0L) durationMs = dur
            isPlaying = playing
            onTick(pos, dur)
        },
    )
    // Lets Android float this video when the learner leaves the app, if they turned that on.
    BindLocalVideoPip(view, isPlaying, layout.size.width, layout.size.height) { isPlaying = it }
    LaunchedEffect(controlsShowing, controlsNonce, isPlaying) {
        if (controlsShowing && isPlaying) {
            delay(CONTROLS_AUTO_HIDE_MS)
            controlsShowing = false
        }
    }
    LocalVideoPlayerSurface(
        layout = layout,
        view = view,
        failed = failed,
        line = line,
        hasSubtitles = hasSubtitles,
        fullscreen = fullscreen,
        pinned = pinned,
        pipLines = pipLines,
        pipOptions = pipOptions,
        isPlaying = isPlaying,
        positionMs = positionMs,
        durationMs = durationMs,
        speed = layout.speed,
        loopLine = loopLine,
        showOverlayInPortrait = showOverlayInPortrait,
        controlsShowing = controlsShowing,
        onTapSurface = {
            controlsShowing = !controlsShowing
            controlsNonce++
        },
        onToggleFullscreen = onToggleFullscreen,
        onTogglePlay = {
            if (view.isPlaying) view.pause() else view.start()
            isPlaying = view.isPlaying
            controlsNonce++
        },
        onSeek = { targetMs ->
            view.seekTo(targetMs.toInt())
            positionMs = targetMs
            controlsNonce++
        },
        onCycleSpeed = {
            layout.cycleSpeed()
            view.speed = layout.speed
            controlsNonce++
        },
        onToggleLoopLine = {
            onToggleLoopLine()
            controlsNonce++
        },
        onToggleOverlay = {
            showOverlayInPortrait = !showOverlayInPortrait
            controlsNonce++
        },
        modifier = modifier,
    )
}

@Composable
private fun rememberLocalVideoView(
    video: LocalVideo,
    initialSpeed: Float,
    onError: () -> Unit,
    onSize: (Int, Int) -> Unit,
    onPrepared: (player: android.media.MediaPlayer, durationMs: Long, plays: Boolean) -> Unit,
    onCompleted: () -> Unit,
): LocalVideoView {
    val context = LocalContext.current
    return remember(video.id) {
        LocalVideoView(context, resumePosition(video)).apply {
            speed = initialSpeed
            onVideoSize = onSize
            setOnErrorListener { _, _, _ ->
                playerGone()
                onError()
                true
            }
            setOnPreparedListener { mp ->
                onPlayerReady(mp)
                onPrepared(mp, place.durationMs, place.plays)
            }
            setOnCompletionListener { onCompleted() }
            setVideoURI(Uri.parse(video.uri))
        }
    }
}

@Composable
private fun LocalVideoLifecycle(
    view: LocalVideoView,
    onPlayer: (LocalVideoView) -> Unit,
    onSave: (positionMs: Long, durationMs: Long) -> Unit,
    onPaused: () -> Unit,
    onTick: (positionMs: Long, durationMs: Long, playing: Boolean) -> Unit,
) {
    val tick by rememberUpdatedState(onTick)
    val save by rememberUpdatedState(onSave)
    // From the place kept, not from the player: once the app is off screen the player may be gone, and its time reads 0.
    val saveNow = {
        view.rememberPlace()
        view.place.placeToSave()?.let { save(it, view.place.durationMs) }
    }
    // On stop, not on pause: entering picture-in-picture pauses the activity, and the video must go on there.
    LifecycleStartEffect(view) {
        onStopOrDispose {
            view.leave()
            saveNow()
            onPaused()
        }
    }
    DisposableEffect(view) {
        onPlayer(view)
        onDispose {
            saveNow()
            view.stopPlayback()
        }
    }
    LaunchedEffect(view) {
        var lastSaved = 0L
        while (true) {
            if (view.place.ready) {
                view.rememberPlace()
                val pos = view.place.positionMs
                tick(pos, view.place.durationMs, view.isPlaying)
                if (view.isPlaying && kotlin.math.abs(pos - lastSaved) >= SAVE_POSITION_EVERY_MS) {
                    lastSaved = pos
                    saveNow()
                }
            }
            delay(PLAYER_TICK_MS)
        }
    }
}

@Composable
private fun LocalVideoPlayerSurface(
    layout: VideoLayout,
    view: LocalVideoView,
    failed: Boolean,
    line: SubtitleSegment?,
    hasSubtitles: Boolean,
    fullscreen: Boolean,
    pinned: Boolean,
    pipLines: List<String>,
    pipOptions: PipCaptions,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    loopLine: Boolean,
    showOverlayInPortrait: Boolean,
    controlsShowing: Boolean,
    onTapSurface: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleLoopLine: () -> Unit,
    onToggleOverlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tap by rememberUpdatedState(onTapSurface)
    val seek by rememberUpdatedState(onSeek)
    val showLine = !pinned && (fullscreen || showOverlayInPortrait)
    ExploreVideoFrame(
        modifier = modifier,
        separateCaptions = layout.size.portrait && showLine && hasSubtitles,
        line = line.takeIf { showLine },
        fullscreen = fullscreen,
        controlsShowing = controlsShowing,
        gestures =
            Modifier.pointerInput(view) {
                detectTapGestures(onTap = { tap() }, onDoubleTap = { point ->
                    val jump = if (point.x < size.width / 2f) -10000L else 10000L
                    val end = view.place.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                    seek((view.place.positionMs + jump).coerceIn(0L, end))
                })
            },
    ) { overlay ->
        AndroidView(factory = { view }, modifier = Modifier.videoSurface(layout.size, layout.mode))
        if (layout.soundOnly) SoundOnlyNote(covered = controlsShowing || pinned || failed)
        if (failed) {
            Text(
                stringResource(R.string.explore_error),
                Modifier.padding(24.dp).testTag("explore_error"),
                color = Color.White,
                textAlign = TextAlign.Center,
            )
        }
        if (pinned) {
            // The floating window has no buttons of its own: Android adds Play/Pause, and the lines follow PiP subtitles.
            PipSubtitleOverlay(pipLines, pipOptions)
            return@ExploreVideoFrame
        }
        overlay()
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.45f),
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
        ) {
            IconButton(
                onClick = onToggleFullscreen,
                modifier = Modifier.size(36.dp).testTag("explore_fullscreen"),
            ) {
                Icon(
                    Icons.Default.Fullscreen,
                    stringResource(R.string.explore_fullscreen),
                    tint = if (fullscreen) MaterialTheme.colorScheme.primary else Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (controlsShowing && !failed) {
            CenterPlayPauseButton(
                isPlaying = isPlaying,
                onTogglePlay = onTogglePlay,
                modifier = Modifier.align(Alignment.Center),
            )
            LocalVideoControlsBar(
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                speed = speed,
                loopLine = loopLine,
                showOverlay = fullscreen || showOverlayInPortrait,
                canToggleOverlay = !fullscreen && line != null,
                onTogglePlay = onTogglePlay,
                onSeek = onSeek,
                onCycleSpeed = onCycleSpeed,
                onToggleLoopLine = onToggleLoopLine,
                onToggleOverlay = onToggleOverlay,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** Keep the same video view mounted through rotation, subtitle gaps and full screen. */
@Composable
internal fun ExploreVideoFrame(
    modifier: Modifier,
    separateCaptions: Boolean,
    line: SubtitleSegment?,
    fullscreen: Boolean,
    controlsShowing: Boolean,
    gestures: Modifier = Modifier,
    picture: @Composable BoxScope.(overlay: @Composable () -> Unit) -> Unit,
) {
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.scrim)) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .then(gestures),
            contentAlignment = Alignment.Center,
        ) {
            picture {
                if (!separateCaptions && line != null) {
                    val lift = if (controlsShowing) CONTROLS_LIFT else 8.dp
                    VideoLine(
                        line = line,
                        compact = !fullscreen,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(top = 44.dp, bottom = lift),
                    )
                }
            }
        }
        if (separateCaptions) {
            // Reserve a stable band between cues. Cap it when the divider is dragged down to 100 dp.
            Box(
                Modifier.fillMaxWidth().layout { measurable, constraints ->
                    val desired = (if (fullscreen) 156.dp else 96.dp).roundToPx()
                    val height = minOf(desired, constraints.maxHeight * 2 / 5)
                    val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                    layout(child.width, height) { child.place(0, 0) }
                },
                contentAlignment = Alignment.Center,
            ) {
                if (line != null) {
                    androidx.compose.runtime.key(line.id) {
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                            VideoLine(line, !fullscreen, Modifier.verticalScroll(rememberScrollState()))
                        }
                    }
                }
            }
        }
    }
}

/** An audio file has no picture: a note stands in its place, unless something else is there. */
@Composable
private fun SoundOnlyNote(covered: Boolean) {
    if (covered) return
    Icon(
        Icons.Default.MusicNote,
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.6f),
        modifier = Modifier.size(56.dp).testTag("explore_sound_only"),
    )
}

@Composable
private fun CenterPlayPauseButton(
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.55f),
        modifier = modifier,
    ) {
        IconButton(
            onClick = onTogglePlay,
            modifier = Modifier.size(56.dp).testTag("explore_center_play_pause"),
        ) {
            if (isPlaying) {
                PauseBarsIcon(
                    tint = Color.White,
                    barWidth = 5.dp,
                    barHeight = 22.dp,
                    gap = 5.dp,
                )
            } else {
                Icon(
                    Icons.Default.PlayArrow,
                    stringResource(R.string.playback_play),
                    tint = Color.White,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}

@Composable
private fun LocalVideoControlsBar(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    loopLine: Boolean,
    showOverlay: Boolean,
    canToggleOverlay: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleLoopLine: () -> Unit,
    onToggleOverlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxDuration = durationMs.coerceAtLeast(1L)
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
    ) {
        Slider(
            value = positionMs.coerceIn(0L, maxDuration).toFloat(),
            onValueChange = { onSeek(it.toLong()) },
            valueRange = 0f..maxDuration.toFloat(),
            colors =
                SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                ),
            modifier = Modifier.fillMaxWidth().height(20.dp).testTag("explore_seek_bar"),
        )
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onTogglePlay, modifier = Modifier.size(32.dp).testTag("explore_play_pause")) {
                if (isPlaying) {
                    PauseBarsIcon(tint = Color.White)
                } else {
                    Icon(
                        Icons.Default.PlayArrow,
                        stringResource(R.string.playback_play),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                text = "${clockTime(positionMs)} / ${clockTime(durationMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = onCycleSpeed,
                shape = RoundedCornerShape(10.dp),
                color = Color.White.copy(alpha = 0.16f),
                modifier = Modifier.testTag("explore_speed"),
            ) {
                Text(
                    text = stringResource(R.string.ai_action_speed_value, formatPlaybackSpeed(speed)),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (speed == 1.0f) Color.White else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            IconButton(onClick = onToggleLoopLine, modifier = Modifier.size(32.dp).testTag("explore_loop_line")) {
                Icon(
                    Icons.Default.RepeatOne,
                    stringResource(if (loopLine) R.string.player_stop_loop_line else R.string.player_loop_line),
                    tint = if (loopLine) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                )
            }
            if (canToggleOverlay) {
                IconButton(onClick = onToggleOverlay, modifier = Modifier.size(32.dp).testTag("explore_toggle_overlay")) {
                    Icon(
                        Icons.Default.ClosedCaption,
                        stringResource(if (showOverlay) R.string.player_hide_dual_subtitles else R.string.player_show_dual_subtitles),
                        tint = if (showOverlay) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PauseBarsIcon(
    tint: Color,
    barWidth: Dp = 3.dp,
    barHeight: Dp = 13.dp,
    gap: Dp = 3.dp,
) {
    val label = stringResource(R.string.playback_pause)
    Row(
        modifier = Modifier.semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(barWidth).height(barHeight).background(tint, RoundedCornerShape(1.dp)))
        Box(Modifier.width(barWidth).height(barHeight).background(tint, RoundedCornerShape(1.dp)))
    }
}

private fun nextPlaybackSpeed(current: Float): Float =
    LOCAL_SPEED_OPTIONS[(LOCAL_SPEED_OPTIONS.indexOf(current) + 1) % LOCAL_SPEED_OPTIONS.size]

private fun formatPlaybackSpeed(speed: Float): String = if (speed == 1.0f) "1" else speed.toString()

/** The playing line and its translation over the bottom of the video; [compact] on the small video, so it covers less. */
@Composable
internal fun VideoLine(
    line: SubtitleSegment,
    compact: Boolean,
    modifier: Modifier,
) {
    val lines = if (compact) 2 else 3
    Column(
        modifier
            .padding(horizontal = 12.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), MaterialTheme.shapes.small)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            line.originalText,
            style = (if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium).withSubtitleFont(),
            textAlign = TextAlign.Center,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
        line.translatedText?.let {
            Text(
                it,
                style = (if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium).withSubtitleFont(),
                color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LocalSubtitleHeader(
    state: DualSubUiState,
    session: ExploreSession,
    actions: ExploreActions,
    onPlayerSettings: (Boolean) -> Unit,
    onHide: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val locale = currentInterfaceLocale()
    val source = session.spoken?.let { languageDisplayName(it, locale) } ?: stringResource(R.string.explore_spoken_unknown)
    SubtitlePanelHeader(
        title = stringResource(R.string.player_source_to_target, source, languageDisplayName(session.target, locale)),
        onSettings = { open = true },
        onLongPressSettings = { onPlayerSettings(true) },
        onHide = onHide,
        note = {
            session.aiProgress?.let {
                Text(
                    stringResource(R.string.ai_subtitles_progress, clockTime(it.doneMs), clockTime(it.totalMs)),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
    if (!open) return
    QuickLanguageSettingsDialog(
        sourcePreference = session.spoken.orEmpty(),
        targetLanguage = session.target,
        availableSourceLanguages = emptyList(),
        recentTargetLanguages = state.recentTargetLanguages,
        onSourceChange = session::chooseSpoken,
        onTargetChange = session::chooseTarget,
        thirdLine = state.thirdLine,
        onThirdLineChange = actions.onThirdLineChange,
        originalVisibility = state.originalVisibility,
        translatedVisibility = state.translatedVisibility,
        onCaptionVisibilityChange = actions.onCaptionVisibilityChange,
        onOpenAllSettings = {
            open = false
            onPlayerSettings(false)
        },
        localControls = { LocalFileControls(session) },
        onDismiss = { open = false },
    )
}

@Composable
private fun LocalFileControls(session: ExploreSession) {
    val transcript = session.transcript ?: return
    var expanded by remember { mutableStateOf(false) }
    val ai = transcript.source == LocalTranscriptSource.AI
    TextButton(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth().testTag("explore_source"),
    ) {
        Text(stringResource(R.string.explore_subtitle_source), modifier = Modifier.weight(1f))
        Text(stringResource(if (ai) R.string.explore_source_ai else R.string.ai_attach_file))
        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
    }
    if (expanded || session.aiProgress != null) ExploreTools(session)
    if (session.aiProgress == null) {
        ExploreSegmentedSyncBar(session.subtitleOffsetMs, session::shiftSubtitleOffset, session::resetSubtitleOffset)
        if (ai && !transcript.complete) {
            TextButton(onClick = session::makeWithAi, modifier = Modifier.testTag("explore_make_ai")) {
                Text(stringResource(R.string.explore_ai_continue) + " · " + clockTime(transcript.aiDoneUntilMs))
            }
        }
    }
}

/** Import and explicit AI generation before the first line, file management afterwards. */
@Composable
private fun ExploreTools(session: ExploreSession) {
    val context = LocalContext.current
    val transcript = session.transcript
    var askRemove by remember { mutableStateOf(false) }
    val pickFile =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) session.useSubtitleFile(uri, displayName(context, uri))
        }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ExploreActionRow(
            session = session,
            onPickFile = { pickFile.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream", "*/*")) },
            onAskRemove = { askRemove = true },
        )
        if (askRemove && transcript != null) {
            RemoveSubtitlesDialog(
                ai = transcript.source == LocalTranscriptSource.AI,
                onRemove = {
                    askRemove = false
                    session.removeSubtitles()
                },
                onKeep = { askRemove = false },
            )
        }
        if (transcript == null && session.aiProgress == null) {
            Text(stringResource(R.string.explore_ai_note), style = MaterialTheme.typography.bodySmall)
        }
        session.problem?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (transcript == null) ExploreLanguages(session)
    }
}

@Composable
private fun ExploreActionRow(
    session: ExploreSession,
    onPickFile: () -> Unit,
    onAskRemove: () -> Unit,
) {
    val transcript = session.transcript
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val progress = session.aiProgress
        if (progress != null) {
            Text(
                stringResource(R.string.ai_subtitles_progress, clockTime(progress.doneMs), clockTime(progress.totalMs)),
                Modifier.align(Alignment.CenterVertically).testTag("explore_ai_progress"),
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = session::stopAi, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                Text(stringResource(R.string.whole_transcript_export_cancel))
            }
            return@FlowRow
        }
        OutlinedButton(
            onClick = onPickFile,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier.height(34.dp).testTag("explore_add_subtitles"),
        ) { Text(stringResource(R.string.explore_add_subtitles), style = MaterialTheme.typography.labelMedium) }
        if (transcript == null) {
            Button(
                onClick = session::makeWithAi,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.height(34.dp).testTag("explore_make_ai"),
            ) {
                Text(
                    stringResource(R.string.ai_subtitles_make),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (transcript != null) {
            TextButton(
                onClick = onAskRemove,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.height(34.dp).testTag("explore_remove_subtitles"),
            ) { Text(stringResource(R.string.explore_remove_subtitles), style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun ExploreSegmentedSyncBar(
    offsetMs: Long,
    onShift: (Long) -> Unit,
    onReset: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TextButton(
                onClick = { onShift(-SUBTITLE_SYNC_STEP_MS) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp).testTag("explore_sync_earlier"),
            ) { Text(stringResource(R.string.explore_sync_earlier), style = MaterialTheme.typography.labelMedium) }
            Box(Modifier.width(1.dp).height(16.dp).background(MaterialTheme.colorScheme.outlineVariant))
            TextButton(
                onClick = onReset,
                enabled = offsetMs != 0L,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp).testTag("explore_sync_reset"),
            ) {
                Text(
                    stringResource(R.string.explore_sync_reset, formatSubtitleOffset(offsetMs)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Box(Modifier.width(1.dp).height(16.dp).background(MaterialTheme.colorScheme.outlineVariant))
            TextButton(
                onClick = { onShift(SUBTITLE_SYNC_STEP_MS) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp).testTag("explore_sync_later"),
            ) { Text(stringResource(R.string.explore_sync_later), style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@Composable
private fun ExploreLanguages(session: ExploreSession) {
    val locale = currentInterfaceLocale()
    var picking by remember { mutableStateOf<String?>(null) }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val spoken = session.spoken
            TextButton(
                onClick = { picking = SPOKEN },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp).testTag("explore_spoken"),
            ) {
                Text(
                    if (spoken == null) {
                        stringResource(R.string.explore_spoken_unknown)
                    } else {
                        stringResource(R.string.explore_spoken, languageDisplayName(spoken, locale))
                    },
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            TextButton(
                onClick = { picking = TARGET },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(32.dp).testTag("explore_target"),
            ) {
                Text(
                    stringResource(R.string.ai_action_target_language, languageDisplayName(session.target, locale)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
    val which = picking ?: return
    var query by remember(which) { mutableStateOf("") }
    val title =
        if (which == SPOKEN) {
            stringResource(R.string.explore_spoken_unknown)
        } else {
            stringResource(R.string.ai_action_target_language, languageDisplayName(session.target, locale))
        }
    val choices = remember(which) { TranslationLanguages.choices().map { LanguageChoice(it.code, it.name) } }
    LanguagePickerDialog(
        title = title,
        choices = choices,
        selectedCode = (if (which == SPOKEN) session.spoken else session.target).orEmpty(),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        onChoice = { choice ->
            if (which == SPOKEN) session.chooseSpoken(choice.code) else session.chooseTarget(choice.code)
            picking = null
        },
        onDismiss = { picking = null },
        testTagPrefix = "explore_$which",
    )
}

/** Asked before a video's subtitles go, since AI subtitles take a while to make again. */
@Composable
private fun RemoveSubtitlesDialog(
    ai: Boolean,
    onRemove: () -> Unit,
    onKeep: () -> Unit,
) {
    val note = if (ai) R.string.explore_remove_subtitles_ai else null
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.explore_remove_subtitles_ask)) },
        text = note?.let { body -> { Text(stringResource(body)) } },
        confirmButton = {
            TextButton(onClick = onRemove, modifier = Modifier.testTag("explore_remove_subtitles_yes")) {
                Text(stringResource(R.string.my_transcript_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeep, modifier = Modifier.testTag("explore_remove_subtitles_keep")) {
                Text(stringResource(R.string.ai_action_cancel))
            }
        },
    )
}

/** The video's lines; the playing one stays in view, and a tap plays from a line. */
@Composable
internal fun ColumnScope.ExploreLines(
    state: DualSubUiState,
    source: String?,
    target: String,
    study: ExploreStudy,
    actions: ExploreActions,
    segments: List<SubtitleSegment>,
    active: Int,
    onSeek: (Long) -> Unit,
    onWord: (WordTap) -> Unit,
    showOriginal: Boolean = true,
    showTranslation: Boolean = true,
) {
    study.selection?.let { line -> StudySelection(line, source, target, onWord) { study.selection = null } }
    val list = rememberLazyListState()
    val followScroll = remember { FollowScroll() }
    var follow by remember { mutableStateOf(true) }
    // A tapped line becomes the playing one a moment later; the list follows again from there.
    var tapped by remember { mutableIntStateOf(-1) }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) {
                follow = false
                tapped = -1
            }
        }
    }
    LaunchedEffect(active, tapped) {
        if (tapped >= 0 && active == tapped) {
            follow = true
            tapped = -1
        }
    }
    if (!follow) {
        TextButton(onClick = {
            follow = true
        }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(stringResource(R.string.explore_follow)) }
    }
    LaunchedEffect(active, follow) {
        if (active >= 0 && follow) followScroll.during { list.animateScrollToItem((active - 1).coerceAtLeast(0)) }
    }
    if (segments.isEmpty()) {
        Text(
            stringResource(R.string.explore_no_subtitles),
            Modifier.padding(16.dp).testTag("explore_no_subtitles"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val third = thirdStudyLines(state, source, target, segments, active, actions)
    CompositionLocalProvider(LocalFollowScroll provides followScroll) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().testTag("explore_lines"),
            state = list,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
            itemsIndexed(segments, key = { index, _ -> index }) { index, segment ->
                CompactSubtitleCard(
                    segment = segment,
                    active = index == active,
                    fontScale = state.fontScale * study.scale,
                    showOriginal = showOriginal,
                    showTranslation = showTranslation && !study.hidden,
                    originalColor = subtitleColor(state.originalColorKey, appThemeIsLight()),
                    translatedColor = subtitleColor(state.translatedColorKey, appThemeIsLight()),
                    highlightColor = subtitleColor(state.highlightColorKey, appThemeIsLight()),
                    thirdText = if (study.hidden) null else third[segment.originalText],
                    thirdLanguage = state.thirdLanguage,
                    onReplay = {
                        tapped = index
                        onSeek(segment.startMs)
                    },
                    wordLearningEnabled = state.wordLearningEnabled && source != null,
                    wordLearningTarget = state.wordLearningTarget,
                    tapToLearnEnabled = state.tapToLearnEnabled && source != null,
                    resolvedSourceLanguage = source,
                    targetLanguage = target,
                    onWordClick = onWord,
                    translationPosition = state.translationPosition,
                )
            }
        }
    }
}

internal class VideoLayout(
    context: android.content.Context,
    id: String,
) {
    private val prefs = context.getSharedPreferences("explore_places", 0)
    private val key = "layout_$id"
    private val speedKey = "speed_$id"
    var speed by mutableFloatStateOf(prefs.getFloat(speedKey, 1f).takeIf { it in LOCAL_SPEED_OPTIONS } ?: 1f)
        private set

    fun cycleSpeed() {
        speed = nextPlaybackSpeed(speed)
        prefs.edit().putFloat(speedKey, speed).apply()
    }

    var size by mutableStateOf(ExploreVideoSize())

    /** The file has sound and no picture, such as an MP3. */
    var soundOnly by mutableStateOf(false)
    var height by mutableFloatStateOf(prefs.getFloat(key, 0f))
    var mode by androidx.compose.runtime.mutableIntStateOf(prefs.getInt(key + "mode", 0))

    fun save() =
        prefs
            .edit()
            .putFloat(key, height)
            .putInt(key + "mode", mode)
            .apply()
}

@Composable
private fun VideoMenu(
    layout: VideoLayout,
    study: ExploreStudy,
    lines: List<SubtitleSegment>,
    active: Int,
    seek: (Long) -> Unit,
) {
    if (layout.soundOnly && lines.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("explore_video_menu")) {
            Icon(Icons.Default.MoreVert, stringResource(R.string.ai_menu_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (lines.isNotEmpty()) {
                StudyControls(study, lines, active) {
                    open = false
                    seek(it)
                }
            }
            if (!layout.soundOnly) {
                FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(R.string.explore_fit, R.string.explore_fill, R.string.explore_original).forEachIndexed { i, label ->
                        FilterChip(
                            selected = layout.mode == i,
                            onClick = {
                                layout.mode = i
                                layout.save()
                                open = false
                            },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerDivider(
    layout: VideoLayout,
    height: Float,
    screenHeight: Int,
) {
    val density = LocalDensity.current.density
    Box(
        Modifier.fillMaxWidth().height(16.dp).pointerInput(layout, layout.size.portrait, screenHeight) {
            detectVerticalDragGestures(onDragEnd = { layout.save() }) { change, delta ->
                change.consume()
                layout.height =
                    ((layout.height.takeIf { it > 0 } ?: height) + delta / density).coerceIn(
                        100f,
                        (screenHeight * .56f).coerceAtLeast(100f),
                    )
            }
        },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(44.dp, 4.dp).background(MaterialTheme.colorScheme.outline)) }
}

/** Measure in the current picture area, including on the first frame after a resize. */
internal fun Modifier.videoSurface(
    size: ExploreVideoSize,
    mode: Int,
): Modifier =
    layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val scale = size.scale(width, height, mode)
        val pictureWidth = if (scale == null) width else (size.width * scale).roundToInt()
        val pictureHeight = if (scale == null) height else (size.height * scale).roundToInt()
        val picture = measurable.measure(Constraints.fixed(pictureWidth, pictureHeight))
        layout(width, height) {
            picture.place((width - pictureWidth) / 2, (height - pictureHeight) / 2)
        }
    }
