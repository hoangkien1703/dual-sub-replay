package com.kienhoang.dualsubreplay.mods

import com.kienhoang.dualsubreplay.ui.ModTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModThemeValidatorTest {
    private fun theme(text: String): ModTheme = (parseModTheme(text) as ModCheck.Ok).value

    private fun problem(text: String): ModProblem = (parseModTheme(text) as ModCheck.Refused).problem

    @Test
    fun aGoodPaletteIsKeptAsOpaqueColours() {
        val palette = theme(THEME_JSON).palette!!
        assertEquals(0xFF121826.toInt(), palette.surface)
        assertEquals(0xFFF1F5F9.toInt(), palette.onSurface)
        assertEquals(0xFF38BDF8.toInt(), palette.accent)
        assertEquals(0xFF102030.toInt(), parseModColor("#00102030"))
    }

    @Test
    fun malformedColoursAndValuesAreRefused() {
        listOf("blue", "#12345", "#1234567", "#GGGGGG", "121826", "rgb(1,2,3)").forEach {
            assertNull(it, parseModColor(it))
            assertEquals(
                it,
                ModProblem.BAD_THEME,
                problem("""{"palette": {"surface": "$it", "onSurface": "#FFFFFF", "accent": "#38BDF8"}}"""),
            )
        }
        assertEquals(ModProblem.BAD_THEME, problem("""{"palette": {"surface": "#000000"}}"""))
        assertEquals(ModProblem.BAD_THEME, problem("""{"subtitles": {"boxOpacity": "dark"}}"""))
        assertEquals(ModProblem.BAD_THEME, problem("""{"subtitles": {"primarySizeSp": 18}}"""))
        assertEquals(ModProblem.BAD_THEME, problem("not json"))
    }

    @Test
    fun boxDarknessIsClampedSoSubtitlesStayReadable() {
        assertEquals(25, theme("""{"subtitles": {"boxOpacity": 0}}""").boxOpacity)
        assertEquals(100, theme("""{"subtitles": {"boxOpacity": 7}}""").boxOpacity)
        assertEquals(40, theme("""{"subtitles": {"boxOpacity": 0.4, "primarySizeSp": 99}}""").boxOpacity)
    }

    @Test
    fun lowContrastTextAndAccentAreFixed() {
        val dim = theme("""{"palette": {"surface": "#202020", "onSurface": "#303030", "accent": "#252525"}}""").palette!!
        assertTrue(contrastRatio(dim.onSurface, dim.surface) >= MOD_TEXT_CONTRAST)
        assertEquals(-1, dim.onSurface)
        assertEquals(dim.onSurface, dim.accent)
        val light = theme("""{"palette": {"surface": "#FAFAFA", "onSurface": "#EEEEEE", "accent": "#0057B8"}}""").palette!!
        assertEquals(0xFF000000.toInt(), light.onSurface)
        assertEquals(0xFF0057B8.toInt(), light.accent)
        assertEquals(21.0, contrastRatio(-1, 0xFF000000.toInt()), 0.01)
    }

    @Test
    fun actionsAreBoundedAndFilledAsPlainText() {
        val chips = (parseModActions(ACTIONS_JSON) as ModCheck.Ok).value
        assertEquals("Explain the nuance", chips.single().label)
        val nine = (1..9).joinToString(",") { """{"id": "a$it", "label": "L", "promptTemplate": "P"}""" }
        listOf(
            """{"actions": [$nine]}""",
            """{"actions": []}""",
            """{"actions": [{"id": "a", "label": "${"x".repeat(41)}", "promptTemplate": "P"}]}""",
            """{"actions": [{"id": "a", "label": "L", "promptTemplate": "${"x".repeat(1001)}"}]}""",
            """{"actions": [{"id": "Bad Id", "label": "L", "promptTemplate": "P"}]}""",
            """{"actions": [{"id": "a", "label": "L", "promptTemplate": "P"}, {"id": "a", "label": "M", "promptTemplate": "Q"}]}""",
        ).forEach { assertEquals(it, ModProblem.BAD_ACTIONS, (parseModActions(it) as ModCheck.Refused).problem) }
        val values = ModPromptValues("{{translation}}", "hello", "Title", "Japanese", "English")
        assertEquals(
            "Line {{translation}} / hello / Title / Japanese→English / {{unknown}}",
            fillModPrompt(
                "Line {{currentLine}} / {{ translation }} / {{videoTitle}} / {{spokenLanguage}}→{{targetLanguage}} / {{unknown}}",
                values,
            ),
        )
    }

    @Test
    fun theLookUsesOnlyModsThatAreOnAndAllowed() {
        val chips = listOf(ModAction("a", "A", "P"))
        val manifest = ModManifest("test.mod", "Mod", "1", capabilities = setOf(ModCapability.THEME, ModCapability.ACTIONS))
        val mod = InstalledMod(manifest, theme(THEME_JSON), chips)
        assertEquals(ModLook(), modLookFor(listOf(mod), ModTier.OFF))
        assertEquals(ModLook(), modLookFor(listOf(mod.copy(enabled = false)), ModTier.THEMES))
        val look = modLookFor(listOf(mod), ModTier.WIDGETS)
        assertEquals(65, look.boxOpacity)
        assertEquals(listOf(ModActionChip("test.mod", "a", "A", "P")), look.actions)
        val many = (1..20).map { InstalledMod(manifest.copy(id = "test.m$it"), actions = (1..8).map { n -> ModAction("a$n", "A", "P") }) }
        assertEquals(MAX_MOD_CHIPS, modLookFor(many, ModTier.THEMES).actions.size)
    }

    @Test
    fun theTierChoiceReadsSafely() {
        assertEquals(
            ModTier.OFF,
            com.kienhoang.dualsubreplay.ui
                .storedModTier(null),
        )
        assertEquals(
            ModTier.OFF,
            com.kienhoang.dualsubreplay.ui
                .storedModTier("everything"),
        )
        assertEquals(
            ModTier.SCRIPTS,
            com.kienhoang.dualsubreplay.ui
                .storedModTier("scripts"),
        )
        assertTrue(ModTier.SCRIPTS.allows(ModTier.WIDGETS))
        assertTrue(!ModTier.THEMES.allows(ModTier.WIDGETS))
        assertTrue(!ModTier.OFF.allows(ModTier.OFF))
    }
}
