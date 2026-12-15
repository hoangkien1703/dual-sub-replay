package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.VideoKeys
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import kotlin.math.sin

/*
 * Holiday effects when the app opens (owner requests 2026-12-14): fireworks on Jan 1 to 3, light snow on Dec 24 to 26
 * (a fuller snowfall on the first open on Dec 25 or 26) and red-and-gold fireworks with petals in the first three days
 * of Lunar New Year, drawn for a few seconds over the app, plus a greeting banner in the top bar with the big effect,
 * once a year on the first open within those days. Dates and rules:
 * HolidayCalendar.kt and docs/project/holiday-effects.md.
 *
 * - Short and touch-through: simple effects end within 3 s and a tap skips them, big ones within 6 s (the tap still
 *   reaches the app); an effect ends as soon as a video's subtitles move, and simple ones don't show while a video is
 *   open.
 * - Android's "Remove animations": no fireworks or snow, the banner stays still.
 * - Off with Settings → Updates & messages → Holiday effects, or the remote switch `holiday_effects: "off"`.
 */

/** Settings → Updates & messages → Holiday effects; on by default. */
internal const val HOLIDAY_EFFECTS_PREFERENCE = "holiday_effects"

/** Its own file, so Reset all settings never shows this year's big effect again. */
private const val HOLIDAY_SHOWN_PREFERENCES = "holiday_effects_shown"
private const val BIG_SHOWN_KEY = "big_shown"
private const val LAST_SHOWN_KEY = "last_shown_at"

internal fun holidayShownStore(context: Context): SharedPreferences = context.getSharedPreferences(HOLIDAY_SHOWN_PREFERENCES, 0)

/**
 * Forgets which effects were shown and when, so the next open shows the big one again (the test date uses this). Later
 * opens then keep the usual gap, as on a real holiday.
 */
internal fun forgetShownHolidayEffects(editor: SharedPreferences.Editor) {
    editor.remove(BIG_SHOWN_KEY).remove(LAST_SHOWN_KEY)
}

internal fun readHolidayEffectsSetting(context: Context): Boolean =
    context.getSharedPreferences("dual_sub_preferences", 0).getBoolean(HOLIDAY_EFFECTS_PREFERENCE, true)

/** The Holiday effects setting, following the settings page, the AI assistant and "Reset all settings". */
@Composable
private fun rememberHolidayEffectsSetting(): Boolean {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var on by remember { mutableStateOf(readHolidayEffectsSetting(context)) }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == HOLIDAY_EFFECTS_PREFERENCE || key == null) on = readHolidayEffectsSetting(context)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return on
}

/** True while holiday looks may show: the setting is on and the remote switch hasn't turned them off. */
@Composable
internal fun rememberHolidayEffectsOn(): Boolean {
    val setting = rememberHolidayEffectsSetting()
    val switches by RemoteSwitchState.switches.collectAsStateWithLifecycle()
    return setting && !switches.holidayEffectsOff
}

/** Settings → Updates & messages → Holiday effects. */
@Composable
internal fun HolidayEffectsSetting() {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    SettingsSwitchRow(
        title = stringResource(R.string.settings_holiday_effects_title),
        description = stringResource(R.string.settings_holiday_effects_description),
        checked = rememberHolidayEffectsSetting(),
        onCheckedChange = { preferences.edit().putBoolean(HOLIDAY_EFFECTS_PREFERENCE, it).apply() },
        testTag = "holiday_effects_switch",
    )
    HolidayTestDateSetting()
}

