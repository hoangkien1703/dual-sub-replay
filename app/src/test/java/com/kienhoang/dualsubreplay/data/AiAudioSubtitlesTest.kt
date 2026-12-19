package com.kienhoang.dualsubreplay.data

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** Explore's AI subtitles send the clip's sound itself, not a YouTube address. */
class AiAudioSubtitlesTest {
    @Test
    fun theClipGoesInlineAsWavWithItsOwnPrompt() {
        val wav = wavFile(ShortArray(1_600) { (it % 200).toShort() })
        val body = JSONObject(aiAudioSubtitleRequestBody(wav))
        val parts = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        val audio = parts.getJSONObject(0).getJSONObject("inline_data")
        assertEquals("audio/wav", audio.getString("mime_type"))
        assertArrayEquals(wav, Base64.getDecoder().decode(audio.getString("data")))
        val prompt = parts.getJSONObject(1).getString("text")
        assertTrue(prompt.contains("audio clip"))
        assertTrue(prompt.contains("Do not translate"))
        // The same reply shape as YouTube AI subtitles, so the same reader parses it.
        val schema = body.getJSONObject("generationConfig").getJSONObject("responseSchema")
        assertTrue(schema.getJSONObject("properties").has("lines"))
    }
}
