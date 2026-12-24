package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The packed stroke files hold every stroke of the readable lists they are built from. */
class StrokePackingTest {
    private fun list(name: String): Map<String, List<String>> =
        File("src/main/learner-data/$name")
            .readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split('\t') }
            .associate { it[0] to it.drop(1) }

    @Test
    fun everyHanziIsDrawnExactlyAsInTheList() {
        val list = list("zh-hanzi-strokes.txt")
        val packed = PackedStrokes { LearnerData.open("zh-hanzi-strokes.bin") }
        assertEquals(list.keys, packed.characters.toSet())
        for ((literal, strokes) in list) {
            val drawn = packed.strokes(literal)!!
            assertEquals(literal, strokes.map { it.substringBefore('|') }, drawn.map { it.path })
            assertEquals(literal, strokes.map { points(it.substringAfter('|')) }, drawn.map { it.median })
        }
    }

    /** `314,60 -34,-8` → (314, 60), (280, 52): the first point, then each step from the point before. */
    private fun points(text: String): List<Pair<Int, Int>> =
        text
            .split(' ')
            .map { step -> step.split(',').map(String::toInt) }
            .runningReduce { from, step -> listOf(from[0] + step[0], from[1] + step[1]) }
            .map { it[0] to it[1] }

    /** KanjiVG draws in a box of 109; a handful of its numbers have a third decimal, which nobody can see. */
    @Test
    fun everyKanjiIsDrawnAsInTheListToAHundredthOfItsBox() {
        val list = list("ja-kanji-strokes.txt")
        val packed = PackedStrokes { LearnerData.open("ja-kanji-strokes.bin") }
        assertEquals(list.keys, packed.characters.toSet())
        for ((literal, strokes) in list) {
            val drawn = packed.strokes(literal)!!
            assertEquals(literal, strokes.size, drawn.size)
            strokes.zip(drawn).forEach { (path, stroke) ->
                val parts = PATH_PART.findAll(path).map { it.value }.toList()
                val drawnParts = PATH_PART.findAll(stroke.path).map { it.value }.toList()
                assertEquals("$literal $path", parts.size, drawnParts.size)
                parts.zip(drawnParts).forEach { (expected, actual) ->
                    if (expected[0].isLetter()) {
                        assertEquals(expected, actual)
                    } else {
                        assertEquals("$literal $path", expected.toDouble(), actual.toDouble(), 0.0051)
                    }
                }
            }
            assertTrue(drawn.all { it.median.isEmpty() })
        }
    }

    @Test
    fun aCharacterThatIsNotInTheFileHasNoStrokes() {
        for (missing in listOf("", "a", "あ", "一二", "𠀀")) {
            assertNull(missing, HanziDictionary.strokes(missing))
            assertTrue(missing, KanjiDictionary.strokes(missing).isEmpty())
        }
        // A character outside the basic plane is one character, though two Chars.
        assertEquals(5, KanjiDictionary.strokes("𠮟").size)
    }

    private companion object {
        val PATH_PART = Regex("[A-Za-z]|-?\\d*\\.?\\d+")
    }
}
