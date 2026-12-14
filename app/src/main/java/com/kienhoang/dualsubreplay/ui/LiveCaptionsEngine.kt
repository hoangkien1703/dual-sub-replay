package com.kienhoang.dualsubreplay.ui

import androidx.annotation.StringRes
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.translation.TRADITIONAL_CHINESE
import com.kienhoang.dualsubreplay.translation.TranslationLanguages

// Live captions on this phone or with Gemini (owner picks 2026-12-14,
// docs/specs/2026-12-14-live-captions-on-this-phone.md): one Start live captions button. With no Gemini
// key the phone's own speech recognition writes them; with one, Gemini does, unless Settings → Live
// captions says otherwise. GitHub build only, like the Gemini ones.

/** Settings → Live captions → Write captions with: Automatic, On this phone or Gemini. */
internal const val LIVE_CAPTIONS_ENGINE_PREFERENCE = "live_captions_engine"

/** The spoken language last picked for live captions on this phone (a [DeviceSpeechLanguage.code]). */
internal const val LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE = "live_captions_device_language"

/** Both, reset by Reset all settings. */
internal val LIVE_CAPTIONS_SETTING_KEYS = listOf(LIVE_CAPTIONS_ENGINE_PREFERENCE, LIVE_CAPTIONS_DEVICE_LANGUAGE_PREFERENCE)

/** Who writes the live captions, as the person set it. */
internal enum class LiveCaptionsEngineChoice(
    val key: String,
    @StringRes val labelRes: Int,
) {
    /** Gemini when the assistant has a Gemini key, else this phone. The default. */
    AUTOMATIC("auto", R.string.live_captions_engine_auto),
    DEVICE("device", R.string.live_captions_engine_device),
    GEMINI("gemini", R.string.live_captions_engine_gemini),
}

internal fun storedLiveCaptionsEngine(key: String?): LiveCaptionsEngineChoice =
    LiveCaptionsEngineChoice.entries.firstOrNull { it.key == key } ?: LiveCaptionsEngineChoice.AUTOMATIC

/** Who writes one run of live captions. */
enum class LiveCaptionsEngine { DEVICE, GEMINI }

/**
 * Who writes live captions now: what Settings says, and for Automatic Gemini only with a Gemini key.
 * Null when nobody can: Gemini without a key and no recognition on this phone ([deviceBuilt]), so the
 * panel offers to add a key.
 */
internal fun resolveLiveCaptionsEngine(
    choice: LiveCaptionsEngineChoice,
    geminiKey: Boolean,
    deviceBuilt: Boolean,
): LiveCaptionsEngine? =
    when (choice) {
        LiveCaptionsEngineChoice.GEMINI -> LiveCaptionsEngine.GEMINI.takeIf { geminiKey }
        LiveCaptionsEngineChoice.DEVICE ->
            LiveCaptionsEngine.DEVICE.takeIf { deviceBuilt }
                ?: LiveCaptionsEngine.GEMINI.takeIf { geminiKey }
        LiveCaptionsEngineChoice.AUTOMATIC ->
            when {
                geminiKey -> LiveCaptionsEngine.GEMINI
                deviceBuilt -> LiveCaptionsEngine.DEVICE
                else -> null
            }
    }

/**
 * A language the phone's speech recognition (ML Kit GenAI Speech Recognition, basic mode) hears:
 * [code] as the app's captions and translation use it, [tag] as the recognizer's locale.
 */
internal data class DeviceSpeechLanguage(
    val code: String,
    val tag: String,
)

/**
 * The basic mode's languages (ML Kit docs, checked 2026-12-14): English, and in beta French, Italian,
 * German, Spanish, Hindi, Japanese, Portuguese, Turkish, Polish, Chinese (both scripts), Korean,
 * Russian and Vietnamese. https://developers.google.com/ml-kit/genai/speech-recognition/android
 */
internal val DEVICE_SPEECH_LANGUAGES =
    listOf(
        DeviceSpeechLanguage("en", "en-US"),
        DeviceSpeechLanguage("ja", "ja-JP"),
        DeviceSpeechLanguage("ko", "ko-KR"),
        DeviceSpeechLanguage("zh", "cmn-Hans-CN"),
        DeviceSpeechLanguage(TRADITIONAL_CHINESE, "cmn-Hant-TW"),
        DeviceSpeechLanguage("es", "es-ES"),
        DeviceSpeechLanguage("fr", "fr-FR"),
        DeviceSpeechLanguage("de", "de-DE"),
        DeviceSpeechLanguage("it", "it-IT"),
        DeviceSpeechLanguage("pt", "pt-BR"),
        DeviceSpeechLanguage("ru", "ru-RU"),
        DeviceSpeechLanguage("tr", "tr-TR"),
        DeviceSpeechLanguage("pl", "pl-PL"),
        DeviceSpeechLanguage("hi", "hi-IN"),
        DeviceSpeechLanguage("vi", "vi-VN"),
    )

/** The phone's speech language for a caption or Original language [code] ("ja", "zh-TW"), or null when it has none. */
internal fun deviceSpeechLanguage(code: String?): DeviceSpeechLanguage? {
    if (code.isNullOrBlank()) return null
    val wanted = TranslationLanguages.targetCode(code)
    return DEVICE_SPEECH_LANGUAGES.firstOrNull { it.code == wanted }
}

/**
 * The language the setup box starts on: the Original language picked, else the one picked last time,
 * else the language the video's title is written in when its letters say so, else English.
 */
internal fun suggestedDeviceSpeechLanguage(
    picked: String?,
    lastPicked: String?,
    titleScript: String?,
): DeviceSpeechLanguage =
    deviceSpeechLanguage(picked)
        ?: deviceSpeechLanguage(lastPicked)
        ?: deviceSpeechLanguage(titleScript)
        ?: DEVICE_SPEECH_LANGUAGES.first()
