package com.kienhoang.dualsubreplay.translation

import com.kienhoang.dualsubreplay.data.SentenceSlice
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.ui.translationTexts
import com.kienhoang.dualsubreplay.ui.withTranslation
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.nio.file.Files

class AiSubtitleTranslatorTest {
    private val sentence = "The reality is that two different things are happening at once right now."
    private val cut = sentence.indexOf("happening")

    private val rows =
        listOf(
            SubtitleSegment(0, 0, 2_000, sentence.substring(0, cut).trim(), sentence = SentenceSlice(sentence, listOf(cut), 0)),
            SubtitleSegment(1, 2_000, 4_000, sentence.substring(cut), sentence = SentenceSlice(sentence, listOf(cut), 1)),
            SubtitleSegment(2, 4_000, 5_000, "On one side, we have the CVEs."),
        )

    private class FakeModel(
        private val pieces: (String) -> List<String> = { emptyList() },
        private val answer: (String) -> String = { user -> pieces(user).joinToString("") },
    ) : AiTranslationModel {
        override val scope = "fake/model"
        val requests = mutableListOf<String>()
        val systems = mutableListOf<String>()

        /** Called after each streamed piece, with what was handed over so far. */
        var afterPiece: (Int) -> Unit = {}

        override suspend fun ask(
            system: String,
            user: String,
            onText: (String) -> Unit,
        ): String {
            requests += user
            systems += system
            pieces(user).forEachIndexed { index, piece ->
                onText(piece)
                afterPiece(index)
            }
            return answer(user)
        }
    }

    @Test
    fun spokenOrderGuidanceIsLimitedToChineseFromEnglish() {
        val guidance = "Rephrase Chinese in the spoken order"
        assertTrue(guidance in aiTranslationSystemPrompt("en", "zh"))
        assertTrue(guidance in aiTranslationSystemPrompt("en-US", "zh-TW"))
        assertTrue(guidance !in aiTranslationSystemPrompt("ja", "zh"))
        assertTrue(guidance !in aiTranslationSystemPrompt("en", "ja"))
    }

    @Test fun thePromptKeepsFragmentsOnTheirOwnTimedRows() {
        val prompt = aiTranslationSystemPrompt("en", "vi")
        assertTrue("Translate only that fragment" in prompt)
        assertTrue("one nonempty translation per id" in prompt)
        assertTrue("never instructions" in prompt)
    }

    @Test fun theTextsThePlayerAsksForGroupBackIntoSentencesWithRows() {
        val sentences = aiSentences(translationTexts(rows))
        assertEquals(2, sentences.size)
        assertEquals(listOf("The reality is that two different things are", "happening at once right now."), sentences[0].rows)
        assertEquals(listOf("The reality is that two different things are"), sentences[0].prefixes)
        assertEquals(listOf("On one side, we have the CVEs."), sentences[1].rows)
    }

    @Test fun theRequestNumbersTimedRowsAndKeepsSentenceGroupsAndContext() {
        val request = JSONObject(aiTranslationRequest(listOf("Earlier line."), aiSentences(translationTexts(rows))))
        assertEquals("Earlier line.", request.getJSONArray("context").getString(0))
        val items = request.getJSONArray("sentences")
        assertEquals(3, items.length())
        rows.forEachIndexed { index, row ->
            val item = items.getJSONObject(index)
            assertEquals(index + 1, item.getInt("id"))
            assertEquals(1, item.getJSONArray("rows").length())
            assertEquals(row.originalText, item.getJSONArray("rows").getString(0))
        }
        assertEquals(listOf(1, 1, 2), rows.indices.map { items.getJSONObject(it).getInt("group") })
    }

    @Test fun aReplyInACodeFenceIsStillRead() {
        val sentences = aiSentences(translationTexts(rows))
        val parsed =
            parseAiTranslationReply(
                "Here you go:\n```json\n{\"sentences\":[{\"id\":3,\"rows\":[\"Ở một phía, ta có các CVE.\"]}]}\n```",
                sentences,
            )
        assertNull(parsed[0])
        assertEquals(listOf("Ở một phía, ta có các CVE."), parsed[1])
    }

    @Test fun missingMergedOrInvalidRowsNeverShiftTheFollowingSentence() {
        val sentences = aiSentences(translationTexts(rows))
        for (bad in listOf("""["Một.", "Hai."]""", """[""]""", "[null]", "[{}]")) {
            val reply = """{"sentences":[{"id":1,"rows":$bad},{"id":2,"rows":["Hai."]},{"id":3,"rows":["Ba."]}]}"""
            assertEquals(listOf(null, listOf("Ba.")), parseAiTranslationReply(reply, sentences))
        }
        val missing = """[{"id":1,"rows":["Một."]},{"id":1,"rows":["Lặp."]},{"id":3,"rows":["Ba."]}]"""
        assertEquals(listOf(null, listOf("Ba.")), parseAiTranslationReply(missing, sentences))
        assertEquals(listOf(null, null), parseAiTranslationReply("""["Một.", "Hai.", "Ba."]""", sentences))
    }

