import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.util.PriorityQueue
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

// Packs the two largest kinds of learner data into small files the app reads directly
// (docs/specs/2026-12-23-smaller-app.md): OpenNLP's part-of-speech models (data/PosModel.kt) and the
// stroke lists of Chinese characters and kanji (data/PackedStrokes.kt). Nothing is left out. The app's
// readers and this file must change together: PosModelTest and StrokePackingTest compare the packed files
// with the originals.

/** Writes the packed files. Numbers are big-endian, as DataInputStream reads them. */
@CacheableTask
abstract class PackLearnerData : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val artifacts: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val strokeLists: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun pack() {
        val directory = output.get().asFile
        directory.deleteRecursively()
        directory.mkdirs()
        // The files keep the names of the models they replace, so code that opens a model needs no change.
        // They are no longer zip files: PosModel reads them.
        val models =
            mapOf(
                "opennlp-en-ud-ewt-pos-1.3-2.5.4.bin" to "en-pos.zip",
                "opennlp-es-ud-gsd-pos-1.3-2.5.4.bin" to "es-pos.zip",
                "opennlp-de-ud-gsd-pos-1.3-2.5.4.bin" to "de-pos.zip",
            )
        val packed = mutableSetOf<String>()
        artifacts.files.forEach { jar ->
            ZipFile(jar).use { zip ->
                models.forEach { (entry, name) ->
                    zip.getEntry(entry)?.let {
                        File(directory, name).writeBytes(PosModelPacker(zip.getInputStream(it)).pack())
                        packed += entry
                    }
                }
            }
        }
        if (packed != models.keys) throw GradleException("Part-of-speech models not found: ${models.keys - packed}")
        strokeLists.files.forEach { list ->
            // KanjiVG's paths have two decimals; Make Me a Hanzi's are whole numbers.
            val kanji = list.name.startsWith("ja-")
            File(directory, "${list.nameWithoutExtension}.bin")
                .writeBytes(StrokePacker(decimals = if (kanji) 2 else 0, shift = if (kanji) 4 else 0).pack(list.readLines()))
        }
    }

    /**
     * OpenNLP's binary GIS model with its names sorted and its weights shortened. In order: the outcomes, the
     * distinct sets of outcomes that names have weights for (one bit each, the most used set first), how many
     * names and characters there are, how many characters each name shares with the one before it, the rest of
     * each name, each name's set, and the weights times 2,048 as 16-bit numbers. Numbers of two bytes are kept
     * as all the high bytes, then all the low bytes, which the APK's own compression packs far better.
     */
    private class PosModelPacker(
        private val input: InputStream,
    ) {
        private class Feature(
            val name: String,
            val outcomes: Long,
            val weights: IntArray,
        )

        private lateinit var outcomes: List<String>

        fun pack(): ByteArray {
            val features = read().sortedBy { it.name }
            val sets =
                features
                    .groupingBy { it.outcomes }
                    .eachCount()
                    .entries
                    .sortedWith(compareByDescending<Map.Entry<Long, Int>> { it.value }.thenBy { it.key })
                    .map { it.key }
            val setNumbers = sets.withIndex().associate { (number, set) -> set to number }
            val shared = ByteArrayOutputStream()
            val endings = StringBuilder()
            var before = ""
            for (feature in features) {
                val length = feature.name.commonPrefixWith(before).length.coerceAtMost(255)
                shared.write(length)
                endings.append(feature.name, length, feature.name.length).append('\n')
                before = feature.name
            }
            val endingBytes = endings.toString().toByteArray(Charsets.UTF_8)
            val bytes = ByteArrayOutputStream()
            with(DataOutputStream(bytes)) {
                writeInt(outcomes.size)
                outcomes.forEach(::writeUTF)
                writeInt(sets.size)
                sets.forEach(::writeLong)
                writeInt(features.size)
                writeInt(features.sumOf { it.name.length })
                write(shared.toByteArray())
                writeInt(endingBytes.size)
                write(endingBytes)
                writeInHalves(features.map { setNumbers.getValue(it.outcomes) })
                writeInHalves(features.flatMap { it.weights.asList() })
            }
            return bytes.toByteArray()
        }

        private fun DataOutputStream.writeInHalves(numbers: List<Int>) {
            check(numbers.all { it in Short.MIN_VALUE..0xFFFF }) { "A number does not fit into two bytes." }
            numbers.forEach { writeByte(it shr 8) }
            numbers.forEach { writeByte(it) }
        }

        private fun read(): List<Feature> {
            val zip = ZipInputStream(input.buffered())
            while ((zip.nextEntry ?: throw GradleException("No pos.model in the model package.")).name != "pos.model") Unit
            val data = DataInputStream(zip.buffered())
            check(data.readUTF() == "GIS") { "The model is not a GIS model." }
            data.readInt()
            data.readDouble()
            outcomes = List(data.readInt()) { data.readUTF() }
            check(outcomes.size <= Long.SIZE_BITS) { "Too many outcomes for one bit each." }
            val patterns = List(data.readInt()) { data.readUTF().split(' ').filter(String::isNotEmpty).map(String::toInt) }
            val names = List(data.readInt()) { data.readUTF() }
            check(names.none { name -> name.any { it == '\n' || it.isSurrogate() } }) { "A name has a character that cannot be packed." }
            var next = 0
            return patterns.flatMap { pattern ->
                val ids = pattern.drop(1)
                List(pattern[0]) {
                    val weights = ids.associateWith { Math.round(data.readDouble() * WEIGHT_SCALE).toInt() }
                    check(weights.values.all { it in Short.MIN_VALUE..Short.MAX_VALUE }) { "A weight does not fit into 16 bits." }
                    Feature(names[next++], ids.fold(0L) { set, id -> set or (1L shl id) }, ids.sorted().map(weights::getValue).toIntArray())
                }
            }.also { check(next == names.size) { "Names without weights." } }
        }

        private companion object {
            const val WEIGHT_SCALE = 2048
        }
    }

    /**
     * A stroke list as Huffman codes. A character is a run of numbers, and every number is written in the code of
     * its context (StrokeContexts in PackedStrokes.kt): what it is, and how large the number it usually follows is.
     *
     * File: the length of the index, then the index: decimals, shift, the characters (code points, ascending) and
     * the bytes each takes, and for every context its numbers (how many, the first, then the steps between
     * them) with the lengths of their canonical Huffman codes. Then every character's strokes, from a whole byte on.
     */
    private class StrokePacker(
        private val decimals: Int,
        private val shift: Int,
    ) {
        /** One character's numbers with their contexts, in the order the app reads them. */
        private class Record(
            val codePoint: Int,
        ) {
            val contexts = ArrayList<Int>()
            val numbers = ArrayList<Int>()

            fun add(
                context: Int,
                number: Int,
            ) {
                contexts += context
                numbers += number
            }
        }

        /** The numbers of one context, ascending, with their code lengths and codes. */
        private class Code(
            val lengths: Map<Int, Int>,
        ) {
            val codes: Map<Int, Int> =
                buildMap {
                    var code = 0
                    var length = 0
                    lengths.entries.sortedWith(compareBy({ it.value }, { it.key })).forEach { (number, bits) ->
                        code = code shl (bits - length)
                        length = bits
                        put(number, code++)
                    }
                }
        }

        fun pack(lines: List<String>): ByteArray {
            val records = lines.filter { it.isNotBlank() && !it.startsWith("#") }.map(::record).sortedBy { it.codePoint }
            val counts = Array(CONTEXTS) { sortedMapOf<Int, Int>() }
            records.forEach { record ->
                record.contexts.forEachIndexed { i, context -> counts[context].merge(record.numbers[i], 1, Int::plus) }
            }
            val codes = counts.map { if (it.isEmpty()) null else Code(codeLengths(it)) }
            val strokes = records.map { bits(it, codes) }
            val index = ByteArrayOutputStream()
            with(DataOutputStream(index)) {
                writeByte(decimals)
                writeByte(shift)
                writeInt(records.size)
                records.forEach { writeInt(it.codePoint) }
                strokes.forEach {
                    check(it.size <= 0xFFFF) { "A character takes too many bytes." }
                    writeShort(it.size)
                }
                codes.forEach { code ->
                    val numbers = code?.lengths?.keys?.sorted().orEmpty()
                    writeShort(numbers.size)
                    numbers.forEachIndexed { i, number -> writeShort(if (i == 0) number else number - numbers[i - 1]) }
                    numbers.forEach { writeByte(code!!.lengths.getValue(it)) }
                }
            }
            val bytes = ByteArrayOutputStream()
            with(DataOutputStream(bytes)) {
                writeInt(index.size())
                write(index.toByteArray())
                strokes.forEach(::write)
            }
            return bytes.toByteArray()
        }

        private fun codeLengths(counts: Map<Int, Int>): Map<Int, Int> {
            class Tree(
                val count: Long,
                val order: Int,
                val numbers: List<Int>,
            )
            val lengths = counts.keys.associateWithTo(sortedMapOf()) { 0 }
            val trees = PriorityQueue<Tree>(compareBy({ it.count }, { it.order }))
            counts.entries.forEachIndexed { i, (number, count) -> trees += Tree(count.toLong(), i, listOf(number)) }
            var order = trees.size
            while (trees.size > 1) {
                val first = trees.remove()
                val second = trees.remove()
                val both = first.numbers + second.numbers
                both.forEach { lengths.merge(it, 1, Int::plus) }
                trees += Tree(first.count + second.count, order++, both)
            }
            check(lengths.values.max() <= LONGEST_CODE) { "A code is longer than the app reads." }
            return lengths
        }

        private fun bits(
            record: Record,
            codes: List<Code?>,
        ): ByteArray {
            val bytes = ByteArrayOutputStream()
            var held = 0
            var count = 0
            record.contexts.forEachIndexed { i, context ->
                val code = codes[context]!!
                val number = record.numbers[i]
                for (bit in code.lengths.getValue(number) - 1 downTo 0) {
                    held = (held shl 1) or ((code.codes.getValue(number) shr bit) and 1)
                    if (++count == 8) {
                        bytes.write(held)
                        held = 0
                        count = 0
                    }
                }
            }
            if (count > 0) bytes.write(held shl (8 - count))
            return bytes.toByteArray()
        }

        /** `字⇥path|centre line⇥…` (hanzi) or `字⇥path⇥…` (kanji). */
        private fun record(line: String): Record {
            val fields = line.split('\t')
            val record = Record(fields[0].codePointAt(0))
            check(fields[0].length == Character.charCount(record.codePoint) && fields.size > 1) { "Not a stroke line: $line" }
            record.add(0, fields.size - 1)
            fields.drop(1).forEach { stroke ->
                path(stroke.substringBefore('|'), record)
                if ('|' in stroke) median(stroke.substringAfter('|'), record)
            }
            return record
        }

        private fun path(
            path: String,
            record: Record,
        ) {
            val parts = PATH_PART.findAll(path).map { it.value }.toList()
            check(parts.sumOf { it.length } == path.count { it != ' ' && it != ',' }) { "Not a path: $path" }
            var command = START
            var direction = 0 to 0
            var i = 0
            while (i < parts.size) {
                val named = COMMANDS.indexOf(parts[i][0])
                record.add(2 + command, if (named >= 0) named else REPEAT)
                if (named >= 0) {
                    command = named
                    i++
                }
                val count = ARGUMENTS[command]
                val numbers = parts.subList(i, i + count).map { Math.round(it.toDouble() * if (decimals == 2) 100 else 1).toInt() }
                i += count
                numbers.forEachIndexed { at, number ->
                    val like = if (at == 0) direction.first else if (at == 1) direction.second else numbers[at - 2]
                    record.add(14 + (command * 6 + at) * 13 + size(like), number)
                }
                if (count > 0) {
                    direction =
                        numbers[count - 2] - (if (count > 2) numbers[count - 4] else 0) to
                        numbers[count - 1] - (if (count > 2) numbers[count - 3] else 0)
                }
            }
            record.add(2 + command, END)
        }

        private fun median(
            points: String,
            record: Record,
        ) {
            val steps = points.split(' ').map { point -> point.split(',').map(String::toInt) }
            record.add(1, steps.size)
            steps.forEachIndexed { i, step ->
                step.forEachIndexed { axis, number ->
                    record.add(716 + (minOf(i, 2) * 2 + axis) * 13 + if (i == 0) 6 else size(steps[i - 1][axis]), number)
                }
            }
        }

        private fun size(value: Int): Int {
            val bits = minOf(32 - Integer.numberOfLeadingZeros(Math.abs(value) shr shift), 6)
            return 6 + if (value > 0) bits else -bits
        }

        private companion object {
            const val CONTEXTS = 794
            const val COMMANDS = "MmlqsScCz"
            val ARGUMENTS = listOf(2, 2, 2, 4, 4, 4, 6, 6, 0)
            const val REPEAT = 9
            const val END = 10
            const val START = 11
            const val LONGEST_CODE = 24
            val PATH_PART = Regex("[A-Za-z]|-?\\d*\\.?\\d+")
        }
    }
}

tasks.register<PackLearnerData>("packLearnerData") {
    artifacts.from(configurations.named("learnerData"))
    strokeLists.from(fileTree("src/main/learner-data") { include("*-strokes.txt") })
    output.set(layout.buildDirectory.dir("generated/packed-learner-data"))
}
