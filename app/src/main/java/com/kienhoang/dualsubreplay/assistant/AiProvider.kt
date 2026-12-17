package com.kienhoang.dualsubreplay.assistant

import androidx.annotation.StringRes
import com.kienhoang.dualsubreplay.R

/** How a service's requests and replies are written. */
internal enum class AiWireFormat {
    /** OpenAI's `chat/completions`, with a `Bearer` key; Gemini through Google's OpenAI-compatible endpoint. */
    OPENAI_CHAT,

    /** Anthropic's own Messages API (`messages`), with an `x-api-key` key. */
    ANTHROPIC_MESSAGES,

    /** Authenticated independently of API keys. */
    CHATGPT_RESPONSES,
}

/**
 * The AI services the assistant can use with the user's own key. All but [CLAUDE] speak the
 * OpenAI "chat completions" format. Model names expire, so the defaults live here and the model
 * field in settings overrides them.
 */
internal enum class AiProvider(
    val key: String,
    @StringRes val labelRes: Int,
    /** One line under the name in the service picker: what it costs. */
    @StringRes val noteRes: Int,
    /** Empty for [CUSTOM], whose address the user enters. */
    val baseUrl: String,
    val defaultModel: String,
    /** Where to create a key, or null for [CUSTOM]. */
    val keyPageUrl: String?,
    /** The key page offers keys that cost nothing to start with. */
    val freeKeys: Boolean,
    /** The setup steps before "Paste key": open the key page, then create and copy a key. */
    @StringRes val getKeyStepRes: Int,
    @StringRes val createKeyStepRes: Int,
    /** A few models to offer first in the model menu; the full list comes from the service. */
    val suggestedModels: List<String>,
    val format: AiWireFormat = AiWireFormat.OPENAI_CHAT,
    /** Model names the service no longer offers, each with the one that took its place. */
    val replacedModels: Map<String, String> = emptyMap(),
    /** Marked "Recommended" in the service menu (owner pick 2026-12-10: Gemini, first in the list). */
    val recommended: Boolean = false,
    /** Shows the free daily limit tip under the setup steps. */
    val freeLimitsTip: Boolean = false,
) {
    GEMINI(
        key = "gemini",
        labelRes = R.string.ai_provider_gemini,
        noteRes = R.string.ai_provider_gemini_note,
        baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
        // Owner decision 2026-10-11: new keys start on Flash-Lite; Flash is next in the model menu.
        defaultModel = "gemini-flash-lite-latest",
        keyPageUrl = "https://aistudio.google.com/apikey",
        freeKeys = true,
        getKeyStepRes = R.string.ai_setup_step_get_google,
        createKeyStepRes = R.string.ai_setup_step_create,
        // Google's "latest" names follow each new release, so they do not expire. Fixed versions
        // such as gemini-2.5-flash are on the full model page only.
        // gemini-pro-latest is left out: free keys have no quota for it.
        // gemini-4-hydrogen (owner pick 2026-11-28) is the one named model here: the strongest model
        // a free key can use, for harder questions. It is slower and has smaller free limits than
        // Flash-Lite, so it is never a default; paid keys pay $1.50 / $7.50 per million tokens in / out.
        suggestedModels = listOf("gemini-flash-lite-latest", "gemini-flash-latest", "gemini-4-hydrogen"),
        recommended = true,
        freeLimitsTip = true,
    ),
    OPENROUTER(
        key = "openrouter",
        labelRes = R.string.ai_provider_openrouter,
        noteRes = R.string.ai_provider_openrouter_note,
        baseUrl = "https://openrouter.ai/api/v1",
        // Picks one of the free models, so a new free key works without adding credit.
        defaultModel = "openrouter/free",
        keyPageUrl = "https://openrouter.ai/keys",
        freeKeys = true,
        getKeyStepRes = R.string.ai_setup_step_get_openrouter,
        createKeyStepRes = R.string.ai_setup_step_create,
        suggestedModels = listOf("openrouter/free", "openrouter/auto"),
    ),
    OPENAI(
        key = "openai",
        labelRes = R.string.ai_provider_openai,
        noteRes = R.string.ai_provider_openai_note,
        baseUrl = "https://api.openai.com/v1",
        // The cheapest current GPT (owner pick 2026-10-29): $0.10 / $0.50 per million tokens in / out.
        defaultModel = "gpt-6-luna",
        keyPageUrl = "https://platform.openai.com/api-keys",
        freeKeys = false,
        getKeyStepRes = R.string.ai_setup_step_get_openai,
        createKeyStepRes = R.string.ai_setup_step_create_openai,
        // Checked 2026-11-28: then GPT-6.1 Terra ($1 / $5) and GPT-6.2 Sol ($2 / $10). The Astra models
        // ($8 / $40 and up) are on the full model page only.
        suggestedModels = listOf("gpt-6-luna", "gpt-6.1-terra", "gpt-6.2-sol"),
    ),

    CHATGPT(
        key = "chatgpt",
        labelRes = R.string.ai_provider_chatgpt,
        noteRes = R.string.ai_plan_note,
        baseUrl = CHATGPT_RESOURCE,
        defaultModel = "gpt-6-luna",
        keyPageUrl = null,
        freeKeys = false,
        getKeyStepRes = R.string.ai_plan_login,
        createKeyStepRes = R.string.ai_plan_login,
        suggestedModels = listOf("gpt-6-luna"),
        format = AiWireFormat.CHATGPT_RESPONSES,
    ),

    /** Anthropic's Claude, through its own Messages API. Keys start with `sk-ant-`. */
    CLAUDE(
        key = "claude",
        labelRes = R.string.ai_provider_claude,
        noteRes = R.string.ai_provider_claude_note,
        baseUrl = "https://api.anthropic.com/v1",
        // The cheapest current Claude model; Sonnet and Opus are a tap away in the model menu.
        // Fable 5.2 ($8 / $40 per million tokens) is on the full model page only: it costs 80 times
        // Haiku and always thinks, so chat answers are slow (checked 2026-11-28).
        defaultModel = "claude-haiku-5-5",
        keyPageUrl = "https://platform.claude.com/settings/keys",
        freeKeys = false,
        getKeyStepRes = R.string.ai_setup_step_get_claude,
        createKeyStepRes = R.string.ai_setup_step_create_claude,
        suggestedModels = listOf("claude-haiku-5-5", "claude-sonnet-5-5", "claude-opus-5-5"),
        format = AiWireFormat.ANTHROPIC_MESSAGES,
    ),

    /** OpenCode's pay-per-use gateway, with a few free models; only its chat/completions models work here. */
    OPENCODE_ZEN(
        key = "opencode_zen",
        labelRes = R.string.ai_provider_opencode_zen,
        noteRes = R.string.ai_provider_opencode_zen_note,
        baseUrl = "https://opencode.ai/zen/v1",
        defaultModel = "big-pickle",
        keyPageUrl = "https://opencode.ai/auth",
        freeKeys = false,
        getKeyStepRes = R.string.ai_setup_step_get_opencode_zen,
        createKeyStepRes = R.string.ai_setup_step_create_opencode,
        // Checked 2026-11-28 against opencode.ai/zen/v1/models: only chat/completions models.
        suggestedModels = listOf("big-pickle", "deepseek-v4.1-flash", "glm-5.3", "kimi-k3.1-pro"),
        // OpenCode's own successor, so a model someone picked or checked a key with keeps working.
        replacedModels = mapOf("deepseek-v4-flash" to "deepseek-v4.1-flash"),
    ),

    /** OpenCode's monthly plan for open models, with the same kind of key as Zen. */
    OPENCODE_GO(
        key = "opencode_go",
        labelRes = R.string.ai_provider_opencode_go,
        noteRes = R.string.ai_provider_opencode_go_note,
        baseUrl = "https://opencode.ai/zen/go/v1",
        // deepseek-v4-flash left the Go plan by 2026-11-28; V4.1 Flash took its place.
        defaultModel = "deepseek-v4.1-flash",
        keyPageUrl = "https://opencode.ai/auth",
        freeKeys = false,
        getKeyStepRes = R.string.ai_setup_step_get_opencode_go,
        createKeyStepRes = R.string.ai_setup_step_create_opencode,
        suggestedModels = listOf("deepseek-v4.1-flash", "kimi-k3.1-pro", "glm-5.3"),
        replacedModels = mapOf("deepseek-v4-flash" to "deepseek-v4.1-flash"),
    ),
    CUSTOM(
        key = "custom",
        labelRes = R.string.ai_provider_custom,
        noteRes = R.string.ai_provider_custom_note,
        baseUrl = "",
        defaultModel = "",
        keyPageUrl = null,
        freeKeys = false,
        getKeyStepRes = R.string.ai_setup_step_create_generic,
        createKeyStepRes = R.string.ai_setup_step_create_generic,
        suggestedModels = emptyList(),
    ),
}