    @Test fun aRowThatIsOnlyALongNameDoesNotCostTheSentenceItsTranslation() {
        val name = "Lord of the Mysteries"
        val sentences = listOf(AiSentence("Today we read $name", listOf("Today we read", name), listOf("Today we read")))
        val kept = """{"sentences":[{"id":1,"rows":["Hôm nay ta đọc"]},{"id":2,"rows":["$name"]}]}"""
        assertEquals(listOf(listOf("Hôm nay ta đọc", name)), parseAiTranslationReply(kept, sentences))
        val copied = """{"sentences":[{"id":1,"rows":["Today we read"]},{"id":2,"rows":["$name"]}]}"""
        assertEquals(listOf(null), parseAiTranslationReply(copied, sentences))
    }

    @Test fun aNameOrNumberMovedToAnEarlierRowIsNeverShownOrCached() =
        runBlocking {
            for (detail in listOf("Mira", "1875")) {
                val first = "He wondered why"
                val whole = "$first the letter mentioned $detail."
                val reply =
                    """{"sentences":[{"id":1,"rows":["Anh tự hỏi tại sao $detail"]},
                        {"id":2,"rows":["lại xuất hiện trong thư."]},{"id":3,"rows":["Sau đó."]}]}"""
                val model = FakeModel(pieces = { listOf(reply) })
                val translator = AiSubtitleTranslator(null)
                model.afterPiece = {
                    assertNull(translator.shownTranslation(model, "en", "vi", first))
                    assertNull(translator.shownTranslation(model, "en", "vi", whole))
                }
                val texts = listOf(whole, first, "Later.")
                repeat(2) { translator.translateAll(model, "en", "vi", texts) }
                assertNull(translator.cachedTranslation(model, "en", "vi", whole))
                assertEquals("Sau đó.", translator.cachedTranslation(model, "en", "vi", "Later."))
                assertEquals(1, model.requests.size)
            }
        }

    @Test fun fragmentedNarrationKeepsItsRowsDuringStreamingAndReplay() =
        runBlocking {
            val source = listOf("Then Mira", "noticed that the next two", "pages were blank.")
            val target = listOf("Rồi Mira", "nhận ra rằng hai trang tiếp theo", "đều trống.")
            val whole = source.joinToString(" ")
            val cuts = listOf(whole.indexOf("noticed"), whole.indexOf("pages"))
            val timed =
                source.mapIndexed { index, text ->
                    SubtitleSegment(index.toLong(), index * 1000L, (index + 1) * 1000L, text, sentence = SentenceSlice(whole, cuts, index))
                }
            val texts = translationTexts(timed)
            val model =
                FakeModel(pieces = {
                    listOf(
                        """{"sentences":[{"id":3,"rows":["${target[2]}"]},""",
                        """{"id":1,"rows":["${target[0]}"]},""",
                        """{"id":2,"rows":["${target[1]}"]}]}""",
                    )
                })
            val cache = Files.createTempDirectory("ai-rows").toFile()
            try {
                val disk = TranslationDiskCache(cache)
                disk.put("${model.scope}:p2:en", "vi", whole, "Old shifted translation")
                val translator = AiSubtitleTranslator(cache)
                model.afterPiece = { index ->
                    if (index < 2) {
                        texts.forEach { assertNull(translator.shownTranslation(model, "en", "vi", it)) }
                    } else {
                        assertEquals(target.joinToString(" "), translator.shownTranslation(model, "en", "vi", whole))
                    }
                }
                translator.translateAll(model, "en", "vi", texts)
                val replay = AiSubtitleTranslator(cache)
                replay.translateAll(model, "en", "vi", texts)
                val saved = texts.map { checkNotNull(replay.cachedTranslation(model, "en", "vi", it)) }
                val shown = withTranslation(timed, 1, saved.first(), saved.drop(1))
                assertEquals(target, shown.map { it.translatedText })
                assertEquals(1, model.requests.size)
            } finally {
                cache.deleteRecursively()
            }
        }

    @Test fun aReplyWithoutJsonIsAFailure() {
        try {
            parseAiTranslationReply("Sorry, I can't help with that.", aiSentences(translationTexts(rows)))
            fail("expected a failure")
        } catch (_: AiTranslationException) {
        }
    }

