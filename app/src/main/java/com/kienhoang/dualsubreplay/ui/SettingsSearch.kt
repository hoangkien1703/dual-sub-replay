package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_MODEL_PREFERENCE
import com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_THINKING_PREFERENCE
import com.kienhoang.dualsubreplay.assistant.AiProvider
import com.kienhoang.dualsubreplay.data.AI_SENTENCE_BREAKS_PREFERENCE
import com.kienhoang.dualsubreplay.data.CardFront
import com.kienhoang.dualsubreplay.data.CardSoundFirst
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.MESSAGES_FROM_US_PREFERENCE
import com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_ONLY_PREFERENCE
import com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_PREFERENCE
import com.kienhoang.dualsubreplay.translation.GOOGLE_WAIT_PREFERENCE
import com.kienhoang.dualsubreplay.translation.TRANSLATION_ENGINE_PREFERENCE
import com.kienhoang.dualsubreplay.ui.theme.IconButton
import com.kienhoang.dualsubreplay.update.APP_AUTO_UPDATE_PREFERENCE
import com.kienhoang.dualsubreplay.update.UPDATE_REMINDERS_PREFERENCE
import java.text.Normalizer
import java.util.Locale

/**
 * A setting that Search settings finds and Often changed lists (owner request 2026-11-06): its
 * name, the settings section it is in, the tag of the place on the
 * page to scroll to ([settingAnchor]; [SettingsSwitchRow] uses its test tag), and the preference
 * keys a change of it writes.
 */
