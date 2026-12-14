package com.kienhoang.dualsubreplay.ui

import com.google.mlkit.genai.common.GenAiException
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One Start live captions button: Gemini or this phone (docs/specs/2026-12-14-live-captions-on-this-phone.md). */
class LiveCaptionsEngineTest {
    @Test
    fun automaticUsesGeminiWithAKeyAndThisPhoneWithout() {
        val auto = LiveCaptionsEngineChoice.AUTOMATIC
        assertEquals(LiveCaptionsEngine.GEMINI, resolveLiveCaptionsEngine(auto, geminiKey = true, deviceBuilt = true))
        assertEquals(LiveCaptionsEngine.DEVICE, resolveLiveCaptionsEngine(auto, geminiKey = false, deviceBuilt = true))
        // Android 11 or older and no key: nobody can, so the panel offers to add a key.
        assertNull(resolveLiveCaptionsEngine(auto, geminiKey = false, deviceBuilt = false))
    }

    @Test
    fun aPickInSettingsWinsWhileItCanRun() {
        assertEquals(
            LiveCaptionsEngine.DEVICE,
            resolveLiveCaptionsEngine(LiveCaptionsEngineChoice.DEVICE, geminiKey = true, deviceBuilt = true),
        )
        assertEquals(
            LiveCaptionsEngine.GEMINI,
            resolveLiveCaptionsEngine(LiveCaptionsEngineChoice.DEVICE, geminiKey = true, deviceBuilt = false),
        )
        assertNull(resolveLiveCaptionsEngine(LiveCaptionsEngineChoice.GEMINI, geminiKey = false, deviceBuilt = true))
        assertEquals(
            LiveCaptionsEngine.GEMINI,
            resolveLiveCaptionsEngine(LiveCaptionsEngineChoice.GEMINI, geminiKey = true, deviceBuilt = true),
        )
    }

    @Test
    fun automaticIsTheDefaultAndUnknownValuesFallBackToIt() {
        assertEquals(LiveCaptionsEngineChoice.AUTOMATIC, storedLiveCaptionsEngine(null))
        assertEquals(LiveCaptionsEngineChoice.AUTOMATIC, storedLiveCaptionsEngine("nonsense"))
        LiveCaptionsEngineChoice.entries.forEach { assertEquals(it, storedLiveCaptionsEngine(it.key)) }
    }

    @Test
    fun captionLanguagesMapToThePhonesSpeechLocales() {
        assertEquals("ja-JP", deviceSpeechLanguage("ja")?.tag)
        assertEquals("en-US", deviceSpeechLanguage("en-GB")?.tag)
        assertEquals("cmn-Hans-CN", deviceSpeechLanguage("zh")?.tag)
        assertEquals("cmn-Hans-CN", deviceSpeechLanguage("zh-CN")?.tag)
        assertEquals("cmn-Hant-TW", deviceSpeechLanguage("zh-TW")?.tag)
        assertEquals("cmn-Hant-TW", deviceSpeechLanguage("zh-Hant")?.tag)
        assertEquals("pt-BR", deviceSpeechLanguage("pt")?.tag)
        // Thai is not in the basic mode's list.
        assertNull(deviceSpeechLanguage("th"))
        assertNull(deviceSpeechLanguage(null))
        assertEquals(DEVICE_SPEECH_LANGUAGES.size, DEVICE_SPEECH_LANGUAGES.map { it.code }.toSet().size)
    }

    @Test
    fun theBoxStartsOnThePickedThenLastThenTitleLanguage() {
        assertEquals("ko", suggestedDeviceSpeechLanguage(picked = "ko", lastPicked = "ja", titleScript = "zh").code)
        assertEquals("ja", suggestedDeviceSpeechLanguage(picked = null, lastPicked = "ja", titleScript = "zh").code)
        assertEquals("zh", suggestedDeviceSpeechLanguage(picked = null, lastPicked = null, titleScript = "zh").code)
        assertEquals("en", suggestedDeviceSpeechLanguage(picked = "th", lastPicked = null, titleScript = null).code)
    }

    @Test
    fun thePhonesProblemsSayItIsThePhone() {
        val device = LiveCaptionsEngine.DEVICE
        assertEquals(R.string.live_device_problem_unavailable, liveAudioProblemText(AiSubtitleProblem.VIDEO_UNAVAILABLE, device))
        assertEquals(R.string.live_device_problem_failed, liveAudioProblemText(AiSubtitleProblem.FAILED, device))
        assertEquals(R.string.live_audio_no_sound, liveAudioProblemText(AiSubtitleProblem.NO_SPEECH, device))
        assertEquals(R.string.live_audio_realtime_unavailable, liveAudioProblemText(AiSubtitleProblem.VIDEO_UNAVAILABLE))
    }

    @Test
    fun recognizerErrorsMapToLiveProblems() {
        assertEquals(AiSubtitleProblem.VIDEO_UNAVAILABLE, deviceSpeechProblem(GenAiException.ErrorCode.NOT_AVAILABLE))
        assertEquals(AiSubtitleProblem.VIDEO_UNAVAILABLE, deviceSpeechProblem(GenAiException.ErrorCode.FEATURE_NOT_FOUND))
        assertEquals(AiSubtitleProblem.NETWORK, deviceSpeechProblem(GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE))
        assertEquals(AiSubtitleProblem.FAILED, deviceSpeechProblem(GenAiException.ErrorCode.UNKNOWN))
    }

    @Test
    fun anUnpunctuatedPieceIsItsOwnRow() {
        assertTrue(devicePieceIsRow("we are going live now from the capitol"))
        assertFalse(devicePieceIsRow("We are going live. Now from the"))
        assertFalse(devicePieceIsRow("今日は。"))
        assertFalse(devicePieceIsRow("  "))
    }

    @Test
    fun settingsKeepLiveCaptionsOutOfSharedLinks() {
        LIVE_CAPTIONS_SETTING_KEYS.forEach { key ->
            val spec = com.kienhoang.dualsubreplay.data.SETTING_SPECS[key]
            assertTrue("$key is in SETTING_SPECS", spec != null)
            assertEquals(com.kienhoang.dualsubreplay.data.SettingScope.BACKUP, spec?.scope)
        }
    }

    @Test
    fun aSpeechFailureGoesToTheProblemLog() {
        // A checked exception from inside Google's library (a gRPC status) crashed the app on a phone.
        ProblemLog.clear()
        deviceSpeechFailed("status", java.io.FileNotFoundException("UNAVAILABLE: speech service"))
        val entry = ProblemLog.entries.value.last()
        assertEquals(ProblemArea.CAPTIONS, entry.area)
        assertEquals("on-device status: UNAVAILABLE: speech service", entry.code)
        ProblemLog.clear()
    }
}
