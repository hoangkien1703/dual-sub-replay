package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * Holiday effects when the app opens (owner requests 2026-12-14): fireworks on Jan 1 to 3, light snow on Dec 24 to 26
 * (a fuller snowfall on the first open on Dec 25 or 26) and red-and-gold fireworks with petals in the first three days
 * of Lunar New Year, drawn for a few seconds over the app, plus a greeting banner in the top bar with the big effect,
 * once a year on the first open within those days. Dates and rules:
 * HolidayCalendar.kt and docs/project/holiday-effects.md.
 *
 * - Short and touch-through: simple effects end within 3 s, big ones within 6 s and a tap skips them (the tap still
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

internal fun holidayShownStore(context: Context): SharedPreferences = context.getSharedPreferences(HOLIDAY_SHOWN_PREFERENCES, 0)

/** Forgets which big effects were shown, so the next open shows the big one again (the test date uses this). */
internal fun forgetBigHolidayEffects(editor: SharedPreferences.Editor) {
    editor.remove(BIG_SHOWN_KEY)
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

/** When this app last showed a holiday effect, for the gap between later opens. */
private object HolidayOpenClock {
    var lastShownAt: Long? = null
}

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
        overlayOn = false
        bannerOn = false
        show = null
    }

    fun onOpen(
        context: Context,
        date: LocalDate,
        lunarCulture: String?,
        skipGap: Boolean = false,
    ) {
        val store = holidayShownStore(context)
        val shown = store.getStringSet(BIG_SHOWN_KEY, null).orEmpty()
        val now = SystemClock.elapsedRealtime()
        val sinceLast = if (skipGap) null else HolidayOpenClock.lastShownAt?.let { now - it }
        val next = holidayShowOnOpen(date, shown, sinceLast, lunarCulture) ?: return
        HolidayOpenClock.lastShownAt = now
        if (next.big) {
            store.edit().putStringSet(BIG_SHOWN_KEY, keptHolidayKeys(shown, date.year) + next.day.bigKey(next.year)).apply()
        }
        start(next, systemAnimationsOff(context))
    }
}

/**
 * The holiday effects for each app open (each time the app comes to the front). [nativeLanguage] and
 * [learningLanguage] choose whether Lunar New Year shows, and whose day it is.
 */
@Composable
internal fun rememberHolidayEffects(
    nativeLanguage: String?,
    learningLanguage: String?,
): HolidayEffects {
    val context = LocalContext.current
    val forced = LocalHolidayLogoDate.current
    val effects = remember { HolidayEffects() }
    val on = rememberHolidayEffectsOn()
    val currentOn by rememberUpdatedState(on)
    val culture by rememberUpdatedState(lunarNewYearCultureFor(nativeLanguage, learningLanguage))
    // Read when the app opens, so a test date picked in Settings shows on the next open, not behind Settings.
    val testDate by rememberUpdatedState(rememberHolidayTestDate())
    LaunchedEffect(on) { if (!on) effects.clear() }
    LifecycleStartEffect(effects, forced) {
        val test = if (forced == null) testDate else null
        if (currentOn) {
            val testCulture = if (test != null) culture ?: HOLIDAY_TEST_LUNAR_CULTURE else culture
            effects.onOpen(context, forced ?: test ?: LocalDate.now(), testCulture, skipGap = test != null)
        }
        onStopOrDispose { effects.clear() }
    }
    LaunchedEffect(effects.show, effects.bannerOn) {
        if (effects.bannerOn) {
            delay(HOLIDAY_BANNER_MS)
            effects.bannerDone()
        }
    }
    return effects
}

/** The middle of the top bar: the greeting while it shows, else empty space between the two buttons. */
@Composable
internal fun HolidayBannerSlot(
    effects: HolidayEffects,
    modifier: Modifier = Modifier,
) {
    Box(modifier.height(TOP_BAR_BUTTON_HEIGHT).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        val show = effects.show
        if (show != null && effects.bannerOn) HolidayBanner(show, effects.bannerScrolls)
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
    if (effects.overlayOn) HolidayEffectOverlay(show, effects::overlayDone)
}

/**
 * Goes on the page under the effect: a tap anywhere ends the effect at once. It only watches the touch, so the tap
 * still reaches the page as usual.
 */
internal fun Modifier.holidayTapToSkip(effects: HolidayEffects): Modifier =
    pointerInput(effects) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press && effects.overlayOn) effects.overlayDone()
            }
        }
    }

/** The greeting for [show]'s banner, in the interface language (Lunar New Year adds the culture's own wish). */
@Composable
internal fun holidayGreeting(show: HolidayShow): String =
    when (show.day) {
        HolidayDay.NEW_YEAR -> stringResource(R.string.holiday_new_year_greeting, show.year)
        HolidayDay.CHRISTMAS -> stringResource(R.string.holiday_christmas_greeting)
        HolidayDay.LUNAR_NEW_YEAR -> {
            val wish =
                when (show.culture) {
                    "zh" -> R.string.holiday_lunar_greeting_zh
                    "ko" -> R.string.holiday_lunar_greeting_ko
                    else -> R.string.holiday_lunar_greeting_vi
                }
            stringResource(R.string.holiday_lunar_new_year_greeting, stringResource(wish))
        }
    }