internal enum class SearchableSetting(
    @StringRes val titleRes: Int,
    val section: MoreSettingsSection,
    val anchor: String?,
    val keys: Set<String>,
    /** Names of the setting's choices, so "pause" or "dictation" finds Play mode (2026-11-09). */
    val alsoFinds: List<Int> = emptyList(),
    /** The card inside the AI assistant section that holds the setting; a jump opens it too. */
    val aiSection: AiSettingsSection? = null,
) {
    ORIGINAL_LANGUAGE(
        R.string.settings_original_language,
        MoreSettingsSection.LANGUAGES,
        "source_language_picker",
        setOf("preferred_caption_language"),
    ),
    TRANSLATE_TO(R.string.settings_translate_to, MoreSettingsSection.LANGUAGES, "target_language_picker", setOf("target_language")),
    TEXT_SIZE(R.string.settings_text_size_name, MoreSettingsSection.READING, "font_scale", setOf("font_scale")),
    FULLSCREEN_TEXT_SIZE(
        R.string.settings_fullscreen_text_size_name,
        MoreSettingsSection.READING,
        FULLSCREEN_FONT_SCALE_PREFERENCE,
        setOf(FULLSCREEN_FONT_SCALE_PREFERENCE),
    ),
    SUBTITLE_FONT(
        R.string.settings_subtitle_font_title,
        MoreSettingsSection.READING,
        SUBTITLE_FONT_PREFERENCE,
        setOf(SUBTITLE_FONT_PREFERENCE),
    ),
    ORIGINAL_CAPTIONS(
        R.string.settings_original_captions_name,
        MoreSettingsSection.READING,
        ORIGINAL_VISIBILITY,
        setOf(ORIGINAL_VISIBILITY),
        alsoFinds = listOf(R.string.listening_practice_title),
    ),
    TRANSLATED_CAPTIONS(
        R.string.settings_translated_captions_name,
        MoreSettingsSection.READING,
        TRANSLATED_VISIBILITY,
        setOf(TRANSLATED_VISIBILITY),
    ),
    TRANSLATION_POSITION(
        R.string.settings_translation_position_title,
        MoreSettingsSection.READING,
        "translation_position",
        setOf(TRANSLATION_POSITION_PREFERENCE),
    ),
    TRANSCRIPT_FOLLOW(
        R.string.settings_transcript_follow_title,
        MoreSettingsSection.LAYOUT,
        "transcript_follow",
        setOf(TRANSCRIPT_FOLLOW_PREFERENCE),
    ),
    HIGHLIGHT_WORDS(
        R.string.settings_highlight_spoken_words_title,
        MoreSettingsSection.READING,
        "word_highlight_switch",
        setOf(WORD_HIGHLIGHT_ENABLED_PREFERENCE),
    ),
    SUBTITLE_READING_GUIDES(
        R.string.settings_reading_guides_title,
        MoreSettingsSection.READING,
        "subtitle_reading_guides_switch",
        setOf(SUBTITLE_READING_GUIDES_PREFERENCE),
    ),
    DEFAULT_VIEW(
        R.string.settings_group_default_view,
        MoreSettingsSection.LAYOUT,
        "default_view",
        setOf(PLAYER_EXPERIENCE_MODE_PREFERENCE),
    ),
    PANEL_POSITION(
        R.string.settings_portrait_panel_position,
        MoreSettingsSection.LAYOUT,
        "portrait_panel_position",
        setOf(PORTRAIT_PANEL_OFFSET_PREFERENCE),
    ),
    CAPTION_FORMAT(R.string.settings_caption_format_title, MoreSettingsSection.READING, "caption_format", setOf(CAPTION_FORMAT_PREFERENCE)),
    THIRD_LINE(
        R.string.settings_third_line_title,
        MoreSettingsSection.READING,
        "third_line_switch",
        setOf(THIRD_LINE_ENABLED_PREFERENCE, THIRD_LANGUAGE_PREFERENCE),
    ),
    LANDSCAPE_SPLIT(
        R.string.settings_landscape_split_title,
        MoreSettingsSection.LAYOUT,
        "landscape_split_switch",
        setOf("landscape_split_enabled"),
    ),
    TRANSLATOR(
        R.string.settings_translator_title,
        MoreSettingsSection.TRANSLATION,
        "translator",
        setOf(TRANSLATION_ENGINE_PREFERENCE, AI_TRANSLATION_PREFERENCE, AI_TRANSLATION_ONLY_PREFERENCE),
    ),
    GOOGLE_WAIT(R.string.settings_google_wait_title, MoreSettingsSection.TRANSLATION, "google_wait", setOf(GOOGLE_WAIT_PREFERENCE)),
    AI_TRANSLATION_MODEL(
        R.string.settings_ai_translation_model_title,
        MoreSettingsSection.TRANSLATION,
        "ai_translation_model",
        setOf(AI_TRANSLATION_MODEL_PREFERENCE),
    ),
    AI_TRANSLATION_THINKING(
        R.string.settings_ai_translation_thinking_title,
        MoreSettingsSection.TRANSLATION,
        "ai_translation_thinking",
        setOf(AI_TRANSLATION_THINKING_PREFERENCE),
    ),
    NATURAL_FLOW(
        R.string.settings_natural_flow_title,
        MoreSettingsSection.TRANSLATION,
        "natural_subtitles_switch",
        setOf(NATURAL_SUBTITLES_PREFERENCE),
    ),
    AI_SENTENCE_BREAKS(
        R.string.settings_ai_sentence_breaks_title,
        MoreSettingsSection.TRANSLATION,
        "ai_sentence_breaks_switch",
        setOf(AI_SENTENCE_BREAKS_PREFERENCE),
    ),
    HIDE_SOUND_CUES(
        R.string.settings_hide_sound_cues_title,
        MoreSettingsSection.TRANSLATION,
        "hide_sound_cues_switch",
        setOf(HIDE_SOUND_CUES_PREFERENCE),
    ),
    PRELOAD_MODELS(
        R.string.settings_preload_models_title,
        MoreSettingsSection.TRANSLATION,
        "preload_models_switch",
        setOf(PRELOAD_MODELS_ENABLED_PREFERENCE),
    ),
    LANGUAGE_DOWNLOADS(R.string.language_downloads_title, MoreSettingsSection.TRANSLATION, "language_downloads", emptySet()),
    PRONOUNCE_WORDS(
        R.string.settings_pronounce_tapped_title,
        MoreSettingsSection.WORD_LEARNING,
        "auto_pronounce_switch",
        setOf("auto_pronounce"),
    ),
    PRONUNCIATION_VOLUME(
        R.string.settings_pronunciation_volume_name,
        MoreSettingsSection.WORD_LEARNING,
        "pronunciation_volume",
        setOf(PRONUNCIATION_VOLUME_PREFERENCE),
    ),
    PHONE_VOICE(
        R.string.settings_phone_voice_title,
        MoreSettingsSection.WORD_LEARNING,
        "phone_voice_switch",
        setOf(PHONE_VOICE_PREFERENCE),
    ),
    MEANING_IN_CONTEXT(
        R.string.settings_meaning_in_context_title,
        MoreSettingsSection.WORD_LEARNING,
        "meaning_in_context_switch",
        setOf(MEANING_IN_CONTEXT_PREFERENCE),
    ),
    PREPARE_MEANINGS(
        R.string.settings_prepare_meanings_title,
        MoreSettingsSection.WORD_LEARNING,
        "prepare_meanings_switch",
        setOf(PREPARE_MEANINGS_PREFERENCE),
    ),
    TRANSLATE_AGAIN(
        R.string.settings_translate_again_title,
        MoreSettingsSection.WORD_LEARNING,
        "translate_again_switch",
        setOf(TRANSLATE_AGAIN_PREFERENCE),
    ),
    TAP_BAR_READING(
        R.string.settings_tap_bar_reading_title,
        MoreSettingsSection.WORD_LEARNING,
        "tap_bar_reading_switch",
        setOf(TAP_BAR_READING_PREFERENCE),
    ),
    TAP_BAR_WORD_FORM(
        R.string.settings_tap_bar_word_form_title,
        MoreSettingsSection.WORD_LEARNING,
        "tap_bar_word_form_switch",
        setOf(TAP_BAR_WORD_FORM_PREFERENCE),
    ),
    OTHER_MEANINGS(
        R.string.settings_other_meanings_title,
        MoreSettingsSection.WORD_LEARNING,
        "other_meanings_switch",
        setOf(OTHER_MEANINGS_PREFERENCE),
    ),
    LINKED_WORDS(
        R.string.settings_linked_words_title,
        MoreSettingsSection.WORD_LEARNING,
        "linked_words_switch",
        setOf(LINKED_WORDS_PREFERENCE),
    ),
    TAP_BAR_BUTTONS(
        R.string.settings_tap_bar_buttons_title,
        MoreSettingsSection.WORD_LEARNING,
        TAP_BAR_BUTTONS_ANCHOR,
        TAP_BAR_BUTTON_PREFERENCES.toSet(),
        TapBarButton.entries.map { it.label },
    ),
    WORD_LEARNING_MODE(
        R.string.settings_word_learning_mode_title,
        MoreSettingsSection.WORD_COLORS,
        "word_learning_mode_switch",
        setOf(WORD_LEARNING_ENABLED_PREFERENCE),
    ),
    COLORED_LINES(
        R.string.settings_colored_lines_title,
        MoreSettingsSection.WORD_COLORS,
        "colored_lines",
        setOf(WORD_LEARNING_TARGET_PREFERENCE),
    ),
    TAP_FOR_DEFINITION(
        R.string.settings_tap_definition_title,
        MoreSettingsSection.WORD_LEARNING,
        "tap_to_learn_switch",
        setOf(TAP_TO_LEARN_PREFERENCE),
    ),
    ACTIVE_SENTENCE_ONLY(
        R.string.settings_active_sentence_only_title,
        MoreSettingsSection.WORD_COLORS,
        "word_learning_active_only_switch",
        setOf(WORD_LEARNING_ACTIVE_ONLY_PREFERENCE),
    ),
    WORD_TYPES(
        R.string.settings_word_types_title,
        MoreSettingsSection.WORD_COLORS,
        WORD_TYPES_ANCHOR,
        setOf(WORD_COLOR_HIDDEN_PREFERENCE),
        WORD_COLOR_TYPES.map(::partOfSpeechLabel),
    ),
    AI_WORD_MATCHING(
        R.string.settings_ai_word_matching_title,
        MoreSettingsSection.WORD_COLORS,
        "ai_word_matching_switch",
        setOf(AI_WORD_MATCHING_PREFERENCE),
    ),
    PLAY_MODE(
        R.string.study_play_mode_title,
        MoreSettingsSection.STUDY,
        "study_play_mode",
        setOf(STUDY_PLAY_MODE_PREFERENCE, STUDY_REPEAT_COUNT_PREFERENCE),
        StudyPlayMode.entries.map { it.titleRes },
    ),
    REPEAT_PAUSE(
        R.string.study_repeat_pause_title,
        MoreSettingsSection.STUDY,
        "study_repeat_pause",
        setOf(STUDY_REPEAT_PAUSE_PREFERENCE),
        listOf(R.string.study_repeat_pause_search),
    ),
    LISTEN_FIRST_REPLAY(
        R.string.study_listen_first_replay_title,
        MoreSettingsSection.STUDY,
        "listen_first_replay_switch",
        setOf(STUDY_LISTEN_REPLAY_PREFERENCE, STUDY_LISTEN_HIDDEN_PLAYS_PREFERENCE, STUDY_LISTEN_SHOWN_PLAYS_PREFERENCE),
    ),
    LISTEN_FIRST_PAUSE_AFTER(
        R.string.study_listen_pause_after_title,
        MoreSettingsSection.STUDY,
        "listen_first_pause_after_switch",
        setOf(STUDY_LISTEN_PAUSE_AFTER_PREFERENCE),
    ),
    LOOP_BUTTON(R.string.study_loop_button_title, MoreSettingsSection.STUDY, "loop_button_switch", setOf(LOOP_BUTTON_PREFERENCE)),
    OVERLAY_LINE_BUTTONS(
        R.string.study_overlay_line_buttons_title,
        MoreSettingsSection.STUDY,
        "overlay_line_buttons_switch",
        setOf(OVERLAY_LINE_BUTTONS_PREFERENCE),
    ),
    SLOW_REPLAY(
        R.string.study_slow_replay_title,
        MoreSettingsSection.STUDY,
        "slow_replay_switch",
        setOf(SLOW_REPLAY_PREFERENCE, SLOW_REPLAY_SPEED_PREFERENCE),
    ),
    PAUSE_AFTER_REPLAY(
        R.string.study_pause_after_replay_title,
        MoreSettingsSection.STUDY,
        "pause_after_replay_switch",
        setOf(PAUSE_AFTER_REPLAY_PREFERENCE),
    ),
    SKIP_SILENCE(R.string.study_skip_silence_title, MoreSettingsSection.STUDY, "skip_silence", setOf(SKIP_SILENCE_PREFERENCE)),
    KNOWN_WORDS(
        R.string.study_known_words_title,
        MoreSettingsSection.WORD_LEARNING,
        "known_words",
        setOf(KNOWN_WORDS_PREFERENCE, KNOWN_WORDS_AFTER_PREFERENCE),
    ),
    MARK_NEW_WORDS(
        R.string.study_mark_new_words_title,
        MoreSettingsSection.WORD_LEARNING,
        "mark_new_words_switch",
        setOf(MARK_NEW_WORDS_PREFERENCE),
    ),
    MARK_LEARNING_WORDS(
        R.string.study_mark_learning_words_title,
        MoreSettingsSection.WORD_LEARNING,
        "mark_learning_words_switch",
        setOf(MARK_LEARNING_WORDS_PREFERENCE),
    ),
    MARK_LOOKED_UP_WORDS(
        R.string.study_mark_looked_up_words_title,
        MoreSettingsSection.WORD_LEARNING,
        "mark_looked_up_words_switch",
        setOf(MARK_LOOKED_UP_WORDS_PREFERENCE),
    ),
    EASY_LINES(
        R.string.study_easy_lines_title,
        MoreSettingsSection.WORD_LEARNING,
        "easy_lines",
        setOf(EASY_LINE_TRANSLATION_PREFERENCE),
    ),
    SAVED_WORD_VIDEO_EXAMPLE(
        R.string.study_saved_word_video_example_title,
        MoreSettingsSection.FLASHCARDS,
        "saved_word_video_example_switch",
        setOf(SAVED_WORD_VIDEO_EXAMPLE_PREFERENCE),
    ),
    SEND_TO(
        R.string.study_anki_title,
        MoreSettingsSection.FLASHCARDS,
        "ankidroid_switch",
        setOf(ANKIDROID_PREFERENCE, SEND_TO_APP_PREFERENCE, ANKICONNECT_DECK_PREFERENCE),
    ),
    SEND_ON_SAVE(
        R.string.study_send_on_save_title,
        MoreSettingsSection.FLASHCARDS,
        "send_on_save_switch",
        setOf(SEND_ON_SAVE_PREFERENCE),
    ),
    CARD_FRONT(
        R.string.study_card_front_title,
        MoreSettingsSection.FLASHCARDS,
        "card_front",
        setOf(CARD_FRONT_PREFERENCE),
        CardFront.entries.map { it.labelRes },
    ),
    CARD_WORD_SOUND(
        R.string.study_card_word_sound_title,
        MoreSettingsSection.FLASHCARDS,
        "card_word_sound",
        setOf(CARD_WORD_SOUND_PREFERENCE, CARD_AUDIO_PREFERENCE),
        CARD_PLACE_LABELS,
    ),
    CARD_SENTENCE_SOUND(
        R.string.study_card_sentence_sound_title,
        MoreSettingsSection.FLASHCARDS,
        "card_sentence_sound",
        setOf(CARD_SENTENCE_SOUND_PREFERENCE, CARD_FRONT_SOUND_PREFERENCE),
        CARD_PLACE_LABELS,
    ),
    CARD_PICTURE(
        R.string.study_card_picture_place_title,
        MoreSettingsSection.FLASHCARDS,
        "card_picture",
        setOf(CARD_PICTURE_PLACE_PREFERENCE, CARD_PICTURE_PREFERENCE),
        CARD_PLACE_LABELS,
    ),
    CARD_SOUND_FIRST(
        R.string.study_card_sound_first_title,
        MoreSettingsSection.FLASHCARDS,
        "card_sound_first",
        setOf(CARD_SOUND_FIRST_PREFERENCE),
        CardSoundFirst.entries.map { it.labelRes },
    ),
    CARD_READING(
        R.string.study_card_reading_title,
        MoreSettingsSection.FLASHCARDS,
        "card_reading",
        setOf(CARD_READING_PLACE_PREFERENCE),
        CARD_PLACE_LABELS,
    ),
    CARD_TRANSLATION(
        R.string.study_card_translation_title,
        MoreSettingsSection.FLASHCARDS,
        "card_translation",
        setOf(CARD_TRANSLATION_PLACE_PREFERENCE),
        CARD_PLACE_LABELS,
    ),
    CARD_READ_ALOUD(
        R.string.study_card_read_aloud_title,
        MoreSettingsSection.FLASHCARDS,
        "card_read_aloud",
        setOf(CARD_READ_MEANING_PREFERENCE, CARD_READ_DICTIONARY_PREFERENCE, CARD_READ_TRANSLATION_PREFERENCE),
        listOf(
            R.string.study_card_read_aloud_meaning,
            R.string.study_card_read_aloud_dictionary,
            R.string.study_card_read_aloud_translation,
        ),
    ),
    BLUR_BOX(R.string.study_blur_box_title, MoreSettingsSection.STUDY, "blur_box_switch", setOf(BLUR_BOX_PREFERENCE)),
    CHARACTER_DETAILS(
        R.string.study_kanji_details_title,
        MoreSettingsSection.WORD_LEARNING,
        "kanji_details_switch",
        setOf(KANJI_DETAILS_PREFERENCE),
    ),
    PAGE_TOKEN(R.string.study_page_token_title, MoreSettingsSection.TRANSLATION, "page_token", setOf(PAGE_TOKEN_CAPTIONS_PREFERENCE)),
    OVERLAY_FULLSCREEN(
        R.string.settings_overlay_fullscreen_title,
        MoreSettingsSection.OVERLAY,
        "auto_overlay_fullscreen_switch",
        setOf(AUTO_OVERLAY_FULLSCREEN_PREFERENCE),
    ),
    OVERLAY_LANDSCAPE(
        R.string.settings_overlay_landscape_title,
        MoreSettingsSection.OVERLAY,
        "auto_overlay_landscape_switch",
        setOf(AUTO_OVERLAY_LANDSCAPE_PREFERENCE),
    ),
    OVERLAY_SHORTS(
        R.string.settings_overlay_shorts_title,
        MoreSettingsSection.OVERLAY,
        "auto_overlay_shorts_switch",
        setOf(AUTO_OVERLAY_SHORTS_PREFERENCE),
    ),
    MOVABLE_CONTROLS(
        R.string.settings_movable_controls_title,
        MoreSettingsSection.OVERLAY,
        "movable_subtitle_box_switch",
        setOf(MOVABLE_OVERLAY_PREFERENCE),
    ),
    LOCK_OVERLAY(
        R.string.settings_lock_overlay_title,
        MoreSettingsSection.OVERLAY,
        "lock_overlay_to_video_switch",
        setOf(LOCK_OVERLAY_TO_VIDEO_PREFERENCE),
    ),
    AVOID_CONTROLS(
        R.string.settings_avoid_controls_title,
        MoreSettingsSection.OVERLAY,
        "auto_avoid_player_controls_switch",
        setOf(AUTO_AVOID_PLAYER_CONTROLS_PREFERENCE),
    ),
    REMEMBER_POSITION(
        R.string.settings_remember_position_title,
        MoreSettingsSection.OVERLAY,
        "remember_overlay_position_switch",
        setOf(REMEMBER_OVERLAY_POSITION_PREFERENCE),
    ),
    CUSTOM_COLORS(
        R.string.settings_custom_colors_title,
        MoreSettingsSection.COLORS,
        "custom_colors_switch",
        setOf(
            CUSTOM_SUBTITLE_COLORS_ENABLED_PREFERENCE,
            SUBTITLE_ORIGINAL_COLOR_PREFERENCE,
            SUBTITLE_TRANSLATED_COLOR_PREFERENCE,
            SUBTITLE_HIGHLIGHT_COLOR_PREFERENCE,
        ),
    ),
    BOX_BACKGROUND(
        R.string.settings_box_background_title,
        MoreSettingsSection.COLORS,
        "box_background",
        setOf(SUBTITLE_BOX_BACKGROUND_PREFERENCE, BOX_OPACITY, BOX_TEXT_SHADOW),
        alsoFinds = listOf(R.string.overlay_opacity, R.string.overlay_shadow),
    ),
    APP_COLORS(
        R.string.settings_app_theme_title,
        MoreSettingsSection.COLORS,
        "app_colors",
        setOf(APP_COLOR_THEME_PREFERENCE, THEME_BRIGHTNESS_PREFERENCE),
        alsoFinds =
            listOf(
                R.string.settings_app_colors_title,
                R.string.settings_theme_brightness_title,
                R.string.settings_theme_brightness_darker,
                R.string.settings_theme_brightness_brighter,
            ) + AppColorThemeOption.entries.map { it.labelRes },
    ),
    ACCENT_COLOR(R.string.settings_accent_color_title, MoreSettingsSection.COLORS, "theme_accent", setOf(APP_THEME_ACCENT_PREFERENCE)),
    FLAT_SUBTITLE_LINES(
        R.string.settings_flat_subtitle_lines_title,
        MoreSettingsSection.COLORS,
        "flat_subtitle_lines_switch",
        setOf(FLAT_SUBTITLE_LINES_PREFERENCE),
    ),
    BRIGHT_PLAYING_LINE(
        R.string.settings_bright_playing_line_title,
        MoreSettingsSection.COLORS,
        "bright_playing_line_switch",
        setOf(BRIGHT_PLAYING_LINE_PREFERENCE),
    ),
    RESET_COLORS(R.string.settings_reset_colors_title, MoreSettingsSection.COLORS, "reset_colors", emptySet()),
    NEW_TAB_DEFAULT(
        R.string.tabs_new_tab_default_title,
        MoreSettingsSection.TABS,
        "new_tab_default_setting",
        setOf(NEW_TAB_DEFAULT_PREFERENCE),
        alsoFinds = listOf(R.string.tabs_new_tab_start_page, R.string.tabs_site_youtube, R.string.explore_browse_web),
    ),
    DIFFERENT_TAB_ACCOUNTS(
        R.string.tabs_different_accounts_title,
        MoreSettingsSection.TABS,
        "different_tab_accounts_switch",
        setOf(DIFFERENT_TAB_ACCOUNTS_PREFERENCE),
    ),
    AUTO_PIP(R.string.auto_pip, MoreSettingsSection.EXPLORE_PIP, "auto_pip", setOf(AUTO_PIP_PREFERENCE)),
    MODS_TIER(R.string.mods_tier_title, MoreSettingsSection.EXPLORE_MODS, "mods_tier", setOf(MODS_TIER_PREFERENCE)),
    PIP_CAPTIONS(
        R.string.pip_captions,
        MoreSettingsSection.EXPLORE_PIP_SUBTITLES,
        "pip_captions",
        PIP_KEYS.toSet() - AUTO_PIP_PREFERENCE,
        listOf(R.string.settings_text_size_name, R.string.settings_translation_position_title, R.string.settings_third_line_title),
    ),
    SLEEP_TIMER(R.string.sleep_timer_title, MoreSettingsSection.PLAYBACK, "sleep_timer", emptySet()),
    SLEEP_TIMER_QUICK(
        R.string.sleep_timer_quick_title,
        MoreSettingsSection.PLAYBACK,
        "sleep_timer_quick_switch",
        setOf(SLEEP_TIMER_QUICK_PREFERENCE),
    ),
    WHOLE_TRANSCRIPT(
        R.string.whole_transcript_title,
        MoreSettingsSection.PLAYBACK,
        "whole_transcript_switch",
        setOf(WHOLE_TRANSCRIPT_PREFERENCE),
    ),
    SUGGEST_LYRICS(
        R.string.music_suggest_lyrics_title,
        MoreSettingsSection.MUSIC,
        "suggest_lyrics_switch",
        setOf(SUGGEST_LYRICS_PREFERENCE),
    ),
    MY_TRANSCRIPTS(
        R.string.my_transcripts_title,
        MoreSettingsSection.MUSIC,
        "my_transcripts_switch",
        setOf(MY_TRANSCRIPTS_PREFERENCE),
    ),
    SKIP_ADS(R.string.ads_skip_ads_title, MoreSettingsSection.ADS, "skip_ads_switch", setOf(SKIP_ADS_PREFERENCE)),
    SKIP_SPONSORS(R.string.ads_skip_sponsors_title, MoreSettingsSection.ADS, "skip_sponsors_switch", setOf(SKIP_SPONSORS_PREFERENCE)),
    ALWAYS_SKIP_SPONSORS(
        R.string.ads_always_skip_sponsors_title,
        MoreSettingsSection.ADS,
        "always_skip_sponsors_switch",
        setOf(ALWAYS_SKIP_SPONSORS_PREFERENCE),
    ),
    UPDATE_REMINDERS(
        R.string.updates_reminders_title,
        MoreSettingsSection.UPDATES,
        "update_reminders_switch",
        setOf(UPDATE_REMINDERS_PREFERENCE),
    ),
    AUTO_UPDATE(R.string.updates_auto_title, MoreSettingsSection.UPDATES, "auto_update_switch", setOf(APP_AUTO_UPDATE_PREFERENCE)),
    MESSAGES_FROM_US(
        R.string.messages_from_us_title,
        MoreSettingsSection.UPDATES,
        "messages_from_us_switch",
        setOf(MESSAGES_FROM_US_PREFERENCE),
    ),
    HOLIDAY_EFFECTS(
        R.string.settings_holiday_effects_title,
        MoreSettingsSection.UPDATES,
        "holiday_effects_switch",
        setOf(HOLIDAY_EFFECTS_PREFERENCE),
    ),
    BILIBILI(R.string.beta_bilibili_title, MoreSettingsSection.BETA, "beta_bilibili_switch", setOf(BETA_BILIBILI_PREFERENCE)),
    BILIBILI_TV(R.string.beta_bilibili_tv_title, MoreSettingsSection.BETA, "beta_bilibili_tv_switch", setOf(BETA_BILIBILI_TV_PREFERENCE)),
    TEXT_ON_THE_VIDEO(R.string.screen_text_title, MoreSettingsSection.BETA, "beta_screen_text_switch", setOf(BETA_SCREEN_TEXT_PREFERENCE)),
    TV_LAYOUT(R.string.tv_layout_title, MoreSettingsSection.BETA, "tv_layout_switch", setOf(TV_LAYOUT_PREFERENCE)),
    APP_LANGUAGE(R.string.navigation_app_language, MoreSettingsSection.APP_LANGUAGE, "app_language_list", emptySet()),
    PRIVACY_POLICY(R.string.navigation_privacy_policy, MoreSettingsSection.ABOUT, "privacy_policy_link", emptySet()),
    OPEN_SOURCE_LICENSES(R.string.navigation_licenses, MoreSettingsSection.ABOUT, "open_source_licenses", emptySet()),

    // The assistant's own settings (owner pick 2026-11-11: Search found none of them). They live in the
    // assistant's preferences, which Often changed does not follow, so they have no keys.
    AI_SERVICE(
        R.string.ai_settings_service,
        MoreSettingsSection.AI_ASSISTANT,
        "ai_service",
        emptySet(),
        AiProvider.entries.map { it.labelRes },
    ),
    AI_KEYS(
        R.string.ai_settings_keys_section,
        MoreSettingsSection.AI_ASSISTANT,
        AiSettingsSection.KEYS.anchor,
        emptySet(),
        aiSection = AiSettingsSection.KEYS,
    ),
    AI_MODEL(
        R.string.ai_settings_model_section,
        MoreSettingsSection.AI_ASSISTANT,
        AiSettingsSection.MODEL.anchor,
        emptySet(),
        aiSection = AiSettingsSection.MODEL,
    ),
    AI_YOUTUBE_SEARCH(
        R.string.ai_search_youtube_title,
        MoreSettingsSection.AI_ASSISTANT,
        "ai_youtube_search_switch",
        emptySet(),
        aiSection = AiSettingsSection.SEARCH,
    ),
    AI_WEB_SEARCH(
        R.string.ai_search_web_title,
        MoreSettingsSection.AI_ASSISTANT,
        "ai_web_search",
        emptySet(),
        aiSection = AiSettingsSection.SEARCH,
    ),
    AI_SCREEN(
        R.string.ai_search_screen_title,
        MoreSettingsSection.AI_ASSISTANT,
        "ai_screen_switch",
        emptySet(),
        aiSection = AiSettingsSection.SEARCH,
    ),
    AI_MEMORY(
        R.string.ai_memory_enabled_title,
        MoreSettingsSection.AI_ASSISTANT,
        "ai_memory_switch",
        emptySet(),
        aiSection = AiSettingsSection.MEMORY,
    ),
    AI_HISTORY(
        R.string.ai_history,
        MoreSettingsSection.AI_ASSISTANT,
        AiSettingsSection.HISTORY.anchor,
        emptySet(),
        aiSection = AiSettingsSection.HISTORY,
    ),
    AI_FULL_ACCESS(
        R.string.ai_settings_full_access_title,
        MoreSettingsSection.AI_ASSISTANT,
        "ai_full_access_switch",
        emptySet(),
        aiSection = AiSettingsSection.PERMISSIONS,
    ),
    ;

    companion object {
        /** The setting a change of preference [key] belongs to, if any. */
        fun forKey(key: String?): SearchableSetting? = key?.let { changed -> entries.firstOrNull { changed in it.keys } }

        fun named(name: String): SearchableSetting? = entries.firstOrNull { it.name == name }
    }
}

