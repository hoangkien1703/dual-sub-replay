package com.kienhoang.dualsubreplay.assistant

import org.json.JSONArray
import org.json.JSONObject

/** The tool that reads one topic of the guide. */
internal const val AI_READ_GUIDE_TOOL = "read_app_guide"

/** Guide topics one answer may read; enough for a question that spans a few settings pages. */
internal const val MAX_AI_GUIDE_READS_PER_ANSWER = 4

private const val TOPIC_HEADING = "## "

/** One part of the guide the model reads only when it needs it, like a skill in an agent harness. */
internal data class AiGuideTopic(
    val key: String,
    /** What the topic covers, in a few words, listed in every request. */
    val summary: String,
    val text: String,
)

/**
 * The guide split in two: [core] goes with every request, and each of [topics] only when the model
 * asks for it with [AI_READ_GUIDE_TOOL]. Topics start with a `## key: summary` line.
 */
internal data class AiGuide(
    val core: String,
    val topics: List<AiGuideTopic>,
) {
    fun topic(key: String): AiGuideTopic? = topics.firstOrNull { it.key == key.trim().lowercase() }

    /** The whole guide as one text, for a model that can't take tools and so can't read topics. */
    val whole: String get() = (listOf(core) + topics.map { it.text }).joinToString("\n\n")
}

internal fun parseAiGuide(text: String): AiGuide {
    val lines = text.trim().lines()
    val firstTopic = lines.indexOfFirst { it.startsWith(TOPIC_HEADING) }.takeIf { it >= 0 } ?: lines.size
    val topics = mutableListOf<AiGuideTopic>()
    var heading: String? = null
    val body = mutableListOf<String>()

    fun close() {
        val line = heading ?: return
        val key = line.removePrefix(TOPIC_HEADING).substringBefore(':').trim()
        val summary = line.substringAfter(':', "").trim()
        topics += AiGuideTopic(key, summary, body.joinToString("\n").trim())
        body.clear()
    }
    for (line in lines.drop(firstTopic)) {
        if (line.startsWith(TOPIC_HEADING)) {
            close()
            heading = line
        } else {
            body += line
        }
    }
    close()
    return AiGuide(lines.take(firstTopic).joinToString("\n").trim(), topics)
}

/** The list of topics the system prompt ends its guide with. */
internal fun aiGuideTopicList(guide: AiGuide): String =
    buildString {
        append("Guide topics (read one with $AI_READ_GUIDE_TOOL before answering about it):")
        guide.topics.forEach { append("\n- ").append(it.key).append(": ").append(it.summary) }
    }

/** What the system prompt says when the model can't read topics: every topic, in full. */
internal fun aiGuideDetails(guide: AiGuide): String =
    buildString {
        append("\n\nThe guide's topics in full (")
        append(AI_READ_GUIDE_TOOL)
        append(" is not available, so use these instead):\n\n")
        append(guide.topics.joinToString("\n\n") { it.text })
    }

/** What the model reads back from [AI_READ_GUIDE_TOOL]. */
internal fun aiGuideTopicResult(
    guide: AiGuide,
    key: String,
): String {
    val topic = guide.topic(key) ?: return "Not done: there is no topic \"$key\". The topics are ${guide.topics.joinToString { it.key }}."
    return "The guide's topic ${topic.key} (the app's own documentation):\n${topic.text}"
}

internal fun aiReadGuideTool(guide: AiGuide): AiTool =
    AiTool(
        AI_READ_GUIDE_TOOL,
        "Read one topic of the app's guide: where a setting is, what it does, how a feature works. Read it before " +
            "explaining a setting or feature, or before changing a setting you are not sure about. Changes nothing.",
        JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject().put(
                    "topic",
                    JSONObject()
                        .put("type", "string")
                        .put("description", "The topic, as listed in the guide.")
                        .put("enum", JSONArray(guide.topics.map { it.key })),
                ),
            ).put("required", JSONArray().put("topic"))
            .toString(),
    )
