package com.kienhoang.dualsubreplay.mods

import org.json.JSONObject

/** One AI prompt chip from a mod's `actions.json`. */
internal data class ModAction(
    val id: String,
    val label: String,
    val promptTemplate: String,
)

internal const val MAX_MOD_ACTIONS = 8
internal const val MAX_MOD_ACTION_LABEL = 40
internal const val MAX_MOD_PROMPT = 1_000
private val ACTION_ID = Regex("^[a-z0-9][a-z0-9._-]{0,39}$")

/** The chips, or [ModProblem.BAD_ACTIONS] for more than [MAX_MOD_ACTIONS], a repeated id, or a field out of bounds. */
internal fun parseModActions(text: String): ModCheck<List<ModAction>> {
    val list =
        runCatching { JSONObject(text).getJSONArray("actions") }.getOrNull()
            ?: return ModCheck.Refused(ModProblem.BAD_ACTIONS)
    if (list.length() !in 1..MAX_MOD_ACTIONS) return ModCheck.Refused(ModProblem.BAD_ACTIONS)
    val actions =
        (0 until list.length()).map { index ->
            val item = list.optJSONObject(index) ?: return ModCheck.Refused(ModProblem.BAD_ACTIONS)
            val id = item.opt("id") as? String
            val label = (item.opt("label") as? String)?.trim()
            val prompt = (item.opt("promptTemplate") as? String)?.trim()
            if (id == null || !ACTION_ID.matches(id) || label == null || label.length !in 1..MAX_MOD_ACTION_LABEL ||
                prompt == null || prompt.length !in 1..MAX_MOD_PROMPT
            ) {
                return ModCheck.Refused(ModProblem.BAD_ACTIONS)
            }
            ModAction(id, label, prompt)
        }
    if (actions.distinctBy { it.id }.size != actions.size) return ModCheck.Refused(ModProblem.BAD_ACTIONS)
    return ModCheck.Ok(actions)
}
