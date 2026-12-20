package com.kienhoang.dualsubreplay.ui

import android.content.Context
import com.kienhoang.dualsubreplay.data.APP_PREFERENCES_FILE
import com.kienhoang.dualsubreplay.data.CloudCard
import com.kienhoang.dualsubreplay.data.ImmersionDay
import com.kienhoang.dualsubreplay.data.ImmersionRepository
import com.kienhoang.dualsubreplay.data.VocabularyRepository
import com.kienhoang.dualsubreplay.data.decodeWord
import com.kienhoang.dualsubreplay.data.encodeWord
import com.kienhoang.dualsubreplay.data.exportSettings
import com.kienhoang.dualsubreplay.data.importSettings
import com.kienhoang.dualsubreplay.data.mergeCard
import com.kienhoang.dualsubreplay.data.syncWithConflictRetry
import org.json.JSONObject
import java.time.LocalDate

private fun JSONObject.card(): CloudCard = getLong("time") to optJSONObject("data")?.let(::decodeWord)

private fun CloudCard.json() = JSONObject().put("time", first).put("data", second?.let(::encodeWord) ?: JSONObject.NULL)

internal class CloudLibrary(
    private val context: Context,
) {
    private val words = VocabularyRepository.get(context)
    private val days = ImmersionRepository.get(context)
    private val prefs = context.getSharedPreferences(APP_PREFERENCES_FILE, Context.MODE_PRIVATE)

    private fun portable() = exportSettings(APP_PREFERENCES_FILE, prefs.all, shared = true)

    private fun mergeWords(
        local: Map<String, CloudCard>,
        server: JSONObject,
        limit: Int,
        patch: JSONObject,
    ): Map<String, CloudCard> {
        val updates = mutableMapOf<String, CloudCard>()
        val revived = mutableSetOf<String>()
        var used = 0
        server.keys().asSequence().filter { it.startsWith("w:") }.forEach { key ->
            val id = key.drop(2)
            val remote = server.getJSONObject(key).card()
            val result = mergeCard(local[id], remote)
            if (remote.second == null && result.second != null) {
                revived.add(id)
                return@forEach
            }
            if (result.second != null) used++
            if (result != remote) patch.put(key, result.json())
            if (result != local[id]) updates[id] = result
        }
        local.entries
            .filter { it.value.second != null && (it.key in revived || !server.has("w:" + it.key)) }
            .sortedBy { it.value.first }
            .take((limit - used).coerceAtLeast(0))
            .forEach { patch.put("w:" + it.key, it.value.json()) }
        return updates
    }

    private suspend fun mergeDays(
        server: JSONObject,
        patch: JSONObject,
    ): List<ImmersionDay> {
        val incoming =
            server
                .keys()
                .asSequence()
                .filter { it.startsWith("d:") }
                .map { key ->
                    val value = server.getJSONObject(key)
                    ImmersionDay(
                        LocalDate.parse(key.substringAfter(':').substringBefore(':')),
                        key.substringAfterLast(':'),
                        value.getLong("ms"),
                        value.getInt("videos"),
                    )
                }.toList()
        days.allDays().forEach {
            val key = "d:" + it.day + ":" + it.language
            val prior = server.optJSONObject(key)
            val ms = prior?.optLong("ms") ?: 0L
            val videos = prior?.optInt("videos") ?: 0
            if (it.ms > ms || it.videos > videos) {
                patch.put(key, JSONObject().put("ms", maxOf(it.ms, ms)).put("videos", maxOf(it.videos, videos)))
            }
        }
        return incoming
    }

    private fun mergeSettings(
        local: Map<String, Any>,
        previous: JSONObject,
        server: JSONObject,
        patch: JSONObject,
    ): Map<String, Any> {
        val restore = JSONObject()
        server.keys().asSequence().filter { it.startsWith("s:") }.forEach { key ->
            restore.put(key.drop(2), server.getJSONObject(key).get("value"))
        }
        local.forEach { (name, value) ->
            val key = "s:" + name
            val old = previous.optJSONObject(key)
            if (!server.has(key) || (old != null && old.optString("value") != value.toString())) {
                patch.put(key, JSONObject().put("value", value).put("time", System.currentTimeMillis()))
                restore.remove(name)
            }
        }
        return importSettings(APP_PREFERENCES_FILE, restore, shared = true).filter { local[it.key] != it.value }
    }

    suspend fun sync(
        cache: JSONObject,
        rpc: (Long, JSONObject) -> JSONObject,
    ): JSONObject {
        val previous = cache.optJSONObject("entries") ?: JSONObject()
        val version = cache.optLong("version", -1L)
        val initialHead = rpc(version, JSONObject())
        return syncWithConflictRetry(initialHead) { head ->
            val server = JSONObject((head.optJSONObject("entries") ?: previous).toString())
            val patch = JSONObject()
            val before = words.cloudSnapshot()
            val updates = mergeWords(before, server, head.getInt("limit"), patch)
            val incoming = mergeDays(server, patch)
            val settings = portable()
            val restore = mergeSettings(settings, previous, server, patch)
            val reply = if (patch.length() == 0) head else rpc(head.getLong("version"), patch)
            if (patch.length() > 0 && reply.has("entries")) {
                null to reply
            } else {
                if (updates.isNotEmpty()) words.applyCloud(before, updates)
                if (head.has("entries") && incoming.isNotEmpty()) days.mergeDays(incoming)
                if (restore.isNotEmpty()) {
                    check(portable() == settings)
                    writeSettings(context, APP_PREFERENCES_FILE, restore)
                }
                patch.keys().forEach { key -> server.put(key, patch.get(key)) }
                reply.put("entries", server) to null
            }
        }
    }
}
