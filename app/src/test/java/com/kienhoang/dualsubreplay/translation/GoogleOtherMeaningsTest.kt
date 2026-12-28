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
        """[[["","",null,null,3]],[["adverb",["artıq","üstündə"],[["artıq",["already"],null,0.26914635],
        ["üstündə",["over"],null,0.0024403227]],"over",4],["preposition",["üzərində"],[["üzərində",["on","over"],null,0.20001258]],
        "over",5]],"en",null,null,[["over",null,[["bitdi",null,true,false,[3]],["üzərində",null,true,false,[8]]],[[0,4]],"over",0,0]]]"""

    /** "get" into Vietnamese: dictionary words without a score are left out. */
    private val get =
        """[null,[["noun",["con cái"],[["con cái",["children","get"]],["một lứa đẻ",["get"]]],"get",1]],"en",null,null,
        [["get",null,[["lấy",null,true],["hiểu được",null,true],["nhận được",null,true]],[[0,3]],"get",0,0]]]"""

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
            val switchedOff = GoogleWebTranslator(client = google(requests) { 200 to over }, addressNames = { listOf("BATCH") })
            assertEquals(emptyList<String>(), switchedOff.otherMeanings("en", "az", "over"))
            assertEquals(0, requests.size)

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