/** True when the phone's "Remove animations" is on. */
internal fun systemAnimationsOff(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

/** What the holiday effects show right now; the top bar draws [bannerOn], the page draws [overlayOn]. */
@Stable
internal class HolidayEffects {
    var show by mutableStateOf<HolidayShow?>(null)
        private set
    var overlayOn by mutableStateOf(false)
        private set
    var bannerOn by mutableStateOf(false)
        private set
    var bannerScrolls by mutableStateOf(true)
        private set

    /**
     * False from a cold start until [HOLIDAY_AFTER_APP_OPEN_MS] after the app-open animation has finished, so the
     * effect and the banner wait and never play under or over it (owner ask, 2026-12-15). Always true when the app
     * comes back to the front without that animation.
     */
    var afterAppOpen by mutableStateOf(AppOpenMotion.finished)
        internal set

    fun start(
        show: HolidayShow,
        animationsOff: Boolean,
    ) {
        this.show = show
        overlayOn = !animationsOff
        bannerOn = show.big
        bannerScrolls = !animationsOff
        if (!overlayOn && !bannerOn) this.show = null
    }

    fun overlayDone() {
        overlayOn = false
        if (!bannerOn) show = null
    }

    fun bannerDone() {
        bannerOn = false
        if (!overlayOn) show = null
    }

    /** A video's subtitles moved: the fireworks end and the banner stops moving, so nothing animates over playback. */
    fun videoPlaying() {
        bannerScrolls = false
        overlayDone()
    }

    fun clear() {
        held = null
        overlayOn = false
        bannerOn = false
        show = null
    }

    /** A big effect kept back at this open because a video page was open, and the year it counts for. */
    private var held: Pair<HolidayShow, Int>? = null

    /**
     * The app came to the front. On a video page (also one that is still reopening as the app opens), the playing
     * video would end the effect at once: a big effect waits until the person leaves that page ([onLeftVideoPage]), and
     * a simple one is skipped. Neither counts as shown until it shows (owner report, 2026-12-14).
     */
    fun onOpen(
        context: Context,
        date: LocalDate,
        lunarCulture: String?,
        onVideoPage: Boolean,
        skipGap: Boolean = false,
    ) {
        held = null
        val store = holidayShownStore(context)
        val shown = store.getStringSet(BIG_SHOWN_KEY, null).orEmpty()
        // Saved, not kept in memory, so the gap (at most two small effects an hour) holds when Android closes the app.
        val now = System.currentTimeMillis()
        val last = store.getLong(LAST_SHOWN_KEY, 0L).takeIf { it in 1..now }
        val sinceLast = if (skipGap) null else last?.let { now - it }
        val next = holidayShowOnOpen(date, shown, sinceLast, lunarCulture) ?: return
        if (onVideoPage) {
            if (next.big) held = next to date.year
            return
        }
        showAndRemember(context, next, date.year)
    }

    /** The person left the video page: a big effect kept back when the app opened shows now. */
    fun onLeftVideoPage(context: Context) {
        val (next, year) = held ?: return
        held = null
        showAndRemember(context, next, year)
    }

    private fun showAndRemember(
        context: Context,
        next: HolidayShow,
        year: Int,
    ) {
        val store = holidayShownStore(context)
        val shown = store.getStringSet(BIG_SHOWN_KEY, null).orEmpty()
        val editor = store.edit().putLong(LAST_SHOWN_KEY, System.currentTimeMillis())
        if (next.big) editor.putStringSet(BIG_SHOWN_KEY, keptHolidayKeys(shown, year) + next.day.bigKey(next.year))
        editor.apply()
        start(next, systemAnimationsOff(context))
    }
}

/** True on a video page: a video is open, or the open tab's page is a video that reopens a moment after the app opens. */
internal fun DualSubUiState.onVideoPage(): Boolean {
    val openTabUrl = browserTabs.active?.url
    return activeVideoId != null || openTabUrl?.let(VideoKeys::fromUrl) != null
}

/** The phone's own language (not the app's interface language, which may be set apart from it). */
private fun systemLanguage(): String? {
    val locales = Resources.getSystem().configuration.locales
    return if (locales.isEmpty()) null else locales.get(0).language
}

/**
 * The holiday effects for each app open (each time the app comes to the front). [nativeLanguage] and
 * [learningLanguage] (then the phone's language) choose whether Lunar New Year shows, and whose day it is.
 * [onVideoPage] is true while a video is open or the open tab's page is a video (it reopens as the app opens).
 */
@Composable
internal fun rememberHolidayEffects(
    nativeLanguage: String?,
    learningLanguage: String?,
    onVideoPage: Boolean,
): HolidayEffects {
    val context = LocalContext.current
    val forced = LocalHolidayLogoDate.current
    val effects = remember { HolidayEffects() }
    val on = rememberHolidayEffectsOn()
    val currentOn by rememberUpdatedState(on)
    val currentOnVideoPage by rememberUpdatedState(onVideoPage)
    val phoneLanguage = remember { systemLanguage() }
    val culture by rememberUpdatedState(lunarNewYearCultureFor(nativeLanguage, learningLanguage, phoneLanguage))
    SideEffect { HolidayLogoCulture.culture = culture }
    // Read when the app opens, so a test date picked in Settings shows on the next open, not behind Settings.
    val testDate by rememberUpdatedState(rememberHolidayTestDate())
    LaunchedEffect(on) { if (!on) effects.clear() }
    LaunchedEffect(effects) {
        if (effects.afterAppOpen) return@LaunchedEffect
        snapshotFlow { AppOpenMotion.finished }.first { it }
        delay(HOLIDAY_AFTER_APP_OPEN_MS)
        effects.afterAppOpen = true
    }
    LifecycleStartEffect(effects, forced) {
        val test = if (forced == null) testDate else null
        if (currentOn) {
            val testCulture = if (test != null) culture ?: HOLIDAY_TEST_LUNAR_CULTURE else culture
            effects.onOpen(context, forced ?: test ?: LocalDate.now(), testCulture, currentOnVideoPage)
        }
        onStopOrDispose { effects.clear() }
    }
    LaunchedEffect(effects, onVideoPage) { if (!onVideoPage) effects.onLeftVideoPage(context) }
    // A still banner shows for HOLIDAY_BANNER_MS; a scrolling one ends after its passes (this is only a backstop).
    LaunchedEffect(effects.show, effects.bannerOn, effects.bannerScrolls, effects.afterAppOpen) {
        if (effects.bannerOn && effects.afterAppOpen) {
            delay(if (effects.bannerScrolls) HOLIDAY_BANNER_MAX_MS else HOLIDAY_BANNER_MS)
            effects.bannerDone()
        }
    }
    return effects
}

/**
 * The greeting across the whole top bar, behind its two buttons (draw the buttons after it). It shows only between
 * them: it slides out from behind the right button and goes in behind the left one.
 */
@Composable
internal fun HolidayBannerSlot(
    effects: HolidayEffects,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().height(TOP_BAR_BUTTON_HEIGHT), contentAlignment = Alignment.Center) {
        val show = effects.show
        if (show != null && effects.bannerOn && effects.afterAppOpen) {
            HolidayBanner(show, effects.bannerScrolls, onDone = effects::bannerDone)
        }
    }
}

