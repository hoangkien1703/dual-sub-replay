package com.kienhoang.dualsubreplay.ui

import android.content.SharedPreferences
import com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_MODEL_PREFERENCE
import com.kienhoang.dualsubreplay.assistant.AI_TRANSLATION_THINKING_PREFERENCE
import com.kienhoang.dualsubreplay.assistant.AiTranslationThinking
import com.kienhoang.dualsubreplay.assistant.storedAiTranslationThinking
import com.kienhoang.dualsubreplay.data.AI_SENTENCE_BREAKS_PREFERENCE
import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.PageTranscriptSource
import com.kienhoang.dualsubreplay.data.initialDailyGoalPromptCompleted
import com.kienhoang.dualsubreplay.data.storedDailyGoalMinutes
import com.kienhoang.dualsubreplay.data.storedPageTokenMode
import com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_ONLY_PREFERENCE
import com.kienhoang.dualsubreplay.translation.AI_TRANSLATION_PREFERENCE
import com.kienhoang.dualsubreplay.translation.DEFAULT_TRANSLATION_ENGINE
import com.kienhoang.dualsubreplay.translation.GOOGLE_WAIT_PREFERENCE
import com.kienhoang.dualsubreplay.translation.GoogleWait
import com.kienhoang.dualsubreplay.translation.SubtitleTranslator
import com.kienhoang.dualsubreplay.translation.TRANSLATION_ENGINE_PREFERENCE
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import com.kienhoang.dualsubreplay.translation.storedGoogleWait
import com.kienhoang.dualsubreplay.translation.storedTranslationEngine

/** The language chosen as "learning" at onboarding; see [storedLearningLanguage]. */
internal const val LEARNING_LANGUAGE_PREFERENCE = "learning_language"

/**
 * Reads, writes, and resets `dual_sub_preferences` for [AppViewModel], keeping first-launch
 * guide/goal migrations and factory defaults in one place.
 */
