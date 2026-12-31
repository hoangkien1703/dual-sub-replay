package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.MESSAGES_FROM_US_PREFERENCE
import com.kienhoang.dualsubreplay.playback.SleepTimer
import com.kienhoang.dualsubreplay.playback.SleepTimerChoice
import com.kienhoang.dualsubreplay.translation.SubtitleTranslator
import com.kienhoang.dualsubreplay.update.APP_AUTO_UPDATE_PREFERENCE

/** Joins the pieces of a section's line: "Skip ads: On · Skip sponsors: On". */
internal const val SETTINGS_SUMMARY_SEPARATOR = " · "

/** One piece of the line under a closed section's name. */
internal sealed interface SummaryPart {
    /** Text already in the app's language, such as the names of the two languages. */
    data class Plain(
        val text: String,
    ) : SummaryPart

    /** A text of its own, such as the name of the chosen translator; [number] fills its `%1$d`. */
    data class Label(
        @StringRes val res: Int,
        val number: Int? = null,
    ) : SummaryPart

    /** A setting and its value, shown as "Skip ads: On"; [number] fills the value's `%1$d`. */
    data class Value(
        @StringRes val nameRes: Int,
        @StringRes val valueRes: Int,
        val number: Int? = null,
    ) : SummaryPart
}

/** What the assistant's section says: off, still without a key, or the service it uses. */
internal data class AiSummaryState(
    val enabled: Boolean,
    val hasKey: Boolean,
    @StringRes val serviceRes: Int,
)

/** The values the settings page's section lines show (owner pick 2026-11-11). */
internal data class SettingsSummaryState(
    val languages: String,
    val translator: SubtitleTranslator = SubtitleTranslator.GOOGLE,
    val fontScale: Float = 1f,
    val translationPosition: TranslationPosition = TranslationPosition.BELOW,
    val playerMode: PlayerExperienceMode = PlayerExperienceMode.TRANSCRIPT_PANEL,
    val wordColors: Boolean = true,
    val wordColorLines: String = DEFAULT_WORD_LEARNING_TARGET,
    val tapForDefinition: Boolean = true,
    val study: StudySettings = StudySettings(),
    val overlayInFullscreen: Boolean = true,
    val ads: AdSkipSettings = AdSkipSettings(),
    val newTabDefault: NewTabDefault = NewTabDefault.START_PAGE,
    val differentTabAccounts: Boolean = false,
    /** The running Sleep timer, null when it is off; [sleepTimerMinutesLeft] while minutes run. */
    val sleepTimer: SleepTimerChoice? = null,
    val sleepTimerMinutesLeft: Int = 0,
    val autoPip: Boolean = false,
    val pipCaptions: PipCaptions = PipCaptions(),
    val modTier: ModTier = ModTier.OFF,
    val sleepTimerInQuickSettings: Boolean = false,
    val wholeTranscript: Boolean = false,
    val suggestLyrics: Boolean = DEFAULT_SUGGEST_LYRICS,
    val myTranscripts: Boolean = DEFAULT_MY_TRANSCRIPTS,
    val appColors: AppColorThemeOption = AppColorThemeOption.OCEAN,
    /** Null in builds without the assistant, which have no AI section. */
    val ai: AiSummaryState? = null,
    val autoUpdate: Boolean = false,
    val messagesFromUs: Boolean = true,
    val tvLayout: Boolean = false,
    val betaSites: List<BetaSite> = emptyList(),
    val textOnTheVideo: Boolean = false,
    /** The interface language the learner chose, null while the app follows the device. */
    val appLanguage: AppLanguageOption? = null,
)

/** The Beta features that are on, or Off when none is. */
private fun betaSummary(state: SettingsSummaryState): List<SummaryPart> {
    val parts =
        listOfNotNull(
            SummaryPart.Value(R.string.beta_bilibili_title, R.string.ai_action_on).takeIf { BetaSite.BILIBILI in state.betaSites },
            SummaryPart.Value(R.string.beta_bilibili_tv_title, R.string.ai_action_on).takeIf { BetaSite.BILIBILI_TV in state.betaSites },
            SummaryPart.Value(R.string.screen_text_title, R.string.ai_action_on).takeIf { state.textOnTheVideo },
            SummaryPart.Value(R.string.tv_layout_title, R.string.ai_action_on).takeIf { state.tvLayout },
        )
    return parts.ifEmpty { listOf(SummaryPart.Label(R.string.ai_action_off)) }
}

@StringRes
private fun onOff(on: Boolean): Int = if (on) R.string.ai_action_on else R.string.ai_action_off