internal val DEFAULT_AI_PROVIDER = AiProvider.GEMINI

internal fun storedAiProvider(raw: String?): AiProvider = AiProvider.entries.firstOrNull { it.key == raw } ?: DEFAULT_AI_PROVIDER

/** Shorter than this, a pasted key is almost certainly cut off. */
private const val MIN_AI_KEY_LENGTH = 20

/**
 * Whether [text] can be an API key: long enough, without spaces, and only printable ASCII, which
 * is all an HTTP header can carry. Text copied from a web page can hide invisible characters.
 */
internal fun looksLikeAiKey(text: String): Boolean {
    val key = text.trim()
    return key.length >= MIN_AI_KEY_LENGTH && key.all { it in '!'..'~' }
}

/**
 * The service a pasted key belongs to, from its well-known start, so people who do not know what
 * an API is rarely have to pick one. Anthropic's keys start with `sk-ant-`, before the plainer
 * `sk-` checks. A plain `sk-` key could be OpenAI's or OpenCode's, so it
 * keeps a service that uses such keys and otherwise means OpenAI. [CUSTOM] keeps every key.
 */
internal fun aiProviderForKey(
    text: String,
    current: AiProvider,
): AiProvider {
    val key = text.trim()
    return when {
        current == AiProvider.CUSTOM -> current
        // Google AI Studio's keys start with "AIza", and its newer ones with "AQ.".
        key.startsWith("AIza") || key.startsWith("AQ.") -> AiProvider.GEMINI
        key.startsWith("sk-or-") -> AiProvider.OPENROUTER
        key.startsWith("sk-ant-") -> AiProvider.CLAUDE
        key.startsWith("sk-proj-") || key.startsWith("sk-svcacct-") -> AiProvider.OPENAI
        key.startsWith("sk-") && current in SK_KEY_PROVIDERS -> current
        key.startsWith("sk-") -> AiProvider.OPENAI
        else -> current
    }
}

private val SK_KEY_PROVIDERS = setOf(AiProvider.OPENAI, AiProvider.OPENCODE_ZEN, AiProvider.OPENCODE_GO)
