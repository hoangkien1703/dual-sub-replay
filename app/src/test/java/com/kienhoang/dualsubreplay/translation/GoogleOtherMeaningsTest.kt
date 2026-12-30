package com.kienhoang.dualsubreplay.translation

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class GoogleOtherMeaningsTest {
    /** Google's answer for "over" into Azerbaijani on 2026-12-28, shortened. */
    private val over =
        """[[["bitdi","over",null,null,3]],[["adverb",["artıq","üstündə"],[["artıq",["already"],null,0.26914635],
        ["üstündə",["over"],null,0.0024403227]],"over",4],["preposition",["üzərində"],[["üzərində",["on","over"],null,0.20001258]],
        "over",5]],"en",null,null,[["over",null,[["bitdi",null,true,false,[3]],["üzərində",null,true,false,[8]]],[[0,4]],"over",0,0]]]"""

    /** "get" into Vietnamese: dictionary words without a score are left out. */
    private val get =
        """[null,[["noun",["con cái"],[["con cái",["children","get"]],["một lứa đẻ",["get"]]],"get",1]],"en",null,null,
        [["get",null,[["lấy",null,true],["hiểu được",null,true],["nhận được",null,true]],[[0,3]],"get",0,0]]]"""

    // Shortened English to Azerbaijani replies from the single-text address, 2026-12-30.
    private val cognitive =
        """[[["koqnitiv","cognitive"]],[["adjective",["idrak"],[["idrak",["cognitive"],null,0.57]],"cognitive",3]],
        "en",null,null,[["cognitive",null,[["koqnitiv"],["idrak"]]]]]"""

    @Test fun selectedWordUsesTheSoleStrongMatchAndReusesItsAlternatives() =
        runBlocking {
            val requests = mutableListOf<Request>()
            val translator = GoogleWebTranslator(client = google(requests) { 200 to cognitive })
            repeat(2) { assertEquals("idrak", translator.translateSelection("en", "az", "cognitive")) }
            assertEquals(listOf("koqnitiv", "idrak"), translator.otherMeanings("en", "az", "cognitive"))
            assertEquals(null, translator.cachedTranslation("en", "az", "cognitive"))
            val url = requests.single().url
            assertEquals("/translate_a/single", url.encodedPath)
            assertEquals(listOf("t", "at", "bd"), url.queryParameterValues("dt"))
        }

    @Test fun uncertainEntriesKeepThePrimaryTranslation() {
        val confidence =
            """[[["güvən","confidence"]],[["noun",["etimad","etibar"],[["etimad",["trust"],null,0.099],
            ["etibar",["trust"],null,0.014]],"confidence"]],"en",null,null,[["confidence",null,[["güvən"],["etimad"]]]]]"""
        assertEquals("güvən", parseGoogleWord(confidence, "confidence")?.main)
        assertEquals("bitdi", parseGoogleWord(over, "over")?.main)
        assertEquals("dəqiqlik", parseGoogleWord("""[[["dəqiqlik","accuracy"]]]""", "accuracy")?.main)
        assertEquals("koqnitiv", parseGoogleWord(cognitive.replace("0.57", "0.01"), "cognitive")?.main)
        assertEquals("koqnitiv", parseGoogleWord(cognitive.replace("0.57", "null"), "cognitive")?.main)
        assertEquals("koqnitiv", parseGoogleWord(cognitive.replace("""["koqnitiv"],["idrak"]""", """["koqnitiv"]"""), "cognitive")?.main)
        assertEquals("koqnitiv", parseGoogleWord(cognitive, "cognitives")?.main)
    }

    @Test fun captionBatchesAndPhrasesKeepTheirOwnResultsAndAddress() =
        runBlocking {
            val requests = mutableListOf<Request>()
            val replies = listOf("""["koqnitiv","yük"]""", cognitive, """["koqnitiv yük"]""")
            val translator = GoogleWebTranslator(client = google(requests) { 200 to replies[requests.lastIndex] })
            assertEquals(listOf("koqnitiv", "yük"), translator.translateAll("en", "az", listOf("cognitive", "load")))
            assertEquals("idrak", translator.translateSelection("en", "az", "cognitive"))
            assertEquals("koqnitiv", translator.translate("en", "az", "cognitive"))
            assertEquals("koqnitiv yük", translator.translateSelection("en", "az", "cognitive load"))
            assertEquals(listOf("gtx", "at", "gtx"), requests.map { it.url.queryParameter("client") })
        }

    @Test fun missingOrRefusedDictionaryFallsBackToNormalTranslation() =
        runBlocking {
            for (failure in listOf(429 to "", 200 to "<html>", 200 to "[]")) {
                val requests = mutableListOf<Request>()
                val translator =
                    GoogleWebTranslator(
                        client = google(requests) { if (requests.size == 1) failure else 200 to """["koqnitiv"]""" },
                    )
                assertEquals("koqnitiv", translator.translateSelection("en", "az", "cognitive"))
                assertEquals(listOf("at", "gtx"), requests.map { it.url.queryParameter("client") })
                assertEquals(null, translator.problems.value)
            }
        }

    @Test fun alternativesComeFirstThenTheDictionaryWordsGoogleScoresWell() {
        assertEquals(listOf("bitdi", "üzərində", "artıq"), parseGoogleOtherMeanings(over))
        assertEquals(listOf("lấy", "hiểu được", "nhận được"), parseGoogleOtherMeanings(get))
    }

    @Test fun anythingElseHoldsNoMeanings() {
        listOf("", "<html>", "[]", "[null,null,\"en\"]", "{}", "[[[\"\"]],\"x\",1,2,3,\"y\"]").forEach {
            assertEquals(it, emptyList<String>(), parseGoogleOtherMeanings(it))
        }
    }

    @Test fun oneRequestPerWordAsksTheSingleTextAddressForItsMeanings() =
        runBlocking {
            val requests = mutableListOf<Request>()
            val translator = GoogleWebTranslator(client = google(requests) { 200 to over })
            repeat(2) { assertEquals(listOf("bitdi", "üzərində", "artıq"), translator.otherMeanings("en", "az", "over")) }
            val url = requests.single().url
            assertEquals("translate.googleapis.com/translate_a/single", url.host + url.encodedPath)
            assertEquals(listOf("at", "bd"), url.queryParameterValues("dt"))
            assertEquals("en" to "az", url.queryParameter("sl") to url.queryParameter("tl"))
        }

    @Test fun aRefusalIsSilentAndNotRetried() =
        runBlocking {
            val requests = mutableListOf<Request>()
            val translator = GoogleWebTranslator(retryDelaysMs = listOf(0L, 0L), client = google(requests) { 429 to "" })
            assertEquals(emptyList<String>(), translator.otherMeanings("en", "az", "over"))
            assertEquals(1, requests.size)
            assertEquals(0, translator.refusalStreak)
            assertEquals(null, translator.problems.value)
        }

    @Test fun nothingIsAskedWhileGoogleRefusesOrTheAddressIsSwitchedOff() =
        runBlocking {
            val requests = mutableListOf<Request>()
            val switchedOff = GoogleWebTranslator(client = google(requests) { 200 to """["bitdi"]""" }, addressNames = { listOf("BATCH") })
            assertEquals(emptyList<String>(), switchedOff.otherMeanings("en", "az", "over"))
            assertEquals(0, requests.size)
            assertEquals("bitdi", switchedOff.translateSelection("en", "az", "over"))
            assertEquals("gtx", requests.single().url.queryParameter("client"))

            val refused = GoogleWebTranslator(client = google(requests) { 429 to "" })
            runCatching { refused.translate("en", "az", "over") }
            requests.clear()
            assertEquals(emptyList<String>(), refused.otherMeanings("en", "az", "over"))
            assertEquals(0, requests.size)
        }

    /** Answers locally, so tests never reach Google. */
    private fun google(
        requests: MutableList<Request>,
        reply: () -> Pair<Int, String>,
    ): OkHttpClient =
        OkHttpClient
            .Builder()
            .addInterceptor(
                Interceptor { chain ->
                    requests += chain.request()
                    val (code, body) = reply()
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("test")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                },
            ).build()
}