/** The Colored subtitle lines chip [target] names. */
private fun coloredLinesLabel(target: String): Int =
    when (target) {
        "translation" -> R.string.settings_colored_lines_translation
        "both" -> R.string.settings_colored_lines_both
        else -> R.string.settings_colored_lines_original
    }

/**
 * The line under a closed section's name: the current value of the setting people open it for,
 * so most answers show without opening anything. Before 2026-11-11 the line listed what was
 * inside ("Caption flow and model preloading"), and only Languages showed its value.
 */
internal fun settingsSectionSummary(
    section: MoreSettingsSection,
    state: SettingsSummaryState,
    playStore: Boolean = IS_PLAY_BUILD,
): List<SummaryPart> =
    when (section) {
        MoreSettingsSection.LANGUAGES -> listOf(SummaryPart.Plain(state.languages))
        MoreSettingsSection.TRANSLATION -> listOf(SummaryPart.Label(state.translator.titleRes))
        MoreSettingsSection.READING -> readingSummary(state)
        MoreSettingsSection.LAYOUT -> layoutSummary(state)
        MoreSettingsSection.WORD_LEARNING ->
            listOf(
                SummaryPart.Value(R.string.settings_tap_definition_title, onOff(state.tapForDefinition)),
                SummaryPart.Value(R.string.study_known_words_title, state.study.knownWordsMode.labelRes),
            )
        MoreSettingsSection.WORD_COLORS -> wordColorsSummary(state)
        MoreSettingsSection.STUDY -> listOf(SummaryPart.Value(R.string.study_play_mode_title, state.study.playMode.titleRes))
        MoreSettingsSection.FLASHCARDS -> flashcardsSummary(state, playStore)
        MoreSettingsSection.OVERLAY ->
            listOf(SummaryPart.Value(R.string.settings_overlay_fullscreen_title, onOff(state.overlayInFullscreen)))
        MoreSettingsSection.ADS ->
            listOf(
                SummaryPart.Value(R.string.ads_skip_ads_title, onOff(state.ads.skipAds)),
                SummaryPart.Value(R.string.ads_skip_sponsors_title, onOff(state.ads.skipSponsors)),
            )
        MoreSettingsSection.TABS ->
            buildList {
                if (!playStore) add(SummaryPart.Value(R.string.tabs_new_tab_default_title, state.newTabDefault.labelRes))
                add(SummaryPart.Value(R.string.tabs_different_accounts_title, onOff(state.differentTabAccounts)))
            }
        MoreSettingsSection.PLAYBACK -> playbackSummary(state)
        MoreSettingsSection.EXPLORE_PIP, MoreSettingsSection.EXPLORE_PIP_SUBTITLES -> exploreSummary(section, state)
        MoreSettingsSection.EXPLORE_MODS -> listOf(SummaryPart.Label(state.modTier.labelRes))
        MoreSettingsSection.MUSIC -> musicSummary(state, playStore)
        MoreSettingsSection.COLORS -> listOf(SummaryPart.Label(state.appColors.labelRes))
        MoreSettingsSection.AI_ASSISTANT -> aiSummary(state.ai)
        MoreSettingsSection.UPDATES -> updatesSummary(state, playStore)
        MoreSettingsSection.BETA -> betaSummary(state)
        MoreSettingsSection.APP_LANGUAGE -> appLanguageSummary(state)
        // Nothing to switch here, so the line says what the section does.
        MoreSettingsSection.BACKUP, MoreSettingsSection.GAME_CONTROLLER, MoreSettingsSection.ABOUT ->
            listOf(SummaryPart.Label(fixedSummary(section)))
    }

/** Floating window (PiP): whether it is on; PiP subtitles: the lines it shows. */
private fun exploreSummary(
    section: MoreSettingsSection,
    state: SettingsSummaryState,
): List<SummaryPart> =
    if (section == MoreSettingsSection.EXPLORE_PIP) {
        listOf(SummaryPart.Value(R.string.auto_pip, onOff(state.autoPip)))
    } else {
        pipLineNames(state.pipCaptions).map { SummaryPart.Label(it) }
    }

/** Text size, then where the translation sits. */
private fun readingSummary(state: SettingsSummaryState): List<SummaryPart> =
    listOf(
        SummaryPart.Label(R.string.settings_text_size, (state.fontScale * 100).toInt()),
        SummaryPart.Label(
            when (state.translationPosition) {
                TranslationPosition.BELOW -> R.string.settings_summary_translation_below
                TranslationPosition.ABOVE -> R.string.settings_summary_translation_above
            },
        ),
    )

