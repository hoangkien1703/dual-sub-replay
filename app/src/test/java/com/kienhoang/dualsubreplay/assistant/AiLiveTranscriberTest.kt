package com.kienhoang.dualsubreplay.assistant

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiLiveTranscriberTest {
    @Test
    fun theSetupAsksForTextAndTranscription() {
        val setup = JSONObject(liveTranscribeSetup("gemini-transcribe-live-1", listOf("es"))).getJSONObject("setup")
        assertEquals("models/gemini-transcribe-live-1", setup.getString("model"))
        assertEquals("TEXT", setup.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0))
        assertEquals("es", setup.getJSONObject("inputAudioTranscription").getJSONArray("languageCodes").getString(0))
    }

    @Test
    fun soundGoesAsSixteenKilohertzPcm() {
        val audio = JSONObject(liveTranscribeAudio(byteArrayOf(1, 2, 3))).getJSONObject("realtimeInput").getJSONObject("audio")
        assertEquals("audio/pcm;rate=16000", audio.getString("mimeType"))
        assertEquals("AQID", audio.getString("data"))
    }

    @Test
    fun audioStreamEndSignalsHybridVadFinalization() {
        val signal = JSONObject(liveTranscribeAudioStreamEnd()).getJSONObject("realtimeInput")
        assertTrue(signal.getBoolean("audioStreamEnd"))
    }

    @Test
    fun serverMessagesBecomeEvents() {
        assertEquals(listOf(LiveTranscriptEvent.Ready), parseLiveTranscribeMessage("""{"setupComplete":{}}"""))
        assertEquals(
            listOf(LiveTranscriptEvent.Interim("hola"), LiveTranscriptEvent.TurnDone),
            parseLiveTranscribeMessage("""{"serverContent":{"interimInputTranscription":{"text":"hola"},"turnComplete":true}}"""),
        )
        assertEquals(
            listOf(LiveTranscriptEvent.Final("hola a todos", "es")),
            parseLiveTranscribeMessage("""{"serverContent":{"inputTranscription":{"text":"hola a todos","languageCode":"es"}}}"""),
        )
        assertEquals(listOf(LiveTranscriptEvent.GoingAway), parseLiveTranscribeMessage("""{"goAway":{"timeLeft":"10s"}}"""))
        assertTrue(parseLiveTranscribeMessage("not json").isEmpty())
    }

    @Test
    fun liveTranslateAsksForBothTextsInTheTargetLanguage() {
        val setup = JSONObject(liveTranslateSetup("gemini-4-live-translate", "vi")).getJSONObject("setup")
        assertEquals("models/gemini-4-live-translate", setup.getString("model"))
        val generation = setup.getJSONObject("generationConfig")
        assertEquals("AUDIO", generation.getJSONArray("responseModalities").getString(0))
        val translation = generation.getJSONObject("translationConfig")
        assertEquals("vi", translation.getString("targetLanguageCode"))
        assertTrue(translation.getBoolean("echoTargetLanguage"))
        // Top-level matches BidiGenerateContentSetup and is tried first.
        assertTrue(setup.has("inputAudioTranscription") && setup.has("outputAudioTranscription"))
        assertFalse(generation.has("inputAudioTranscription"))
        val nested = JSONObject(liveTranslateSetup("gemini-4-live-translate", "vi", nested = true)).getJSONObject("setup")
        assertTrue(nested.getJSONObject("generationConfig").has("inputAudioTranscription"))
        assertTrue(nested.getJSONObject("generationConfig").has("outputAudioTranscription"))
    }

    @Test
    fun liveTranslateMessagesBecomeHeardAndTranslatedPieces() {
        val message =
            """{"serverContent":{"inputTranscription":{"text":" is significant."},"outputTranscription":{"text":" là đáng kể."},""" +
                """"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AAAA"}}]}}}"""
        assertEquals(
            listOf(LiveTranscriptEvent.Heard(" is significant."), LiveTranscriptEvent.Translated(" là đáng kể.")),
            parseLiveTranscribeMessage(message, translating = true),
        )
        // Without translating, the transcription model's finished text keeps its meaning.
        assertEquals(listOf(LiveTranscriptEvent.Final(" is significant.")), parseLiveTranscribeMessage(message))
    }

    @Test
    fun closeReasonsSayWhatWentWrong() {
        assertEquals(AiSubtitleProblem.NO_KEY, liveTranscribeProblem(1007, "API key not valid. Please pass a valid API key."))
        assertEquals(AiSubtitleProblem.LIMIT, liveTranscribeProblem(1011, "You exceeded your current quota"))
        assertEquals(
            AiSubtitleProblem.VIDEO_UNAVAILABLE,
            liveTranscribeProblem(1008, "models/gemini-transcribe-live-1 is not found for API version v1beta"),
        )
        assertEquals(AiSubtitleProblem.BUSY, liveTranscribeProblem(1011, "Internal error"))
        assertEquals(AiSubtitleProblem.FAILED, liveTranscribeProblem(1007, "Request contains an invalid argument."))
    }
}
