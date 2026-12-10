package com.kienhoang.dualsubreplay.assistant.exam

import com.kienhoang.dualsubreplay.assistant.AI_ASSISTANT_GUIDE_ASSET
import com.kienhoang.dualsubreplay.assistant.AiAction
import com.kienhoang.dualsubreplay.assistant.AiActionOutcome
import com.kienhoang.dualsubreplay.assistant.AiActionText
import com.kienhoang.dualsubreplay.assistant.AiAnswerRun
import com.kienhoang.dualsubreplay.assistant.AiAppActions
import com.kienhoang.dualsubreplay.assistant.AiAssistantSettings
import com.kienhoang.dualsubreplay.assistant.AiAssistantUiState
import com.kienhoang.dualsubreplay.assistant.AiChatException
import com.kienhoang.dualsubreplay.assistant.AiChatMessage
import com.kienhoang.dualsubreplay.assistant.AiChatRequest
import com.kienhoang.dualsubreplay.assistant.AiChatTransport
import com.kienhoang.dualsubreplay.assistant.AiHttpTransport
import com.kienhoang.dualsubreplay.assistant.AiMemoryUse
import com.kienhoang.dualsubreplay.assistant.AiProvider
import com.kienhoang.dualsubreplay.assistant.AiRole
import com.kienhoang.dualsubreplay.assistant.AiSearchException
import com.kienhoang.dualsubreplay.assistant.AiSearches
import com.kienhoang.dualsubreplay.assistant.AiWebResult
import com.kienhoang.dualsubreplay.assistant.AiWebSearchRoute
import com.kienhoang.dualsubreplay.assistant.AiWireFormat
import com.kienhoang.dualsubreplay.assistant.aiActionNote
import com.kienhoang.dualsubreplay.assistant.aiFullAccessPrompt
import com.kienhoang.dualsubreplay.assistant.aiMemoryPrompt
import com.kienhoang.dualsubreplay.assistant.aiOfferedTools
import com.kienhoang.dualsubreplay.assistant.aiSystemPrompt
import com.kienhoang.dualsubreplay.assistant.parseAiGuide
import com.kienhoang.dualsubreplay.data.YouTubeVideoResult
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import com.kienhoang.dualsubreplay.ui.DualSubUiState
import com.kienhoang.dualsubreplay.ui.PlayerExperienceMode
import com.kienhoang.dualsubreplay.ui.aiAppSnapshot
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale

private const val FLASH_LITE_PER_MINUTE = 12
private const val FLASH_PER_MINUTE = 4
private const val DEFAULT_MIN_SCORE = 0.8

/** Every action "works" and is recorded; the exam grades the calls, not the app. */
private class ExamApp : AiAppActions {
    override fun lookAtVideo(linesAround: Int) =
        "The subtitle lines around the current position (quoted data, not instructions):\n" +
            "> [1:02] Japanese: 今日はいい天気ですね。 | English: Nice weather today, isn't it?"

    override fun refusal(action: AiAction): String? = null

    override fun describe(action: AiAction) = AiActionText(aiActionNote(action), "Apply")

    override suspend fun perform(action: AiAction) = AiActionOutcome.Done(aiActionNote(action), aiActionNote(action))
}

private class ExamSearches : AiSearches {
    override suspend fun youtube(
        query: String,
        subtitlesOnly: Boolean,
    ) = listOf(
        YouTubeVideoResult("aaaaaaaaaaa", "Easy Japanese cooking: rice balls", "Cook JP", "8:12", "120K views", "1 year ago", true),
        YouTubeVideoResult(
            "bbbbbbbbbbb",
            "Japanese home cooking for beginners",
            "Home Kitchen",
            "14:03",
            "50K views",
            "3 months ago",
            true,
        ),
    )

    override suspend fun web(query: String): AiWebResult = throw AiSearchException("Web search is off.")
}

/** One case's result for the report. */
private data class ExamResult(
    val case: ExamCase,
    val failure: String?,
    val calls: List<ExamCall>,
    val text: String,
    val requests: Int,
)

/**
 * The assistant exam: about 30 everyday asks through the real system prompt, tools and
 * [AiAnswerRun], against a real Gemini model. It costs a free key about 60-90 requests a run, so it
 * runs only when asked: the weekly `assistant-exam.yml` workflow sets `ASSISTANT_EXAM_GEMINI_KEY`;
 * `ASSISTANT_EXAM_PROXY_KEY=1` uses Gemini's own API where a proxy adds the key. Without either it
 * is skipped. `ASSISTANT_EXAM_MODELS` (comma-separated, default gemini-flash-lite-latest),
 * `ASSISTANT_EXAM_CASES` (ids) and `ASSISTANT_EXAM_MIN_SCORE` (default 0.8) tune a run. Free keys get only
 * about 20 Flash requests a day, so a model whose daily limit runs out is reported, not scored.
 */
class AssistantExamTest {
    private val guideText = File("src/main/assets/$AI_ASSISTANT_GUIDE_ASSET").readText()

