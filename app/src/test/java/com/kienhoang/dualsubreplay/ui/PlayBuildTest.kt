package com.kienhoang.dualsubreplay.ui

import android.view.View
import com.kienhoang.dualsubreplay.assistant.AiOwnSetting
import com.kienhoang.dualsubreplay.assistant.AiSetting
import com.kienhoang.dualsubreplay.assistant.aiOwnSettingsInBuild
import com.kienhoang.dualsubreplay.assistant.aiSettingsInBuild
import com.kienhoang.dualsubreplay.data.CardFront
import com.kienhoang.dualsubreplay.data.CardPlace
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.MAX_REPORTED_ANSWER_CHARS
import com.kienhoang.dualsubreplay.data.PLAY_APPLICATION_ID
import com.kienhoang.dualsubreplay.data.PLAY_STORE_PAGE_URL
import com.kienhoang.dualsubreplay.data.UpdateChannel
import com.kienhoang.dualsubreplay.data.aiAnswerReportBody
import com.kienhoang.dualsubreplay.data.aiAnswerReportEmailUri
import com.kienhoang.dualsubreplay.data.pageTokensInBuild
import com.kienhoang.dualsubreplay.data.updateChannelFor
import com.kienhoang.dualsubreplay.data.youTubeCaptionDownload
import com.kienhoang.dualsubreplay.data.youTubeResultsPageUrl
import com.kienhoang.dualsubreplay.data.youTubeSearchRequest
import com.kienhoang.dualsubreplay.data.youTubeVideoSearchInBuild
import com.kienhoang.dualsubreplay.update.canUpdateItself
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Google Play build (docs/specs/2026-11-21-google-play-build.md) leaves out what Play forbids; the GitHub build keeps it all. */
class PlayBuildTest {
    @Test
    fun unitTestsRunTheGitHubBuild() {
        assertFalse(IS_PLAY_BUILD)
    }

    @Test
    fun thePlayBuildHasItsOwnPackageAndStorePage() {
        assertEquals("com.kienhoang.dualsubreplay.play", PLAY_APPLICATION_ID)
        assertEquals("https://play.google.com/store/apps/details?id=com.kienhoang.dualsubreplay.play", PLAY_STORE_PAGE_URL)
    }

    @Test
    fun eachBuildLinksItsOwnPrivacyPolicy() {
        assertEquals("https://hoangkien1703.github.io/dual-sub-replay/privacy/", privacyPolicyUrl(playBuild = true))
        assertEquals("https://github.com/hoangkien1703/dual-sub-replay/blob/main/PRIVACY.md", privacyPolicyUrl(playBuild = false))
    }

    @Test
    fun playUpdatesThePlayBuild() {
        val channel = updateChannelFor("com.kienhoang.dualsubreplay.play", debuggable = false, versionName = "1.9.16", playStore = true)
        assertEquals(UpdateChannel.GooglePlay, channel)
        assertFalse(canUpdateItself(channel))
        assertEquals(UpdateChannel.Official, updateChannelFor("com.kienhoang.dualsubreplay", false, "1.9.16", playStore = false))
    }

    @Test
    fun thePlayBuildNeverSkipsAdsOrSponsors() {
        val stored = AdSkipSettings(skipAds = true, skipSponsors = true, alwaysSkipSponsors = true)
        assertEquals(AdSkipSettings(skipAds = false, skipSponsors = false, alwaysSkipSponsors = false), stored.forBuild(playStore = true))
        assertEquals(stored, stored.forBuild(playStore = false))
    }

    @Test
    fun thePlayBuildPausesWhenHidden() {
        assertEquals(View.GONE, windowVisibilityForPage(View.GONE, keepPlaying = true, playStore = true))
        assertEquals(View.VISIBLE, windowVisibilityForPage(View.GONE, keepPlaying = true, playStore = false))
        assertFalse(playsOffScreen(playStore = true))
    }

    @Test
    fun playStripsVideoMediaFromRestoredFlashcardSettings() {
        val old = StudySettings(cardFront = CardFront.LISTENING, cardPicture = CardPlace.FRONT, cardSentenceSound = CardPlace.BACK)
        val play = old.forCardMediaBuild(playStore = true)
        assertEquals(CardFront.SENTENCE, play.cardFront)
        assertEquals(CardPlace.OFF, play.cardSentenceSound)
        assertEquals(CardPlace.OFF, play.cardPicture)
        assertEquals(old.cardWordSound, play.cardWordSound)
        assertEquals(old, old.forCardMediaBuild(playStore = false))
    }

    @Test
    fun thePlayBuildsSettingsPageHasNoAdsSection() {
        val play = settingsGroupsOnPage(withAiAssistant = true, playStore = true).flatMap { it.second }
        assertFalse(MoreSettingsSection.ADS in play)
        assertFalse(MoreSettingsSection.AI_ASSISTANT in play)
        assertFalse(MoreSettingsSection.EXPLORE_PIP in play)
        assertFalse(MoreSettingsSection.EXPLORE_PIP_SUBTITLES in play)
        assertFalse(MoreSettingsSection.EXPLORE_MODS in play)
        assertFalse(play.any { it.group == SettingsGroup.EXPLORE })
        assertTrue(MoreSettingsSection.MUSIC in play)
        // Updates & messages stays for Messages from us; its update switches don't (Play updates the app).
        assertTrue(MoreSettingsSection.UPDATES in play)
        // Text on the video is still a Beta setting.
        assertTrue(MoreSettingsSection.BETA in play)
        val github = settingsGroupsOnPage(withAiAssistant = true, playStore = false).flatMap { it.second }
        assertEquals(MoreSettingsSection.entries.toList(), github)
    }

