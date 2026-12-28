package com.kienhoang.dualsubreplay.ui

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSectionsTest {
    @Test
    fun backPressUnpeeksThenClearsSearchThenPopsSubpageThenCloses() {
        assertEquals(
            SettingsBackAction.UNPEEK,
            settingsBackAction(peekLocked = true, searchFocused = true, openSection = MoreSettingsSection.LAYOUT),
        )
        assertEquals(
            SettingsBackAction.CLEAR_SEARCH_FOCUS,
            settingsBackAction(peekLocked = false, searchFocused = true, openSection = MoreSettingsSection.LAYOUT),
        )
        assertEquals(
            SettingsBackAction.BACK_TO_HOME,
            settingsBackAction(peekLocked = false, searchFocused = false, openSection = MoreSettingsSection.LAYOUT),
        )
        assertEquals(
            SettingsBackAction.CLOSE_DIALOG,
            settingsBackAction(peekLocked = false, searchFocused = false, openSection = null),
        )
    }

    @Test
    fun aRemoteStartsOnTheSectionOpenedLastOrElseTheFirstRow() {
        val onPage = listOf(MoreSettingsSection.LANGUAGES, MoreSettingsSection.LAYOUT)
        assertEquals(MoreSettingsSection.LANGUAGES, startSection(onPage, lastOpened = null))
        assertEquals(MoreSettingsSection.LAYOUT, startSection(onPage, lastOpened = MoreSettingsSection.LAYOUT))
        // A section that is not on this page, as Explore on a TV, falls back to the first row.
        assertEquals(MoreSettingsSection.LANGUAGES, startSection(onPage, lastOpened = MoreSettingsSection.BACKUP))
        assertEquals(null, startSection(emptyList(), lastOpened = null))
    }

    @Test
    fun oftenChangedStaysWhileTheRemoteIsOnIt() {
        val focus = SettingsHomeFocus(openedSection = null)
        focus.searchFocusChanged(focused = true, byTouch = false)
        assertTrue(focus.showsOftenChanged)
        focus.searchFocusChanged(focused = false, byTouch = false)
        focus.onOftenChanged = true
        assertTrue(focus.showsOftenChanged)
        focus.leaveHome()
        assertFalse(focus.showsOftenChanged)
    }

    @Test
    fun sectionKeysAreUniqueForTestTags() {
        val keys = MoreSettingsSection.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun everySectionIsListedOnceUnderItsGroupInPageOrder() {
        val page = settingsGroupsOnPage(withAiAssistant = true)
        assertEquals(SettingsGroup.entries, page.map { it.first })
        // The page order is the enum order, so a group's sections must stand together in the enum.
        assertEquals(MoreSettingsSection.entries, page.flatMap { it.second })
        page.forEach { (group, sections) -> assertTrue(sections.all { it.group == group }) }
    }

    @Test
    fun subtitlesComeFirstAndStartWithLanguages() {
        val (group, sections) = settingsGroupsOnPage(withAiAssistant = true).first()
        assertEquals(SettingsGroup.SUBTITLES, group)
        assertEquals(MoreSettingsSection.LANGUAGES, sections.first())
    }

    @Test
    fun backupAndSharingStaysLastJustAboveReset() {
        val (group, sections) = settingsGroupsOnPage(withAiAssistant = true).last()
        assertEquals(SettingsGroup.APP, group)
        assertEquals(MoreSettingsSection.BACKUP, sections.last())
    }

    @Test
    fun appLanguageThenAboutSitJustAboveBackupAtTheEndOfApp() {
        val (group, sections) = settingsGroupsOnPage(withAiAssistant = true).last()
        assertEquals(SettingsGroup.APP, group)
        assertEquals(
            listOf(MoreSettingsSection.APP_LANGUAGE, MoreSettingsSection.ABOUT, MoreSettingsSection.BACKUP),
            sections.takeLast(3),
        )
        val play = settingsGroupsOnPage(withAiAssistant = false, playStore = true).flatMap { it.second }
        assertTrue(MoreSettingsSection.ABOUT in play)
        assertTrue(MoreSettingsSection.APP_LANGUAGE in play)
        val about = SearchableSetting.entries.filter { it.section == MoreSettingsSection.ABOUT }.map { it.anchor }
        assertEquals(listOf("privacy_policy_link", "open_source_licenses"), about)
        val language = SearchableSetting.entries.filter { it.section == MoreSettingsSection.APP_LANGUAGE }.map { it.anchor }
        assertEquals(listOf("app_language_list"), language)
    }

    @Test
    fun exploreIsItsOwnGroupBetweenVideoAndAppAndTheTvLayoutListsNoneOfIt() {
        val page = settingsGroupsOnPage(withAiAssistant = true)
        val groups = page.map { it.first }
        assertEquals(groups.indexOf(SettingsGroup.VIDEO) + 1, groups.indexOf(SettingsGroup.EXPLORE))
        assertEquals(
            listOf(MoreSettingsSection.EXPLORE_PIP, MoreSettingsSection.EXPLORE_PIP_SUBTITLES, MoreSettingsSection.EXPLORE_MODS),
            page.first { it.first == SettingsGroup.EXPLORE }.second,
        )
        val tv = settingsGroupsOnPage(withAiAssistant = true, withExplore = false)
        assertFalse(tv.any { it.first == SettingsGroup.EXPLORE })
    }

    @Test
    fun theAiAssistantSectionShowsOnlyInBuildsWithTheAssistant() {
        val without = settingsGroupsOnPage(withAiAssistant = false).flatMap { it.second }
        assertEquals(MoreSettingsSection.entries - MoreSettingsSection.AI_ASSISTANT, without)
    }

    @Test
    fun aGroupReadsAsOneCard() {
        val corner = CornerSize(16.dp)
        val square = CornerSize(0.dp)
        val first = settingsSectionShape(0, 3)
        assertEquals(corner, first.topStart)
        assertEquals(square, first.bottomEnd)
        val middle = settingsSectionShape(1, 3)
        assertEquals(square, middle.topEnd)
        assertEquals(square, middle.bottomStart)
        val last = settingsSectionShape(2, 3)
        assertEquals(square, last.topStart)
        assertEquals(corner, last.bottomEnd)
        val alone = settingsSectionShape(0, 1)
        assertEquals(corner, alone.topStart)
        assertEquals(corner, alone.bottomEnd)
    }
}