/**
 * The switches the Play build leaves out: its own app updates, and the page token and YouTube
 * search, which ask YouTube's private endpoints (docs/specs/2026-12-17-play-page-captions-only.md).
 */
private val SETTINGS_NOT_IN_PLAY_BUILD =
    setOf(
        SearchableSetting.UPDATE_REMINDERS,
        SearchableSetting.AUTO_UPDATE,
        SearchableSetting.PAGE_TOKEN,
        SearchableSetting.AI_YOUTUBE_SEARCH,
        SearchableSetting.AI_SENTENCE_BREAKS,
        SearchableSetting.AI_WORD_MATCHING,
        SearchableSetting.GOOGLE_WAIT,
        SearchableSetting.AI_TRANSLATION_MODEL,
        SearchableSetting.AI_TRANSLATION_THINKING,
        SearchableSetting.SUGGEST_LYRICS,
        SearchableSetting.MEANING_IN_CONTEXT,
        SearchableSetting.PREPARE_MEANINGS,
        SearchableSetting.TRANSLATE_AGAIN,
        SearchableSetting.OTHER_MEANINGS,
        SearchableSetting.CARD_PICTURE,
        SearchableSetting.CARD_SOUND_FIRST,
        SearchableSetting.CARD_SENTENCE_SOUND,
        SearchableSetting.TV_LAYOUT,
        SearchableSetting.PHONE_VOICE,
        SearchableSetting.NEW_TAB_DEFAULT,
    )

