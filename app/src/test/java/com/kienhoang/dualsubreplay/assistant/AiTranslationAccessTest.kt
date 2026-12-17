package com.kienhoang.dualsubreplay.assistant

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiTranslationAccessTest {
    /** Refusals are remembered for the app run; each test starts from a service that refused nothing. */
    @Before
    fun forgetRefusals() = AiRefusedSettings.clear()

    private val gemini = AiAssistantSettings(provider = AiProvider.GEMINI, models = mapOf(AiProvider.GEMINI to "gemini-pro-latest"))

    @Test fun translationDefaultsToTheAssistantsModel() {
        assertEquals("gemini-pro-latest", aiTranslationModelName(gemini, null))
        assertEquals("gemini-pro-latest", aiTranslationModelName(gemini, ""))
        assertEquals(
            listOf("gemini-flash-lite-latest", "gemini-flash-latest", "gemini-4-hydrogen"),
            aiTranslationModelChoices(gemini),
        )
    }

    @Test fun aChosenModelIsUsedOnlyWhileTheServiceOffersIt() {
        assertEquals("gemini-flash-lite-latest", aiTranslationModelName(gemini, "gemini-flash-lite-latest"))
        assertEquals("gemini-pro-latest", aiTranslationModelName(gemini, "gpt-5-mini"))
    }

    @Test fun aServiceWithoutSuggestionsUsesTheAssistantsModel() {
        val custom = AiAssistantSettings(provider = AiProvider.CUSTOM, models = mapOf(AiProvider.CUSTOM to "my-model"))
        assertEquals("my-model", aiTranslationModelName(custom, null))
        assertEquals(emptyList<String>(), aiTranslationModelChoices(custom))
    }

    @Test fun thinkingIsTurnedOffWhereTheServiceAllowsIt() {
        assertNull(aiTranslationEffort(AiProvider.GEMINI, "gemini-flash-lite-latest"))
        assertNull(aiTranslationEffort(AiProvider.GEMINI, " GEMINI-Flash-Lite-Latest "))
        assertEquals("none", aiTranslationEffort(AiProvider.GEMINI, "gemini-2.5-flash"))
        assertEquals("none", aiTranslationEffort(AiProvider.OPENAI, "gpt-6-luna"))
        assertEquals("minimal", aiTranslationEffort(AiProvider.OPENAI, "gpt-5-mini"))
        assertNull(aiTranslationEffort(AiProvider.CLAUDE, "claude-haiku-5-5"))
    }

    @Test fun aChosenThinkingLevelIsSentOnlyWhereTheServiceTakesIt() {
        assertEquals("low", aiTranslationEffort(AiProvider.GEMINI, "gemini-flash-lite-latest", AiTranslationThinking.LOW))
        assertEquals("medium", aiTranslationEffort(AiProvider.OPENAI, "gpt-5-mini", AiTranslationThinking.MEDIUM))
        assertEquals("minimal", aiTranslationEffort(AiProvider.OPENAI, "gpt-5-mini", AiTranslationThinking.OFF))
        assertNull(aiTranslationEffort(AiProvider.CLAUDE, "claude-haiku-5-5", AiTranslationThinking.MEDIUM))
        assertNull(aiTranslationEffort(AiProvider.OPENROUTER, "openrouter/free", AiTranslationThinking.LOW))
    }

    @Test fun onlyGeminiAndOpenAiOfferThinkingLevels() {
        assertEquals(AiTranslationThinking.entries, aiTranslationThinkingLevels(AiProvider.GEMINI))
        assertEquals(AiTranslationThinking.entries, aiTranslationThinkingLevels(AiProvider.OPENAI))
        listOf(AiProvider.CLAUDE, AiProvider.OPENROUTER, AiProvider.OPENCODE_ZEN, AiProvider.OPENCODE_GO, AiProvider.CUSTOM)
            .forEach { assertEquals(it.key, emptyList<AiTranslationThinking>(), aiTranslationThinkingLevels(it)) }
    }

    @Test fun offKeepsTheOldCacheAndEachLevelTranslatesApart() {
        assertEquals("gemini/m", aiTranslationScope(AiProvider.GEMINI, "m", AiTranslationThinking.OFF))
        assertEquals("gemini/m+thinking-low", aiTranslationScope(AiProvider.GEMINI, "m", AiTranslationThinking.LOW))
        assertEquals("claude/m", aiTranslationScope(AiProvider.CLAUDE, "m", AiTranslationThinking.MEDIUM))
    }

    @Test fun storedThinkingDefaultsToOff() {
        assertEquals(AiTranslationThinking.OFF, storedAiTranslationThinking(null))
        assertEquals(AiTranslationThinking.OFF, storedAiTranslationThinking("high"))
        assertEquals(AiTranslationThinking.MEDIUM, storedAiTranslationThinking("medium"))
    }

    @Test fun theChosenLevelGoesWithEveryRequest() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaOnlyKey0000000000000000000000000000")
            val efforts = mutableListOf<String?>()
            val transport =
                AiChatTransport { request ->
                    efforts += request.reasoningEffort
                    AiReply("ok")
                }
            val model =
                aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0), AiTranslationThinking.MEDIUM)!!
            model.ask("system", "user")
            assertEquals(listOf<String?>("medium"), efforts)
            assertEquals("gemini/gemini-pro-latest+thinking-medium", model.scope)
        }

    @Test fun requestsTakeTurnsOverTheKeys() =
        runBlocking {
            val pacer = AiKeyPacer(intervalMs = 0)
            val asked = List(4) { pacer.take(listOf("a", "b")) }
            assertEquals(listOf("a", "b", "a", "b"), asked)
        }

    /**
     * lion737 (Discussion #81, 2026-11-16): a tapped word's meaning waited up to 6 s behind the line's
     * own request. An urgent request goes at once and pushes the waiting background request back.
     */
    @Test fun aTappedWordGoesAheadOfAWaitingBackgroundRequest() =
        runTest {
            val pacer = AiKeyPacer(now = { testScheduler.currentTime })
            pacer.take(listOf("a"))
            val background = async { pacer.take(listOf("a")).also { assertEquals(7_000L, currentTime) } }
            delay(1_000)
            assertEquals("a", pacer.take(listOf("a"), urgent = true))
            assertEquals(1_000L, currentTime)
            assertEquals("a", background.await())
        }

    @Test fun tappedWordsStillKeepTheMinuteBudget() =
        runTest {
            val pacer = AiKeyPacer(now = { testScheduler.currentTime })
            repeat(AI_TRANSLATION_KEY_REQUESTS_PER_MINUTE) { pacer.take(listOf("a"), urgent = true) }
            assertEquals(0L, currentTime)
            pacer.take(listOf("a"), urgent = true)
            assertEquals(60_000L, currentTime)
        }

    /** lion737 (Discussion #81, 2026-11-20): background requests leave part of the minute for taps. */
    @Test fun backgroundRequestsLeaveRoomForTappedWords() =
        runTest {
            val pacer = AiKeyPacer(now = { testScheduler.currentTime }, intervalMs = 0)
            val background = AI_TRANSLATION_KEY_REQUESTS_PER_MINUTE - AI_TRANSLATION_KEY_URGENT_RESERVE
            repeat(background) { pacer.take(listOf("a")) }
            assertEquals(0L, currentTime)
            repeat(AI_TRANSLATION_KEY_URGENT_RESERVE) { pacer.take(listOf("a"), urgent = true) }
            assertEquals(0L, currentTime)
            pacer.take(listOf("a"))
            assertEquals(60_000L, currentTime)
        }

    @Test fun aLimitedKeyRestsLongerEachTimeAndEveryKeyRestingMeansGoogle() =
        runBlocking {
            var now = 0L
            val pacer = AiKeyPacer(now = { now }, intervalMs = 0)
            pacer.limited("a")
            assertEquals("b", pacer.take(listOf("a", "b")))
            pacer.limited("b")
            assertNull(pacer.take(listOf("a", "b")))
            now = AI_TRANSLATION_KEY_REST_MS
            assertEquals("a", pacer.take(listOf("a")))
            pacer.limited("a")
            now += AI_TRANSLATION_KEY_REST_MS
            assertNull(pacer.take(listOf("a")))
            now += AI_TRANSLATION_KEY_REST_MS
            assertEquals("a", pacer.take(listOf("a")))
        }

    @Test fun tryAgainWakesEveryRestingKey() =
        runBlocking {
            val pacer = AiKeyPacer(intervalMs = 0)
            pacer.limited("a")
            pacer.rejected("b")
            assertNull(pacer.take(listOf("a", "b")))
            pacer.wakeAll()
            assertEquals("a", pacer.take(listOf("a", "b")))
            assertEquals("b", pacer.take(listOf("a", "b")))
        }

    @Test fun aKeyAddedWhileEveryKeyRestsIsAskedAtOnce() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaFirstKey000000000000000000000000000")
            val keys = mutableListOf<String>()
            val transport =
                AiChatTransport { request ->
                    keys += request.apiKey
                    if (request.apiKey.startsWith("AIzaFirst")) throw AiChatException(AiErrorKind.RATE_LIMITED)
                    AiReply("{\"sentences\":[]}")
                }
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            val failure = runCatching { model.ask("system", "user") }.exceptionOrNull() as AiChatException
            assertEquals(AiErrorKind.RATE_LIMITED, failure.kind)
            // The same model, made when the video opened, finds the key added afterwards.
            store.add(AiProvider.GEMINI, "AIzaSecondKey00000000000000000000000000")
            assertEquals("{\"sentences\":[]}", model.ask("system", "user"))
            assertEquals(listOf("AIzaFirst", "AIzaSecond"), keys.map { it.take(it.indexOf("Key")) })
        }

    @Test fun aRateLimitedKeyHandsTheRequestToTheNextKey() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaFirstKey000000000000000000000000000")
            store.add(AiProvider.GEMINI, "AIzaSecondKey00000000000000000000000000")
            val keys = mutableListOf<String>()
            val transport =
                AiChatTransport { request ->
                    keys += request.apiKey
                    if (request.apiKey.startsWith("AIzaFirst")) throw AiChatException(AiErrorKind.RATE_LIMITED)
                    AiReply("{\"sentences\":[]}")
                }
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            assertEquals("{\"sentences\":[]}", model.ask("system", "user"))
            assertEquals(2, keys.size)
            assertEquals("gemini/gemini-pro-latest", model.scope)
        }

    @Test fun aRefusedThinkingSettingIsDroppedAndAskedAgain() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaOnlyKey0000000000000000000000000000")
            val efforts = mutableListOf<String?>()
            val transport =
                AiChatTransport { request ->
                    efforts += request.reasoningEffort
                    if (request.reasoningEffort != null) throw AiChatException(AiErrorKind.UNSUPPORTED_THINKING)
                    AiReply("ok")
                }
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            assertEquals("ok", model.ask("system", "user"))
            assertEquals(listOf("none", null), efforts)
        }

    /**
     * lion737 (Discussion #81, 2026-11-20): every tapped word gets a new model. A thinking setting the
     * service refused is not sent again by the next one, so the word is not asked twice.
     */
    @Test fun aRefusedThinkingSettingIsRememberedForTheNextTappedWord() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaOnlyKey0000000000000000000000000000")
            val efforts = mutableListOf<String?>()
            val transport =
                AiChatTransport { request ->
                    efforts += request.reasoningEffort
                    if (request.reasoningEffort != null) throw AiChatException(AiErrorKind.UNSUPPORTED_THINKING)
                    AiReply("ok")
                }
            repeat(2) {
                val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0), urgent = true)!!
                assertEquals("ok", model.ask("system", "user"))
            }
            assertEquals(listOf("none", null, null), efforts)
        }

    @Test fun theAnswerIsHandedOverWhileItStreams() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaOnlyKey0000000000000000000000000000")
            val transport =
                object : AiChatTransport {
                    override suspend fun complete(request: AiChatRequest): AiReply = error("must stream")

                    override suspend fun stream(
                        request: AiChatRequest,
                        onText: (String) -> Unit,
                    ): AiReply {
                        onText("{\"sentences\":[")
                        onText("{\"id\":1}]}")
                        return AiReply("{\"sentences\":[{\"id\":1}]}")
                    }
                }
            val pieces = mutableListOf<String>()
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            model.ask("system", "user") { pieces += it }
            assertEquals(listOf("{\"sentences\":[", "{\"id\":1}]}"), pieces)
        }

    @Test fun aFailureAfterPartOfTheAnswerIsNotAskedAgainWithAnotherKey() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaFirstKey000000000000000000000000000")
            store.add(AiProvider.GEMINI, "AIzaSecondKey00000000000000000000000000")
            var calls = 0
            val transport =
                object : AiChatTransport {
                    override suspend fun complete(request: AiChatRequest): AiReply = error("must stream")

                    override suspend fun stream(
                        request: AiChatRequest,
                        onText: (String) -> Unit,
                    ): AiReply {
                        calls++
                        onText("{\"sentences\":[")
                        throw AiChatException(AiErrorKind.RATE_LIMITED)
                    }
                }
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            try {
                model.ask("system", "user")
                fail("expected a failure")
            } catch (_: AiChatException) {
            }
            assertEquals(1, calls)
        }

    @Test fun noKeyMeansNoModel() {
        assertNull(aiTranslationModel(gemini, null, AiKeyStore(MapStorage(), FakeCipher()), { error("unused") }))
    }

    @Test fun aRejectedKeyIsNotAskedAgain() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaBadKey00000000000000000000000000000")
            var calls = 0
            val transport =
                AiChatTransport {
                    calls++
                    throw AiChatException(AiErrorKind.INVALID_KEY)
                }
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            repeat(2) {
                try {
                    model.ask("system", "user")
                    fail("expected a failure")
                } catch (_: AiChatException) {
                }
            }
            assertEquals(1, calls)
            assertTrue(store.keys(AiProvider.GEMINI).isNotEmpty())
        }

    @Test fun geminiAndOpenAiAskForTheJsonShapeOthersDoNot() {
        assertTrue(aiTranslationResponseFormat(AiProvider.GEMINI).orEmpty().contains("\"json_schema\""))
        assertTrue(aiTranslationResponseFormat(AiProvider.OPENAI).orEmpty().contains("\"json_schema\""))
        listOf(AiProvider.CLAUDE, AiProvider.OPENROUTER, AiProvider.OPENCODE_ZEN, AiProvider.OPENCODE_GO, AiProvider.CUSTOM)
            .forEach { assertNull(it.key, aiTranslationResponseFormat(it)) }
    }

    @Test fun aRefusedJsonSchemaFallsBackToJsonObjectBeforePlainText() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaOnlyKey0000000000000000000000000000")
            val formats = mutableListOf<String?>()
            val transport =
                AiChatTransport { request ->
                    formats += request.responseFormat
                    if (request.responseFormat.orEmpty().contains("\"json_schema\"")) {
                        throw AiChatException(AiErrorKind.BAD_REQUEST, "Schema not supported")
                    }
                    AiReply("{\"sentences\":[]}", finishReason = "stop")
                }
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            model.ask("system", "user")
            aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!.ask("system", "user")
            assertEquals(3, formats.size)
            assertTrue(formats[0].orEmpty().contains("\"json_schema\""))
            assertTrue(formats[1].orEmpty().contains("\"json_object\""))
            assertTrue(formats[2].orEmpty().contains("\"json_object\""))
            assertEquals("format=json_object, finish=stop", model.lastDiagnostic)
        }

    @Test fun aRefusedJsonShapeIsDroppedOnceAndForAll() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaOnlyKey0000000000000000000000000000")
            val formats = mutableListOf<String?>()
            val transport =
                AiChatTransport { request ->
                    formats += request.responseFormat
                    if (request.responseFormat != null) throw AiChatException(AiErrorKind.BAD_REQUEST, "Unknown name \"response_format\"")
                    AiReply("{\"sentences\":[]}")
                }
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            model.ask("system", "user")
            model.ask("system", "user")
            assertEquals(4, formats.size)
            assertTrue(formats[0].orEmpty().contains("\"json_schema\""))
            assertTrue(formats[1].orEmpty().contains("\"json_object\""))
            assertEquals(listOf<String?>(null, null), formats.drop(2))
            assertEquals("format=none, finish=none", model.lastDiagnostic)
        }

    // Owner report 2026-12-11: an unrelated 400 dropped the schema for the whole app run, and
    // Gemini then answered in plain text ("The AI reply has no JSON.") with three working keys.
    @Test fun aRequestRefusedWithoutTheSchemaTooKeepsTheSchema() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaOnlyKey0000000000000000000000000000")
            val formats = mutableListOf<String?>()
            var refuse = true
            val transport =
                AiChatTransport { request ->
                    formats += request.responseFormat
                    if (refuse) throw AiChatException(AiErrorKind.BAD_REQUEST, "Request contains an invalid argument.")
                    AiReply("{\"sentences\":[]}")
                }
            val model = aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!
            assertTrue(runCatching { model.ask("system", "user") }.isFailure)
            val refused = formats.size
            refuse = false
            model.ask("system", "user")
            aiTranslationModel(gemini, null, store, transport, AiKeyPacer(intervalMs = 0))!!.ask("system", "user")
            assertTrue(formats[0].orEmpty().contains("\"json_schema\""))
            assertTrue(formats[1].orEmpty().contains("\"json_object\""))
            assertNull(formats[2])
            assertEquals(refused + 2, formats.size)
            assertTrue(formats.drop(refused).all { it.orEmpty().contains("\"json_schema\"") })
        }

    // lion737, #81, 2026-12-13: a tapped word's meaning was held to the subtitle JSON schema, and
    // Gemini answered {"sentences": [{"id": 1, "rows": ["təxminən"]}]}, which the bar showed as is.
    @Test fun aPlainTextRequestCarriesNoJsonSchema() =
        runBlocking {
            val store = AiKeyStore(MapStorage(), FakeCipher())
            store.add(AiProvider.GEMINI, "AIzaOnlyKey0000000000000000000000000000")
            val formats = mutableListOf<String?>()
            val transport =
                AiChatTransport { request ->
                    formats += request.responseFormat
                    AiReply("təxminən")
                }
            val pacer = AiKeyPacer(intervalMs = 0)
            aiTranslationModel(gemini, null, store, transport, pacer, shape = AiReplyShape.PLAIN_TEXT)!!.ask("system", "user")
            aiTranslationModel(gemini, null, store, transport, pacer)!!.ask("system", "user")
            assertNull(formats[0])
            assertTrue(formats[1] != null)
        }
}
