package com.kienhoang.dualsubreplay.translation

import org.json.JSONObject

/*
 * Pure helpers for Mozilla Firefox Translations (Bergamot) models.
 * Mozilla publishes its models through Remote Settings; every model translates
 * to or from English, so pairs without English pivot through English (with ML Kit
 * handling the other side when it is one of ML Kit's 59 languages).
 */

internal const val BERGAMOT_CATALOG_URL =
    "https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models/records"
internal const val BERGAMOT_ATTACHMENT_BASE_URL = "https://firefox-settings-attachments.cdn.mozilla.net/"
internal const val BERGAMOT_PIVOT_LANGUAGE = "en"

/**
 * Languages without an ML Kit model that Mozilla publishes bidirectional English models for.
 * Traditional Chinese (`zh-TW`) is handled offline via ML Kit Simplified Chinese + HanLP script
 * conversion instead, so it needs no extra download and works on 32-bit devices too.
 */
internal val BERGAMOT_EXTRA_LANGUAGES: Set<String> = setOf("az", "bs", "eu", "ml", "sr", "ug")

internal data class BergamotPair(
    val source: String,
    val target: String,
) {
    val key: String get() = "$source-$target"
}

internal data class BergamotFile(
    val type: String,
    val name: String,
    val url: String,
    val sha256: String,
    val size: Long,
)

internal data class BergamotModel(
    val pair: BergamotPair,
    val version: String,
    val model: BergamotFile,
    val lexicalShortlist: BergamotFile,
    val sourceVocabulary: BergamotFile,
    val targetVocabulary: BergamotFile,
) {
    val files: List<BergamotFile>
        get() = listOf(model, lexicalShortlist, sourceVocabulary, targetVocabulary).distinctBy(BergamotFile::name)
}

/** True when [appCode] uses Mozilla Bergamot rather than ML Kit for on-device translation. */
internal fun isBergamotExtraLanguage(appCode: String): Boolean = TranslationLanguages.normalize(appCode) in BERGAMOT_EXTRA_LANGUAGES

/** The Bergamot model pairs needed for a pure-Bergamot route; empty when no translation is needed. */
internal fun bergamotRoute(
    source: String,
    target: String,
): List<BergamotPair> =
    when {
        source == target -> emptyList()
        source == BERGAMOT_PIVOT_LANGUAGE || target == BERGAMOT_PIVOT_LANGUAGE -> listOf(BergamotPair(source, target))
        else -> listOf(BergamotPair(source, BERGAMOT_PIVOT_LANGUAGE), BergamotPair(BERGAMOT_PIVOT_LANGUAGE, target))
    }

/**
 * Picks the newest complete release model for every pair. Records restricted to
 * Firefox Nightly or other channels carry a filter expression and are skipped.
 */
internal fun parseBergamotCatalog(
    json: String,
    attachmentBaseUrl: String = BERGAMOT_ATTACHMENT_BASE_URL,
): Map<BergamotPair, BergamotModel> {
    val records = JSONObject(json).getJSONArray("data")
    val grouped = mutableMapOf<Triple<String, String, String>, MutableMap<String, BergamotFile>>()
    for (index in 0 until records.length()) {
        val record = records.getJSONObject(index)
        if (record.optString("filter_expression").isNotBlank()) continue
        val attachment = record.optJSONObject("attachment") ?: continue
        val key = Triple(record.optString("fromLang"), record.optString("toLang"), record.optString("version"))
        if (key.first.isBlank() || key.second.isBlank() || key.third.isBlank()) continue
        val file = parseAttachmentFile(record, attachment, attachmentBaseUrl) ?: continue
        grouped.getOrPut(key) { mutableMapOf() }[file.type] = file
    }
    val models = grouped.mapNotNull { (key, files) -> completeModel(BergamotPair(key.first, key.second), key.third, files) }
    return models
        .groupBy(BergamotModel::pair)
        .mapValues { (_, candidates) -> candidates.maxWith { left, right -> compareModelVersions(left.version, right.version) } }
}

