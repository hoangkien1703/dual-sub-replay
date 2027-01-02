package com.kienhoang.dualsubreplay.assistant

/** Voice may only go directly to Gemini with a personal key. The public Play build has no AI. */
@Suppress("UNUSED_PARAMETER")
internal fun directVoiceKey(key: String): Boolean = key.isNotBlank()
