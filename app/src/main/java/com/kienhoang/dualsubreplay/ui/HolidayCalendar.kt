package com.kienhoang.dualsubreplay.ui

import java.time.LocalDate
import java.time.Month

/*
 * Yearly holiday calendar (owner request 2026-12-14): every seasonal look in the app turns on and off by itself each
 * year, by the phone's own date, so each time zone gets its own day. Remote switch `holiday_effects: "off"` turns them
 * all off. Full list for people and agents: docs/project/holiday-effects.md. Spec:
 * docs/specs/2026-12-14-yearly-holiday-effects.md.
 */

/** What a holiday day draws over the app. */
internal enum class HolidayLook {
    FIREWORKS,
    SNOW,

    /** Red and gold fireworks; the big show adds falling blossom petals (Tết's apricot and peach flowers). */
    LUNAR,
}

/**
 * A holiday with an effect when the app opens. The first open within its big-effect days each year (once a year) gets
 * the big effect and the greeting banner in the top bar, so people who open the app a day or two late still see it;
 * later opens get the small effect only when [smallOnLaterOpens]. A day with
 * [forLunarCultures] shows only to people with a Lunar New Year culture ([lunarNewYearCultureFor]), on its own day.
 */
internal enum class HolidayDay(
    val id: String,
    val look: HolidayLook,
    val smallOnLaterOpens: Boolean,
    val forLunarCultures: Boolean = false,
) {
    /** Dec 24 to 26: light snow on each open; the first open on Dec 25 or 26 gets the big snowfall and greeting. */
    CHRISTMAS("christmas", HolidayLook.SNOW, smallOnLaterOpens = true),

    /** Jan 1 to 3: the first open gets the big fireworks and greeting, later opens simple fireworks. */
    NEW_YEAR("new-year", HolidayLook.FIREWORKS, smallOnLaterOpens = true),

    /** The first three days of the lunar new year, like Jan 1 to 3. */
    LUNAR_NEW_YEAR("lunar-new-year", HolidayLook.LUNAR, smallOnLaterOpens = true, forLunarCultures = true),
    ;

    fun isOn(
        date: LocalDate,
        lunarCulture: String?,
    ): Boolean =
        when (this) {
            CHRISTMAS -> date.month == Month.DECEMBER && date.dayOfMonth in 24..26
            NEW_YEAR -> date.month == Month.JANUARY && date.dayOfMonth in 1..3
            LUNAR_NEW_YEAR -> isLunarNewYear(date, lunarCulture)
        }

    /** True on the days the big effect may show (Christmas: Dec 25 and 26; the others: every day they're on). */
    fun hasBigOn(date: LocalDate): Boolean = this != CHRISTMAS || date.dayOfMonth >= 25

    /** Remembers that this year's big effect was shown, e.g. `new-year-2027`. */
    fun bigKey(year: Int): String = "$id-$year"
}

/** One effect to show now: [big] is the first open on that holiday this year (once a year), with the greeting banner. */
internal data class HolidayShow(
    val day: HolidayDay,
    val big: Boolean,
    val year: Int,
    /** For Lunar New Year: the culture (`vi`, `zh` or `ko`) whose greeting the banner shows. */
    val culture: String? = null,
)

/**
 * Later opens closer together than this show nothing, so turning the phone or a quick app switch stays quiet and the
 * small effect shows at most twice an hour (owner, 2026-12-14).
 */
internal const val HOLIDAY_OPEN_GAP_MS = 30L * 60 * 1000

/** The holiday day on [date] for someone with [lunarCulture] (null: no Lunar New Year), or null. */
internal fun holidayDayOn(
    date: LocalDate,
    lunarCulture: String? = null,
): HolidayDay? = HolidayDay.entries.firstOrNull { it.isOn(date, lunarCulture) }

/**
 * The effect for an app open on [date]. [bigShown] holds the [HolidayDay.bigKey]s already shown; [msSinceLastShow] is
 * the time since this app last showed any holiday effect, or null when it hasn't since it started.
 */
internal fun holidayShowOnOpen(
    date: LocalDate,
    bigShown: Set<String>,
    msSinceLastShow: Long?,
    lunarCulture: String? = null,
): HolidayShow? {
    val day = holidayDayOn(date, lunarCulture) ?: return null
    val culture = lunarCulture.takeIf { day.forLunarCultures }
    if (day.hasBigOn(date) && day.bigKey(date.year) !in bigShown) return HolidayShow(day, big = true, year = date.year, culture = culture)
    if (!day.smallOnLaterOpens) return null
    if (msSinceLastShow != null && msSinceLastShow < HOLIDAY_OPEN_GAP_MS) return null
    return HolidayShow(day, big = false, year = date.year, culture = culture)
}

