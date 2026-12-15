package com.kienhoang.dualsubreplay.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * The subtitle box over the video and its settings pill follow the app theme (owner question
 * 2026-12-15: "did the panel in Fullscreen mode follow the theme?" It didn't: the box kept deep teal
 * and the pill a fixed dark gray in the Ocean theme).
 */
class ThemedPanelColorsTest {
    @Test
    fun theDefaultBoxFollowsTheAppTheme() {
        assertEquals("app_theme", DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY)
        AppColorThemeOption.entries.forEach { theme ->
            assertEquals(theme.name, themeSubtitleBoxColor(theme), subtitleBoxBackgroundColor(DEFAULT_SUBTITLE_BOX_BACKGROUND_KEY, theme))
        }
        // Someone who never picked a box color, or has a key from a newer version, gets the theme's.
        assertEquals(themeSubtitleBoxColor(AppColorThemeOption.PLUM), subtitleBoxBackgroundColor("rainbow", AppColorThemeOption.PLUM))
        assertEquals("app_theme", storedSubtitleBoxBackgroundKey(null))
    }

    @Test
    fun eachDarkThemeHasItsOwnBox() {
        val boxes = AppColorThemeOption.entries.filterNot { it.isLight }.map { themeSubtitleBoxColor(it) }
        assertEquals("Two themes share a box color", boxes.size, boxes.toSet().size)
        // Light keeps a dark box, because the subtitles are light text over a bright video.
        assertTrue(themeSubtitleBoxColor(AppColorThemeOption.LIGHT).luminance() < 0.1f)
    }

    @Test
    fun theBoxHasTheThemesHue() {
        AppColorThemeOption.entries.filter { it.hue != null && it.saturation > 0f }.forEach { theme ->
            val difference = abs(hueOf(themeSubtitleBoxColor(theme)) - theme.hue!!)
            assertTrue("${theme.name} box hue is ${hueOf(themeSubtitleBoxColor(theme))}", difference <= MAX_HUE_DIFFERENCE)
        }
    }

    @Test
    fun everyBoxStaysSeeThroughAndDarkEnoughForWhiteText() {
        AppColorThemeOption.entries.forEach { theme ->
            val box = themeSubtitleBoxColor(theme)
            assertTrue(theme.name, box.alpha in 0.8f..0.95f)
            assertTrue(theme.name, box.luminance() < 0.1f)
        }
    }

    @Test
    fun aPickedBoxColorStaysWhateverTheTheme() {
        assertEquals(Color(SubtitleBoxBackgroundOption.BLACK.argb), subtitleBoxBackgroundColor("black", AppColorThemeOption.OCEAN))
        assertEquals(Color(SubtitleBoxBackgroundOption.DEEP_TEAL.argb), subtitleBoxBackgroundColor("deep_teal", AppColorThemeOption.FOREST))
    }

    @Test
    fun thePillTakesTheBoxsShade() {
        (AppColorThemeOption.entries.map { themeSubtitleBoxColor(it) } + SubtitleBoxBackgroundOption.entries.map { Color(it.argb) })
            .forEach { box ->
                val pill = overlayToolsColor(box)
                assertEquals(box.copy(alpha = 1f).toArgb(), pill.copy(alpha = 1f).toArgb())
                assertTrue(pill.alpha >= box.alpha && pill.alpha >= 0.9f)
            }
        assertNotEquals(
            overlayToolsColor(themeSubtitleBoxColor(AppColorThemeOption.OCEAN)),
            overlayToolsColor(themeSubtitleBoxColor(AppColorThemeOption.PLUM)),
        )
    }

    /**
     * The guard against the next fixed color: a surface's background (a Surface's color, a container
     * color or a background modifier) comes from the theme or a color setting, never a hex literal in
     * screen code. Art with its own fixed colors (the logo, holiday effects, the app-open animation)
     * and the files that define the palettes are left out.
     */
    @Test
    fun noScreenHardCodesASurfaceColor() {
        val hex = """Color\(0x[0-9A-Fa-f]{6,8}\)"""
        val direct = Regex("""(containerColor\s*=\s*$hex|\.background\(\s*$hex)""")
        val surfaceColor = Regex("""(?<![A-Za-z])color\s*=\s*$hex""")
        val problems =
            File("src/main/java")
                .walkTopDown()
                .filter { it.extension == "kt" && it.isScreenCode() }
                .flatMap { file ->
                    val text = file.readText()
                    val inSurfaces =
                        surfaceCalls(text).flatMap { (offset, call) -> surfaceColor.findAll(call).map { offset + it.range.first } }
                    (direct.findAll(text).map { it.range.first } + inSurfaces).map { "${file.name}:${text.lineAt(it)}" }
                }.toList()
        assertEquals("Take these surface colors from the theme (MaterialTheme or LocalAppColorTheme)", emptyList<String>(), problems)
    }

    private fun File.isScreenCode(): Boolean {
        val path = invariantSeparatorsPath
        return "/ui/" in path && "/ui/theme/" !in path && name !in PALETTE_FILES && ART_WORDS.none { it in name }
    }

    /** The argument list of every `Surface(` call, with the offset where it starts. */
    private fun surfaceCalls(text: String): Sequence<Pair<Int, String>> =
        Regex("""\bSurface\(""").findAll(text).map { start ->
            var depth = 0
            var end = start.range.last
            while (end < text.length) {
                if (text[end] == '(') depth++
                if (text[end] == ')' && --depth == 0) break
                end++
            }
            start.range.first to text.substring(start.range.first, minOf(end + 1, text.length))
        }

    private fun String.lineAt(offset: Int): Int = take(offset).count { it == '\n' } + 1

    private fun hueOf(color: Color): Float {
        val hsv = FloatArray(3)
        java.awt.Color.RGBtoHSB((color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt(), hsv)
        return hsv[0] * 360f
    }

    private companion object {
        const val MAX_HUE_DIFFERENCE = 15f
        val PALETTE_FILES = setOf("SubtitleColors.kt", "AppColorTheme.kt")
        val ART_WORDS = listOf("Holiday", "Logo", "Brand", "AppOpen", "Splash", "Firework", "Blossom", "Snow")
    }
}
