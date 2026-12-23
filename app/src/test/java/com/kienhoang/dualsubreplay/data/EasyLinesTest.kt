package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Word learning → Hide translation on easy lines. */
class EasyLinesTest {
    private companion object {
        const val A1 = 1
        const val B1 = 3
        const val B2 = 4
        val analyzer by lazy { EnglishAnalyzer(LearnerData.open("en-pos.zip").use(OpenNlpPosTagger::load), loadEnglishLexicon()) }
    }

    private fun easy(
        line: String,
        level: Int?,
        words: LearnerWords = LearnerWords(),
    ) = isEasyLine(line, englishWords(analyzer, line), "en", level, words) { token, _ ->
        englishWordLevel(analyzer.lexicon, token)?.let { LearnerWordLevel(it.code, it.ordinal + 1) }
    }

    @Test
    fun aLineIsAsHardAsItsHardestWord() {
        assertTrue(easy("I want to go home.", B1))
        assertTrue(easy("This is my house.", A1))
        assertFalse(easy("I want to go to the abandoned house.", A1))
        assertFalse(easy("The proletariat went home.", B2))
    }

    @Test
    fun contractionsAndSpokenWordsAreNotHard() {
        assertTrue(easy("I can't go home.", B1))
        assertTrue(easy("It\u2019s my house, and we're here.", B1))
        assertTrue(easy("Oh, I'm gonna go home.", B1))
    }

    @Test
    fun aNameInsideALineIsNotHard() {
        assertTrue(easy("I want to go home with Priya.", B1))
        // The first word always has a capital, so it can't show a name.
        assertFalse(easy("Priya went home.", B1))
    }

    @Test
    fun theLearnersOwnWordsComeBeforeTheLevel() {
        val house = LearnerWords(learning = setOf("house"))
        assertFalse(easy("This is my house.", B2, house))
        assertTrue(easy("The proletariat went home.", B2, LearnerWords(known = setOf("proletariat"))))
        assertTrue(easy("The proletariat went home.", B2, LearnerWords(ignored = setOf("proletariat"))))
    }

    @Test
    fun withoutALevelOnlyKnownWordsCount() {
        assertFalse(easy("Good morning", null))
        assertFalse(easy("Good morning", null, LearnerWords(known = setOf("good"))))
        assertTrue(easy("Good morning", null, LearnerWords(known = setOf("good", "morning"))))
    }

    @Test
    fun aLineWithoutWordsKeepsItsTranslation() {
        assertFalse(easy("♪ ♪", B2))
        assertFalse(easy("", B2))
        assertFalse(easy("12:30", B2))
    }

    @Test
    fun aLanguageWithoutLevelsGoesByKnownWords() {
        val tokens = listOf(AnalyzedToken("猫", 0, 1, PartOfSpeech.NOUN), AnalyzedToken("が", 1, 2, PartOfSpeech.PARTICLE))
        val noLevels = { _: AnalyzedToken, _: String? -> null }
        assertFalse(isEasyLine("猫が", tokens, "ja", B2, LearnerWords(), noLevels))
        assertTrue(isEasyLine("猫が", tokens, "ja", B2, LearnerWords(known = setOf("猫")), noLevels))
    }
}