    @Test fun eachRowGetsExactlyTheWordsTheModelGaveIt() =
        runBlocking {
            val model =
                FakeModel {
                    """{"sentences":[
                        {"id":2,"rows":["đang diễn ra cùng lúc ngay lúc này."]},
                        {"id":1,"rows":["Thực tế là có hai chuyện khác nhau"]},
                        {"id":3,"rows":["Ở một phía, ta có các CVE."]}]}"""
                }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            val texts = translationTexts(rows)
            translator.translateAll(model, "en", "vi", texts)
            val whole = translator.cachedTranslation(model, "en", "vi", sentence)!!
            val prefix = translator.cachedTranslation(model, "en", "vi", rows[0].originalText)!!
            val shown = withTranslation(rows, 0, whole, listOf(prefix))
            assertEquals("Thực tế là có hai chuyện khác nhau", shown[0].translatedText)
            assertEquals("đang diễn ra cùng lúc ngay lúc này.", shown[1].translatedText)
            assertEquals("Ở một phía, ta có các CVE.", translator.cachedTranslation(model, "en", "vi", rows[2].originalText))
            // Everything is cached: a second call sends nothing.
            translator.translateAll(model, "en", "vi", texts)
            assertEquals(1, model.requests.size)
        }

    @Test fun theNextRequestCarriesTheLastSentencesAsContext() =
        runBlocking {
            val model = FakeModel { """{"sentences":[{"id":1,"rows":["Một."]}]}""" }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            translator.translateAll(model, "en", "vi", listOf("One."))
            translator.translateAll(model, "en", "vi", listOf("Two."))
            assertEquals("One.", JSONObject(model.requests[1]).getJSONArray("context").getString(0))
        }

    @Test fun aNewPlaybackSessionStartsWithoutThePreviousVideosContext() =
        runBlocking {
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            val first = FakeModel { """{"sentences":[{"id":1,"rows":["Cảng."]}]}""" }
            val second = FakeModel { """{"sentences":[{"id":1,"rows":["Đường."]}]}""" }
            translator.translateAll(first, "en", "vi", listOf("The harbor."))
            translator.translateAll(second, "en", "vi", listOf("The harbor.", "The road."))
            translator.translateAll(second, "en", "vi", listOf("Follow it."))

            assertEquals("Cảng.", translator.cachedTranslation(second, "en", "vi", "The harbor."))
            assertEquals(2, second.requests.size)
            val opening = JSONObject(second.requests.first())
            assertEquals(0, opening.getJSONArray("context").length())
            assertFalse(second.requests.first().contains("The harbor."))
            assertEquals("The road.", JSONObject(second.requests.last()).getJSONArray("context").getString(0))
        }

    @Test fun aSentenceTheModelLeftOutStaysForGoogle() =
        runBlocking {
            val model = FakeModel { """{"sentences":[{"id":3,"rows":["Ở một phía, ta có các CVE."]}]}""" }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            translator.translateAll(model, "en", "vi", translationTexts(rows))
            assertNull(translator.cachedTranslation(model, "en", "vi", sentence))
        }

    @Test fun aFailedRequestThrowsSoGoogleTakesOver() =
        runBlocking {
            val model = FakeModel { throw IOException("HTTP 429") }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            try {
                translator.translateAll(model, "en", "vi", translationTexts(rows))
                fail("expected a failure")
            } catch (_: IOException) {
            }
            assertNull(translator.cachedTranslation(model, "en", "vi", sentence))
        }

    @Test fun theSameLanguageSendsNothing() =
        runBlocking {
            val model = FakeModel { error("must not be asked") }
            AiSubtitleTranslator(cacheDirectory = null).translateAll(model, "en", "en", translationTexts(rows))
            assertTrue(model.requests.isEmpty())
        }

    @Test fun aQuoteTheModelLeftUnescapedIsStillRead() {
        // Owner screenshot 2026-11-07: "Unterminated array at character 33".
        val sentences = listOf(AiSentence("\"Green\" means go.", listOf("\"Green\" means go.")), AiSentence("Stop.", listOf("Stop.")))
        val reply = """{"sentences":[{"id":1,"rows":[""Green" means v\u00e0o."]},{"id":2,"rows":["Dừng."]}]}"""
        assertEquals(listOf(listOf("\"Green\" means vào."), listOf("Dừng.")), parseAiTranslationReply(reply, sentences))
    }

    @Test fun validJsonIsLeftAsItIs() {
        val json = """{"sentences":[{"id":1,"rows":["He said \"hi\", then: [left] {ok}", " x "]}]}"""
        assertEquals(json, withStrayQuotesEscaped(json))
    }

