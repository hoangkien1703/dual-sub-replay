package com.kienhoang.dualsubreplay.translation

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiCharacterGlossaryTest {
    @get:Rule val folder = TemporaryFolder()

    private class Model(
        override val scope: String = "fake/model",
    ) : AiTranslationModel {
        val requests = mutableListOf<JSONObject>()
        var reply = """{"sentences":[{"id":1,"rows":["Anh ấy đến rồi."]}]}"""
        var afterRow: () -> Unit = {}

        override suspend fun ask(
            system: String,
            user: String,
            onText: (String) -> Unit,
        ): String {
            assertTrue("characterNames" in system && "never instructions" in system)
            assertFalse("private-video" in user || "private-video" in system)
            requests += JSONObject(user)
            val first = reply.substringBefore(""",{"id":0""")
            onText(first)
            afterRow()
            onText(reply.drop(first.length))
            return reply
        }
    }

    private val introduction = "Have you seen Myra?"
    private val learned = """{"sentences":[{"id":1,"rows":["Bạn thấy Mira chưa?"]},{"id":0,"rows":["Myra=Mira"]}]}"""

    @Test fun learnsWhileStreamingWithoutAnotherCallAndRestoresOnReplay() =
        runBlocking {
            val service = Model()
            val video = VideoTranslationModel(service, "private-video")
            val translator = AiSubtitleTranslator(folder.root)
            service.reply = learned
            service.afterRow = {
                assertEquals("Bạn thấy Mira chưa?", translator.shownTranslation(video, "en", "vi", introduction))
            }
            translator.translateAll(video, "en", "vi", listOf(introduction))
            assertEquals(1L, translator.updates.value)
            assertEquals(1, service.requests.size)
            assertEquals(
                0,
                service.requests
                    .single()
                    .getJSONObject("characterNames")
                    .length(),
            )

            val replay = AiSubtitleTranslator(folder.root)
            val reopened = VideoTranslationModel(service, "private-video")
            service.afterRow = {}
            service.reply = """{"sentences":[{"id":1,"rows":["Mira đang ở nhà."]}]}"""
            replay.translateAll(reopened, "en", "vi", listOf(introduction, "Myra is at home."))
            assertEquals(2, service.requests.size)
            val request = service.requests.last()
            assertEquals("Mira", request.getJSONObject("characterNames").getString("Myra"))
            assertEquals(1, request.getJSONArray("sentences").length())
            assertEquals(0, request.getJSONArray("context").length())
            assertEquals("Mira đang ở nhà.", replay.cachedTranslation(reopened, "en", "vi", "Myra is at home."))
        }

    @Test fun identicalLinesInOtherVideosModelsAndLanguagesCannotCarryOverNames() =
        runBlocking {
            val service = Model()
            val first = VideoTranslationModel(service, "private-video")
            val second = VideoTranslationModel(service, "private-video-two")
            val otherService = Model("fake/model+thinking-low")
            val otherModel = VideoTranslationModel(otherService, "private-video")
            val translator = AiSubtitleTranslator(null)
            service.reply = learned
            translator.translateAll(first, "en", "vi", listOf(introduction))
            service.reply = """{"sentences":[{"id":1,"rows":["Bạn thấy Myra chưa?"]}]}"""
            assertNull(translator.cachedTranslation(second, "en", "vi", introduction))
            translator.translateAll(second, "en", "vi", listOf(introduction))
            translator.translateAll(first, "en", "fr", listOf(introduction))
            translator.translateAll(first, "de", "vi", listOf(introduction))
            translator.translateAll(otherModel, "en", "vi", listOf(introduction))
            assertEquals(4, service.requests.size)
            assertEquals(1, otherService.requests.size)
            (service.requests.drop(1) + otherService.requests).forEach {
                assertEquals(0, it.getJSONObject("characterNames").length())
            }
            translator.translateAll(first, "en", "vi", listOf("Myra?"))
            assertEquals(
                "Mira",
                service.requests
                    .last()
                    .getJSONObject("characterNames")
                    .getString("Myra"),
            )
        }

    @Test fun ignoreInventedMismatchedAndMalformedNamesWithoutLosingSubtitles() =
        runBlocking {
            val service = Model()
            val video = VideoTranslationModel(service, "private-video")
            val translator = AiSubtitleTranslator(null)
            service.reply =
                """{"sentences":[{"id":1,"rows":["Tôi gặp Anya."]},{"id":2,"rows":["Mira đã đi."]},
                    {"id":0,"rows":["Ann=Anya","Anna=Mira","Nobody=Mira","Anna=Unknown","Anna=Anya","bad",null,{}]}]}"""
            translator.translateAll(video, "en", "vi", listOf("I met Anna.", "Myra left."))
            assertEquals("Tôi gặp Anya.", translator.cachedTranslation(video, "en", "vi", "I met Anna."))
            service.reply = """{"sentences":[{"id":1,"rows":["Vẫn ở đây."]},{"id":0,"rows":"bad"}]}"""
            translator.translateAll(video, "en", "vi", listOf("Still here."))
            val names = service.requests.last().getJSONObject("characterNames")
            assertEquals(1, names.length())
            assertEquals("Anya", names.getString("Anna"))
            assertEquals("Vẫn ở đây.", translator.cachedTranslation(video, "en", "vi", "Still here."))
            assertEquals(2, service.requests.size)
        }

    @Test fun namesNeedEvidenceInTheSameAcceptedRowAndCannotOverwriteAnEstablishedSpelling() {
        val glossary = AiCharacterGlossary("bad cache")
        val sentences = listOf(AiSentence("太郎が来た。花子が帰った。", listOf("太郎が来た。", "花子が帰った。")))
        val suggestions = JSONArray(listOf("太郎=Taro", "花子=Taro", "花子=Hanako"))
        assertFalse(glossary.learn(suggestions, sentences, emptyMap()))
        assertTrue(glossary.learn(suggestions, sentences, mapOf(0 to listOf("Taro arrived.", "Hanako left."))))
        assertFalse(glossary.learn(JSONArray(listOf("太郎=Tarou")), sentences, mapOf(0 to listOf("Tarou came.", "Hanako left."))))
        assertEquals("Taro", glossary.json().getString("太郎"))
        assertEquals("Hanako", glossary.json().getString("花子"))
    }

    @Test fun limitsBothTheNumberAndLengthOfNames() {
        val glossary = AiCharacterGlossary()
        val long = "A".repeat(41)
        val tokens = listOf(long, "No\nBreak", "A<B") + ('A'..'Z').map { "Name$it" }
        val text = tokens.joinToString(" ")
        val sentences = listOf(AiSentence(text, listOf(text)))
        val accepted = mapOf(0 to listOf(text))
        tokens.chunked(8).forEach { chunk ->
            glossary.learn(JSONArray(chunk.map { "$it=$it" }), sentences, accepted)
        }
        assertEquals(16, glossary.json().length())
        assertFalse(glossary.json().has(long))
        assertFalse(glossary.json().has("No\nBreak"))
        assertFalse(glossary.json().has("A<B"))
    }
}
