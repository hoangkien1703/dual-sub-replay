package com.kienhoang.dualsubreplay.assistant

import okio.BufferedSource
import org.json.JSONArray
import org.json.JSONObject

private const val TOOL_GROUP = "dualsub"

private fun responseTools(request: AiChatRequest): JSONArray =
    JSONArray().apply {
        if (request.tools.isNotEmpty()) {
            val tools =
                request.tools.map { tool ->
                    tool
                        .toJson()
                        .getJSONObject("function")
                        .put("type", "function")
                        .put("strict", false)
                }
            put(
                JSONObject()
                    .put("type", "namespace")
                    .put("name", TOOL_GROUP)
                    .put("description", "DualSub Replay learning and playback actions")
                    .put("tools", JSONArray(tools)),
            )
        }
        if (request.webSearch) put(JSONObject().put("type", "web_search"))
    }

private fun responseInput(message: AiWireMessage): JSONObject {
    if (message.role == AiRole.TOOL) {
        return JSONObject()
            .put("type", "function_call_output")
            .put("call_id", requireNotNull(message.toolCallId))
            .put("output", message.content)
    }
    val role = if (message.role == AiRole.SYSTEM) "developer" else message.role.wire
    val input = JSONObject().put("role", role)
    if (message.attachments.isEmpty()) return input.put("content", message.content)
    val parts = JSONArray().put(JSONObject().put("type", "input_text").put("text", message.content))
    message.attachments.filter { it.available }.forEach { file ->
        when (file.kind) {
            AiAttachmentKind.PICTURE -> parts.put(JSONObject().put("type", "input_image").put("image_url", file.data))
            AiAttachmentKind.PDF -> parts.put(JSONObject().put("type", "input_file").put("filename", file.name).put("file_data", file.data))
            AiAttachmentKind.TEXT -> Unit // Already in the message, with the app's untrusted-data wrapper.
        }
    }
    return input.put("content", parts)
}

/** Stateless HTTP requests carry the action calls and results from the current turn. */
internal fun chatGptBody(request: AiChatRequest): JSONObject {
    val input = JSONArray()
    for (message in request.messages) {
        if (message.toolCalls.isEmpty() || message.content.isNotBlank()) input.put(responseInput(message))
        message.toolCalls.forEach { call ->
            input.put(
                JSONObject()
                    .put("type", "function_call")
                    .put("namespace", TOOL_GROUP)
                    .put("name", call.name)
                    .put("call_id", call.id)
                    .put("arguments", call.arguments),
            )
        }
    }
    val body =
        JSONObject()
            .put("model", request.model)
            .put("input", input)
            .put("store", false)
            .put("stream", true)
    val tools = responseTools(request)
    if (tools.length() > 0) body.put("tools", tools)
    request.reasoningEffort?.let { body.put("reasoning", JSONObject().put("effort", it)) }
    request.responseFormat?.let { format ->
        val schema = JSONObject(format).getJSONObject("json_schema").put("type", "json_schema")
        body.put("text", JSONObject().put("format", schema))
    }
    return body
}

internal const val CHATGPT_LIMIT = "subscription_sharing_usage_limit_exceeded"

internal fun planFailure(
    status: Int,
    error: JSONObject,
    request: AiChatRequest? = null,
): AiChatException {
    val code = error.optString("code")
    if (code == CHATGPT_LIMIT) return AiChatException(AiErrorKind.PLAN_LIMIT)
    if (status == 401 || code == "chatpass_v2_scope_not_authorized" || code == "chatpass_v2_invalid_authorization_context") {
        return AiChatException(AiErrorKind.PLAN_AUTH)
    }
    if (status == 403 || code == "subscription_sharing_user_not_eligible") return AiChatException(AiErrorKind.PLAN_UNAVAILABLE)
    val kind =
        aiErrorKindForStatus(
            status,
            error.optString("message"),
            sentThinking = request?.reasoningEffort != null,
            sentAttachments = request?.messages?.any { it.attachments.isNotEmpty() } == true,
            sentTools = request?.tools?.isNotEmpty() == true,
            sentWebSearch = request?.webSearch == true,
        )
    return AiChatException(kind)
}

private fun JSONObject.objects(name: String): List<JSONObject> {
    val items = optJSONArray(name) ?: return emptyList()
    return (0 until items.length()).mapNotNull(items::optJSONObject)
}

private fun completedReply(
    response: JSONObject,
    streamed: String,
    offered: List<AiTool>,
): AiReply {
    if (response.optString("status") != "completed") throw AiChatException(AiErrorKind.BAD_REPLY)
    val output = response.objects("output")
    val content = output.filter { it.optString("type") == "message" }.flatMap { it.objects("content") }
    if (content.any { it.optString("type") == "refusal" }) throw AiChatException(AiErrorKind.BAD_REPLY)
    val text = content.filter { it.optString("type") == "output_text" }.joinToString("") { it.optString("text") }
    val calls =
        output.filter { it.optString("type") == "function_call" }.map { item ->
            val name = item.getString("name")
            val id = item.getString("call_id")
            if (id.isBlank() || offered.none { it.name == name } || item.optString("namespace", TOOL_GROUP) != TOOL_GROUP) {
                throw AiChatException(AiErrorKind.BAD_REPLY)
            }
            AiToolCall(id, name, item.getString("arguments"), item.toString())
        }
    val result = text.ifEmpty { streamed }
    if (result.isBlank() && calls.isEmpty()) throw AiChatException(AiErrorKind.BAD_REPLY)
    return AiReply(
        result,
        calls,
        response.optString("model"),
        sources = content.flatMap(::urlCitations).distinctBy { it.url }.take(MAX_AI_SOURCES),
    )
}

/** Only execute actions from a completed response. Bound the entire event stream, including non-text events. */
internal fun readChatGptStream(
    source: BufferedSource,
    request: AiChatRequest,
    onText: (String) -> Unit,
): AiReply {
    val text = StringBuilder()
    var remaining = MAX_AI_RESPONSE_BYTES.toLong()
    while (remaining > 0 && !source.exhausted()) {
        val line = source.readUtf8LineStrict(remaining)
        remaining -= line.toByteArray().size + 1
        if (!line.startsWith("data:")) continue
        val data = line.substringAfter(':').trim()
        if (data == "[DONE]") break
        val event = JSONObject(data)
        when (event.optString("type")) {
            "response.output_text.delta" -> {
                val delta = event.getString("delta")
                text.append(delta)
                onText(delta)
            }
            "response.completed" -> {
                val reply = completedReply(event.getJSONObject("response"), text.toString(), request.tools)
                if (text.isEmpty() && reply.text.isNotEmpty()) onText(reply.text)
                return reply
            }
            "response.failed", "error" -> {
                val error = event.optJSONObject("response")?.optJSONObject("error") ?: event.optJSONObject("error") ?: event
                throw planFailure(400, error, request)
            }
            "response.incomplete", "response.refusal.delta" -> throw AiChatException(AiErrorKind.BAD_REPLY)
        }
    }
    throw AiChatException(AiErrorKind.BAD_REPLY)
}