/**
 * The effect over the page; it ends as soon as a video's subtitles move, so it never covers them while playing. With
 * a video open ([videoOpen]), the simple effects of later opens (light snow, small fireworks) don't show at all.
 */
@Composable
internal fun HolidayOverlay(
    effects: HolidayEffects,
    videoOpen: Boolean,
) {
    val show = effects.show ?: return
    if (videoOpen && !show.big) {
        LaunchedEffect(show) { effects.overlayDone() }
        return
    }
    val cursor = LocalPlaybackCursor.current
    if (cursor != null) {
        LaunchedEffect(show, cursor) {
            cursor.drop(1).first()
            effects.videoPlaying()
        }
    }
    if (effects.overlayOn && effects.afterAppOpen) HolidayEffectOverlay(show, effects::overlayDone)
}

/**
 * Goes on the page under the effect: a tap anywhere ends a simple effect at once. A big one keeps playing, so a
 * stray tap can't lose the once-a-year effect (owner ask, 2026-12-14); it still ends when a video starts playing. It
 * only watches the touch, so the tap still reaches the page as usual.
 */
internal fun Modifier.holidayTapToSkip(effects: HolidayEffects): Modifier =
    pointerInput(effects) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val skippable = effects.afterAppOpen && effects.overlayOn && effects.show?.big == false
                if (event.type == PointerEventType.Press && skippable) effects.overlayDone()
            }
        }
    }

/** The greeting for [show]'s banner, in the interface language (Lunar New Year adds the culture's own wish). */
@Composable
internal fun holidayGreeting(show: HolidayShow): String =
    when (show.day) {
        HolidayDay.NEW_YEAR -> stringResource(R.string.holiday_new_year_greeting, show.year)
        HolidayDay.CHRISTMAS -> stringResource(R.string.holiday_christmas_greeting)
        // Each culture's own name for the day: Tết, Spring Festival, Seollal (owner, 2026-12-14), after its own wish.
        HolidayDay.LUNAR_NEW_YEAR ->
            when (show.culture) {
                "zh" -> stringResource(R.string.holiday_spring_festival_greeting, stringResource(R.string.holiday_lunar_greeting_zh))
                "ko" -> stringResource(R.string.holiday_seollal_greeting, stringResource(R.string.holiday_lunar_greeting_ko))
                else -> stringResource(R.string.holiday_tet_greeting, stringResource(R.string.holiday_lunar_greeting_vi))
            }
    }