internal class AppSettingsStore(
    private val preferences: SharedPreferences,
    /** The phone's languages, first first; read through a lambda so unit tests can pick them. */
    private val phoneLanguageTags: () -> List<String> = ::systemLanguageTags,
) {
    /** "Your native language" for someone who has not picked one: the phone's language, or English. */
    fun defaultNativeLanguage(): String =
        phoneNativeLanguage(phoneLanguageTags()).takeIf { TranslationLanguages.availableTarget(it) } ?: FALLBACK_NATIVE_LANGUAGE

    fun loadInitialState(
        browserUrl: String,
        browserTabs: BrowserTabs,
    ): DualSubUiState {
        val onboardingCompleted = preferences.getBoolean("onboarding_completed", false)
        val guideCompleted =
            initialGuideCompleted(
                preferenceExists = preferences.contains(GUIDE_COMPLETED_PREFERENCE),
                preferenceValue = preferences.getBoolean(GUIDE_COMPLETED_PREFERENCE, false),
                onboardingCompleted = onboardingCompleted,
            )
        val dailyGoalPromptCompleted =
            initialDailyGoalPromptCompleted(
                preferenceExists = preferences.contains(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE),
                preferenceValue = preferences.getBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, false),
                guideCompleted = guideCompleted,
            )
        val rawOffset = preferences.getFloat(PORTRAIT_PANEL_OFFSET_PREFERENCE, DEFAULT_PORTRAIT_PANEL_OFFSET_FRACTION)
        val targetLanguage =
            initialTargetLanguage(
                stored = preferences.getString("target_language", null),
                onboardingCompleted = onboardingCompleted,
                phoneDefault = ::defaultNativeLanguage,
            )
        val wordLearningTarget =
            preferences.getString(WORD_LEARNING_TARGET_PREFERENCE, DEFAULT_WORD_LEARNING_TARGET)
                ?: DEFAULT_WORD_LEARNING_TARGET
        return DualSubUiState(
            browserUrl = browserUrl,
            browserTabs = browserTabs,
            originalVisibility = storedCaptionVisibility(preferences.getString(ORIGINAL_VISIBILITY, null)),
            translatedVisibility = storedCaptionVisibility(preferences.getString(TRANSLATED_VISIBILITY, null)),
            studyPlayMode = storedStudyPlayMode(preferences.getString(STUDY_PLAY_MODE_PREFERENCE, null)),
            thirdLineEnabled = preferences.getBoolean(THIRD_LINE_ENABLED_PREFERENCE, false),
            thirdLanguage = storedThirdLanguage(preferences.getString(THIRD_LANGUAGE_PREFERENCE, null)),
            fontScale = normalizeFontScale(preferences.getFloat("font_scale", DEFAULT_FONT_SCALE)),
            fullscreenFontScale = storedFullscreenFontScale(preferences),
            portraitPanelOffsetFraction = normalizePortraitPanelOffsetFraction(rawOffset),
            sourcePreference = storedSourcePreference(preferences.getString("preferred_caption_language", "auto")),
            targetLanguage = targetLanguage.takeIf { TranslationLanguages.availableTarget(it) } ?: defaultNativeLanguage(),
            recentTargetLanguages = parseRecentLanguages(preferences.getString(RECENT_TARGET_LANGUAGES_PREFERENCE, null)),
            onboardingCompleted = onboardingCompleted,
            guideCompleted = guideCompleted,
            dailyGoalPromptCompleted = dailyGoalPromptCompleted,
            dailyGoalMinutes = storedDailyGoalMinutes(preferences.getInt(DAILY_GOAL_MINUTES_PREFERENCE, 0)),
            landscapeSplitEnabled = preferences.getBoolean("landscape_split_enabled", true),
            originalColorKey =
                storedSubtitleColorKey(preferences.getString(SUBTITLE_ORIGINAL_COLOR_PREFERENCE, null), DEFAULT_ORIGINAL_COLOR_KEY),
            translatedColorKey =
                storedSubtitleColorKey(preferences.getString(SUBTITLE_TRANSLATED_COLOR_PREFERENCE, null), DEFAULT_TRANSLATED_COLOR_KEY),
            highlightColorKey =
                storedSubtitleColorKey(preferences.getString(SUBTITLE_HIGHLIGHT_COLOR_PREFERENCE, null), DEFAULT_HIGHLIGHT_COLOR_KEY),
            wordHighlightEnabled = storedFeatureEnabled(preferences.getBoolean(WORD_HIGHLIGHT_ENABLED_PREFERENCE, true)),
            customColorsEnabled = storedFeatureEnabled(preferences.getBoolean(CUSTOM_SUBTITLE_COLORS_ENABLED_PREFERENCE, true)),
            captionFormat =
                storedCaptionFormat(
                    preferences.getString(CAPTION_FORMAT_PREFERENCE, null),
                    preferences.getBoolean(SPLIT_LONG_SENTENCES_PREFERENCE, true),
                ),
            translationPosition = storedTranslationPosition(preferences.getString(TRANSLATION_POSITION_PREFERENCE, null)),
            transcriptFollow = storedTranscriptFollow(preferences.getString(TRANSCRIPT_FOLLOW_PREFERENCE, null)),
            lockOverlayToVideo = storedFeatureEnabled(preferences.getBoolean(LOCK_OVERLAY_TO_VIDEO_PREFERENCE, false)),
            // Off by default (owner decision 2026-12-07): a language downloads only when it is needed.
            preloadModelsEnabled = preferences.getBoolean(PRELOAD_MODELS_ENABLED_PREFERENCE, false),
            naturalSubtitlesEnabled = storedFeatureEnabled(preferences.getBoolean(NATURAL_SUBTITLES_PREFERENCE, true)),
            hideSoundCues = preferences.getBoolean(HIDE_SOUND_CUES_PREFERENCE, DEFAULT_HIDE_SOUND_CUES),
            aiSentenceBreaks = !IS_PLAY_BUILD && preferences.getBoolean(AI_SENTENCE_BREAKS_PREFERENCE, false),
            wordLearningEnabled = storedFeatureEnabled(preferences.getBoolean(WORD_LEARNING_ENABLED_PREFERENCE, true)),
            wordLearningTarget = wordLearningTarget,
            wordLearningActiveOnly = storedFeatureEnabled(preferences.getBoolean(WORD_LEARNING_ACTIVE_ONLY_PREFERENCE, true)),
            autoPronounce = preferences.getBoolean("auto_pronounce", true),
            tapToLearnEnabled = storedFeatureEnabled(preferences.getBoolean(TAP_TO_LEARN_PREFERENCE, true)),
            translationEngine = storedTranslationEngine(preferences.getString(TRANSLATION_ENGINE_PREFERENCE, null)),
            googleWait = storedGoogleWait(preferences.getString(GOOGLE_WAIT_PREFERENCE, null)),
            aiTranslation = !IS_PLAY_BUILD && preferences.getBoolean(AI_TRANSLATION_PREFERENCE, false),
            aiTranslationOnly = !IS_PLAY_BUILD && preferences.getBoolean(AI_TRANSLATION_ONLY_PREFERENCE, false),
            aiTranslationModel = preferences.getString(AI_TRANSLATION_MODEL_PREFERENCE, null).orEmpty(),
            aiTranslationThinking = storedAiTranslationThinking(preferences.getString(AI_TRANSLATION_THINKING_PREFERENCE, null)),
        )
    }

    fun learningLanguage(): String? =
        storedLearningLanguage(
            preferences.getString(LEARNING_LANGUAGE_PREFERENCE, null),
            preferences.getString("preferred_caption_language", null),
        )

    fun readVisibilityState(state: DualSubUiState): DualSubUiState =
        state.copy(
            originalVisibility = storedCaptionVisibility(preferences.getString(ORIGINAL_VISIBILITY, null)),
            translatedVisibility = storedCaptionVisibility(preferences.getString(TRANSLATED_VISIBILITY, null)),
            studyPlayMode = storedStudyPlayMode(preferences.getString(STUDY_PLAY_MODE_PREFERENCE, null)),
        )

    fun readPageTokenMode(pageTranscripts: PageTranscriptSource) {
        pageTranscripts.pageTokenMode = storedPageTokenMode(preferences.all[PAGE_TOKEN_CAPTIONS_PREFERENCE])
        pageTranscripts.tokenRemembered = preferences.getBoolean(PAGE_TOKEN_NEEDED_PREFERENCE, false)
    }

    fun putBoolean(
        key: String,
        value: Boolean,
    ) = preferences.edit().putBoolean(key, value).apply()

    fun putString(
        key: String,
        value: String,
    ) = preferences.edit().putString(key, value).apply()

    fun putInt(
        key: String,
        value: Int,
    ) = preferences.edit().putInt(key, value).apply()

    fun putFloat(
        key: String,
        value: Float,
    ) = preferences.edit().putFloat(key, value).apply()

    fun remove(key: String) = preferences.edit().remove(key).apply()

    fun saveLastBrowserUrl(url: String) = putString("last_browser_url", url)

    fun saveTargetLanguage(
        language: String,
        recent: List<String>,
    ) {
        preferences
            .edit()
            .putString("target_language", language)
            .putString(RECENT_TARGET_LANGUAGES_PREFERENCE, encodeRecentLanguages(recent))
            .apply()
    }

    fun saveThirdLine(
        enabled: Boolean,
        language: String?,
    ) {
        preferences
            .edit()
            .putBoolean(THIRD_LINE_ENABLED_PREFERENCE, enabled)
            .putString(THIRD_LANGUAGE_PREFERENCE, language.orEmpty())
            .apply()
    }

    fun saveOnboarding(
        nativeLanguage: String,
        learningLanguage: String,
    ) {
        preferences
            .edit()
            .putString("preferred_caption_language", learningLanguage)
            .putString(LEARNING_LANGUAGE_PREFERENCE, learningLanguage)
            .putString("target_language", nativeLanguage)
            .apply()
    }

    fun saveGuideCompleted() {
        val editor = preferences.edit().putBoolean(GUIDE_COMPLETED_PREFERENCE, true)
        // The goal step follows the guide, even if the app closes before it is answered.
        if (!preferences.contains(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE)) {
            editor.putBoolean(DAILY_GOAL_PROMPT_COMPLETED_PREFERENCE, false)
        }
        editor.apply()
    }

    fun saveSubtitleTranslator(translator: SubtitleTranslator) {
        preferences
            .edit()
            .putString(TRANSLATION_ENGINE_PREFERENCE, translator.engine.storageValue)
            .putBoolean(AI_TRANSLATION_PREFERENCE, translator.usesAi)
            .putBoolean(AI_TRANSLATION_ONLY_PREFERENCE, translator == SubtitleTranslator.AI_ONLY)
            .apply()
    }

    /** Removes every resettable setting; "Translate to" goes back to the phone's language (see [resetStateDefaults]). */
    fun clearAllResettable() {
        val editor = preferences.edit()
        RESETTABLE_SETTING_KEYS.forEach(editor::remove)
        // Written, not removed: an absent value after onboarding reads as the old Vietnamese default.
        editor.putString("target_language", defaultNativeLanguage())
        editor.apply()
    }

    /** Skip on the language screen: keeps the native language it showed, so translation has a language to use. */
    fun saveSkippedOnboarding(nativeLanguage: String?) {
        val native =
            nativeLanguage?.let(TranslationLanguages::targetCode)?.takeIf { TranslationLanguages.availableTarget(it) }
                ?: FALLBACK_NATIVE_LANGUAGE
        preferences.edit().putString("target_language", native).apply()
    }

    /** The saved "Translate to", or English if none is saved. */
    fun savedTargetLanguage(): String =
        preferences.getString("target_language", null)?.takeIf { TranslationLanguages.availableTarget(it) } ?: FALLBACK_NATIVE_LANGUAGE

    fun resetStateDefaults(current: DualSubUiState): DualSubUiState =
        current.copy(
            sourcePreference = "auto",
            targetLanguage = defaultNativeLanguage(),
            recentTargetLanguages = emptyList(),
            thirdLineEnabled = false,
            thirdLanguage = null,
            fontScale = DEFAULT_FONT_SCALE,
            fullscreenFontScale = null,
            portraitPanelOffsetFraction = DEFAULT_PORTRAIT_PANEL_OFFSET_FRACTION,
            landscapeSplitEnabled = true,
            originalColorKey = DEFAULT_ORIGINAL_COLOR_KEY,
            translatedColorKey = DEFAULT_TRANSLATED_COLOR_KEY,
            highlightColorKey = DEFAULT_HIGHLIGHT_COLOR_KEY,
            wordHighlightEnabled = true,
            customColorsEnabled = true,
            originalVisibility = CaptionVisibility.ALWAYS,
            translatedVisibility = CaptionVisibility.ALWAYS,
            studyPlayMode = StudyPlayMode.NORMAL,
            captionFormat = CaptionFormat.SHORT_PHRASES,
            translationPosition = TranslationPosition.BELOW,
            transcriptFollow = TranscriptFollow.PAGE,
            lockOverlayToVideo = false,
            preloadModelsEnabled = false,
            naturalSubtitlesEnabled = true,
            hideSoundCues = DEFAULT_HIDE_SOUND_CUES,
            aiSentenceBreaks = false,
            wordLearningEnabled = true,
            wordLearningTarget = DEFAULT_WORD_LEARNING_TARGET,
            wordLearningActiveOnly = true,
            autoPronounce = true,
            tapToLearnEnabled = true,
            selectedLearningWord = null,
            translationEngine = DEFAULT_TRANSLATION_ENGINE,
            googleWait = GoogleWait.AUTO,
            aiTranslation = false,
            aiTranslationOnly = false,
            aiTranslationModel = "",
            aiTranslationThinking = AiTranslationThinking.OFF,
            onDeviceFallback = false,
            youTubeTranslationFallback = false,
            onlineTranslationFailureDetail = null,
        )
}
