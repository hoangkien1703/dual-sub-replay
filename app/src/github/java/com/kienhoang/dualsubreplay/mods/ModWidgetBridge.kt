package com.kienhoang.dualsubreplay.mods

import org.json.JSONArray
import org.json.JSONObject

/** A subtitle line as a widget sees it. */
internal data class ModCue(
    val text: String,
    val translation: String?,
    val startMs: Long,
    val endMs: Long,
)

/** What a widget may learn about the video it sits next to. Codes are the app's language codes. */
internal data class ModWidgetContext(
    val videoTitle: String = "",
    val positionMs: Long = 0,
    val durationMs: Long? = null,
    val spokenLanguage: String = "",
    val targetLanguage: String = "",
)

/** The player and assistant behind a widget's bridge. With no video open, every answer is empty. */
internal interface ModWidgetPlayer {
    fun context(): ModWidgetContext

    fun currentLine(): ModCue?

    /** Up to [limit] lines around the one playing now, in order. */
    fun transcript(limit: Int): List<ModCue>

    fun seekTo(positionMs: Long)

    fun setPlaying(playing: Boolean)

    /** Asks the learner's own AI service; [reply] gets plain text, or null when it could not answer. */
    fun askAi(
        prompt: String,
        reply: (String?) -> Unit,
    )
}

/** Answers from a widget with no video behind it, as on the Mods page. */
internal object NoModWidgetPlayer : ModWidgetPlayer {
    override fun context() = ModWidgetContext()

    override fun currentLine(): ModCue? = null

    override fun transcript(limit: Int): List<ModCue> = emptyList()

    override fun seekTo(positionMs: Long) = Unit

    override fun setPlaying(playing: Boolean) = Unit

    override fun askAi(
        prompt: String,
        reply: (String?) -> Unit,
    ) = reply(null)
}

internal const val MAX_WIDGET_MESSAGE = 4_000
internal const val MAX_WIDGET_PROMPT = 1_500
internal const val MAX_WIDGET_TRANSCRIPT = 200
internal const val WIDGET_AI_GAP_MS = 10_000L
internal const val WIDGET_MESSAGES_PER_SECOND = 20
private const val SECOND_MS = 1_000L
private val REQUEST_ID = Regex("^[A-Za-z0-9._:-]{1,64}$")

/**
 * The widget's only way into the app (spec section 4.5): one JSON request in, one JSON answer out, with the mod's
 * declared permissions checked on every call. Requests that are malformed, too long, too frequent or from an unknown
 * method get an error and change nothing. API keys and settings never cross this bridge.
 */
internal class ModWidgetBridge(
    private val permissions: Set<ModPermission>,
    private val player: ModWidgetPlayer,
    private val modId: String,
    private val modName: String,
    private val send: (String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val recent = ArrayDeque<Long>()
    private var aiBusy = false
    private var lastAiAt = Long.MIN_VALUE / 2

    fun receive(message: String) {
        val now = clock()
        while (recent.isNotEmpty() && now - recent.first() >= SECOND_MS) recent.removeFirst()
        val request = if (message.length <= MAX_WIDGET_MESSAGE) runCatching { JSONObject(message) }.getOrNull() else null
        val requestId = request?.opt("requestId") as? String
        if (requestId == null || !REQUEST_ID.matches(requestId)) return
        if (recent.size >= WIDGET_MESSAGES_PER_SECOND) return fail(requestId, "RATE_LIMITED")
        recent.addLast(now)
        val params =
            when (val value = request.opt("params")) {
                null -> JSONObject()
                is JSONObject -> value
                else -> return fail(requestId, "BAD_REQUEST")
            }
        when (request.opt("method")) {
            "getContext" -> ok(requestId, contextJson())
            "getCurrentLine" ->
                needs(requestId, ModPermission.READ_SUBTITLES) {
                    ok(
                        requestId,
                        player.currentLine()?.json() ?: JSONObject.NULL,
                    )
                }
            "getTranscript" -> needs(requestId, ModPermission.READ_SUBTITLES) { transcript(requestId, params) }
            "seekTo" -> needs(requestId, ModPermission.CONTROL_PLAYBACK) { seek(requestId, params) }
            "setPlaying" -> needs(requestId, ModPermission.CONTROL_PLAYBACK) { play(requestId, params) }
            "askAi" -> needs(requestId, ModPermission.ASK_AI) { ask(requestId, params, now) }
            else -> fail(requestId, "UNKNOWN_METHOD")
        }
    }

    private fun needs(
        requestId: String,
        permission: ModPermission,
        run: () -> Unit,
    ) = if (permission in permissions) run() else fail(requestId, "PERMISSION_DENIED")

    private fun contextJson(): JSONObject {
        val context = player.context()
        return JSONObject()
            .put("videoTitle", context.videoTitle)
            .put("positionMs", context.positionMs)
            .put("durationMs", context.durationMs ?: JSONObject.NULL)
            .put("spokenLanguage", context.spokenLanguage)
            .put("targetLanguage", context.targetLanguage)
            .put("mod", JSONObject().put("id", modId).put("name", modName))
    }

    private fun transcript(
        requestId: String,
        params: JSONObject,
    ) {
        val limit = (params.opt("limit") as? Number)?.toInt()?.coerceIn(1, MAX_WIDGET_TRANSCRIPT) ?: MAX_WIDGET_TRANSCRIPT
        val cues = JSONArray()
        player.transcript(limit).take(limit).forEach { cues.put(it.json()) }
        ok(requestId, cues)
    }

    private fun seek(
        requestId: String,
        params: JSONObject,
    ) {
        val position = (params.opt("positionMs") as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: return fail(requestId, "BAD_REQUEST")
        val duration = player.context().durationMs
        val clamped = position.toLong().coerceAtLeast(0).let { if (duration != null) it.coerceAtMost(duration) else it }
        player.seekTo(clamped)
        ok(requestId, JSONObject().put("positionMs", clamped))
    }

    private fun play(
        requestId: String,
        params: JSONObject,
    ) {
        val playing = params.opt("playing") as? Boolean ?: return fail(requestId, "BAD_REQUEST")
        player.setPlaying(playing)
        ok(requestId, JSONObject().put("playing", playing))
    }

    private fun ask(
        requestId: String,
        params: JSONObject,
        now: Long,
    ) {
        val prompt = (params.opt("prompt") as? String)?.trim().orEmpty()
        if (prompt.isEmpty() || prompt.length > MAX_WIDGET_PROMPT) return fail(requestId, "BAD_REQUEST")
        if (aiBusy) return fail(requestId, "BUSY")
        if (now - lastAiAt < WIDGET_AI_GAP_MS) return fail(requestId, "RATE_LIMITED")
        aiBusy = true
        lastAiAt = now
        player.askAi(prompt) { answer ->
            aiBusy = false
            if (answer == null) fail(requestId, "AI_FAILED") else ok(requestId, JSONObject().put("text", answer))
        }
    }

    private fun ok(
        requestId: String,
        data: Any,
    ) = send(
        JSONObject()
            .put("requestId", requestId)
            .put("ok", true)
            .put("data", data)
            .toString(),
    )

    private fun fail(
        requestId: String,
        error: String,
    ) = send(
        JSONObject()
            .put("requestId", requestId)
            .put("ok", false)
            .put("error", error)
            .toString(),
    )
}

private fun ModCue.json(): JSONObject =
    JSONObject()
        .put("text", text)
        .put("translation", translation ?: JSONObject.NULL)
        .put("startMs", startMs)
        .put("endMs", endMs)