/**
 * The greeting, always on one line (owner, 2026-12-14). Scrolling, it runs from behind the right button ([buttonWidth]
 * at each side) to behind the left one, slowly enough to read, twice, then calls [onDone]. Still (Remove animations,
 * or a video playing), it sits between the buttons and gets smaller to fit.
 */
@Composable
internal fun HolidayBanner(
    show: HolidayShow,
    scrolling: Boolean,
    modifier: Modifier = Modifier,
    buttonWidth: Dp = TOP_BAR_BUTTON_WIDTH,
    onDone: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val color = if (show.day == HolidayDay.LUNAR_NEW_YEAR) colors.error else colors.primary
    val style = MaterialTheme.typography.titleSmall.copy(color = color)
    val text = holidayGreeting(show)
    if (scrolling) {
        RightToLeftText(text, style, buttonWidth, onDone, modifier.testTag("holiday_banner"))
    } else {
        BasicText(
            text = text,
            modifier = modifier.padding(horizontal = buttonWidth).testTag("holiday_banner"),
            style = style.copy(textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = BANNER_MIN_SIZE, maxFontSize = style.fontSize),
        )
    }
}

/**
 * [text] on one line, moving from right to left at [BANNER_SPEED] per second across the full width. It is hidden under
 * [edge] at each side (where the top bar's buttons are) and fades in and out next to them.
 */
@Composable
private fun RightToLeftText(
    text: String,
    style: TextStyle,
    edge: Dp,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val speed = with(LocalDensity.current) { BANNER_SPEED.toPx() }
    // Sizes from the last layout (width, text width); not state, so measuring doesn't restart anything.
    val sizes = remember { IntArray(2) }
    val travelled = remember(text) { mutableFloatStateOf(0f) }
    val currentOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(text, speed) {
        repeat(BANNER_PASSES) { pass ->
            travelled.floatValue = 0f
            // The first pass waits for the big effect to be enjoyed first (owner, 2026-12-14).
            delay(if (pass == 0) HOLIDAY_BANNER_DELAY_MS else BANNER_PAUSE_MS)
            val start = withFrameMillis { it }
            do {
                travelled.floatValue = (withFrameMillis { it } - start) / 1_000f * speed
            } while (sizes[0] == 0 || travelled.floatValue < sizes[0] + sizes[1])
        }
        currentOnDone()
    }
    val mask = MaterialTheme.colorScheme.onSurface
    Layout(
        content = { BasicText(text, style = style, maxLines = 1, softWrap = false) },
        modifier =
            modifier
                .fillMaxWidth()
                .clipToBounds()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val hidden = ((edge - BANNER_FADE / 2).toPx() / size.width).coerceIn(0f, 0.4f)
                    val shown = ((edge + BANNER_FADE / 2).toPx() / size.width).coerceIn(hidden, 0.45f)
                    val clear = mask.copy(alpha = 0f)
                    val stops = arrayOf(0f to clear, hidden to clear, shown to mask, 1f - shown to mask, 1f - hidden to clear, 1f to clear)
                    drawRect(Brush.horizontalGradient(*stops), blendMode = BlendMode.DstIn)
                },
    ) { measurables, constraints ->
        val line = measurables.first().measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
        val width = constraints.maxWidth
        sizes[0] = width
        sizes[1] = line.width
        layout(width, line.height) {
            line.placeWithLayer(0, 0) { translationX = width - travelled.floatValue }
        }
    }
}

/** Slow enough to read (owner, 2026-12-14): a long greeting takes about 15 s to cross a phone. */
private val BANNER_SPEED = 50.dp
private val BANNER_FADE = 24.dp
private val BANNER_MIN_SIZE = 10.sp
private const val BANNER_PASSES = 2
private const val BANNER_PAUSE_MS = 400L