/**
 * Whether this build shows the setting: the Play build has no Ads & sponsors, app update, Bilibili,
 * page token or Find YouTube videos switches.
 */
internal fun SearchableSetting.inBuild(playStore: Boolean = IS_PLAY_BUILD): Boolean {
    val betaSite = this == SearchableSetting.BILIBILI || this == SearchableSetting.BILIBILI_TV
    return section.inBuild(playStore) && (!betaSite || betaSitesInBuild(playStore).isNotEmpty()) &&
        !(playStore && this in SETTINGS_NOT_IN_PLAY_BUILD)
}

/** One search result: a setting, or a whole settings section when its name matches. */
internal data class SettingsSearchEntry(
    val title: String,
    val sectionTitle: String,
    val setting: SearchableSetting? = null,
    val section: MoreSettingsSection? = setting?.section,
    /** The names of the setting's choices ([SearchableSetting.alsoFinds]), matched like its name. */
    val choices: List<String> = emptyList(),
)

/** Lower case without accents, so "tieng viet" finds "Tiếng Việt" and "cafe" finds "café". */
internal fun normalizedForSearch(text: String): String =
    Normalizer
        .normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace('đ', 'd')

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val SEARCH_WORD_SPLIT = Regex("\\s+")

/**
 * The entries whose name, or name and section together, hold every word of [query]: names that
 * start with it first, then other name matches, then the ones only their section name matches.
 */
