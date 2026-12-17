package com.kienhoang.dualsubreplay.ui

import com.kienhoang.dualsubreplay.data.BackgroundMemory
import com.kienhoang.dualsubreplay.data.EnglishMorphology
import com.kienhoang.dualsubreplay.data.LearnerData
import com.kienhoang.dualsubreplay.data.Releasable
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.englishGrammar
import java.nio.ByteBuffer

/** Called on the track preparation worker. Rebuild the assets after a background trim. */
private object SenseAssets : Releasable {
    private fun <T> loadAsset(load: () -> T): T? =
        try {
            load()
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }

    private fun planner() = lazy { loadAsset { LearnerData.open("sense-boundaries.bin").use { SenseBoundaryPlanner.Model(it) } } }

    private fun lexicon() =
        lazy {
            loadAsset { LearnerData.open("sense-lexicon.bin").use { SenseLexicon(ByteBuffer.wrap(it.readBytes())) } }
        }

    @Volatile private var model = planner()

    @Volatile private var words = lexicon()

    init {
        BackgroundMemory.register(this)
    }

    val boundaryModel get() = model.value
    val dictionary get() = words.value

    override fun releaseMemory() {
        model = planner()
        words = lexicon()
    }
}

internal fun warmSenseDictionary() {
    SenseAssets.dictionary
}

/** A single ambiguous dictionary match is too weak to suppress a translation. */
internal fun confirmedSenseShift(
    groups: List<String>,
    rows: List<String>,
): Boolean {
    if (groups.size < 2 || groups.size != rows.size) return false
    return try {
        val dictionary = SenseAssets.dictionary ?: return false
        dictionary.displacedWords(groups.toTypedArray(), rows.toTypedArray()) >= 2
    } catch (_: Exception) {
        false
    }
}

/** Keep the exact parent interval, and slice the raw records directly, even for joined display words. */
internal fun plannedSenseRows(
    sentence: SubtitleSegment,
    existing: List<SubtitleSegment>,
): List<SubtitleSegment>? {
    val text = sentence.originalText
    val words = sentence.words
    if (words.isEmpty() || words.size > 1600 || text.count { it == ' ' } >= 320) return null
    if (existing.size == 1 && sentence.endMs - sentence.startMs <= 6000L) return existing
    return try {
        val tags = EnglishMorphology.morphemes(text) ?: return null
        val input =
            SenseBoundaryPlanner.Input(
                text,
                sentence.startMs,
                sentence.endMs,
                Array(words.size) { words[it].text },
                LongArray(words.size) { words[it].startMs },
                LongArray(words.size) { words[it].endMs },
                IntArray(tags.size) { tags[it].start },
                Array(tags.size) { tags[it].pos },
                englishGrammar(tags).map { intArrayOf(it.start, it.end) }.toTypedArray(),
                existing.map { it.originalText }.toTypedArray(),
            )
        val plan = input.plan(SenseAssets.boundaryModel ?: return null)
        if (!plan.covers(sentence)) return null
        val result =
            (1 until plan.cuts.size).map { i ->
                val start = plan.boundaries[i - 1]
                val records = words.subList(plan.words[i - 1], plan.words[i])
                if (records.isEmpty()) return null
                val limit = plan.boundaries[i]
                val last = records.last().endMs
                val end = if (i < plan.cuts.lastIndex && limit - last > 6000L) last else limit
                if (end - start < 900L || records.any { it.startMs < start || it.endMs > end }) return null
                if (end - start > 6000L && records.none { it.startMs == start && it.endMs == end } &&
                    !input.permitsShortSubject(plan.cuts, i, end - start)
                ) {
                    return null
                }
                sentence.copy(
                    id = sentence.id + i - 1,
                    startMs = start,
                    endMs = end,
                    originalText = input.s.sliceArray(plan.cuts[i - 1] until plan.cuts[i]).joinToString(" "),
                    words = records.toList(),
                )
            }
        result.takeIf { rows -> rows.joinToString(" ") { it.originalText } == text }
    } catch (_: Exception) {
        // An unavailable model or an unrepresentable caption retains the validated previous plan.
        null
    }
}

private fun SenseBoundaryPlanner.Plan.covers(sentence: SubtitleSegment): Boolean =
    state == "ok" && cuts.size >= 3 && words.first() == 0 && words.last() == sentence.words.size &&
        boundaries.first() == sentence.startMs && boundaries.last() == sentence.endMs

private fun SenseBoundaryPlanner.Input.permitsShortSubject(
    cuts: IntArray,
    index: Int,
    duration: Long,
): Boolean = index == cuts.lastIndex && shortSubjectTail(cuts[index - 1], duration)