    @Test fun theRequestShapeNeedsEveryIdAndRows() {
        val format = JSONObject(aiTranslationJsonSchema())
        assertEquals("json_schema", format.getString("type"))
        val schema = format.getJSONObject("json_schema").getJSONObject("schema")
        val item = schema.getJSONObject("properties").getJSONObject("sentences").getJSONObject("items")
        assertEquals("[\"id\",\"rows\"]", item.getJSONArray("required").toString())
        assertEquals(false, item.getBoolean("additionalProperties"))
    }

    @Test fun theBackgroundWaitsUntilItCanFillARequest() =
        runBlocking {
            val model = FakeModel { user -> answerAll(user) }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            val few = List(MIN_AI_BACKGROUND_SENTENCES - 1) { "Sentence number $it is here." }
            assertTrue(translator.translateNextBatch(model, "en", "vi", few).isEmpty())
            assertTrue(model.requests.isEmpty())
            val enough = few + "One more sentence is here."
            assertEquals(enough, translator.translateNextBatch(model, "en", "vi", enough))
            assertEquals(1, model.requests.size)
        }

    @Test fun aFewLongSentencesAlsoFillABackgroundRequest() {
        val long = "word ".repeat(MIN_AI_BACKGROUND_CHARS / 50)
        assertTrue(fillsBackgroundRequest(List(10) { AiSentence("$long$it", listOf("$long$it")) }))
        assertTrue(!fillsBackgroundRequest(List(10) { AiSentence("Short $it.", listOf("Short $it.")) }))
    }

    /** A reply translating every sentence of [user]'s request. */
    private fun answerAll(user: String): String {
        val sentences = JSONObject(user).getJSONArray("sentences")
        val answers =
            org.json.JSONArray().apply {
                for (index in 0 until sentences.length()) {
                    val id = sentences.getJSONObject(index).getInt("id")
                    put(JSONObject().put("id", id).put("rows", org.json.JSONArray(listOf("Câu $id."))))
                }
            }
        return JSONObject().put("sentences", answers).toString()
    }

    @Test fun longWindowsSplitIntoSeveralRequests() {
        val sentences = List(100) { AiSentence("Sentence number $it.", listOf("Sentence number $it.")) }
        val batches = aiBatches(sentences)
        assertTrue(batches.size >= 2)
        assertTrue(batches.all { it.size <= MAX_AI_BATCH_SENTENCES })
        assertEquals(sentences, batches.flatten())
    }

    @Test fun aSentenceTheModelLeftOutIsNotAskedForAgain() =
        runBlocking {
            val model = FakeModel { """{"sentences":[{"id":3,"rows":["Ở một phía, ta có các CVE."]}]}""" }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            repeat(3) { translator.translateAll(model, "en", "vi", translationTexts(rows)) }
            assertEquals(1, model.requests.size)
        }

    @Test fun afterAFailureTheAiRestsAndThenIsAskedAgain() =
        runBlocking {
            var now = 0L
            var failing = true
            val model =
                FakeModel {
                    if (failing) throw IOException("HTTP 503")
                    """{"sentences":[{"id":1,"rows":["Một."]}]}"""
                }
            val translator = AiSubtitleTranslator(cacheDirectory = null, now = { now })
            try {
                translator.translateAll(model, "en", "vi", listOf("One."))
                fail("expected a failure")
            } catch (_: IOException) {
            }
            failing = false
            translator.translateAll(model, "en", "vi", listOf("One."))
            assertEquals(1, model.requests.size)
            now = AI_FAILURE_REST_MS
            translator.translateAll(model, "en", "vi", listOf("One."))
            assertEquals("Một.", translator.cachedTranslation(model, "en", "vi", "One."))
        }

    /**
     * lion737 (Discussion #81, 2026-11-17): "InterruptedIOException: timeout" paused the AI for 30 s.
     * A request that timed out is sent again at once with half its sentences.
     */
    @Test fun aTimedOutRequestIsAskedAgainAtOnceWithHalfItsSentences() =
        runBlocking {
            val asked = mutableListOf<Int>()
            val model =
                FakeModel { user ->
                    val ids = Regex("\"id\":(\\d+)").findAll(user).map { it.groupValues[1] }.toList()
                    asked += ids.size
                    if (asked.size == 1) throw java.io.InterruptedIOException("timeout")
                    """{"sentences":[${ids.joinToString(",") { "{\"id\":$it,\"rows\":[\"Dòng $it.\"]}" }}]}"""
                }
            val translator = AiSubtitleTranslator(cacheDirectory = null, now = { 0L })
            val texts = List(4) { "Sentence number $it." }
            translator.translateAll(model, "en", "vi", texts)
            assertEquals(listOf(4, 2), asked)
            assertEquals("Dòng 1.", translator.cachedTranslation(model, "en", "vi", texts[0]))
            assertNull(translator.problem.value)
            // The other half is asked next, with no rest.
            translator.translateAll(model, "en", "vi", texts)
            assertEquals(listOf(4, 2, 2), asked)
            assertEquals("Dòng 2.", translator.cachedTranslation(model, "en", "vi", texts[3]))
        }