internal fun searchSettings(
    entries: List<SettingsSearchEntry>,
    query: String,
): List<SettingsSearchEntry> {
    val normalizedQuery = normalizedForSearch(query).trim()
    val words = normalizedQuery.split(SEARCH_WORD_SPLIT).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return entries
        .mapNotNull { entry ->
            val title = normalizedForSearch(entry.title)
            val withSection = "$title ${normalizedForSearch(entry.sectionTitle)}"
            val choices = entry.choices.map(::normalizedForSearch)
            when {
                title.startsWith(normalizedQuery) -> 0
                words.all { it in title } || choices.any { choice -> words.all { it in choice } } -> 1
                words.all { it in withSection } -> 2
                else -> null
            }?.let { rank -> rank to entry }
        }.sortedBy { it.first }
        .map { it.second }
}

/** One change of a setting on the settings page, at [atMs] (wall clock). */
internal data class SettingChange(
    val setting: String,
    val atMs: Long,
)

/** Often changed looks at the last 7 days. */
internal const val SETTING_HISTORY_MS = 7L * 24 * 60 * 60 * 1000

/** Changes of one setting each this close to the one before (a slider drag) count once. */
internal const val SETTING_CHANGE_MERGE_MS = 3_000L

/** Often changed lists settings changed at least this often, at most [OFTEN_CHANGED_MAX] of them. */
internal const val OFTEN_CHANGED_MIN_CHANGES = 2
internal const val OFTEN_CHANGED_MAX = 3

