package com.kienhoang.dualsubreplay.mods

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The widget bridge (spec section 4.5): every call checked against the mod's declared permissions. */
class ModBridgePolicyTest {
    private class FakePlayer : ModWidgetPlayer {
        val seeks = mutableListOf<Long>()
        val plays = mutableListOf<Boolean>()
        val prompts = mutableListOf<String>()
        var pendingReply: ((String?) -> Unit)? = null
        val cues = (0 until 300).map { ModCue("line $it", "translation $it", it * 1_000L, it * 1_000L + 900) }

        override fun context() = ModWidgetContext("Synthetic video", 12_000, 60_000, "ja", "en")

        override fun currentLine() = cues[12]

        override fun transcript(limit: Int) = cues.take(limit)

        override fun seekTo(positionMs: Long) {
            seeks += positionMs
        }

        override fun setPlaying(playing: Boolean) {
            plays += playing
        }

        override fun askAi(
            prompt: String,
            reply: (String?) -> Unit,
        ) {
            prompts += prompt
            pendingReply = reply
        }
    }

    private val sent = mutableListOf<JSONObject>()
    private val player = FakePlayer()
    private var now = 1_000_000L

    private fun bridge(vararg permissions: ModPermission) =
        ModWidgetBridge(permissions.toSet(), player, "test.quiz", "Test Quiz", { sent += JSONObject(it) }, { now })

    private fun ModWidgetBridge.call(
        method: String,
        params: String = "{}",
        id: String = "req-1",
    ): JSONObject {
        receive("""{"requestId": "$id", "method": "$method", "params": $params}""")
        return sent.last()
    }

    @Test
    fun contextNeedsNoPermissionAndNamesTheMod() {
        val answer = bridge().call("getContext")
        assertTrue(answer.getBoolean("ok"))
        val data = answer.getJSONObject("data")
        assertEquals("Synthetic video", data.getString("videoTitle"))
        assertEquals(60_000, data.getLong("durationMs"))
        assertEquals("test.quiz", data.getJSONObject("mod").getString("id"))
        assertFalse("key" in data.toString().lowercase())
    }

    @Test
    fun everyOtherMethodNeedsItsPermission() {
        val none = bridge()
        for ((method, params) in listOf(
            "getCurrentLine" to "{}",
            "getTranscript" to "{}",
            "seekTo" to """{"positionMs": 1000}""",
            "setPlaying" to """{"playing": true}""",
            "askAi" to """{"prompt": "hi"}""",
        )) {
            val answer = none.call(method, params)
            assertFalse(method, answer.getBoolean("ok"))
            assertEquals(method, "PERMISSION_DENIED", answer.getString("error"))
        }
        assertTrue(player.seeks.isEmpty() && player.plays.isEmpty() && player.prompts.isEmpty())
    }

    @Test
    fun subtitlesAreReadAndTheTranscriptIsClamped() {
        val reader = bridge(ModPermission.READ_SUBTITLES)
        assertEquals("line 12", reader.call("getCurrentLine").getJSONObject("data").getString("text"))
        assertEquals(5, reader.call("getTranscript", """{"limit": 5}""").getJSONArray("data").length())
        assertEquals(MAX_WIDGET_TRANSCRIPT, reader.call("getTranscript", """{"limit": 5000}""").getJSONArray("data").length())
        assertEquals(1, reader.call("getTranscript", """{"limit": -3}""").getJSONArray("data").length())
    }

    @Test
    fun seeksStayInsideTheVideo() {
        val control = bridge(ModPermission.CONTROL_PLAYBACK)
        assertEquals(60_000, control.call("seekTo", """{"positionMs": 999999}""").getJSONObject("data").getLong("positionMs"))
        control.call("seekTo", """{"positionMs": -50}""")
        assertEquals(listOf(60_000L, 0L), player.seeks)
        assertEquals("BAD_REQUEST", control.call("seekTo", """{"positionMs": "soon"}""").getString("error"))
        assertEquals("BAD_REQUEST", control.call("setPlaying", """{"playing": "yes"}""").getString("error"))
        control.call("setPlaying", """{"playing": false}""")
        assertEquals(listOf(false), player.plays)
    }

    @Test
    fun oneAiRequestAtATimeWithAGapAndABoundedPrompt() {
        val asker = bridge(ModPermission.ASK_AI)
        assertEquals("BAD_REQUEST", asker.call("askAi", """{"prompt": "   "}""").getString("error"))
        assertEquals("BAD_REQUEST", asker.call("askAi", """{"prompt": "${"a".repeat(MAX_WIDGET_PROMPT + 1)}"}""").getString("error"))
        asker.receive("""{"requestId": "ask-1", "method": "askAi", "params": {"prompt": "Quiz me"}}""")
        assertEquals(listOf("Quiz me"), player.prompts)
        assertEquals("BUSY", asker.call("askAi", """{"prompt": "Again"}""").getString("error"))
        player.pendingReply?.invoke("A plain answer")
        val answer = sent.last()
        assertEquals("ask-1", answer.getString("requestId"))
        assertEquals("A plain answer", answer.getJSONObject("data").getString("text"))
        assertEquals("RATE_LIMITED", asker.call("askAi", """{"prompt": "Too soon"}""").getString("error"))
        now += WIDGET_AI_GAP_MS
        asker.receive("""{"requestId": "ask-2", "method": "askAi", "params": {"prompt": "Later"}}""")
        player.pendingReply?.invoke(null)
        assertEquals("AI_FAILED", sent.last().getString("error"))
    }

    @Test
    fun malformedAndFloodedMessagesChangeNothing() {
        val all = bridge(*ModPermission.entries.toTypedArray())
        all.receive("not json")
        all.receive("""{"method": "getContext"}""")
        all.receive("""{"requestId": "<script>", "method": "getContext"}""")
        all.receive("""{"requestId": "big", "method": "getContext", "pad": "${"x".repeat(MAX_WIDGET_MESSAGE)}"}""")
        assertTrue(sent.isEmpty())
        assertEquals("BAD_REQUEST", all.call("getContext", "[1]").getString("error"))
        assertEquals("UNKNOWN_METHOD", all.call("readSettings").getString("error"))
        sent.clear()
        now += 1_000
        repeat(WIDGET_MESSAGES_PER_SECOND + 5) { all.receive("""{"requestId": "r$it", "method": "seekTo", "params": {"positionMs": 5}}""") }
        assertEquals(WIDGET_MESSAGES_PER_SECOND, player.seeks.size)
        assertEquals("RATE_LIMITED", sent.last().getString("error"))
        now += 1_000
        assertTrue(all.call("getContext").getBoolean("ok"))
    }
}
