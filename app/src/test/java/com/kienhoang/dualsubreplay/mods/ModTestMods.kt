package com.kienhoang.dualsubreplay.mods

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Synthetic mod files for the tests; nothing here comes from a real person or video. */
internal fun manifestJson(
    id: String = "test.ocean",
    capabilities: String = "\"theme\", \"actions\"",
    extra: String = "",
): String = """{"schemaVersion": 1, "id": "$id", "name": "Test Ocean", "version": "1.0.0", "capabilities": [$capabilities]$extra}"""

internal const val THEME_JSON =
    """{"palette": {"surface": "#121826", "onSurface": "#F1F5F9", "accent": "#38BDF8"}, "subtitles": {"boxOpacity": 0.65}}"""

internal const val ACTIONS_JSON =
    """{"actions": [{"id": "nuance", "label": "Explain the nuance", "promptTemplate": "Explain: {{currentLine}}"}]}"""

/** A zip of [files], in order; a value of null makes a folder entry. */
internal fun zipOf(vararg files: Pair<String, Any?>): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { zip ->
        files.forEach { (name, content) ->
            zip.putNextEntry(ZipEntry(name))
            when (content) {
                is String -> zip.write(content.toByteArray())
                is ByteArray -> zip.write(content)
            }
            zip.closeEntry()
        }
    }
    return bytes.toByteArray()
}

internal fun oceanMod(id: String = "test.ocean"): ByteArray =
    zipOf("manifest.json" to manifestJson(id), "theme.json" to THEME_JSON, "actions.json" to ACTIONS_JSON)
