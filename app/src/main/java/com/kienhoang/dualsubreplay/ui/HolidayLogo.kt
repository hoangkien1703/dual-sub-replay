package com.kienhoang.dualsubreplay.ui

import androidx.annotation.DrawableRes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.kienhoang.dualsubreplay.R
import java.time.LocalDate

/*
 * Holiday logo: on holiday days, by the phone's own date, the logo in the menu header and on the subtitles button
 * wears a seasonal look (owner picks: Santa hat and snow 2026-12-08, option D; fireworks for New Year and apricot and
 * peach blossoms for Tết, Spring Festival and Seollal 2026-12-15). It comes back every year with no update; the
 * home-screen icon never changes. Specs: docs/specs/2026-12-08-holiday-logo.md,
 * docs/specs/2026-12-15-new-year-and-tet-logos.md. The days are in the yearly holiday calendar ([holidayLogoLookOn],
 * docs/project/holiday-effects.md), and Settings → Updates & messages → Holiday effects or the remote switch
 * `holiday_effects: "off"` hides it.
 */

/** The date the holiday logo checks; tests set one to see the holiday look on any day. */
internal val LocalHolidayLogoDate = staticCompositionLocalOf<LocalDate?> { null }

/** The Lunar New Year culture the logo follows in tests (`vi`, `zh` or `ko`); null uses [HolidayLogoCulture]. */
internal val LocalHolidayLogoCulture = staticCompositionLocalOf<String?> { null }

/**
 * The person's Lunar New Year culture for the logo, kept up to date by [rememberHolidayEffects] from their languages
 * (the subtitles button sits outside the screen that knows them).
 */
internal object HolidayLogoCulture {
    var culture by mutableStateOf<String?>(null)
}

/** The holiday layers to draw over one logo, bottom first. */
internal class HolidayLogoLayers(
    val layers: List<Painter>,
)

/**
 * The holiday layers for a logo, or null outside the holiday days. [withSnowflakes] adds the loose decorations
 * (snowflakes, sparkles, petals), only for the square logo (on the round button they would fall outside the circle).
 * Snow on the player only shows when the player is dark, so it is left out on light themes.
 */
@Composable
internal fun rememberHolidayLogoLayers(withSnowflakes: Boolean): HolidayLogoLayers? {
    val forced = LocalHolidayLogoDate.current
    val test = rememberHolidayTestDate()
    val today = remember(forced, test) { forced ?: test ?: LocalDate.now() }
    val culture = LocalHolidayLogoCulture.current ?: HolidayLogoCulture.culture ?: test?.let { HOLIDAY_TEST_LUNAR_CULTURE }
    if (!rememberHolidayEffectsOn()) return null
    val look = holidayLogoLookOn(today, culture) ?: return null
    val darkPlate = MaterialTheme.colorScheme.onPrimary.luminance() < 0.5f
    val layers =
        when (look) {
            HolidayLogoLook.CHRISTMAS ->
                listOfNotNull(
                    if (withSnowflakes) painterResource(R.drawable.ic_holiday_snowflakes) else null,
                    if (darkPlate) painterResource(R.drawable.ic_holiday_snow_cap) else null,
                    painterResource(R.drawable.ic_holiday_hat),
                )
            HolidayLogoLook.NEW_YEAR ->
                holidayLogoArt(
                    withSnowflakes,
                    R.drawable.ic_holiday_fireworks_sparkles,
                    R.drawable.ic_holiday_fireworks,
                )
            HolidayLogoLook.LUNAR_NEW_YEAR ->
                holidayLogoArt(
                    withSnowflakes,
                    R.drawable.ic_holiday_blossom_petals,
                    R.drawable.ic_holiday_blossoms,
                )
        }
    return HolidayLogoLayers(layers)
}

/** A [loose] layer for the square logo only, under the [main] layer that every logo wears. */
@Composable
private fun holidayLogoArt(
    withLoose: Boolean,
    @DrawableRes loose: Int,
    @DrawableRes main: Int,
): List<Painter> = listOfNotNull(if (withLoose) painterResource(loose) else null, painterResource(main))

/**
 * Draws [layers] over a logo whose `ic_app_logo_mark` is [markSize] and centred in this element. The layers share the
 * logo's units: the mark is 48 units wide, the logo centre is at 54 and the layer canvas spans 4..94, so the hat
 * may draw outside this element.
 */
internal fun Modifier.holidayLogo(
    layers: HolidayLogoLayers?,
    markSize: Dp,
): Modifier {
    if (layers == null) return this
    return drawWithContent {
        drawContent()
        val unit = markSize.toPx() / HOLIDAY_MARK_UNITS
        val side = HOLIDAY_CANVAS_UNITS * unit
        translate(left = center.x - HOLIDAY_CENTER_UNITS * unit, top = center.y - HOLIDAY_CENTER_UNITS * unit) {
            layers.layers.forEach { with(it) { draw(Size(side, side)) } }
        }
    }
}

private const val HOLIDAY_MARK_UNITS = 48f
private const val HOLIDAY_CANVAS_UNITS = 90f

/** Logo centre (54) minus the canvas start (4). */
private const val HOLIDAY_CENTER_UNITS = 50f