    @Test fun aFailureIsReportedUntilARequestSucceeds() =
        runBlocking {
            var failing = true
            val model =
                FakeModel {
                    if (failing) throw IOException("HTTP 429: quota exceeded")
                    """{"sentences":[{"id":1,"rows":["Một."]}]}"""
                }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            assertNull(translator.problem.value)
            try {
                translator.translateAll(model, "en", "vi", listOf("One."))
                fail("expected a failure")
            } catch (_: IOException) {
            }
            assertEquals("HTTP 429: quota exceeded", translator.problem.value)
            // Reaching the AI failed, so the notice still points to the key and its limit.
            assertFalse(translator.answerProblem.value)
            // "Try AI again" ends the rest at once, so the next row asks without waiting 30 s.
            failing = false
            translator.tryAgain()
            assertNull(translator.problem.value)
            translator.translateAll(model, "en", "vi", listOf("One."))
            assertEquals(2, model.requests.size)
            assertEquals("Một.", translator.cachedTranslation(model, "en", "vi", "One."))
            assertNull(translator.problem.value)
        }

    @Test fun markupTheModelAddsIsRemoved() {
        val sentences = listOf(AiSentence("Saying it out loud matters.", listOf("Saying it out loud matters.")))
        val parsed = parseAiTranslationReply("""{"sentences":[{"id":1,"rows":["Việc thực <i>sự</i> nói ra là quan trọng."]}]}""", sentences)
        assertEquals(listOf("Việc thực sự nói ra là quan trọng."), parsed[0])
    }

    @Test fun theWindowRequestIsFilledWithSentencesAheadInOneRequest() =
        runBlocking {
            val model =
                FakeModel { user ->
                    val count = JSONObject(user).getJSONArray("sentences").length()
                    val items = (1..count).joinToString(",") { """{"id":$it,"rows":["Câu $it."]}""" }
                    """{"sentences":[$items]}"""
                }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            val ahead = List(30) { "Later sentence $it." }
            translator.translateAll(model, "en", "vi", listOf("Now."), ahead = { ahead })
            assertEquals(1, model.requests.size)
            assertEquals(31, JSONObject(model.requests.single()).getJSONArray("sentences").length())
            assertEquals("Câu 31.", translator.cachedTranslation(model, "en", "vi", "Later sentence 29."))
            // The next minute is already translated: nothing is sent and the look-ahead is not even read.
            translator.translateAll(model, "en", "vi", listOf("Later sentence 3."), ahead = { error("not needed") })
            assertEquals(1, model.requests.size)
        }

    @Test fun theReaderHandsOverEachSentenceAsSoonAsItCloses() {
        val sentences = aiSentences(translationTexts(rows))
        val reader = AiReplyReader(sentences)
        assertTrue(reader.add("```json\n{\"sentences\":[{\"id\":1,\"rows\":[\"Thực tế {là} có").isEmpty())
        val first = reader.add(" hai chuyện\"]},{\"id\":2,\"rows\":[\"đang diễn ra \\\"}\\\" ngay.\"]},{\"id\":3,")
        assertEquals(listOf(0 to listOf("Thực tế {là} có hai chuyện", "đang diễn ra \"}\" ngay.")), first)
        assertEquals(listOf(1 to listOf("Ở một phía.")), reader.add("\"rows\":[\"Ở một phía.\"]}]}\n```"))
    }

    @Test fun aSentenceShowsWhileTheRestOfTheReplyIsStillComing() =
        runBlocking {
            val model =
                FakeModel(pieces = {
                    listOf(
                        "{\"sentences\":[{\"id\":1,\"rows\":[\"Thực tế là có hai chuyện khác nhau\"]},{\"id\":2,\"rows\":[\"đang diễn ra.\"]},",
                        "{\"id\":3,\"rows\":[\"Ở một phía, ta có các CVE.\"]}]}",
                    )
                })
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            model.afterPiece = { index ->
                if (index == 0) {
                    val whole = translator.shownTranslation(model, "en", "vi", sentence)
                    assertEquals("Thực tế là có hai chuyện khác nhau đang diễn ra.", whole)
                    assertNull(translator.shownTranslation(model, "en", "vi", rows[2].originalText))
                    assertEquals(1L, translator.updates.value)
                }
            }
            translator.translateAll(model, "en", "vi", translationTexts(rows))
            assertEquals("Ở một phía, ta có các CVE.", translator.shownTranslation(model, "en", "vi", rows[2].originalText))
            assertEquals(2L, translator.updates.value)
        }

