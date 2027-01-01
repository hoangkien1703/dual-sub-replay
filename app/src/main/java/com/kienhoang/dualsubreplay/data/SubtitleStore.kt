package com.kienhoang.dualsubreplay.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInput
import java.io.DataInputStream
import java.io.DataOutput
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

internal const val SUBTITLE_LOOK_AHEAD_MS = 60_000L

/** A minute back, like the minute ahead (owner pick 2026-11-28, issue #276; was 30 s). */
internal const val SUBTITLE_LOOK_BEHIND_MS = 60_000L

/**
 * The most rows a window holds, half of them before the playing line at most. It bounds memory on
 * very dense or very long tracks (owner, 2026-11-17: a 6-hour video crashed the app without one).
 */
internal const val MAX_WINDOW_SEGMENTS = 128

/** Two captions starting at least this far apart have a long gap between them: singing, music or silence. */
internal const val LONG_CAPTION_GAP_MS = 30_000L

/**
 * Only timestamps and file offsets stay in memory; text and word timings live on disk.
 *
 * The file is in the app's cache, which Android empties when the phone is low on storage, even while
 * a video plays. So the store writes and reads through one [handle] that stays open until [close]: a
 * deleted file stays readable for as long as it is open. Never open the file again by its path.
 */
internal class SubtitleStore private constructor(
    private val file: File,
    private val handle: RandomAccessFile,
    private val starts: LongArray,
    private val offsets: LongArray,
) : Closeable {
    val size: Int get() = starts.size

    fun windowIndices(timeMs: Long): IntRange {
        if (size == 0) return IntRange.EMPTY
        val current = (upperBound(timeMs) - 1).coerceAtLeast(0)
        // Keep one boundary cue for a sentence that started before the time window.
        val first = maxOf(0, upperBound(timeMs - SUBTITLE_LOOK_BEHIND_MS) - 1, current - MAX_WINDOW_SEGMENTS / 2)
        val last = minOf(size - 1, upperBound(timeMs + SUBTITLE_LOOK_AHEAD_MS) - 1, first + MAX_WINDOW_SEGMENTS - 1)
        return first..maxOf(first, last)
    }

    /** Rows starting after [fromMs] and up to [toMs], at most [maxRows] of them. */
    fun indicesBetween(
        fromMs: Long,
        toMs: Long,
        maxRows: Int,
    ): IntRange {
        val first = upperBound(fromMs)
        val last = minOf(upperBound(toMs) - 1, first + maxRows - 1)
        return if (first > last) IntRange.EMPTY else first..last
    }

    /**
     * When the captions come back, if [timeMs] is in a long gap ([LONG_CAPTION_GAP_MS] from one
     * caption's start, or the video's, to the next); null otherwise and after the last caption.
     * The next caption can be far outside the shown window, so this looks at the whole track.
     */
    fun longGapEndAfter(timeMs: Long): Long? {
        val next = upperBound(timeMs)
        if (next >= size) return null
        val previousStart = if (next == 0) 0L else starts[next - 1]
        return starts[next].takeIf { it - previousStart >= LONG_CAPTION_GAP_MS }
    }

    private fun upperBound(timeMs: Long): Int {
        var low = 0
        var high = size
        while (low < high) {
            val middle = (low + high).ushr(1)
            if (starts[middle] <= timeMs) low = middle + 1 else high = middle
        }
        return low
    }

    /** Call on an IO dispatcher. Reads may overlap: each one keeps its own place in the file. */
    suspend fun read(indices: IntRange): List<SubtitleSegment> {
        if (indices.isEmpty()) return emptyList()
        require(indices.first >= 0 && indices.last < size) {
            "Subtitle window ${indices.first}..${indices.last} is outside 0..${size - 1}."
        }
        val input = DataInputStream(BufferedInputStream(SharedFileInput(handle, offsets[indices.first])))
        return indices.map {
            currentCoroutineContext().ensureActive()
            input.readSegment()
        }
    }

    /** Later reads fail with an IOException. */
    override fun close() {
        synchronized(handle) { handle.close() }
        file.delete()
    }

    companion object {
        /** The provider's response is capped separately at 8 MiB. Bound expanded storage too. */
        private const val MAX_STORE_BYTES = 64L * 1024 * 1024
        private const val MAX_SEGMENTS = 200_000

        suspend fun create(
            directory: File,
            segments: List<SubtitleSegment>,
        ): SubtitleStore = create(directory) { append -> append(segments) }

        /**
         * Writes caption batches directly to disk. This keeps formatting a very long transcript
         * bounded too; lazy translation is not useful if preparation first materializes the whole
         * track a second time.
         */
        suspend fun create(
            directory: File,
            writeBatches: suspend (append: suspend (List<SubtitleSegment>) -> Unit) -> Unit,
        ): SubtitleStore {
            check(directory.isDirectory || directory.mkdirs()) { "Cannot create subtitle storage." }
            val file = File.createTempFile("transcript-", ".bin", directory)
            var handle: RandomAccessFile? = null
            try {
                val opened = RandomAccessFile(file, "rw").also { handle = it }
                val starts = mutableListOf<Long>()
                val offsets = mutableListOf<Long>()
                DataOutputStream(BufferedOutputStream(SharedFileOutput(opened))).use { output ->
                    writeBatches { batch ->
                        require(starts.size + batch.size <= MAX_SEGMENTS) {
                            "Caption track contains too many entries."
                        }
                        batch.forEach { sourceSegment ->
                            currentCoroutineContext().ensureActive()
                            val segment = sourceSegment
                            // Overlapping YouTube ASR cues can make a split chunk start after the
                            // following cue. Keep the display order, but clamp only the lookup key
                            // so binary search remains valid instead of crashing with an unnamed
                            // IllegalArgumentException ("Failed requirement").
                            starts += maxOf(segment.startMs, starts.lastOrNull() ?: Long.MIN_VALUE)
                            offsets += output.size().toLong()
                            output.writeSegment(segment)
                            check(output.size().toLong() <= MAX_STORE_BYTES) {
                                "Caption storage limit exceeded."
                            }
                        }
                    }
                }
                return SubtitleStore(file, opened, starts.toLongArray(), offsets.toLongArray())
            } catch (error: Throwable) {
                handle?.close()
                file.delete()
                throw error
            }
        }
    }
}

