package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.CardPlace
import com.kienhoang.dualsubreplay.playback.SleepTimerChoice
import com.kienhoang.dualsubreplay.translation.SubtitleTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSummariesTest {
    private val defaults = SettingsSummaryState(languages = "Auto → Vietnamese")

    private fun summary(
        section: MoreSettingsSection,
        state: SettingsSummaryState = defaults,
    ) = settingsSectionSummary(section, state)

    private fun value(
        nameRes: Int,
        on: Boolean,
    ) = SummaryPart.Value(nameRes, if (on) R.string.ai_action_on else R.string.ai_action_off)

    @Test
    fun everySectionSaysSomethingExceptAnAssistantThatIsNotBuiltIn() {
        for (section in MoreSettingsSection.entries - MoreSettingsSection.AI_ASSISTANT) {
            assertTrue(section.name, summary(section).isNotEmpty())
        }
        assertTrue(summary(MoreSettingsSection.AI_ASSISTANT).isEmpty())
    }

    @Test
    fun musicShowsTheLyricsSuggestionAndWhetherMyTranscriptsAreOn() {
        assertEquals(
            listOf(value(R.string.my_transcripts_title, on = false)),
            settingsSectionSummary(MoreSettingsSection.MUSIC, defaults, playStore = true),
        )
        assertEquals(
            listOf(value(R.string.music_suggest_lyrics_title, on = true)),
            summary(MoreSettingsSection.MUSIC),
        )
        assertEquals(
            listOf(value(R.string.music_suggest_lyrics_title, on = false), value(R.string.my_transcripts_title, on = true)),
            summary(MoreSettingsSection.MUSIC, defaults.copy(suggestLyrics = false, myTranscripts = true)),
        )
    }

    @Test
    fun playbackShowsTheSleepTimerAndWhetherTheGearShowsIt() {
        val name = R.string.sleep_timer_title
        assertEquals(listOf(SummaryPart.Value(name, R.string.sleep_timer_off)), summary(MoreSettingsSection.PLAYBACK))
        assertEquals(
            listOf(
                SummaryPart.Value(name, R.string.sleep_timer_left, 12),
                SummaryPart.Value(R.string.sleep_timer_quick_title, R.string.ai_action_on),
            ),
            summary(
                MoreSettingsSection.PLAYBACK,
                defaults.copy(
                    sleepTimer = SleepTimerChoice.Minutes(15),
                    sleepTimerMinutesLeft = 12,
                    sleepTimerInQuickSettings = true,
                ),
            ),
        )
        assertEquals(
            listOf(SummaryPart.Value(name, R.string.sleep_timer_end_of_video)),
            summary(MoreSettingsSection.PLAYBACK, defaults.copy(sleepTimer = SleepTimerChoice.EndOfVideo)),
        )
        assertEquals(listOf(SummaryPart.Value(R.string.auto_pip, R.string.ai_action_off)), summary(MoreSettingsSection.EXPLORE_PIP))
        assertEquals(
            listOf(SummaryPart.Value(R.string.auto_pip, R.string.ai_action_on)),
            summary(MoreSettingsSection.EXPLORE_PIP, defaults.copy(autoPip = true)),
        )
        assertEquals(
            listOf(SummaryPart.Label(R.string.settings_colored_lines_original)),
            summary(MoreSettingsSection.EXPLORE_PIP_SUBTITLES),
        )
        assertEquals(
            listOf(SummaryPart.Label(R.string.pip_video_only)),
            summary(MoreSettingsSection.EXPLORE_PIP_SUBTITLES, defaults.copy(pipCaptions = PipCaptions(original = false))),
        )
        assertEquals(listOf(SummaryPart.Label(R.string.mods_tier_off)), summary(MoreSettingsSection.EXPLORE_MODS))
        assertEquals(
            listOf(SummaryPart.Label(R.string.mods_tier_scripts)),
            summary(MoreSettingsSection.EXPLORE_MODS, defaults.copy(modTier = ModTier.SCRIPTS)),
        )
    }

    @Test
    fun subtitlesShowTheLanguagesTranslatorSizeAndView() {
        assertEquals(listOf(SummaryPart.Plain("Auto → Vietnamese")), summary(MoreSettingsSection.LANGUAGES))
        assertEquals(
            listOf(SummaryPart.Label(SubtitleTranslator.GOOGLE.titleRes)),
            summary(MoreSettingsSection.TRANSLATION),
        )
        assertEquals(
            listOf(SummaryPart.Label(SubtitleTranslator.AI_ONLY.titleRes)),
            summary(MoreSettingsSection.TRANSLATION, defaults.copy(translator = SubtitleTranslator.AI_ONLY)),
        )
        assertEquals(
            listOf(SummaryPart.Label(R.string.settings_text_size, 100), SummaryPart.Label(R.string.settings_summary_translation_below)),
            summary(MoreSettingsSection.READING),
        )
        assertEquals(
            listOf(SummaryPart.Label(R.string.settings_text_size, 150), SummaryPart.Label(R.string.settings_summary_translation_above)),
            summary(MoreSettingsSection.READING, defaults.copy(fontScale = 1.5f, translationPosition = TranslationPosition.ABOVE)),
        )
        assertEquals(
            listOf(SummaryPart.Value(R.string.settings_group_default_view, R.string.settings_scroll_overlay_title)),
            summary(MoreSettingsSection.LAYOUT, defaults.copy(playerMode = PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY)),
        )
    }

    @Test
    fun studySectionsFollowTheStudySettings() {
        val study =
            StudySettings(
                playMode = StudyPlayMode.DICTATION,
                knownWordsMode = KnownWordsMode.AUTO,
                sendTo = FlashcardApp.ANKICONNECT,
                cardSentenceSound = CardPlace.OFF,
            )
        val state = defaults.copy(study = study, wordColors = false, tapForDefinition = false)
        assertEquals(
            listOf(
                value(R.string.settings_tap_definition_title, on = false),
                SummaryPart.Value(R.string.study_known_words_title, R.string.study_known_words_auto),
            ),
            summary(MoreSettingsSection.WORD_LEARNING, state),
        )
        // Word colors (owner pick 2026-12-07): off, or which lines are colored.
        assertEquals(listOf(SummaryPart.Label(R.string.ai_action_off)), summary(MoreSettingsSection.WORD_COLORS, state))
        assertEquals(
            listOf(SummaryPart.Value(R.string.settings_colored_lines_title, R.string.settings_colored_lines_both)),
            summary(MoreSettingsSection.WORD_COLORS, state.copy(wordColors = true, wordColorLines = "both")),
        )
        assertEquals(
            listOf(SummaryPart.Value(R.string.study_play_mode_title, R.string.study_play_mode_dictation)),
            summary(MoreSettingsSection.STUDY, state),
        )
        assertEquals(
            listOf(
                SummaryPart.Label(R.string.study_app_ankiconnect),
                SummaryPart.Value(R.string.study_card_sentence_sound_title, R.string.study_card_place_off),
            ),
            summary(MoreSettingsSection.FLASHCARDS, state),
        )
        // With Send to off, the app and the card's sound mean nothing.
        assertEquals(
            listOf(value(R.string.study_anki_title, on = false)),
            summary(MoreSettingsSection.FLASHCARDS, defaults.copy(study = study.copy(ankiDroid = false))),
        )
    }

    @Test
    fun videoAndAppSectionsShowTheirSwitches() {
        val state =
            defaults.copy(
                overlayInFullscreen = false,
                ads = AdSkipSettings(skipAds = true, skipSponsors = false),
                differentTabAccounts = true,
                appColors = AppColorThemeOption.NAVY,
                autoUpdate = true,
                tvLayout = true,
            )
        assertEquals(
            listOf(value(R.string.settings_overlay_fullscreen_title, on = false)),
            summary(MoreSettingsSection.OVERLAY, state),
        )
        assertEquals(
            listOf(value(R.string.ads_skip_ads_title, on = true), value(R.string.ads_skip_sponsors_title, on = false)),
            summary(MoreSettingsSection.ADS, state),
        )
        assertEquals(
            listOf(
                SummaryPart.Value(R.string.tabs_new_tab_default_title, R.string.tabs_new_tab_start_page),
                value(R.string.tabs_different_accounts_title, on = true),
            ),
            settingsSectionSummary(MoreSettingsSection.TABS, state, playStore = false),
        )
        assertEquals(
            listOf(value(R.string.tabs_different_accounts_title, on = true)),
            settingsSectionSummary(MoreSettingsSection.TABS, state, playStore = true),
        )
        assertEquals(listOf(SummaryPart.Label(R.string.settings_color_navy)), summary(MoreSettingsSection.COLORS, state))
        assertEquals(listOf(value(R.string.updates_auto_title, on = true)), summary(MoreSettingsSection.UPDATES, state))
        assertEquals(listOf(value(R.string.tv_layout_title, on = true)), summary(MoreSettingsSection.BETA, state))
        assertEquals(
            listOf(value(R.string.beta_bilibili_tv_title, on = true), value(R.string.tv_layout_title, on = true)),
            summary(MoreSettingsSection.BETA, state.copy(betaSites = listOf(BetaSite.BILIBILI_TV))),
        )
        assertEquals(listOf(SummaryPart.Label(R.string.ai_action_off)), summary(MoreSettingsSection.BETA, state.copy(tvLayout = false)))
    }

    @Test
    fun appLanguageShowsTheLanguageInUse() {
        assertEquals(listOf(SummaryPart.Label(R.string.navigation_device_language)), summary(MoreSettingsSection.APP_LANGUAGE))
        val vietnamese = APP_LANGUAGES.first { it.tag == "vi" }
        assertEquals(
            listOf(SummaryPart.Plain("Tiếng Việt")),
            summary(MoreSettingsSection.APP_LANGUAGE, defaults.copy(appLanguage = vietnamese)),
        )
    }

    @Test
    fun theAssistantSaysOffThenNoKeyThenItsService() {
        fun ai(
            enabled: Boolean,
            hasKey: Boolean,
        ) = summary(MoreSettingsSection.AI_ASSISTANT, defaults.copy(ai = AiSummaryState(enabled, hasKey, R.string.ai_settings_service)))
        assertEquals(listOf(SummaryPart.Label(R.string.ai_action_off)), ai(enabled = false, hasKey = true))
        assertEquals(listOf(SummaryPart.Label(R.string.ai_settings_keys_none)), ai(enabled = true, hasKey = false))
        assertEquals(listOf(SummaryPart.Label(R.string.ai_settings_service)), ai(enabled = true, hasKey = true))
    }
}