/** Keeps only this year's and last year's keys, so the saved list never grows. */
internal fun keptHolidayKeys(
    keys: Set<String>,
    year: Int,
): Set<String> =
    keys.filterTo(mutableSetOf()) { key ->
        key.substringAfterLast('-').toIntOrNull()?.let { it >= year - 1 } == true
    }

/** What the app's own logo wears on a holiday day (owner picks: hat 2026-12-08, fireworks and blossoms 2026-12-15). */
internal enum class HolidayLogoLook {
    /** Santa hat and snow, Dec 15 to 31. */
    CHRISTMAS,

    /** Fireworks bursts and sparkles, Jan 1 to 3 (the New Year effect's days). */
    NEW_YEAR,

    /** Apricot and peach blossoms, on the Lunar New Year effect's days, only for people with that culture. */
    LUNAR_NEW_YEAR,
}

/** The logo's look on [date] for someone with [lunarCulture] (null: no Lunar New Year), or null on other days. */
internal fun holidayLogoLookOn(
    date: LocalDate,
    lunarCulture: String? = null,
): HolidayLogoLook? =
    when {
        isLunarNewYear(date, lunarCulture) -> HolidayLogoLook.LUNAR_NEW_YEAR
        date.month == Month.JANUARY && date.dayOfMonth in 1..3 -> HolidayLogoLook.NEW_YEAR
        date.month == Month.DECEMBER && date.dayOfMonth >= 15 -> HolidayLogoLook.CHRISTMAS
        else -> null
    }

/** How long the effect over the app runs. */
internal fun holidayEffectDurationMs(show: HolidayShow): Long {
    val fireworks = fireworkShow(show.big).maxOf { it.endMs }
    return when (show.day.look) {
        HolidayLook.FIREWORKS -> fireworks
        HolidayLook.SNOW -> if (show.big) SNOW_DURATION_MS else LIGHT_SNOW_DURATION_MS
        HolidayLook.LUNAR -> if (show.big) maxOf(fireworks, SNOW_DURATION_MS) else fireworks
    }
}

/** How long a still greeting banner stays in the top bar after a big effect (a scrolling one ends after two passes). */
internal const val HOLIDAY_BANNER_MS = 15_000L

/** A scrolling banner starts this long after the big effect does, so the effect is seen first. */
internal const val HOLIDAY_BANNER_DELAY_MS = 3_000L

/** Backstop for a scrolling banner that never finishes its passes. */
internal const val HOLIDAY_BANNER_MAX_MS = 60_000L

/** After a cold start, the effect and the banner start this long after the app-open animation has finished. */
internal const val HOLIDAY_AFTER_APP_OPEN_MS = 500L

internal const val SNOW_DURATION_MS = 6_000L

/**
 * Simple effects (later opens, light snow) end within this, fade included (owner rule 2026-12-14); only the once-a-year
 * big effects run longer, up to [SNOW_DURATION_MS] (a tap skips only the simple ones).
 */
internal const val SIMPLE_EFFECT_MAX_MS = 3_000L

/** The light snow of Dec 24 to 26: a few flakes for 3 s, fading out at the end. */
internal const val LIGHT_SNOW_DURATION_MS = SIMPLE_EFFECT_MAX_MS
internal const val LIGHT_SNOW_FLAKES = 24
internal const val LIGHT_SNOW_MAX_DELAY_MS = 800L

/** One snowflake of the Christmas Day snowfall (or a Tết petal), in fractions of the area. */
internal data class SnowFlake(
    val x: Float,
    val delayMs: Long,
    /** Area heights per second. */
    val speed: Float,
    val sizeDp: Float,
    val swayPhase: Float,
)

internal fun fallingFlakes(
    seed: Int = SNOW_SEED,
    count: Int = SNOW_FLAKES,
    maxDelayMs: Long = SNOW_MAX_DELAY_MS,
): List<SnowFlake> {
    val random = kotlin.random.Random(seed)
    return List(count) {
        SnowFlake(
            x = random.nextFloat(),
            delayMs = (random.nextFloat() * maxDelayMs).toLong(),
            speed = 0.22f + random.nextFloat() * 0.18f,
            sizeDp = 2.5f + random.nextFloat() * 3.5f,
            swayPhase = random.nextFloat() * 6.28f,
        )
    }
}

private const val SNOW_SEED = 1225
internal const val PETAL_SEED = 2027
private const val SNOW_FLAKES = 70
private const val SNOW_MAX_DELAY_MS = 2_500L