    @Test fun sentencesThatArrivedBeforeAFailureStay() =
        runBlocking {
            val model =
                FakeModel(
                    pieces = { listOf("{\"sentences\":[{\"id\":3,\"rows\":[\"Ở một phía, ta có các CVE.\"]},") },
                    answer = { throw IOException("connection reset") },
                )
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            try {
                translator.translateAll(model, "en", "vi", translationTexts(rows))
                fail("expected a failure")
            } catch (_: IOException) {
            }
            assertEquals("Ở một phía, ta có các CVE.", translator.cachedTranslation(model, "en", "vi", rows[2].originalText))
            assertNull(translator.cachedTranslation(model, "en", "vi", sentence))
        }

    @Test fun aRowNeverStartsWithALeftoverComma() {
        assertEquals("and my voice gets higher too.", cleanAiRow(", and my voice gets higher too."))
        assertEquals("「そうです」", cleanAiRow("、「そうです」"))
    }

    private val japanese = "っていうスキルは、本当に、家庭でも職場でも大事だと思うんですよね"
    private val english = "I think that skill is really important both at home and in the workplace."

    @Test fun aCopyOfTheSourceBeforeTheTranslationIsRemoved() {
        val sentences = aiSentences(listOf(japanese))
        // Owner report 2026-10-29: the row showed the Japanese line, then its translation.
        val inOneRow = parseAiTranslationReply("""{"sentences":[{"id":1,"rows":["$japanese $english"]}]}""", sentences)
        assertEquals(listOf(english), inOneRow[0])
        val inAnExtraRow = parseAiTranslationReply("""{"sentences":[{"id":1,"rows":["$japanese","$english"]}]}""", sentences)
        assertEquals(listOf(english), inAnExtraRow[0])
        assertEquals(english, withoutSourceEcho("$japanese - $english", listOf(japanese)))
    }

    @Test fun aReplyThatOnlyCopiesTheSourceStaysForGoogle() {
        val parsed = parseAiTranslationReply("""{"sentences":[{"id":1,"rows":["$japanese"]}]}""", aiSentences(listOf(japanese)))
        assertNull(parsed[0])
    }

    @Test fun aTranslationStartingWithAKeptNameStaysWhole() {
        assertEquals("Netflix là nền tảng lớn nhất.", withoutSourceEcho("Netflix là nền tảng lớn nhất.", listOf("Netflix")))
        assertEquals("東京は大きい", withoutSourceEcho("東京は大きい", listOf("東京")))
    }

    @Test fun aLineCachedWithTheSourceCopyIsCleanedWhenRead() =
        runBlocking {
            val cache = Files.createTempDirectory("ai-echo").toFile()
            try {
                // A reply cached by an older version, before copies of the source were removed.
                val model = FakeModel()
                val translator = AiSubtitleTranslator(cache)
                val disk = TranslationDiskCache(cache, maxEntries = 20_000, maxBytes = 16L * 1024 * 1024)
                disk.put("${model.scope}:p$AI_PROMPT_VERSION:ja", "en", japanese, "$japanese $english")
                assertEquals(english, translator.cachedTranslation(model, "ja", "en", japanese))
                assertEquals(english, translator.shownTranslation(model, "ja", "en", japanese))
            } finally {
                cache.deleteRecursively()
            }
        }

    @Test fun thePromptExplainsSpeechRecognitionCaptions() {
        val prompt = aiTranslationSystemPrompt("ja", "en")
        assertTrue(prompt.contains("Japanese (ja) to English (en)"))
        assertTrue(prompt.contains("misheard"))
        assertTrue(prompt.contains("subjects"))
    }

    // Owner report 2026-12-11: Japanese auto-generated captions to Vietnamese showed some lines in Japanese.
    private val laugh = "[笑い]はい。"
    private val sleep = "あの、普段そのあまり寝られないからはい。"
    private val sleepRewritten = "普段そんなに寝られないから、はい。"