private fun parseAttachmentFile(
    record: JSONObject,
    attachment: JSONObject,
    attachmentBaseUrl: String,
): BergamotFile? {
    val type = record.optString("fileType")
    val name = attachment.optString("filename").ifBlank { record.optString("name") }
    val location = attachment.optString("location")
    val sha256 = attachment.optString("hash")
    val size = attachment.optLong("size")
    if (type.isBlank() || !isSafeFileName(name) || !isSafeLocation(location)) return null
    if (!SHA256_REGEX.matches(sha256) || size <= 0L) return null
    return BergamotFile(
        type = type,
        name = name,
        url = attachmentBaseUrl + location.removePrefix("/"),
        sha256 = sha256,
        size = size,
    )
}

private fun isSafeFileName(name: String): Boolean = name.isNotBlank() && '/' !in name && '\\' !in name && name != "." && name != ".."

private fun isSafeLocation(location: String): Boolean =
    location.isNotBlank() && "://" !in location && '\\' !in location && ".." !in location.split('/')

private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

private fun completeModel(
    pair: BergamotPair,
    version: String,
    files: Map<String, BergamotFile>,
): BergamotModel? {
    val model = files["model"] ?: return null
    val lexicalShortlist = files["lex"] ?: return null
    val sourceVocabulary = files["srcvocab"] ?: files["vocab"] ?: return null
    val targetVocabulary = files["trgvocab"] ?: files["vocab"] ?: return null
    return BergamotModel(pair, version, model, lexicalShortlist, sourceVocabulary, targetVocabulary)
}

/** What a finished download holds, so it can be checked and used without Mozilla's list. */
internal fun installedModelJson(model: BergamotModel): String {
    fun entry(file: BergamotFile) = JSONObject().put("name", file.name).put("sha256", file.sha256).put("size", file.size)
    return JSONObject()
        .put("model", entry(model.model))
        .put("lex", entry(model.lexicalShortlist))
        .put("srcvocab", entry(model.sourceVocabulary))
        .put("trgvocab", entry(model.targetVocabulary))
        .toString()
}

internal fun parseInstalledModel(
    pair: BergamotPair,
    version: String,
    json: String,
): BergamotModel? {
    val entries = JSONObject(json)
    val files =
        listOf("model", "lex", "srcvocab", "trgvocab").associateWith { type ->
            val entry = entries.getJSONObject(type)
            BergamotFile(type, entry.getString("name"), url = "", sha256 = entry.getString("sha256"), size = entry.getLong("size"))
        }
    if (files.values.any { !isSafeFileName(it.name) }) return null
    return completeModel(pair, version, files)
}

/** Compares versions such as "1.0", "2.1" and "1.0a1"; a pre-release sorts below its release. */
internal fun compareModelVersions(
    left: String,
    right: String,
): Int {
    val leftParts = versionParts(left)
    val rightParts = versionParts(right)
    for (index in 0 until maxOf(leftParts.size, rightParts.size)) {
        val difference = (leftParts.getOrNull(index) ?: 0).compareTo(rightParts.getOrNull(index) ?: 0)
        if (difference != 0) return difference
    }
    return isRelease(left).compareTo(isRelease(right))
}

private fun versionParts(version: String): List<Int> =
    version
        .substringBefore('a')
        .substringBefore('b')
        .split('.')
        .map { it.toIntOrNull() ?: 0 }

private fun isRelease(version: String): Boolean = version.none(Char::isLetter)

/** Marian/Bergamot options for one model directory, matching Firefox's inference settings. */
internal fun bergamotModelConfig(
    modelPath: String,
    lexicalShortlistPath: String,
    sourceVocabularyPath: String,
    targetVocabularyPath: String,
): String =
    """
    |bergamot-mode: native
    |models: [${yamlQuoted(modelPath)}]
    |vocabs: [${yamlQuoted(sourceVocabularyPath)}, ${yamlQuoted(targetVocabularyPath)}]
    |shortlist: [${yamlQuoted(lexicalShortlistPath)}, false]
    |beam-size: 1
    |normalize: 1.0
    |word-penalty: 0
    |max-length-break: 128
    |mini-batch-words: 1024
    |workspace: 128
    |max-length-factor: 2.0
    |skip-cost: true
    |cpu-threads: 0
    |quiet: true
    |quiet-translation: true
    |gemm-precision: int8shiftAlphaAll
    |alignment: soft
    |
    """.trimMargin()

private fun yamlQuoted(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
