package com.kienhoang.dualsubreplay.mods

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The seam between the app and Explore's Mods (beta) (docs/specs/2026-12-20-explore-mods-beta.md). Only the GitHub
 * build's mod runtime (`src/github/java/.../mods`) ever fills these; in the Play build they stay empty, so the
 * screens that read them show the built-in look and chips.
 */
internal object ModOverrides {
    /** The enabled theme mod's colours, already checked for contrast; null keeps the app's own theme. */
    val palette = MutableStateFlow<ModPalette?>(null)

    /** The enabled theme mod's subtitle box darkness in percent, used only while the person never set their own. */
    val boxOpacity = MutableStateFlow<Int?>(null)

    /** Prompt chips from enabled mods, shown after the built-in ones on the AI panel's line card. */
    val actions = MutableStateFlow<List<ModActionChip>>(emptyList())

    /** Widgets from enabled mods, offered on the AI panel's line card to open next to the video. */
    val widgets = MutableStateFlow<List<ModWidgetChip>>(emptyList())

    /** The mod whose widget the learner just asked to open; the player clears it once the widget shows. */
    val openWidget = MutableStateFlow<String?>(null)
}

/** A mod's widget as the line card offers it. */
internal data class ModWidgetChip(
    val modId: String,
    val label: String,
)

/** A mod's colours as ARGB ints: page background, its text, and the accent. */
internal data class ModPalette(
    val surface: Int,
    val onSurface: Int,
    val accent: Int,
)

/** One AI prompt chip a mod adds. [promptTemplate] holds the placeholders that [fillModPrompt] fills in. */
internal data class ModActionChip(
    val modId: String,
    val id: String,
    val label: String,
    val promptTemplate: String,
)

/** What a mod's prompt may say about the line on screen. Every value is plain text the learner can already see. */
internal data class ModPromptValues(
    val currentLine: String,
    val translation: String,
    val videoTitle: String,
    val spokenLanguage: String,
    val targetLanguage: String,
)

/**
 * The prompt with each known `{{placeholder}}` replaced as plain text, in one pass, so a value that itself contains
 * `{{...}}` is never filled in again. Unknown placeholders are left as they are.
 */
internal fun fillModPrompt(
    template: String,
    values: ModPromptValues,
): String {
    val known =
        mapOf(
            "currentLine" to values.currentLine,
            "translation" to values.translation,
            "videoTitle" to values.videoTitle,
            "spokenLanguage" to values.spokenLanguage,
            "targetLanguage" to values.targetLanguage,
        )
    return PLACEHOLDER.replace(template) { match -> known[match.groupValues[1]] ?: match.value }
}

private val PLACEHOLDER = Regex("""\{\{\s*([A-Za-z]+)\s*\}\}""")