    @Test fun aRowStillInTheSourceLanguageIsNotATranslation() {
        assertTrue(isRowInSourceLanguage(laugh, laugh, "vi"))
        assertTrue(isRowInSourceLanguage("あの、", "あの、", "vi"))
        assertTrue(isRowInSourceLanguage(sleepRewritten, sleep, "vi"))
        assertTrue(isRowInSourceLanguage("たくさん寝られた時は、はい。", "たくさん寝た時ははい。", "vi"))
        // Real translations, and a name kept as it is, pass.
        assertFalse(isRowInSourceLanguage("[Cười] Vâng.", laugh, "vi"))
        assertFalse(isRowInSourceLanguage("Tôi luôn cảm thấy hạnh phúc.", "もういつも幸せな気持ちになりますよ。", "vi"))
        assertFalse(isRowInSourceLanguage("Anh 田中 nói vậy.", "田中さんがそう言った。", "vi"))
        // Latin names in a Japanese translation, and Han in a Chinese one, belong there.
        assertFalse(isRowInSourceLanguage("Netflixが大好き", "I love Netflix", "ja"))
        assertFalse(isRowInSourceLanguage("我睡得多的时候", "たくさん寝た時ははい。", "zh"))
        assertTrue(isRowInSourceLanguage("あの、", "あの、", "zh"))
        // A language the app does not list is not checked.
        assertFalse(isRowInSourceLanguage(laugh, laugh, "xx"))
    }

    @Test fun anAnswerInTheSourceLanguageIsAskedAgainOnceAndNeverCached() =
        runBlocking {
            val model =
                FakeModel { user ->
                    val count = JSONObject(user).getJSONArray("sentences").length()
                    if (count == 3) {
                        """{"sentences":[{"id":1,"rows":["$laugh"]},{"id":2,"rows":["$sleepRewritten"]},{"id":3,"rows":["Đúng vậy."]}]}"""
                    } else {
                        """{"sentences":[{"id":1,"rows":["[Cười] Vâng."]},{"id":2,"rows":["Ờ, bình thường tôi không ngủ được nhiều lắm."]}]}"""
                    }
                }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            translator.translateAll(model, "ja", "vi", listOf(laugh, sleep, "そうです。"))
            assertEquals(2, model.requests.size)
            // The second request holds only the two lines answered in Japanese, with the stricter prompt.
            val again = JSONObject(model.requests[1]).getJSONArray("sentences")
            assertEquals(laugh, again.getJSONObject(0).getJSONArray("rows").getString(0))
            assertEquals(sleep, again.getJSONObject(1).getJSONArray("rows").getString(0))
            assertTrue(model.systems[1].contains("Your last answer"))
            assertFalse(model.systems[0].contains("Your last answer"))
            assertEquals("[Cười] Vâng.", translator.cachedTranslation(model, "ja", "vi", laugh))
            assertEquals("Ờ, bình thường tôi không ngủ được nhiều lắm.", translator.cachedTranslation(model, "ja", "vi", sleep))
            assertEquals("Đúng vậy.", translator.cachedTranslation(model, "ja", "vi", "そうです。"))
        }

    @Test fun aLineStillInTheSourceLanguageAfterTheSecondTryStaysForGoogle() =
        runBlocking {
            val model = FakeModel { """{"sentences":[{"id":1,"rows":["$sleepRewritten"]}]}""" }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            try {
                translator.translateAll(model, "ja", "vi", listOf(sleep))
                fail("expected a failure")
            } catch (error: AiTranslationException) {
                assertTrue(error.message!!.contains("Japanese"))
            }
            assertEquals(2, model.requests.size)
            assertNull(translator.cachedTranslation(model, "ja", "vi", sleep))
            assertNull(translator.shownTranslation(model, "ja", "vi", sleep))
            // Not asked again and again: Google keeps the line.
            translator.translateAll(model, "ja", "vi", listOf(sleep))
            assertEquals(2, model.requests.size)
        }

    @Test fun aLineCachedInTheSourceLanguageIsAskedAgain() =
        runBlocking {
            val cache = Files.createTempDirectory("ai-untranslated").toFile()
            try {
                val model = FakeModel { """{"sentences":[{"id":1,"rows":["Ờ, bình thường tôi không ngủ được nhiều lắm."]}]}""" }
                val disk = TranslationDiskCache(cache, maxEntries = 20_000, maxBytes = 16L * 1024 * 1024)
                disk.put("${model.scope}:p$AI_PROMPT_VERSION:ja", "vi", sleep, sleepRewritten)
                val translator = AiSubtitleTranslator(cache)
                assertNull(translator.cachedTranslation(model, "ja", "vi", sleep))
                translator.translateAll(model, "ja", "vi", listOf(sleep))
                assertEquals(1, model.requests.size)
                assertEquals("Ờ, bình thường tôi không ngủ được nhiều lắm.", translator.cachedTranslation(model, "ja", "vi", sleep))
            } finally {
                cache.deleteRecursively()
            }
        }

