package com.kienhoang.dualsubreplay.assistant

import com.kienhoang.dualsubreplay.translation.AiTranslationModel

/** A single plan shares the automatic request budget and never enters the key rotation loop. */
internal class PlanTranslationModel(
    private val model: String,
    thinking: AiTranslationThinking,
    private val transport: AiChatTransport,
    private val pacer: AiKeyPacer,
    private val urgent: Boolean,
    shape: AiReplyShape,
) : AiTranslationModel {
    private val provider = AiProvider.CHATGPT
    override val scope = aiTranslationScope(provider, model, thinking)
    private var effort = aiTranslationEffort(provider, model, thinking)
    private var schema = aiTranslationResponseFormat(provider).takeIf { shape == AiReplyShape.SUBTITLE_JSON }

    override suspend fun ask(
        system: String,
        user: String,
        onText: (String) -> Unit,
    ): String {
        val messages = listOf(AiWireMessage(AiRole.SYSTEM, system), AiWireMessage(AiRole.USER, user))
        var started = false
        while (true) {
            val id = pacer.take(listOf(provider.key), urgent) ?: throw AiChatException(AiErrorKind.RATE_LIMITED)
            val request =
                AiChatRequest(
                    CHATGPT_RESOURCE,
                    model,
                    "",
                    messages,
                    AI_TRANSLATION_TIMEOUT_MS,
                    effort,
                    format = provider.format,
                    responseFormat = schema,
                )
            try {
                val reply =
                    transport.stream(request) {
                        if (it.isNotEmpty()) started = true
                        onText(it)
                    }
                pacer.answered(id)
                return reply.text
            } catch (error: AiChatException) {
                if (error.kind == AiErrorKind.RATE_LIMITED) pacer.limited(id)
                when {
                    started -> throw error
                    effort != null && error.kind == AiErrorKind.UNSUPPORTED_THINKING -> effort = null
                    schema != null && error.kind == AiErrorKind.BAD_REQUEST -> schema = null
                    else -> throw error
                }
            }
        }
    }
}