/** Default view: Transcript panel or Scroll-friendly overlay. */
private fun layoutSummary(state: SettingsSummaryState): List<SummaryPart> =
    listOf(
        SummaryPart.Value(
            R.string.settings_group_default_view,
            when (state.playerMode) {
                PlayerExperienceMode.TRANSCRIPT_PANEL -> R.string.settings_transcript_panel_title
                PlayerExperienceMode.SCROLL_FRIENDLY_OVERLAY -> R.string.settings_scroll_overlay_title
            },
        ),
    )

/** The language in use: its own name, or Device language while the app follows the phone. */
private fun appLanguageSummary(state: SettingsSummaryState): List<SummaryPart> =
    listOf(state.appLanguage?.let { SummaryPart.Plain(it.nativeName) } ?: SummaryPart.Label(R.string.navigation_device_language))

/** Updates & messages: Update automatically, or Messages from us in the Play build, whose section holds only that. */
private fun updatesSummary(
    state: SettingsSummaryState,
    playStore: Boolean,
): List<SummaryPart> =
    if (playStore) {
        listOf(SummaryPart.Value(R.string.messages_from_us_title, onOff(state.messagesFromUs)))
    } else {
        listOf(SummaryPart.Value(R.string.updates_auto_title, onOff(state.autoUpdate)))
    }

/** "Sleep timer: 15 min left", and "Show in quick settings: On" once the gear popup shows it. */
private fun playbackSummary(state: SettingsSummaryState): List<SummaryPart> {
    val timer =
        when (state.sleepTimer) {
            null -> SummaryPart.Value(R.string.sleep_timer_title, R.string.sleep_timer_off)
            SleepTimerChoice.EndOfVideo -> SummaryPart.Value(R.string.sleep_timer_title, R.string.sleep_timer_end_of_video)
            is SleepTimerChoice.Minutes ->
                SummaryPart.Value(R.string.sleep_timer_title, R.string.sleep_timer_left, state.sleepTimerMinutesLeft)
        }
    val quick = SummaryPart.Value(R.string.sleep_timer_quick_title, R.string.ai_action_on).takeIf { state.sleepTimerInQuickSettings }
    val transcript = SummaryPart.Value(R.string.whole_transcript_title, R.string.ai_action_on).takeIf { state.wholeTranscript }
    return listOfNotNull(timer, quick, transcript)
}

private fun wordColorsSummary(state: SettingsSummaryState): List<SummaryPart> =
    if (state.wordColors) {
        listOf(SummaryPart.Value(R.string.settings_colored_lines_title, coloredLinesLabel(state.wordColorLines)))
    } else {
        listOf(SummaryPart.Label(onOff(false)))
    }

private fun flashcardsSummary(
    state: SettingsSummaryState,
    playStore: Boolean,
): List<SummaryPart> =
    if (state.study.ankiDroid) {
        listOf(
            SummaryPart.Label(state.study.sendTo.nameRes),
            if (playStore) {
                SummaryPart.Value(R.string.study_card_word_sound_title, state.study.cardWordSound.labelRes)
            } else {
                SummaryPart.Value(R.string.study_card_sentence_sound_title, state.study.cardSentenceSound.labelRes)
            },
        )
    } else {
        listOf(SummaryPart.Value(R.string.study_anki_title, onOff(false)))
    }

/** "Suggest synced lyrics: On", and "My transcripts: On" once the gear popup shows it. */
private fun musicSummary(
    state: SettingsSummaryState,
    playStore: Boolean,
): List<SummaryPart> =
    if (playStore) {
        listOf(SummaryPart.Value(R.string.my_transcripts_title, onOff(state.myTranscripts)))
    } else {
        listOfNotNull(
            SummaryPart.Value(R.string.music_suggest_lyrics_title, onOff(state.suggestLyrics)),
            SummaryPart.Value(R.string.my_transcripts_title, R.string.ai_action_on).takeIf { state.myTranscripts },
        )
    }

private fun aiSummary(ai: AiSummaryState?): List<SummaryPart> =
    when {
        ai == null -> emptyList()
        !ai.enabled -> listOf(SummaryPart.Label(R.string.ai_action_off))
        // The service says nothing useful before it can answer; a missing key is the next step.
        !ai.hasKey -> listOf(SummaryPart.Label(R.string.ai_settings_keys_none))
        else -> listOf(SummaryPart.Label(ai.serviceRes))
    }

/** [parts] as the one line the section shows, in the app's language. */
@Composable
internal fun settingsSummaryText(parts: List<SummaryPart>): String {
    val texts =
        parts.map { part ->
            when (part) {
                is SummaryPart.Plain -> part.text
                is SummaryPart.Label -> part.number?.let { stringResource(part.res, it) } ?: stringResource(part.res)
                is SummaryPart.Value ->
                    stringResource(
                        R.string.settings_summary_value,
                        stringResource(part.nameRes),
                        part.number?.let { stringResource(part.valueRes, it) } ?: stringResource(part.valueRes),
                    )
            }
        }
    return texts.joinToString(SETTINGS_SUMMARY_SEPARATOR)
}