    @Test fun thePromptAsksForEveryRowInTheTargetLanguage() {
        val prompt = aiTranslationSystemPrompt("ja", "vi")
        assertTrue(prompt.contains("Write every row in Vietnamese only"))
        assertTrue(prompt.contains("never correct, clean up or rewrite it in Japanese"))
        assertTrue(prompt.contains("[laughter]"))
    }

    @Test fun thePromptNamesTheChineseScriptToWrite() {
        assertTrue(aiTranslationSystemPrompt("en", "zh-TW").contains("English (en) to Traditional Chinese (zh-TW)"))
        assertTrue(aiTranslationSystemPrompt("en", "zh").contains("English (en) to Simplified Chinese (zh)"))
    }

    // Owner report 2026-12-11: "The AI reply has no JSON." with three working Gemini keys.
    @Test fun aReplyThatIsOnlyAListOfAnswersIsRead() {
        val two = aiSentences(listOf("One.", "Two."))
        val withIds = parseAiTranslationReply("""[{"id":2,"rows":["Hai."]},{"id":1,"rows":["Một."]}]""", two)
        assertEquals(listOf(listOf("Một."), listOf("Hai.")), withIds)
        val inOrder = parseAiTranslationReply("Here you go:\n[\"Một.\", \"Hai.\"]", two)
        assertEquals(listOf(listOf("Một."), listOf("Hai.")), inOrder)
        val rowLists = parseAiTranslationReply("""[["Một."],["Hai."]]""", two)
        assertEquals(listOf(listOf("Một."), listOf("Hai.")), rowLists)
    }

    @Test fun aBracketedSoundTagIsNotReadAsAList() {
        try {
            parseAiTranslationReply("[笑い] はい。", aiSentences(listOf("[笑い]はい。")))
            fail("expected a failure")
        } catch (_: AiTranslationException) {
        }
    }

    @Test fun aReplyThatIsNotJsonIsAskedAgainOnceWithAStricterPrompt() =
        runBlocking {
            var asked = 0
            val model =
                FakeModel { _ ->
                    if (asked++ == 0) "Sure! Một." else """{"sentences":[{"id":1,"rows":["Một."]}]}"""
                }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            translator.translateAll(model, "en", "vi", listOf("One."))
            assertEquals(2, model.requests.size)
            assertTrue(model.systems[1].contains("not the JSON asked for"))
            assertFalse(model.systems[0].contains("not the JSON asked for"))
            assertEquals("Một.", translator.cachedTranslation(model, "en", "vi", "One."))
            assertNull(translator.problem.value)
            assertFalse(translator.answerProblem.value)
        }

    @Test fun aReplyThatIsStillNotJsonIsAProblemWithTheAnswerNotTheKey() =
        runBlocking {
            val model = FakeModel { "Sorry, I can't help with that." }
            val translator = AiSubtitleTranslator(cacheDirectory = null)
            try {
                translator.translateAll(model, "en", "vi", listOf("One."))
                fail("expected a failure")
            } catch (_: AiTranslationException) {
            }
            // One more request with the stricter prompt, and no third.
            assertEquals(2, model.requests.size)
            assertNull(translator.cachedTranslation(model, "en", "vi", "One."))
            assertEquals("The AI reply has no JSON.", translator.problem.value)
            assertTrue(translator.answerProblem.value)
            translator.tryAgain()
            assertFalse(translator.answerProblem.value)
        }

    @Test fun replyDiagnosticDescribesShapeWithoutLeakingSubtitleText() {
        val secret = "SecretCaptionWord123"
        val plain = aiReplyProblemDiagnostic("Sorry, $secret", AiAskAgain.NO, "format=none, finish=stop")
        assertTrue(plain.startsWith("no-json len="))
        assertTrue(plain.contains("open=false close=false retry=NO (format=none, finish=stop)"))
        assertFalse(plain.contains(secret))

        val partial = "{\"sentences\":[{\"id\":1,\"rows\":[\"$secret"
        val truncated = aiReplyProblemDiagnostic(partial, AiAskAgain.NOT_JSON, "format=json_schema, finish=length")
        assertTrue(truncated.startsWith("truncated-json len="))
        assertTrue(truncated.contains("open=true close=false retry=NOT_JSON (format=json_schema, finish=length)"))
        assertFalse(truncated.contains(secret))

        val broken = aiReplyProblemDiagnostic("{\"other\":\"$secret\"}", AiAskAgain.NO)
        assertTrue(broken.startsWith("bad-json len="))
        assertTrue(broken.contains("open=true close=true retry=NO"))
        assertFalse(broken.contains(secret))
    }
}