private const val SETTING_HISTORY_MAX_CHANGES = 200

private fun SettingChange.isRecent(nowMs: Long): Boolean = nowMs - atMs in 0..SETTING_HISTORY_MS

/** [history] with a change of [setting] now, keeping the last 7 days only. */
internal fun recordSettingChange(
    history: List<SettingChange>,
    setting: String,
    nowMs: Long,
): List<SettingChange> {
    val recent = history.filter { it.isRecent(nowMs) }
    val last = recent.indexOfLast { it.setting == setting }
    if (last >= 0 && nowMs - recent[last].atMs < SETTING_CHANGE_MERGE_MS) {
        // Still the same drag: it counts once, and the next step is measured from this one.
        return recent.toMutableList().apply { this[last] = SettingChange(setting, nowMs) }
    }
    return (recent + SettingChange(setting, nowMs)).takeLast(SETTING_HISTORY_MAX_CHANGES)
}

/** Up to 3 settings changed at least twice in the last 7 days: the most changed first, then the latest. */
internal fun oftenChangedSettings(
    history: List<SettingChange>,
    nowMs: Long,
): List<String> =
    history
        .filter { it.isRecent(nowMs) }
        .groupBy { it.setting }
        .filterValues { it.size >= OFTEN_CHANGED_MIN_CHANGES }
        .entries
        .sortedWith(
            compareByDescending<Map.Entry<String, List<SettingChange>>> {
                it.value.size
            }.thenByDescending { it.value.maxOf(SettingChange::atMs) },
        ).take(OFTEN_CHANGED_MAX)
        .map { it.key }