/** Reads from its own place in a file that others read too. Closing it leaves the file open. */
private class SharedFileInput(
    private val file: RandomAccessFile,
    private var position: Long,
) : InputStream() {
    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        val count =
            synchronized(file) {
                file.seek(position)
                file.read(bytes, offset, length)
            }
        if (count > 0) position += count
        return count
    }
}

/** Writes on at the file's end. Closing it leaves the file open for reading. */
private class SharedFileOutput(
    private val file: RandomAccessFile,
) : OutputStream() {
    override fun write(byte: Int) = file.write(byte)

    override fun write(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ) = file.write(bytes, offset, length)
}

private fun DataOutput.writeSegment(segment: SubtitleSegment) {
    writeLong(segment.id)
    writeLong(segment.startMs)
    writeLong(segment.endMs)
    writeText(segment.originalText)
    require(segment.words.size <= 16_384) { "A caption contains too many timed words." }
    writeInt(segment.words.size)
    segment.words.forEach { word ->
        writeText(word.text)
        writeLong(word.startMs)
        writeLong(word.endMs)
    }
    val sentence = segment.sentence
    writeBoolean(sentence != null)
    if (sentence != null) {
        writeText(sentence.text)
        require(sentence.cuts.size <= 16_384) { "A caption sentence has too many rows." }
        writeInt(sentence.cuts.size)
        sentence.cuts.forEach(::writeInt)
        writeInt(sentence.index)
    }
}

private fun DataInput.readSegment(): SubtitleSegment {
    val id = readLong()
    val start = readLong()
    val end = readLong()
    val text = readText()
    val count = readInt()
    require(count in 0..16_384) { "Stored caption word count is invalid." }
    val words = List(count) { SubtitleWord(readText(), readLong(), readLong()) }
    val sentence = if (readBoolean()) readSentence() else null
    return SubtitleSegment(id, start, end, text, words = words, sentence = sentence)
}

private fun DataInput.readSentence(): SentenceSlice {
    val text = readText()
    val count = readInt()
    require(count in 0..16_384) { "Stored caption sentence is invalid." }
    return SentenceSlice(text, List(count) { readInt() }, readInt())
}

private fun DataOutput.writeText(text: String) {
    val bytes = text.toByteArray(Charsets.UTF_8)
    require(bytes.size <= 1024 * 1024) { "A caption text entry is larger than 1 MiB." }
    writeInt(bytes.size)
    write(bytes)
}

private fun DataInput.readText(): String {
    val count = readInt()
    require(count in 0..1024 * 1024) { "Stored caption text length is invalid." }
    val bytes = ByteArray(count)
    readFully(bytes)
    return bytes.toString(Charsets.UTF_8)
}
