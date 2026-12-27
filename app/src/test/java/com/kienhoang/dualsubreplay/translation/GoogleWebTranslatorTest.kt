package com.kienhoang.dualsubreplay.translation

import com.kienhoang.dualsubreplay.data.ProblemLog
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import okio.source
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class GoogleWebTranslatorTest {
    @Test fun joinsEverySentenceSegment() {
        val reply =
            """[[["Hello. ","こんにちは。",null,null,10],["How are you?","元気ですか？",null,null,10]],null,"ja",null,null,null,null,[]]"""
        assertEquals("Hello. How are you?", parseGoogleTranslation(reply))
    }

    @Test fun ignoresSegmentsWithoutTranslatedText() {
        val reply = """[[["Hi.","やあ。",null,null,1],[null,null,"Yaa."]],null,"ja"]"""
        assertEquals("Hi.", parseGoogleTranslation(reply))
    }

    @Test fun rejectsPagesAndMalformedRepliesButReadsABlankOneAsNull() {
        val sorry = "<html><title>Sorry...</title><p>automated queries</p></html>"
        assertThrows(GoogleTranslateException::class.java) { parseGoogleTranslation(sorry) }
        assertThrows(GoogleTranslateException::class.java) { parseGoogleTranslation("[[[") }
        assertNull(parseGoogleTranslation("[null]"))
        assertNull(parseGoogleTranslation("""[[["  ","x"]]]"""))
    }

    @Test fun mapsAppLanguageCodesToGoogleCodes() {
        assertEquals("zh-CN", googleLanguageCode("zh"))
        assertEquals("zh-CN", googleLanguageCode("zh-Hans"))
        assertEquals("zh-TW", googleLanguageCode("zh-TW"))
        assertEquals("zh-TW", googleLanguageCode("zh-Hant"))
        assertEquals("he", googleLanguageCode("iw"))
        assertEquals("ja", googleLanguageCode("ja"))
        assertEquals("auto", googleLanguageCode("auto"))
    }

    @Test fun readsBatchRepliesInEitherShape() {
        assertEquals(listOf("Hello", "Goodbye"), parseGoogleBatchTranslation("""["Hello"," Goodbye "]""", 2))
        // With a detected source language each entry is [translation, language].
        assertEquals(listOf("Hello"), parseGoogleBatchTranslation("""[["Hello","ja"]]""", 1))
    }

    @Test fun rejectsBatchRepliesThatDoNotMatchTheRequest() {
        assertThrows(GoogleTranslateException::class.java) { parseGoogleBatchTranslation("""["Hello"]""", 2) }
        assertThrows(GoogleTranslateException::class.java) { parseGoogleBatchTranslation("<html>Sorry</html>", 1) }
        assertThrows(GoogleTranslateException::class.java) { parseGoogleBatchTranslation("[\"x\"", 1) }
    }

    @Test fun aBlankBatchLineIsNullAndTheOthersAreKept() {
        assertEquals(listOf("Hello", null), parseGoogleBatchTranslation("""["Hello",""]""", 2))
        assertEquals(listOf("Hello", null), parseGoogleBatchTranslation("""["Hello",null]""", 2))
        // A caption that is only "&nbsp;" comes back as a no-break space.
        assertEquals(listOf(null, "Bye"), parseGoogleBatchTranslation("""[["\u00a0","ja"],["Bye","ja"]]""", 2))
    }

    @Test fun batchesRespectTextAndCharacterLimits() {
        assertEquals(listOf(listOf("a", "b"), listOf("c")), googleBatches(listOf("a", "b", "c"), maxTexts = 2, maxChars = 100))
        assertEquals(listOf(listOf("aaa"), listOf("bbb", "c")), googleBatches(listOf("aaa", "bbb", "c"), maxTexts = 10, maxChars = 4))
        // A text longer than the limit still goes, alone.
        assertEquals(listOf(listOf("long text"), listOf("b")), googleBatches(listOf("long text", "b"), maxTexts = 10, maxChars = 4))
        assertEquals(emptyList<List<String>>(), googleBatches(emptyList()))
    }

    @Test fun onlyForbiddenAndThrottledRepliesTryAnotherEndpoint() {
        assertTrue(isBlockedGoogleStatus(429))
        assertTrue(isBlockedGoogleStatus(403))
        assertFalse(isBlockedGoogleStatus(500))
        assertFalse(isBlockedGoogleStatus(400))
    }

    @Test fun endpointOrderStartsWithTheLastWorkingEndpoint() {
        assertEquals(listOf(0, 1, 2), googleClientOrder(preferred = 0, count = 3))
        assertEquals(listOf(2, 0, 1), googleClientOrder(preferred = 2, count = 3))
        assertEquals(listOf(0, 1, 2), googleClientOrder(preferred = 7, count = 3).sorted())
    }

    @Test fun requestsUseHttpsGoogleHostsAndLanguages() {
        val batch = googleTranslateUrl(GoogleEndpoint.BATCH, "ja", "en")
        assertEquals("https", batch.scheme)
        assertEquals("translate.googleapis.com", batch.host)
        assertEquals("/translate_a/t", batch.encodedPath)
        assertEquals("gtx", batch.queryParameter("client"))
        assertEquals("ja", batch.queryParameter("sl"))
        assertEquals("en", batch.queryParameter("tl"))
        assertEquals(null, batch.queryParameter("dt"))
        assertEquals("clients5.google.com", googleTranslateUrl(GoogleEndpoint.EXTENSION_BATCH, "ja", "en").host)
        assertEquals("translate.google.com", googleTranslateUrl(GoogleEndpoint.WEB_BATCH, "ja", "en").host)
        val single = googleTranslateUrl(GoogleEndpoint.SINGLE, "ja", "en")
        assertEquals("at", single.queryParameter("client"))
        assertEquals("t", single.queryParameter("dt"))
        GoogleEndpoint.entries.forEach { assertTrue(it.url.startsWith("https://")) }
    }

    @Test fun manyTextsGoInOneRequestAndAreCached() =
        runBlocking {
            val requests = mutableListOf<List<String>>()
            val translator =
                GoogleWebTranslator(
                    client =
                        fakeGoogle { _, texts ->
                            requests += texts
                            200 to batchReply(texts.map { "en:$it" })
                        },
                )
            val texts = listOf("一つ", "二つ", "一つ", "  ", "三つ")
            assertEquals(listOf("en:一つ", "en:二つ", "en:一つ", "  ", "en:三つ"), translator.translateAll("ja", "en", texts))
            assertEquals(listOf(listOf("一つ", "二つ", "三つ")), requests)
            // Everything is cached now; only the new text is sent.
            assertEquals("en:二つ", translator.translate("ja", "en", "二つ"))
            assertEquals(listOf("en:三つ", "en:四つ"), translator.translateAll("ja", "en", listOf("三つ", "四つ")))
            assertEquals(listOf(listOf("一つ", "二つ", "三つ"), listOf("四つ")), requests)
        }

    @Test fun refusedEndpointFallsBackAndIsRemembered() =
        runBlocking {
            val seen = mutableListOf<String>()
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = emptyList(),
                    client =
                        fakeGoogle { endpoint, texts ->
                            seen += "${endpoint.client}:${texts.joinToString()}"
                            when (endpoint) {
                                GoogleEndpoint.SINGLE -> 200 to """[[["There aren't many.","${texts.single()}"]]]"""
                                else -> 429 to ""
                            }
                        },
                )
            assertEquals("There aren't many.", translator.translate("ja", "en", "あんまりいません。"))
            translator.translate("ja", "en", "二つ目")
            assertEquals(
                listOf("gtx:あんまりいません。", "dict-chrome-ex:あんまりいません。", "at:あんまりいません。", "at:二つ目"),
                seen,
            )
        }

    @Test fun shortOutagesAreRetriedBeforeFailing() =
        runBlocking {
            var calls = 0
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = listOf(0L),
                    client =
                        fakeGoogle { _, texts ->
                            calls++
                            if (calls == 1) 503 to "" else 200 to batchReply(texts.map { "ok" })
                        },
                )
            assertEquals("ok", translator.translate("ja", "en", "テスト"))
            assertEquals(2, calls)
        }

    @Test fun retriesWaitOneThreeAndSevenSeconds() {
        assertEquals(listOf(1_000L, 3_000L, 7_000L), GOOGLE_RETRY_DELAYS_MS)
    }

    @Test fun aBlockOnEveryEndpointFailsWithoutWaitingForRetries() =
        runBlocking {
            var calls = 0
            val refused =
                GoogleWebTranslator(
                    retryDelaysMs = listOf(0L, 0L, 0L),
                    client =
                        fakeGoogle { _, _ ->
                            calls++
                            429 to ""
                        },
                )
            val refusal = runCatching { refused.translate("ja", "en", "テスト") }.exceptionOrNull()
            assertTrue(refusal is GoogleTranslateException)
            assertTrue((refusal as GoogleTranslateException).blocked)
            assertEquals(
                "Google Translate refused on every address: translate.googleapis.com/translate_a/t HTTP 429, " +
                    "clients5.google.com/translate_a/t HTTP 429, translate.googleapis.com/translate_a/single HTTP 429, " +
                    "translate.google.com/translate_a/t HTTP 429.",
                refusal.message,
            )
            // Each endpoint once: waiting a few seconds does not lift a block.
            assertEquals(GoogleEndpoint.entries.size, calls)
        }

    @Test fun aRemoteSwitchChoosesTheAddressesAndTheirOrder() =
        runBlocking {
            val seen = mutableListOf<GoogleEndpoint>()
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = emptyList(),
                    client =
                        fakeGoogle { endpoint, texts ->
                            seen += endpoint
                            if (endpoint == GoogleEndpoint.WEB_BATCH) UNREACHABLE to "" else 200 to batchReply(texts.map { "ok" })
                        },
                    addressNames = { listOf("WEB_BATCH", "EXTENSION_BATCH") },
                )
            assertEquals("ok", translator.translate("ja", "en", "テスト"))
            assertEquals(listOf(GoogleEndpoint.WEB_BATCH, GoogleEndpoint.EXTENSION_BATCH), seen)
            // Unknown names never add an address; nothing known keeps the app's own order.
            assertEquals(listOf(GoogleEndpoint.BATCH), googleEndpointsFor(listOf("https://evil.example", "BATCH")))
            assertEquals(GoogleEndpoint.entries, googleEndpointsFor(listOf("nope")))
            assertEquals(GoogleEndpoint.entries, googleEndpointsFor(null))
        }

    @Test fun refusalsAnywhereSlowTheBackgroundUntilAClearAnswer() =
        runBlocking {
            var refuseFirst = true
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = emptyList(),
                    client =
                        fakeGoogle { endpoint, texts ->
                            if (refuseFirst && endpoint == GoogleEndpoint.BATCH) 429 to "" else 200 to batchReply(texts.map { "ok" })
                        },
                    addressNames = { listOf("BATCH", "EXTENSION_BATCH") },
                )
            translator.translateAll("ja", "en", listOf("a"))
            assertEquals(1, translator.refusalStreak)
            refuseFirst = false
            translator.translateAll("ja", "en", listOf("b"))
            assertEquals(0, translator.refusalStreak)
            assertEquals(3, nextRefusalStreak(2, refused = true, reached = true))
            assertEquals(2, nextRefusalStreak(2, refused = false, reached = false))
        }

    @Test fun anUnreachableAddressHandsOverToTheNext() =
        runBlocking {
            val seen = mutableListOf<GoogleEndpoint>()
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = emptyList(),
                    client =
                        fakeGoogle { endpoint, texts ->
                            seen += endpoint
                            if (endpoint == GoogleEndpoint.BATCH) UNREACHABLE to "" else 200 to batchReply(texts.map { "ok" })
                        },
                )
            assertEquals("ok", translator.translate("ja", "en", "テスト"))
            assertEquals(listOf(GoogleEndpoint.BATCH, GoogleEndpoint.EXTENSION_BATCH), seen)
        }

    @Test fun aConnectionLostWhileReadingTheReplyCountsAsUnreachable() =
        runBlocking {
            val seen = mutableListOf<GoogleEndpoint>()
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = emptyList(),
                    client =
                        fakeGoogle { endpoint, texts ->
                            seen += endpoint
                            if (endpoint == GoogleEndpoint.BATCH) LOST_REPLY to "" else 200 to batchReply(texts.map { "ok" })
                        },
                )
            assertEquals("ok", translator.translate("ja", "en", "テスト"))
            assertEquals(listOf(GoogleEndpoint.BATCH, GoogleEndpoint.EXTENSION_BATCH), seen)
            // The check for a working Google answers "no" instead of failing the video's subtitles.
            val offline = GoogleWebTranslator(retryDelaysMs = emptyList(), client = fakeGoogle { _, _ -> LOST_REPLY to "" })
            assertFalse(offline.responds("ja", "en", "テスト"))
        }

    @Test fun theAddressThatWorkedIsKeptAndTriedFirstAfterARestart() =
        runBlocking {
            val memory = FakeAddressMemory()
            val seen = mutableListOf<GoogleEndpoint>()
            val client =
                fakeGoogle { endpoint, texts ->
                    seen += endpoint
                    if (endpoint == GoogleEndpoint.WEB_BATCH) 200 to batchReply(texts.map { "ok" }) else UNREACHABLE to ""
                }
            assertEquals(
                "ok",
                GoogleWebTranslator(retryDelaysMs = emptyList(), client = client, addressMemory = memory).translate("ja", "en", "a"),
            )
            assertEquals(listOf("WEB_BATCH"), memory.writes)
            seen.clear()
            // A new translator, as after a restart, starts with the kept address.
            assertEquals(
                "ok",
                GoogleWebTranslator(retryDelaysMs = emptyList(), client = client, addressMemory = memory).translate("ja", "en", "b"),
            )
            assertEquals(listOf(GoogleEndpoint.WEB_BATCH), seen)
            // Still the same address: nothing new to write.
            assertEquals(listOf("WEB_BATCH"), memory.writes)
        }

    @Test fun anUnknownKeptAddressStartsFromTheFirst() {
        val memory = FakeAddressMemory().apply { kept = "GONE" }
        assertEquals(0, rememberedAddress(memory, GoogleEndpoint.entries))
        assertEquals(0, rememberedAddress(null, GoogleEndpoint.entries))
        memory.kept = "SINGLE"
        assertEquals(GoogleEndpoint.SINGLE.ordinal, rememberedAddress(memory, GoogleEndpoint.entries))
    }

    @Test fun everyAddressUnreachableIsRetriedAndThenFailsAsUnreachable() =
        runBlocking {
            var calls = 0
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = listOf(0L),
                    client =
                        fakeGoogle { _, _ ->
                            calls++
                            UNREACHABLE to ""
                        },
                )
            val failure = runCatching { translator.translate("ja", "en", "テスト") }.exceptionOrNull() as GoogleTranslateException
            assertTrue(failure.unreachable)
            assertTrue(failure.retryable)
            // The detail says why each address failed, not only that Google could not be reached.
            assertEquals(
                "Google Translate could not be reached on any address: " +
                    GoogleEndpoint.entries.joinToString("; ") { "${it.label}: address lookup (DNS) failed" } + ".",
                failure.message,
            )
            assertEquals(
                GoogleEndpoint.entries.joinToString("; ") { "${it.label}: address lookup (DNS) failed" },
                translator.problems.value,
            )
            // Every address, then every address again after the one pause.
            assertEquals(GoogleEndpoint.entries.size * 2, calls)
        }

    @Test fun problemsListEachFailedAddressAndClearWhenTheNextRequestStarts() =
        runBlocking {
            var refuseFirst = true
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = emptyList(),
                    client =
                        fakeGoogle { endpoint, texts ->
                            when {
                                endpoint == GoogleEndpoint.BATCH && refuseFirst -> 429 to ""
                                endpoint == GoogleEndpoint.EXTENSION_BATCH -> UNREACHABLE to ""
                                endpoint == GoogleEndpoint.SINGLE -> 403 to ""
                                else -> 200 to batchReply(texts.map { "ok" })
                            }
                        },
                )
            assertNull(translator.problems.value)
            assertEquals(listOf("ok", "ok"), translator.translateAll("ja", "en", listOf("a", "b")))
            assertEquals(
                "translate.googleapis.com/translate_a/t: HTTP 429; clients5.google.com/translate_a/t: address lookup (DNS) failed; " +
                    "translate.googleapis.com/translate_a/single: HTTP 403",
                translator.problems.value,
            )
            refuseFirst = false
            assertEquals(listOf("ok", "ok"), translator.translateAll("ja", "en", listOf("c", "d")))
            assertNull(translator.problems.value)
        }

    @Test fun connectionProblemsAreSaidInWords() {
        assertEquals("address lookup (DNS) failed", connectionProblem(UnknownHostException("x")))
        assertEquals("connection refused", connectionProblem(ConnectException("refused")))
        assertEquals("no connection within 5 s", connectionProblem(SocketTimeoutException("connect timed out")))
        assertEquals("no reply within 15 s", connectionProblem(InterruptedIOException("timeout")))
        assertEquals("secure connection failed: handshake", connectionProblem(SSLHandshakeException("handshake")))
        assertEquals("IOException: reset", connectionProblem(IOException("reset")))
    }

    @Test fun aBlankLineKeepsTheOthersAndIsAskedAgainAloneElsewhere() =
        runBlocking {
            val seen = mutableListOf<String>()
            val translator =
                GoogleWebTranslator(
                    client =
                        fakeGoogle { endpoint, texts ->
                            seen += "${endpoint.client}:${texts.joinToString()}"
                            val blank = endpoint == GoogleEndpoint.BATCH
                            200 to batchReply(texts.map { if (blank && it == "空") "" else "en:$it" })
                        },
                )
            assertEquals(listOf("en:一つ", null, "en:二つ"), translator.translateAll("ja", "en", listOf("一つ", "空", "二つ")))
            assertEquals("en:一つ", translator.cachedTranslation("ja", "en", "一つ"))
            assertNull(translator.cachedTranslation("ja", "en", "空"))
            // Playback reaches the blank line: it is sent alone, then to the next address.
            assertEquals("en:空", translator.translate("ja", "en", "空"))
            assertEquals(listOf("gtx:一つ, 空, 二つ", "gtx:空", "dict-chrome-ex:空"), seen)
            assertEquals("en:空", translator.cachedTranslation("ja", "en", "空"))
        }

    @Test fun aLineBlankOnEveryAddressIsNullAndNotCached() =
        runBlocking {
            val seen = mutableListOf<String>()
            val translator =
                GoogleWebTranslator(
                    client =
                        fakeGoogle { endpoint, texts ->
                            seen += endpoint.client
                            when (endpoint) {
                                GoogleEndpoint.SINGLE -> 200 to """[[["","${texts.single()}"]]]"""
                                else -> 200 to batchReply(texts.map { "" })
                            }
                        },
                )
            assertNull(translator.translate("ja", "en", "空"))
            assertEquals(GoogleEndpoint.entries.map { it.client }, seen)
            assertNull(translator.cachedTranslation("ja", "en", "空"))
            assertFalse(translator.responds("ja", "en", "空"))
        }

    @Test fun aReplyWithEveryLineBlankMovesToTheNextAddress() =
        runBlocking {
            val seen = mutableListOf<String>()
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = listOf(0L, 0L, 0L),
                    client =
                        fakeGoogle { endpoint, texts ->
                            seen += endpoint.client
                            if (endpoint ==
                                GoogleEndpoint.BATCH
                            ) {
                                200 to batchReply(texts.map { "" })
                            } else {
                                200 to batchReply(texts.map { "en:$it" })
                            }
                        },
                )
            assertEquals(listOf("en:一つ", "en:二つ"), translator.translateAll("ja", "en", listOf("一つ", "二つ")))
            assertEquals(listOf("gtx", "dict-chrome-ex"), seen)
            // The address that answered is tried first next time.
            translator.translateAll("ja", "en", listOf("三つ", "四つ"))
            assertEquals(listOf("gtx", "dict-chrome-ex", "dict-chrome-ex"), seen)

            val blankEverywhere =
                GoogleWebTranslator(
                    retryDelaysMs = listOf(0L, 0L, 0L),
                    client =
                        fakeGoogle { endpoint, texts ->
                            if (endpoint == GoogleEndpoint.SINGLE) 200 to """[[["","x"]]]""" else 200 to batchReply(texts.map { "" })
                        },
                )
            val failure = runCatching { blankEverywhere.translateAll("ja", "en", listOf("一つ", "二つ")) }.exceptionOrNull()
            assertTrue(failure is GoogleTranslateException)
            assertTrue((failure as GoogleTranslateException).blocked)
            assertTrue(failure.message!!.contains("translate.googleapis.com/translate_a/t blank reply"))
        }

    @Test fun translateNextBatchSendsOneBatchOfUncachedTexts() =
        runBlocking {
            val requests = mutableListOf<List<String>>()
            val translator =
                GoogleWebTranslator(
                    client =
                        fakeGoogle { _, texts ->
                            requests += texts
                            200 to batchReply(texts.map { "en:$it" })
                        },
                )
            translator.translateAll("ja", "en", listOf("cached"))
            val texts = listOf("cached") + List(MAX_GOOGLE_BATCH_TEXTS + 2) { "text $it" }
            assertEquals(List(MAX_GOOGLE_BATCH_TEXTS) { "text $it" }, translator.translateNextBatch("ja", "en", texts))
            assertEquals(listOf("text 128", "text 129"), translator.translateNextBatch("ja", "en", texts))
            assertEquals(emptyList<String>(), translator.translateNextBatch("ja", "en", texts))
            assertEquals(listOf(1, MAX_GOOGLE_BATCH_TEXTS, 2), requests.map { it.size })
            assertEquals("en:text 129", translator.cachedTranslation("ja", "en", "text 129"))
            // A video already in the target language still sends its lines, so Google translates the foreign ones.
            assertEquals(listOf("same language"), translator.translateNextBatch("ja", "ja", listOf("same language")))
            assertEquals("en:same language", translator.cachedTranslation("ja", "ja", "same language"))
        }

    @Test fun serverErrorsThatOutlastTheRetriesFail() =
        runBlocking {
            var calls = 0
            val failing =
                GoogleWebTranslator(
                    retryDelaysMs = listOf(0L, 0L, 0L),
                    client =
                        fakeGoogle { _, _ ->
                            calls++
                            503 to ""
                        },
                )
            val failure = runCatching { failing.translate("ja", "en", "テスト") }.exceptionOrNull()
            assertTrue(failure is GoogleTranslateException)
            // The details name the status and the address that gave it.
            assertEquals("Google Translate returned HTTP 503 (translate.googleapis.com/translate_a/t).", failure!!.message)
            assertEquals(503, (failure as GoogleTranslateException).status)
            // The first try and three retries.
            assertEquals(4, calls)
        }

    @Test fun recheckSendsOneRequestPastTheCacheAndCachesTheResult() =
        runBlocking {
            var blocked = true
            var calls = 0
            val translator =
                GoogleWebTranslator(
                    retryDelaysMs = listOf(0L, 0L, 0L),
                    client =
                        fakeGoogle { _, texts ->
                            calls++
                            if (blocked) 429 to "" else 200 to batchReply(texts.map { "en:$it" })
                        },
                )
            assertFalse(translator.responds("ja", "en", "テスト"))
            assertEquals(GoogleEndpoint.entries.size, calls)
            assertEquals(null, translator.cachedTranslation("ja", "en", "テスト"))
            blocked = false
            assertTrue(translator.responds("ja", "en", "テスト"))
            assertEquals("en:テスト", translator.cachedTranslation("ja", "en", "テスト"))
            // The cached text is still sent again: the check must reach Google.
            assertTrue(translator.responds("ja", "en", "テスト"))
            assertEquals(GoogleEndpoint.entries.size + 2, calls)
        }

    @Test fun clientErrorsAreNotRetried() =
        runBlocking {
            var calls = 0
            val broken =
                GoogleWebTranslator(
                    retryDelaysMs = listOf(0L, 0L),
                    client =
                        fakeGoogle { _, _ ->
                            calls++
                            400 to ""
                        },
                )
            val failure = runCatching { broken.translate("ja", "en", "テスト") }.exceptionOrNull()
            assertTrue(failure is GoogleTranslateException)
            assertTrue(failure!!.message!!.contains("400"))
            assertEquals(1, calls)
        }

    @Test fun aLineSentBackUntranslatedCountsAsBlank() =
        runBlocking {
            // Kien's screenshot (2026-12-01): a Chinese line came back as the same Chinese for English.
            val echoed = "一般般一般一般这个可以便宜吗啊我们都是明码实价不打折的哦哦哦"
            val seen = mutableListOf<String>()
            val translator =
                GoogleWebTranslator(
                    client =
                        fakeGoogle { endpoint, texts ->
                            seen += "${endpoint.client}:${texts.joinToString()}"
                            val stuck = endpoint == GoogleEndpoint.BATCH
                            200 to batchReply(texts.map { if (stuck && it == echoed) "$it。" else "en:$it" })
                        },
                )
            assertEquals(listOf("en:你好", null), translator.translateAll("zh-CN", "en", listOf("你好", echoed)))
            assertNull(translator.cachedTranslation("zh-CN", "en", echoed))
            assertEquals("en:$echoed", translator.translate("zh-CN", "en", echoed))
            assertEquals(listOf("gtx:你好, $echoed", "gtx:$echoed", "dict-chrome-ex:$echoed"), seen)
        }

    @Test fun anEchoRetriesWithDetectionAndCachesTheRecoveredLine() =
        runBlocking {
            ProblemLog.clear()
            val sources = mutableListOf<String?>()
            val translator =
                GoogleWebTranslator(
                    client =
                        fakeGoogle(sources) { _, texts ->
                            200 to batchReply(if (sources.last() == "auto") listOf("Hello") else texts)
                        },
                    addressNames = { listOf("BATCH", "EXTENSION_BATCH") },
                )
            // Russian in a Ukrainian track uses the same script, so the initial script check cannot tell.
            assertEquals("Hello", translator.translate("uk", "en", "Привет"))
            assertEquals(listOf("uk", "auto"), sources)
            assertEquals("Hello", translator.cachedTranslation("uk", "en", "Привет"))
            assertTrue(ProblemLog.entries.value.isEmpty())
        }

    @Test fun persistentEchoesLeaveOneProblemAndNoCachedTranslation() =
        runBlocking {
            ProblemLog.clear()
            val sources = mutableListOf<String?>()
            val translator =
                GoogleWebTranslator(
                    client = fakeGoogle(sources) { _, texts -> 200 to batchReply(texts) },
                    addressNames = { listOf("BATCH", "EXTENSION_BATCH", "WEB_BATCH") },
                )
            assertNull(translator.translateAll("zh", "en", listOf("你好")).single())
            assertTrue(ProblemLog.entries.value.isEmpty())
            assertNull(translator.translate("zh", "en", "你好"))
            assertNull(translator.cachedTranslation("zh", "en", "你好"))
            assertEquals(4, sources.size)
            val problem = ProblemLog.entries.value.single()
            assertEquals(1, problem.count)
            assertFalse(problem.code.contains("你好"))
            ProblemLog.clear()
        }

    @Test fun echoesAreLinesStillInTheSourceWriting() {
        assertTrue(isSourceEcho("这个可以便宜吗", "这个可以便宜吗？", "en"))
        assertTrue(isSourceEcho("雪が降ります", "雪が降ります", "zh-CN"))
        assertTrue(isSourceEcho("Привет, мир", "привет мир", "en"))
        // Same writing in both languages, or a name kept in Latin letters: a real translation.
        assertFalse(isSourceEcho("中国", "中国", "ja"))
        assertFalse(isSourceEcho("OK", "OK", "ja"))
        assertFalse(isSourceEcho("iPhone", "iPhone", "zh-CN"))
        assertFalse(isSourceEcho("这个可以便宜吗", "Can this be cheaper?", "en"))
        assertFalse(isSourceEcho("123", "123", "en"))
    }

    @Test fun blankTextNeverCallsGoogle() =
        runBlocking {
            val translator = GoogleWebTranslator(client = fakeGoogle { _, _ -> error("no request expected") })
            assertEquals("  ", translator.translate("ja", "en", "  "))
            assertEquals("  ", translator.translate("vi", "vi", "  "))
            assertEquals(listOf("", " "), translator.translateAll("vi", "vi", listOf("", " ")))
        }

    @Test fun sameLanguageLetsGoogleDetectEachLineAndTranslateTheForeignOnes() =
        runBlocking {
            // Kien's screenshot (2026-12-09): an English clip inside a Vietnamese video stayed English for Vietnamese.
            val english = "Not that he was poor and now he's not."
            val vietnamese = "Khởi tố buôn lậu NVDA"
            val sources = mutableListOf<String?>()
            val requests = mutableListOf<List<String>>()
            val translator =
                GoogleWebTranslator(
                    client =
                        fakeGoogle(sources) { _, texts ->
                            requests += texts
                            200 to
                                batchReply(
                                    texts.map {
                                        when (it) {
                                            english -> "Không phải là anh ấy nghèo và bây giờ thì không."
                                            "一つ" -> "Một"
                                            else -> it
                                        }
                                    },
                                )
                        },
                )
            assertEquals(
                listOf("Không phải là anh ấy nghèo và bây giờ thì không.", vietnamese),
                translator.translateAll("vi", "vi", listOf(english, vietnamese)),
            )
            assertEquals(listOf("auto"), sources)
            // Both answers are cached, the line already in Vietnamese as it is.
            assertEquals(vietnamese, translator.cachedTranslation("vi", "vi", vietnamese))
            assertEquals(vietnamese, translator.translate("vi", "vi", vietnamese))
            assertEquals(listOf(listOf(english, vietnamese)), requests)
            // Other pairs still name the caption language.
            translator.translate("ja", "vi", "一つ")
            assertEquals(listOf("auto", "ja"), sources)
        }

    @Test fun googleIsAskedToDetectTheLanguageOnlyWhenBothAreTheSame() {
        assertEquals("auto", googleSourceCode("vi", "vi"))
        assertEquals("auto", googleSourceCode("zh", "zh-CN"))
        assertEquals("auto", googleSourceCode("en-US", "en"))
        assertEquals("zh-CN", googleSourceCode("zh", "zh-TW"))
        assertEquals("ja", googleSourceCode("ja", "vi"))
    }

    @Test fun aLineInAnotherWritingSystemIsSentForGoogleToDetect() {
        assertEquals("auto", googleSourceCode("en", "vi", "我很 高兴 再次 来到 中国,"))
        assertEquals("auto", googleSourceCode("ja", "vi", "Thank you so much for watching"))
        assertEquals("auto", googleSourceCode("en", "vi", "Привет всем"))
        assertEquals("en", googleSourceCode("en", "vi", ">> Promoting his clothing brand in Chinese."))
        assertEquals("en", googleSourceCode("en", "vi", "I love 中国"))
        assertEquals("ja", googleSourceCode("ja", "vi", "中国に行きました"))
        assertEquals("ko", googleSourceCode("ko", "vi", "大韓民国 만세"))
        assertEquals("en", googleSourceCode("en", "vi", "[Music]"))
        assertEquals("en", googleSourceCode("en", "vi", ">> 123"))
    }

    @Test fun chineseLinesInEnglishCaptionsGoInTheirOwnRequestAndKeepTheirPlace() =
        runBlocking {
            val sources = mutableListOf<String?>()
            val requests = mutableListOf<List<String>>()
            val translator =
                GoogleWebTranslator(
                    client =
                        fakeGoogle(sources) { _, texts ->
                            requests += texts
                            200 to
                                batchReply(
                                    texts.map {
                                        when (it) {
                                            "Hello." -> "Xin chào."
                                            "大家 好," -> "Xin chào tất cả mọi người,"
                                            "Thanks." -> "Cảm ơn."
                                            else -> it
                                        }
                                    },
                                )
                        },
                )
            assertEquals(
                listOf("Xin chào.", "Xin chào tất cả mọi người,", "Cảm ơn."),
                translator.translateAll("en", "vi", listOf("Hello.", "大家 好,", "Thanks.")),
            )
            assertEquals(listOf("en", "auto"), sources)
            assertEquals(listOf(listOf("Hello.", "Thanks."), listOf("大家 好,")), requests)
        }

    private fun batchReply(translations: List<String>): String = JSONArray(translations).toString()

    /** Answers every request locally, so tests never reach Google. */
    private fun fakeGoogle(
        sources: MutableList<String?>? = null,
        reply: (endpoint: GoogleEndpoint, texts: List<String>) -> Pair<Int, String>,
    ): OkHttpClient =
        OkHttpClient
            .Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val request = chain.request()
                    val form = request.body as FormBody
                    val texts = (0 until form.size).filter { form.name(it) == "q" }.map(form::value)
                    val endpoint = GoogleEndpoint.entries.single { request.url.toString().startsWith(it.url) }
                    sources?.add(request.url.queryParameter("sl"))
                    val (code, body) = reply(endpoint, texts)
                    if (code == UNREACHABLE) throw UnknownHostException(request.url.host)
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(if (code == LOST_REPLY) 200 else code)
                        .message("test")
                        .body(if (code == LOST_REPLY) lostReplyBody() else body.toResponseBody("application/json".toMediaType()))
                        .build()
                },
            ).build()

    /** A reply whose connection is lost before its text arrives. */
    private fun lostReplyBody(): ResponseBody {
        val broken =
            object : InputStream() {
                override fun read(): Int = throw SocketTimeoutException("lost")
            }
        return broken.source().buffer().asResponseBody("application/json".toMediaType())
    }

    private class FakeAddressMemory : GoogleAddressMemory {
        var kept: String? = null
        val writes = mutableListOf<String>()

        override fun read(): String? = kept

        override fun write(name: String) {
            kept = name
            writes += name
        }
    }

    private companion object {
        /** A status [fakeGoogle] answers by failing to connect. */
        const val UNREACHABLE = -1

        /** A status [fakeGoogle] answers with HTTP 200 and a reply that breaks off. */
        const val LOST_REPLY = -2
    }
}
