package com.kienhoang.dualsubreplay.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTranscriptLinesTest {
    @Test
    fun finishedSentencesAreHandedOutOnceEach() {
        val lines = LiveTranscriptAssembler()
        lines.interim("Good morning everyone. Today we")
        assertEquals(emptyList<String>(), lines.takeSentences())
        lines.final("Good morning everyone. Today we")
        assertEquals(listOf("Good morning everyone."), lines.takeSentences())
        assertEquals(emptyList<String>(), lines.takeSentences())
        lines.final("Good morning everyone. Today we talk about chips. Then questions?")
        assertEquals(listOf("Today we talk about chips.", "Then questions?"), lines.takeSentences())
    }

    @Test
    fun aLongSentenceIsCutAfterTheWordLimit() {
        val lines = LiveTranscriptAssembler(maxWords = 4)
        lines.final("one two three four five six")
        assertEquals(listOf("one two three four"), lines.takeSentences())
        lines.final("seven.")
        assertEquals(listOf("five six seven."), lines.takeSentences())
    }

    @Test
    fun theEndOfATurnHandsOutWhatIsLeft() {
        val lines = LiveTranscriptAssembler()
        lines.final("It works. And then")
        assertEquals(listOf("It works."), lines.takeSentences())
        lines.interim("we stop. Thanks")
        assertEquals(listOf("And then we stop.", "Thanks"), lines.takeRest())
        assertEquals(emptyList<String>(), lines.takeRest())
        lines.turnDone()
        lines.final("Next turn.")
        assertEquals(listOf("Next turn."), lines.takeSentences())
    }

    @Test
    fun aTurnThatComesAllAtOnceIsStillCutIntoSentences() {
        val lines = LiveTranscriptAssembler()
        lines.interim("22% of your revenue, is that not material? Senator, we changed our disclosure. Singapore is small.")
        assertEquals(
            listOf("22% of your revenue, is that not material?", "Senator, we changed our disclosure.", "Singapore is small."),
            lines.takeRest(),
        )
    }

    @Test
    fun liveTranslatePairsEachSentenceOnceItHasEndedOnBothSides() {
        val pairs = LiveTranslationPairer()
        pairs.heard("But 22% of revenue")
        pairs.heard(" is significant. Investors")
        pairs.translated("Nhưng 22% doanh thu")
        assertEquals(emptyList<Pair<String, String>>(), pairs.takePairs())
        pairs.translated(" là đáng kể.")
        // The translation's full stop could still be followed by more of the same number ("3.5"), so it waits for the next piece.
        assertEquals(emptyList<Pair<String, String>>(), pairs.takePairs())
        pairs.translated(" Nhà đầu tư")
        assertEquals(listOf("But 22% of revenue is significant." to "Nhưng 22% doanh thu là đáng kể."), pairs.takePairs())
        assertEquals("Investors", pairs.original)
        assertEquals("Nhà đầu tư", pairs.translation)
        assertEquals("Investors" to "Nhà đầu tư", pairs.takeRest())
        assertNull(pairs.takeRest())
    }

    @Test
    fun aPieceThatRepeatsTheWholeTextReplacesIt() {
        assertEquals("Hello world", growText("Hello", "Hello world"))
        assertEquals("Hello world", growText("Hello", " world"))
        assertEquals("Singapore", growText("Sing", "apore"))
    }

    @Test
    fun sentencesEndAfterClosingQuotesAndInChineseOrJapanese() {
        assertEquals(13, sentenceEnd("He said \"go.\" Then"))
        assertEquals(3, sentenceEnd("你好。我们"))
        assertNull(sentenceEnd("It costs 3.5 dollars"))
        assertNull(wordLimit("one two", 2))
        assertEquals(8, wordLimit("one two three", 2))
    }

    @Test
    fun wholeTurnFinalsAndInterimsShowEachWordOnce() {
        val lines = LiveTranscriptAssembler()
        assertEquals("Hello", lines.interim("Hello"))
        assertEquals("Hello there", lines.final("Hello there"))
        assertEquals("Hello there how", lines.interim("Hello there how"))
        assertEquals("Hello there how are", lines.interim("how are"))
        assertEquals("Hello there how are you", lines.final("Hello there how are you"))
    }

    @Test
    fun finalsThatComeInPiecesAreJoined() {
        val lines = LiveTranscriptAssembler()
        lines.final("Buenos días")
        assertEquals("Buenos días a todos", lines.final("a todos"))
        assertEquals("Buenos días a todos", lines.final("a todos"))
    }

    @Test
    fun aNewTurnStartsANewLine() {
        val lines = LiveTranscriptAssembler()
        lines.final("First turn.")
        lines.turnDone()
        assertEquals("First turn.", lines.line)
        assertEquals("Second", lines.interim("Second"))
    }

    @Test
    fun chineseAndJapaneseJoinWithoutSpaces() {
        assertEquals("今日はいい天気", joinSpoken("今日は", "いい天気"))
        assertEquals("你好世界", joinSpoken("你好", "世界"))
        assertEquals("hi there", joinSpoken("hi", "there"))
    }

    @Test
    fun aLongTurnShowsItsNewestSentences() {
        val text = "This is the first sentence. This is the second one. And this is the third."
        assertEquals("And this is the third.", lineTail(text, 30))
        assertEquals("words at the end", lineTail("many many many words at the end", 17))
    }

    @Test
    fun theScriptTellsSomeLanguages() {
        assertEquals("ko", scriptLanguage("안녕하세요"))
        assertEquals("ja", scriptLanguage("今日はいい天気"))
        assertEquals("zh", scriptLanguage("你好世界"))
        assertEquals("ru", scriptLanguage("Привет"))
        assertNull(scriptLanguage("Hola amigos"))
    }

    @Test
    fun nothingShowsBeforeAnyWords() {
        assertNull(LiveTranscriptAssembler().line)
    }

    @Test
    fun snapshotMarksWhereTentativeWordsBegin() {
        val lines = LiveTranscriptAssembler()
        lines.final("Hello there.")
        lines.interim("How are")
        val snap = lines.snapshot()!!
        assertEquals("Hello there. How are", snap.text)
        assertEquals("Hello there. ".length, snap.tentativeStart)
        lines.final("Hello there. How are you?")
        val finalized = lines.snapshot()!!
        assertEquals(finalized.text.length, finalized.tentativeStart)
    }

    @Test
    fun continuousInterimSpeechEmitsSentencesEarlyWithoutDuplicatesOnFinal() {
        val lines = LiveTranscriptAssembler()
        lines.interim("First sentence is done. Now the speaker keeps talking")
        assertEquals(listOf("First sentence is done."), lines.takeInterimSentences())
        assertEquals(emptyList<String>(), lines.takeInterimSentences())
        // When Final eventually arrives for the whole turn, the already-emitted sentence is skipped.
        lines.final("First sentence is done. Now the speaker keeps talking about news.")
        assertEquals(listOf("Now the speaker keeps talking about news."), lines.takeSentences())
    }

    @Test
    fun revisedFinalReplacesInsteadOfDuplicating() {
        val lines = LiveTranscriptAssembler()
        lines.final("DAX from Open Code")
        assertEquals("Dax from OpenCode.", lines.final("Dax from OpenCode."))
    }

    @Test
    fun nextTurnInterimStripsTrailingOverlapFromPreviousTurn() {
        val lines = LiveTranscriptAssembler()
        lines.final("It will eventually eject.")
        lines.turnDone()
        assertEquals("Theo joked about it", lines.interim("eventually eject. Theo joked about it"))
    }

    @Test
    fun liveTranslateCapsLongUnpunctuatedDisplayLines() {
        val pairs = LiveTranslationPairer(maxChars = 20, maxWords = 5)
        pairs.heard("one two three four five six seven eight")
        pairs.translated("mot hai ba bon nam sau bay tam")
        assertEquals("five six seven eight", pairs.displayOriginal)
        assertEquals("bon nam sau bay tam", pairs.displayTranslation)
        assertEquals(listOf("one two three four five" to "mot hai ba bon nam"), pairs.takePairs())
    }

    @Test
    fun wordsGeminiSaysAgainShowOnce() {
        // PR 391's screenshots (2026-12-12): "look to my to to my right" and "shareholders shareholders".
        assertEquals(
            "members that look to my right, whether it's",
            mergeSpoken("members that look to my to", "to my right, whether it's"),
        )
        assertEquals("our shareholders are happy", mergeSpoken("our shareholders", "shareholders are happy"))
        assertEquals("I went home", mergeSpoken("I went", "home"))
        assertEquals("we need to to be clear", mergeSpoken("we need to", "to be clear"))
        assertEquals("今日はいい天気", mergeSpoken("今日はい", "はいい天気"))
        val lines = LiveTranscriptAssembler()
        lines.final("members that look to my to")
        assertEquals("members that look to my right, whether it's", lines.interim("to my right, whether it's"))
    }

    @Test
    fun aSentenceCutByAShortPauseBecomesOneRow() {
        val lines = LiveTranscriptAssembler()
        val rows = mutableListOf<String>()
        val repeats = LiveSentenceDeduper()

        fun handOut(sentences: List<String>) = sentences.forEach { sentence -> repeats.accept(sentence)?.let(rows::add) }
        lines.final("Because we have 6 minutes each, I'm going to suggest that you be as")
        handOut(lines.takeSentences())
        handOut(lines.endTurn())
        assertEquals(emptyList<String>(), rows)
        assertEquals("Because we have 6 minutes each, I'm going to suggest that you be as", lines.line)
        assertEquals(
            "Because we have 6 minutes each, I'm going to suggest that you be as quick on your answers as humanly possible.",
            lines.interim("quick on your answers as humanly possible."),
        )
        lines.interim("quick on your answers as humanly possible. I will say")
        handOut(lines.takeInterimSentences())
        lines.final("quick on your answers as humanly possible. I will say this.")
        handOut(lines.takeSentences())
        handOut(lines.endTurn())
        assertEquals(
            listOf(
                "Because we have 6 minutes each, I'm going to suggest that you be as quick on your answers as humanly possible.",
                "I will say this.",
            ),
            rows,
        )
    }

    @Test
    fun wordsKeptForTheNextTurnGoOutWhenListeningEnds() {
        val lines = LiveTranscriptAssembler()
        lines.final("And then we")
        assertEquals(emptyList<String>(), lines.endTurn())
        assertEquals(listOf("And then we"), lines.takeRest())
        assertEquals(emptyList<String>(), lines.takeRest())
    }

    @Test
    fun aWholeTurnAfterKeptWordsDoesNotRepeatThem() {
        val lines = LiveTranscriptAssembler()
        lines.final("We changed our")
        lines.endTurn()
        lines.final("disclosure last year. Next")
        assertEquals(listOf("We changed our disclosure last year."), lines.takeSentences())
        lines.final("disclosure last year. Next question")
        assertEquals("We changed our disclosure last year. Next question", lines.line)
        assertEquals(listOf("Next question"), lines.takeRest())
    }

    @Test
    fun rowsNeverRepeatWordsThatJustWentOut() {
        val repeats = LiveSentenceDeduper()
        val whole = "Because we have 6 minutes each, I'm going to suggest that you be as quick on your answers as humanly possible."
        assertEquals(whole, repeats.accept(whole))
        assertNull(repeats.accept("quick on your answers as humanly possible."))
        assertEquals("I will say this.", repeats.accept("I will say this."))
        assertEquals("There are a number of members", repeats.accept("say this. There are a number of members"))
        assertEquals("Thank you.", repeats.accept("Thank you."))
        assertNull(repeats.accept("Thank you."))
        // Gemini Live Translate's rows keep their words, so they still match their translation.
        assertEquals("members are here today", repeats.accept("members are here today", trimStart = false))
    }
}