/** The greeting in the top bar: it scrolls across a few times, or stays still with [scrolling] off. */
@Composable
internal fun HolidayBanner(
    show: HolidayShow,
    scrolling: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = holidayGreeting(show),
        modifier =
            modifier
                .testTag("holiday_banner")
                .then(if (scrolling) Modifier.basicMarquee(iterations = BANNER_SCROLLS, initialDelayMillis = 400) else Modifier),
        // A still banner (Remove animations, or a video playing) can't scroll, so it wraps to two smaller lines.
        maxLines = if (scrolling) 1 else 2,
        overflow = if (scrolling) TextOverflow.Clip else TextOverflow.Ellipsis,
        style = if (scrolling) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
        color = if (show.day == HolidayDay.LUNAR_NEW_YEAR) colors.error else colors.primary,
    )
}

private const val BANNER_SCROLLS = 3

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
    val bursts = remember(show.big) { fireworkBursts(show.big) }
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
            HolidayLook.FIREWORKS -> drawFireworks(bursts, time, palette.sparks)
            HolidayLook.SNOW -> drawFlakes(flakes, time, duration, palette.flakes, petals = false)
            HolidayLook.LUNAR -> {
                drawFlakes(flakes, time, duration, palette.flakes, petals = true)
                drawFireworks(bursts, time, palette.sparks)
            }
        }
    }
}

/** Effect colors, from the theme's roles so they suit every app theme. */
internal class HolidayPalette(
    val sparks: List<Color>,
    val flakes: List<Color>,
)

internal fun holidayPalette(
    colors: ColorScheme,
    look: HolidayLook,
): HolidayPalette {
    val dark = colors.surface.luminance() < HALF
    return when (look) {
        HolidayLook.LUNAR -> HolidayPalette(listOf(colors.error, colors.tertiary), listOf(colors.error, colors.tertiary))
        else ->
            HolidayPalette(
                sparks = listOf(colors.primary, colors.tertiary, colors.error, colors.inversePrimary, colors.onSurface),
                flakes = listOf(if (dark) colors.onSurface else colors.primary),
            )
    }
}

private const val HALF = 0.5f

private fun DrawScope.drawFireworks(
    bursts: List<FireworkBurst>,
    time: Long,
    colors: List<Color>,
) {
    val side = min(size.width, size.height)
    val dot = 2.5.dp.toPx()
    bursts.forEach { burst ->
        val local = time - burst.atMs
        if (local < 0) return@forEach
        val color = colors[burst.colorIndex % colors.size]
        val center = Offset(burst.x * size.width, burst.y * size.height)
        if (local < FIREWORK_RISE_MS) {
            drawRise(center, local.toFloat() / FIREWORK_RISE_MS, color, dot)
        } else {
            val progress = (local - FIREWORK_RISE_MS).toFloat() / FIREWORK_LIFE_MS
            if (progress < 1f) drawBurst(burst, center, progress, color, dot, side)
        }
    }
}

private fun DrawScope.drawRise(
    target: Offset,
    progress: Float,
    color: Color,
    dot: Float,
) {
    val eased = 1f - (1f - progress) * (1f - progress)
    val y = size.height + (target.y - size.height) * eased
    val tail = 28.dp.toPx() * (1f - progress)
    drawLine(color.copy(alpha = 0.5f), Offset(target.x, y), Offset(target.x, y + tail), strokeWidth = dot * 0.7f)
    drawCircle(color, dot, Offset(target.x, y))
}

private fun DrawScope.drawBurst(
    burst: FireworkBurst,
    center: Offset,
    progress: Float,
    color: Color,
    dot: Float,
    side: Float,
) {
    val reach = burst.radius * side * (1f - (1f - progress) * (1f - progress) * (1f - progress))
    val drop = side * GRAVITY * progress * progress
    val alpha = 1f - progress
    if (progress < FLASH) drawCircle(color.copy(alpha = (FLASH - progress) / FLASH * 0.5f), side * 0.035f, center)
    repeat(burst.sparks) { index ->
        val angle = 2 * PI * index / burst.sparks
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        val head = Offset(center.x + dx * reach, center.y + dy * reach + drop)
        val tail = Offset(center.x + dx * reach * TRAIL, center.y + dy * reach * TRAIL + drop)
        drawLine(color.copy(alpha = alpha * 0.45f), tail, head, strokeWidth = dot * 0.6f)
        drawCircle(color.copy(alpha = alpha), dot * (1f - 0.4f * progress), head)
    }
}

private const val GRAVITY = 0.07f
private const val FLASH = 0.15f
private const val TRAIL = 0.8f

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
