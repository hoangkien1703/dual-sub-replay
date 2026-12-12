package com.kienhoang.dualsubreplay.assistant

import org.json.JSONObject
import org.junit.Assert.assertEquals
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
    fun aHeardAndTranslatedMessageGivesOnlyTheHeardText() {
        // Gemini 4 Live Translate was removed (owner 2026-12-12): an output transcription is ignored.
        val message =
            """{"serverContent":{"inputTranscription":{"text":" is significant."},"outputTranscription":{"text":" là đáng kể."}}}"""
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