/**
 * Draws [show]'s effect over the app for its few seconds, then calls [onDone]. It takes no touches. Tests pass
 * [frozenAtMs] to draw one moment of it.
 */
@Composable
internal fun HolidayEffectOverlay(
    show: HolidayShow,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    frozenAtMs: Long? = null,
) {
    val palette = holidayPalette(MaterialTheme.colorScheme, show.day.look)
    val fireworks = remember(show.big) { fireworkShow(show.big) }
    val flakes =
        remember(show) {
            when {
                show.day.look == HolidayLook.SNOW && show.big -> fallingFlakes()
                show.day.look == HolidayLook.SNOW -> fallingFlakes(count = LIGHT_SNOW_FLAKES, maxDelayMs = LIGHT_SNOW_MAX_DELAY_MS)
                show.day.look == HolidayLook.LUNAR && show.big -> fallingFlakes(PETAL_SEED)
                else -> emptyList()
            }
        }
    val duration = remember(show) { holidayEffectDurationMs(show) }
    val elapsed = remember(show) { mutableLongStateOf(frozenAtMs ?: 0L) }
    val currentOnDone by rememberUpdatedState(onDone)
    if (frozenAtMs == null) {
        LaunchedEffect(show) {
            val start = withFrameMillis { it }
            while (elapsed.longValue < duration) {
                elapsed.longValue = withFrameMillis { it } - start
            }
            currentOnDone()
        }
    }
    Canvas(modifier.fillMaxSize().testTag("holiday_effect")) {
        val time = elapsed.longValue
        when (show.day.look) {
            HolidayLook.FIREWORKS -> drawFireworks(fireworks, time, palette.sparks, palette.flash)
            HolidayLook.SNOW -> drawFlakes(flakes, time, duration, palette.flakes, petals = false)
            HolidayLook.LUNAR -> {
                drawFlakes(flakes, time, duration, palette.flakes, petals = true)
                drawFireworks(fireworks, time, palette.sparks, palette.flash)
            }
        }
    }
}

/** Effect colors, from the theme's roles so they suit every app theme. [flash] is the bright core of a rocket or burst. */
internal class HolidayPalette(
    val sparks: List<Color>,
    val flakes: List<Color>,
    val flash: Color,
)

internal fun holidayPalette(
    colors: ColorScheme,
    look: HolidayLook,
): HolidayPalette {
    val dark = colors.surface.luminance() < HALF
    val flash = if (dark) colors.onSurface else colors.tertiary
    return when (look) {
        HolidayLook.LUNAR ->
            HolidayPalette(fireworkColors(colors.tertiary, listOf(colors.error)), listOf(colors.error, colors.tertiary), flash)
        else ->
            HolidayPalette(
                sparks =
                    fireworkColors(
                        gold = colors.tertiary,
                        others = listOf(colors.primary, colors.error, colors.secondary, colors.onSurface),
                    ),
                flakes = listOf(if (dark) colors.onSurface else colors.primary),
                flash = flash,
            )
    }
}

private const val HALF = 0.5f

private fun DrawScope.drawFlakes(
    flakes: List<SnowFlake>,
    time: Long,
    duration: Long,
    colors: List<Color>,
    petals: Boolean,
) {
    if (flakes.isEmpty()) return
    val fade = ((duration - time).toFloat() / FLAKE_FADE_MS).coerceIn(0f, 1f)
    flakes.forEachIndexed { index, flake ->
        val local = time - flake.delayMs
        if (local < 0) return@forEachIndexed
        val y = (-0.04f + flake.speed * local / 1_000f) * size.height
        if (y > size.height) return@forEachIndexed
        val x = (flake.x + SWAY * sin(flake.swayPhase + local / 700f)) * size.width
        val radius = flake.sizeDp.dp.toPx()
        val color = colors[index % colors.size].copy(alpha = 0.85f * fade)
        if (petals) {
            rotate(degrees = flake.swayPhase * 57f + local / 8f, pivot = Offset(x, y)) {
                drawOval(color, topLeft = Offset(x - radius, y - radius * 0.55f), size = Size(radius * 2, radius * 1.1f))
            }
        } else {
            drawCircle(color, radius, Offset(x, y))
        }
    }
}

private const val FLAKE_FADE_MS = 800f
private const val SWAY = 0.03f
