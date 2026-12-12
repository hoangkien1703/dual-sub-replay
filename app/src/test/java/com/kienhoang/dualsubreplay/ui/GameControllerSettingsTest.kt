package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameControllerSettingsTest {
    @Test
    fun theGuideNamesEveryControllerActionOnce() {
        val named = CONTROLLER_GUIDE.flatMap { it.actions }
        assertEquals(named.size, named.toSet().size)
        assertEquals(ControllerAction.entries.toSet(), named.toSet())
    }

    @Test
    fun theSectionShowsOnlyOnceAControllerWasUsedOrIsConnected() {
        assertFalse(gameControllerSectionShown(seen = false, connected = false, tvLayout = false))
        assertTrue(gameControllerSectionShown(seen = true, connected = false, tvLayout = false))
        assertTrue(gameControllerSectionShown(seen = false, connected = true, tvLayout = false))
        // The TV layout reads its remote's keys instead, so the guide would be wrong there.
        assertFalse(gameControllerSectionShown(seen = true, connected = true, tvLayout = true))
    }

    @Test
    fun settingsListGameControllerUnderVideoOnlyWhenShown() {
        val shown = settingsGroupsOnPage(withAiAssistant = true, withGameController = true)
        val video = shown.first { it.first == SettingsGroup.VIDEO }.second
        assertEquals(MoreSettingsSection.GAME_CONTROLLER, video.last())
        val hidden = settingsGroupsOnPage(withAiAssistant = true, withGameController = false).flatMap { it.second }
        assertEquals(MoreSettingsSection.entries - MoreSettingsSection.GAME_CONTROLLER, hidden)
    }
}