internal fun encodeSettingHistory(history: List<SettingChange>): String = history.joinToString(";") { "${it.setting}@${it.atMs}" }

internal fun decodeSettingHistory(text: String?): List<SettingChange> =
    text
        .orEmpty()
        .split(';')
        .mapNotNull { part ->
            val at = part.lastIndexOf('@')
            if (at <= 0) return@mapNotNull null
            part.substring(at + 1).toLongOrNull()?.let { SettingChange(part.substring(0, at), it) }
        }

private const val SETTINGS_USAGE_PREFERENCES = "settings_usage"
private const val SETTING_HISTORY_KEY = "changes"

/** The change history behind Often changed, in its own preferences so Reset all settings can clear it on purpose. */
internal class SettingsUsage(
    context: Context,
) {
    private val preferences: SharedPreferences = context.getSharedPreferences(SETTINGS_USAGE_PREFERENCES, Context.MODE_PRIVATE)

    /** False once Reset all settings was asked for, so the reset's own changes are not counted. */
    var recording = true

    private fun history(): List<SettingChange> = decodeSettingHistory(preferences.getString(SETTING_HISTORY_KEY, null))

    fun record(
        setting: SearchableSetting,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (!recording) return
        preferences.edit().putString(SETTING_HISTORY_KEY, encodeSettingHistory(recordSettingChange(history(), setting.name, nowMs))).apply()
    }

    fun oftenChanged(nowMs: Long = System.currentTimeMillis()): List<SearchableSetting> =
        oftenChangedSettings(history(), nowMs).mapNotNull(SearchableSetting::named).filter { it.inBuild() }

    fun clear() {
        recording = false
        preferences.edit().clear().apply()
    }
}

/** Counts each change of a [SearchableSetting] while the settings page is open. */
@Composable
internal fun RecordSettingChanges(
    preferences: SharedPreferences,
    usage: SettingsUsage,
) {
    DisposableEffect(preferences, usage) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                SearchableSetting.forKey(key)?.let { usage.record(it) }
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}

/**
 * Where each setting is on the settings page (y in the root, reported by [settingAnchor]), and the
 * one a jump just landed on, which glows for a moment.
 */
internal class SettingsAnchors {
    val tops = HashMap<String, Float>()
    var flashing by mutableStateOf<String?>(null)

    /** The card inside the AI assistant section a jump wants open; the section clears it once it opened. */
    var aiSectionToOpen by mutableStateOf<AiSettingsSection?>(null)
}