    @Test
    fun searchAndTheAssistantOnlyFindWhatThePlayBuildHas() {
        assertTrue(betaSitesInBuild(playStore = true).isEmpty())
        assertEquals(BetaSite.entries.toList(), betaSitesInBuild(playStore = false))
        listOf(SearchableSetting.SKIP_ADS, SearchableSetting.BILIBILI, SearchableSetting.BILIBILI_TV).forEach {
            assertFalse(it.name, it.inBuild(playStore = true))
            assertTrue(it.name, it.inBuild(playStore = false))
        }
        listOf(
            SearchableSetting.AI_KEYS,
            SearchableSetting.SUGGEST_LYRICS,
            SearchableSetting.GOOGLE_WAIT,
            SearchableSetting.TRANSLATE_AGAIN,
            SearchableSetting.OTHER_MEANINGS,
            SearchableSetting.AI_WORD_MATCHING,
            SearchableSetting.MEANING_IN_CONTEXT,
            SearchableSetting.TV_LAYOUT,
            SearchableSetting.PHONE_VOICE,
            SearchableSetting.NEW_TAB_DEFAULT,
        ).forEach {
            assertFalse(it.name, it.inBuild(playStore = true))
            assertTrue(it.name, it.inBuild(playStore = false))
        }
        listOf(SearchableSetting.UPDATE_REMINDERS, SearchableSetting.AUTO_UPDATE).forEach {
            assertFalse(it.name, it.inBuild(playStore = true))
            assertTrue(it.name, it.inBuild(playStore = false))
        }
        assertTrue(SearchableSetting.MESSAGES_FROM_US.inBuild(playStore = true))
        val play = aiSettingsInBuild(playStore = true)
        listOf(
            AiSetting.SKIP_ADS,
            AiSetting.SKIP_SPONSORS,
            AiSetting.APP_AUTO_UPDATE,
            AiSetting.UPDATE_REMINDERS,
            AiSetting.BILIBILI,
            AiSetting.TV_LAYOUT,
            AiSetting.PHONE_VOICE,
            AiSetting.NEW_TAB_DEFAULT,
        ).forEach { assertFalse(it.key, it in play) }
        assertTrue(AiSetting.MESSAGES_FROM_US in play)
        assertEquals(AiSetting.entries.toList(), aiSettingsInBuild(playStore = false))
    }

    @Test
    fun thePlayBuildReadsOnlyCaptionsYouTubesOwnPlayerLoads() {
        // docs/specs/2026-12-17-play-page-captions-only.md: no page token, no Innertube player or search.
        assertFalse(pageTokensInBuild(playStore = true))
        assertTrue(pageTokensInBuild(playStore = false))
        assertFalse(youTubeVideoSearchInBuild(playStore = true))
        assertTrue(youTubeVideoSearchInBuild(playStore = false))
        listOf(SearchableSetting.PAGE_TOKEN, SearchableSetting.AI_YOUTUBE_SEARCH).forEach {
            assertFalse(it.name, it.inBuild(playStore = true))
            assertTrue(it.name, it.inBuild(playStore = false))
        }
        assertFalse(AiSetting.PAGE_TOKEN_CAPTIONS in aiSettingsInBuild(playStore = true))
        assertFalse(AiOwnSetting.YOUTUBE_SEARCH in aiOwnSettingsInBuild(playStore = true))
        assertEquals(AiOwnSetting.entries.toList(), aiOwnSettingsInBuild(playStore = false))
        // Unit tests run the GitHub build, which still has the app's own download and YouTube search.
        assertTrue(youTubeCaptionDownload() != null)
        assertTrue(youTubeSearchRequest("cats", subtitlesOnly = false, country = "VN") != null)
    }

    @Test
    fun thePlayBuildsTvSearchOpensYouTubesOwnResultsPage() {
        assertEquals(
            "https://m.youtube.com/results?search_query=%E7%8C%AB+%E6%97%A5%E6%9C%AC%E8%AA%9E",
            youTubeResultsPageUrl(" 猫 日本語 ", false),
        )
        assertEquals("https://m.youtube.com/results?search_query=cats&sp=EgQQASgB", youTubeResultsPageUrl("cats", subtitlesOnly = true))
    }

    @Test
    fun anAnswerReportCarriesTheReasonAndAShortenedAnswer() {
        val long = "a".repeat(MAX_REPORTED_ANSWER_CHARS + 500)
        val body = aiAnswerReportBody("Wrong or misleading", long, "1.9.16")
        assertTrue(body, body.startsWith("Reason: Wrong or misleading\nApp version: 1.9.16\n\nAI answer:\n"))
        assertTrue(body.endsWith("a…"))
        assertTrue(body.length < MAX_REPORTED_ANSWER_CHARS + 100)
        val uri = aiAnswerReportEmailUri(aiAnswerReportBody("Something else", "Hi & bye", "1.9.16"), "1.9.16")
        assertTrue(uri, uri.startsWith("mailto:dualsubreplay.help@gmail.com?subject=Linami%20AI%20answer%20report"))
        assertTrue(uri, "Hi%20%26%20bye" in uri)
    }
}