/** A stored setting, read again whenever one of [keys] changes or Reset all settings clears them. */
@Composable
internal fun <T> rememberStoredSetting(
    vararg keys: String,
    read: (SharedPreferences) -> T,
): State<T> {
    val context = LocalContext.current
    val preferences = remember(context) { studyPreferences(context) }
    val value = remember(preferences) { mutableStateOf(read(preferences)) }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key in keys) value.value = read(preferences)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        value.value = read(preferences)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

/**
 * The settings the page does not hold itself, kept up to date while the page is open: each
 * section saves its own changes, so the lines follow the stored values.
 */
@Composable
internal fun rememberSettingsSummaryState(pageValues: SettingsSummaryState): SettingsSummaryState {
    val study by rememberStudySettings()
    val ads by rememberAdSkipSettings()
    val newTabDefault by rememberNewTabDefault()
    val differentTabAccounts by rememberDifferentTabAccounts()
    val tvLayout by rememberTvLayout()
    val betaSites by rememberBetaSitesOn()
    val textOnTheVideo by rememberStoredSetting(BETA_SCREEN_TEXT_PREFERENCE) { it.getBoolean(BETA_SCREEN_TEXT_PREFERENCE, false) }
    val autoPip by rememberAutoPip()
    val pipCaptions by rememberPipCaptions()
    val modTier by rememberModTier()
    val sleepTimer by SleepTimer.run.collectAsState()
    val sleepTimerMinutesLeft = rememberSleepTimerMinutesLeft(sleepTimer)
    val sleepTimerInQuickSettings by rememberSleepTimerInQuickSettings()
    val wholeTranscript by rememberWholeTranscriptEnabled()
    val suggestLyrics by rememberSuggestLyrics()
    val myTranscripts by rememberMyTranscriptsEnabled()
    val overlayInFullscreen by rememberStoredSetting(AUTO_OVERLAY_FULLSCREEN_PREFERENCE) {
        it.getBoolean(AUTO_OVERLAY_FULLSCREEN_PREFERENCE, true)
    }
    val autoUpdate by rememberStoredSetting(APP_AUTO_UPDATE_PREFERENCE) { it.getBoolean(APP_AUTO_UPDATE_PREFERENCE, false) }
    val messagesFromUs by rememberStoredSetting(MESSAGES_FROM_US_PREFERENCE) { it.getBoolean(MESSAGES_FROM_US_PREFERENCE, true) }
    val appColors by rememberStoredSetting(APP_COLOR_THEME_PREFERENCE) {
        storedAppColorTheme(it.getString(APP_COLOR_THEME_PREFERENCE, null))
    }
    val context = LocalContext.current
    // Choosing a language recreates the activity, so reading it once per page is enough.
    val appLanguage = remember(context) { AppLanguageSettings.selected(context) }
    val ai =
        LocalAiAssistant.current?.controller?.let { controller ->
            val aiState by controller.state.collectAsStateWithLifecycle()
            AiSummaryState(aiState.settings.enabled, aiState.hasKey, aiState.settings.provider.labelRes)
        }
    return pageValues.copy(
        study = study,
        overlayInFullscreen = overlayInFullscreen,
        ads = ads,
        newTabDefault = newTabDefault,
        differentTabAccounts = differentTabAccounts,
        autoPip = autoPip,
        pipCaptions = pipCaptions,
        modTier = modTier,
        sleepTimer = sleepTimer?.choice,
        sleepTimerMinutesLeft = sleepTimerMinutesLeft,
        sleepTimerInQuickSettings = sleepTimerInQuickSettings,
        wholeTranscript = wholeTranscript,
        suggestLyrics = suggestLyrics,
        myTranscripts = myTranscripts,
        appColors = appColors,
        ai = ai,
        autoUpdate = autoUpdate,
        messagesFromUs = messagesFromUs,
        tvLayout = tvLayout,
        betaSites = betaSites,
        textOnTheVideo = textOnTheVideo,
        appLanguage = appLanguage,
    )
}

/** The line of a section with nothing to switch: what it does. */
@StringRes
private fun fixedSummary(section: MoreSettingsSection): Int =
    when (section) {
        MoreSettingsSection.GAME_CONTROLLER -> R.string.settings_controller_summary
        MoreSettingsSection.ABOUT -> R.string.settings_about_summary
        else -> R.string.backup_section_summary
    }