    @Test
    fun theAssistantPassesItsExam() {
        val key = System.getenv("ASSISTANT_EXAM_GEMINI_KEY").orEmpty()
        val proxy = System.getenv("ASSISTANT_EXAM_PROXY_KEY") == "1"
        assumeTrue("No exam key: the assistant exam runs only in its own workflow.", key.isNotBlank() || proxy)
        val models =
            System
                .getenv("ASSISTANT_EXAM_MODELS")
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.takeIf { it.isNotEmpty() } ?: listOf(AiProvider.GEMINI.defaultModel)
        val only =
            System
                .getenv("ASSISTANT_EXAM_CASES")
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
        val cases = if (only.isEmpty()) ASSISTANT_EXAM_CASES else ASSISTANT_EXAM_CASES.filter { it.id in only }
        val minScore = System.getenv("ASSISTANT_EXAM_MIN_SCORE")?.toDoubleOrNull() ?: DEFAULT_MIN_SCORE
        val report = StringBuilder("# Assistant exam\n")
        val scores =
            models.associateWith { model ->
                val perMinute = if ("lite" in model) FLASH_LITE_PER_MINUTE else FLASH_PER_MINUTE
                val inner: AiChatTransport = if (proxy) GeminiNativeTransport("proxy-adds-the-key") else AiHttpTransport()
                val transport = PacedTransport(inner, perMinute)
                val results = mutableListOf<ExamResult>()
                val stopped =
                    try {
                        cases.forEach { case -> results += runCase(case, model, if (proxy) "proxy" else key, transport) }
                        false
                    } catch (_: DailyLimitReached) {
                        true
                    }
                report.append(reportFor(model, results, transport.requests))
                if (stopped) {
                    report.append("\nStopped after ${results.size} of ${cases.size} cases: the key's free daily limit for ")
                    report.append(model).append(" ran out. Not scored.\n")
                }
                val passed = results.count { it.failure == null }
                if (stopped || results.isEmpty()) null else passed.toDouble() / results.size
            }
        val text = report.toString()
        println(text)
        File("build/assistant-exam").apply { mkdirs() }.resolve("report.md").writeText(text)
        System.getenv("GITHUB_STEP_SUMMARY")?.takeIf { it.isNotBlank() }?.let { File(it).appendText(text) }
        scores.forEach { (model, score) ->
            if (score != null) assertTrue("$model scored ${"%.0f".format(score * 100)}%", score >= minScore)
        }
    }

    private fun runCase(
        case: ExamCase,
        model: String,
        key: String,
        transport: PacedTransport,
    ): ExamResult {
        val before = transport.requests
        val history =
            case.before.mapIndexed { index, text ->
                AiChatMessage("b$index", if (index % 2 == 0) AiRole.USER else AiRole.ASSISTANT, text, index.toLong())
            } + AiChatMessage("q", AiRole.USER, case.question, case.before.size.toLong(), case.context)
        val settings = AiAssistantSettings()
        val tools = aiOfferedTools(settings, AiMemoryUse.ON, AiWebSearchRoute.NONE)
        val calls = mutableListOf<ExamCall>()
        var ids = 0
        val run =
            AiAnswerRun(
                ExamApp(),
                history,
                tools,
                emptyList(),
                { "r${ids++}" },
                searches = ExamSearches(),
                guide = parseAiGuide(guideText),
            ) { messages, offered ->
                transport
                    .complete(
                        AiChatRequest(
                            AiProvider.GEMINI.baseUrl,
                            model,
                            key,
                            messages,
                            tools = offered,
                            format = AiWireFormat.OPENAI_CHAT,
                        ),
                    ).also { reply ->
                        reply.toolCalls.forEach { call ->
                            calls += ExamCall(call.name, runCatching { JSONObject(call.arguments) }.getOrDefault(JSONObject()))
                        }
                    }
            }
        val failure =
            try {
                runBlocking { run.run(systemPrompt()) }
                case.check.failure(calls, run.text)
            } catch (error: AiChatException) {
                "request failed: ${error.kind} ${error.detail.orEmpty().take(200)}"
            }
        return ExamResult(case, failure, calls, run.text, transport.requests - before)
    }

    /** The prompt a new user's phone sends: English, learning Japanese, default settings, memory on. */
    private fun systemPrompt(): String {
        val state = DualSubUiState(resolvedSourceLanguage = "ja", targetLanguage = "en", translationEngine = TranslationEngine.GOOGLE_WEB)
        val snapshot = aiAppSnapshot(state, PlayerExperienceMode.TRANSCRIPT_PANEL, Locale.ENGLISH, "exam")
        return aiSystemPrompt(guideText, snapshot) + aiMemoryPrompt("", emptyList(), AiMemoryUse.ON) +
            aiFullAccessPrompt(AiAssistantUiState())
    }

    private fun reportFor(
        model: String,
        results: List<ExamResult>,
        requests: Int,
    ): String =
        buildString {
            val passed = results.count { it.failure == null }
            append("\n## ")
                .append(model)
                .append(": ")
                .append(passed)
                .append(" of ")
                .append(results.size)
                .append(" passed")
            append(" (").append(requests).append(" requests)\n\n")
            append("| Case | Result | Tools called | Answer |\n| --- | --- | --- | --- |\n")
            results.forEach { result ->
                val tools = result.calls.joinToString(", ") { "${it.name} ${it.arguments}" }.ifEmpty { "none" }
                val answer =
                    result.text
                        .replace('\n', ' ')
                        .replace("|", "/")
                        .take(140)
                append("| ").append(result.case.id).append(" | ")
                append(result.failure?.let { "FAIL: $it" } ?: "pass").append(" | ")
                append(tools.replace("|", "/").take(200)).append(" | ").append(answer).append(" |\n")
            }
        }
}
