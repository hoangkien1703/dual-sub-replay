package com.kienhoang.dualsubreplay.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The app theme is applied once, at the root of every Compose window the app opens. A dialog, sheet or
 * overlay a new feature adds anywhere below then gets the app's colors on its own; one composed outside
 * the theme showed Material's default light purple instead (owner screenshot of the Dictionaries window,
 * 2026-12-12). Device tests wrap their content in DualSubTheme themselves, so only this check sees the
 * app's own root.
 */
class AppThemeRootTest {
    private val sources =
        File("src/main/java")
            .walkTopDown()
            .filter { it.extension == "kt" }
            .map { it to it.readText() }
            .toList()

    private fun hits(
        pattern: Regex,
        allowed: (File) -> Boolean = { false },
    ) = sources
        .filterNot { (file, _) -> allowed(file) }
        .flatMap { (file, text) -> pattern.findAll(text).map { "${file.path}: ${it.value.trim()}" } }

    @Test
    fun theAppSetsItsContentOnce() {
        val calls = hits(Regex("""\bsetContent\s*\{"""))
        assertEquals("Expected the one setContent in MainActivity: $calls", 1, calls.size)
        assertTrue(calls.single(), calls.single().contains("MainActivity.kt"))
    }

    @Test
    fun everyComposeWindowStartsInsideTheAppTheme() {
        val unthemed = hits(Regex("""\bsetContent\s*\{(?!\s*DualSubTheme\s*\{)"""))
        assertEquals("Wrap the content in DualSubTheme { … }", emptyList<String>(), unthemed)
    }

    @Test
    fun onlyTheThemeFileMakesColorSchemes() {
        val inTheme = { file: File -> file.name == "Theme.kt" }
        val schemes = hits(Regex("""\b(lightColorScheme|darkColorScheme|dynamicLightColorScheme|dynamicDarkColorScheme)\s*\("""), inTheme)
        val overrides = hits(Regex("""\bMaterialTheme\s*\([^)]*\bcolorScheme\s*="""), inTheme)
        assertEquals("Take colors from DualSubTheme's scheme", emptyList<String>(), schemes + overrides)
    }
}