internal val LocalSettingsAnchors = staticCompositionLocalOf<SettingsAnchors?> { null }

/** How long a setting glows after a jump to it. */
internal const val SETTINGS_FLASH_MILLIS = 1_600L

/**
 * Marks the place of the setting [tag] for Search settings and Often changed: a jump scrolls here,
 * and the place glows for a moment. Outside the settings page it does nothing.
 */
internal fun Modifier.settingAnchor(tag: String): Modifier =
    composed {
        val anchors = LocalSettingsAnchors.current ?: return@composed Modifier
        DisposableEffect(anchors, tag) { onDispose { anchors.tops.remove(tag) } }
        val glow by animateFloatAsState(if (anchors.flashing == tag) 1f else 0f, tween(SETTINGS_GLOW_FADE_MILLIS), label = "setting_glow")
        val color = MaterialTheme.colorScheme.primary
        // A remote or keyboard goes on from the setting the jump landed on, not from the top of the page.
        val landed = anchors.flashing == tag
        val byKeys = LocalInputModeManager.current.inputMode == InputMode.Keyboard
        val focus = remember { FocusRequester() }
        LaunchedEffect(landed) { if (landed && byKeys) runCatching { focus.requestFocus() } }
        Modifier
            .focusRequester(focus)
            .onGloballyPositioned { anchors.tops[tag] = it.positionInRoot().y }
            .drawBehind {
                if (glow > 0f) {
                    val inset = SETTINGS_GLOW_OUTSET.toPx()
                    drawRoundRect(
                        color = color.copy(alpha = SETTINGS_GLOW_ALPHA * glow),
                        topLeft = Offset(-inset, 0f),
                        size = Size(size.width + 2 * inset, size.height),
                        cornerRadius = CornerRadius(SETTINGS_GLOW_CORNER.toPx()),
                    )
                }
            }
    }

private const val SETTINGS_GLOW_FADE_MILLIS = 300
private const val SETTINGS_GLOW_ALPHA = 0.18f
private val SETTINGS_GLOW_OUTSET = 8.dp
private val SETTINGS_GLOW_CORNER = 12.dp

/** Where focus is around Search settings on Settings home, and which row a remote starts on there. */
internal class SettingsHomeFocus(
    openedSection: MoreSettingsSection?,
) {
    var onSearch by mutableStateOf(false)
        private set

    /** On a row of Often changed, which must stay on the page then: a row that goes away drops the focus. */
    var onOftenChanged by mutableStateOf(false)

    /** The search field was tapped or clicked, not reached with keys. */
    var searchTapped = false
        private set

    /** The section opened last: coming back from it, a remote is on its row again. */
    var lastSection = openedSection

    /** Often changed shows while Search settings or the list itself is in use. */
    val showsOftenChanged: Boolean get() = onSearch || onOftenChanged

    fun searchFocusChanged(
        focused: Boolean,
        byTouch: Boolean,
    ) {
        onSearch = focused
        searchTapped = focused && byTouch
    }

    fun leaveHome() {
        searchFocusChanged(focused = false, byTouch = false)
        onOftenChanged = false
    }
}

/**
 * Back while Search settings has focus leaves the field. It has to sit inside the settings page: the page
 * is a window of its own, with its own focus. With a remote Android would hand cleared focus straight back
 * to the field, so there it moves on to the next item instead.
 */
@Composable
internal fun LeaveSettingsSearchOnBack(enabled: Boolean) {
    val focusManager = LocalFocusManager.current
    val inputModes = LocalInputModeManager.current
    BackHandler(enabled) {
        val moved =
            inputModes.inputMode == InputMode.Keyboard &&
                (focusManager.moveFocus(FocusDirection.Down) || focusManager.moveFocus(FocusDirection.Up))
        if (!moved) focusManager.clearFocus()
    }
}

/** The search field at the very top of the settings page. */
@Composable
internal fun SettingsSearchField(
    query: String,
    onFocusChange: (Boolean) -> Unit = {},
    onQueryChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier =
            Modifier
                .fillMaxWidth()
                .arrowsLeave()
                .onFocusChanged { onFocusChange(it.isFocused) }
                .testTag("settings_search"),
        placeholder = { Text(stringResource(R.string.settings_search_hint)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.testTag("settings_search_clear")) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.settings_search_clear))
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
    )
}

/** The matching settings, or a line saying there are none. */
@Composable
internal fun SettingsSearchResults(
    results: List<SettingsSearchEntry>,
    onPick: (SettingsSearchEntry) -> Unit,
) {
    if (results.isEmpty()) {
        Text(
            stringResource(R.string.settings_search_no_results),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp).testTag("settings_search_no_results"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    SettingsLinkCard {
        results.forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsLinkRow(entry, "settings_search_result_${entry.setting?.name ?: entry.section?.key}") { onPick(entry) }
        }
    }
}

/**
 * Often changed, under Search settings while it is tapped: up to 3 settings, each a link to its
 * place on the page, or a line saying what will show here.
 */
@Composable
internal fun OftenChangedSettings(
    entries: List<SettingsSearchEntry>,
    onPick: (SettingsSearchEntry) -> Unit,
) {
    if (entries.isEmpty()) {
        Text(
            stringResource(R.string.settings_often_changed_empty),
            modifier = Modifier.padding(horizontal = 4.dp).testTag("often_changed_empty"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    SettingsLinkCard(Modifier.testTag("often_changed_settings")) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.settings_often_changed),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        entries.forEach { entry ->
            SettingsLinkRow(entry, "often_changed_${entry.setting?.name}") { onPick(entry) }
        }
    }
}

@Composable
private fun SettingsLinkCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column { content() }
    }
}

@Composable
private fun SettingsLinkRow(
    entry: SettingsSearchEntry,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .testTag(tag)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                entry.sectionTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
