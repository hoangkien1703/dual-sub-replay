package com.kienhoang.dualsubreplay.translation

import com.kienhoang.dualsubreplay.data.IS_PLAY_BUILD
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.data.RemoteSwitchState
import com.kienhoang.dualsubreplay.data.ResponseLimitExceededException
import com.kienhoang.dualsubreplay.data.readUtf8WithLimit
import com.kienhoang.dualsubreplay.data.writingSystems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/*
 * Online engine: Google Translate's free web endpoints, the ones many browser extensions use. They
 * need no key but are not an official API, so Google can throttle or block them at any time. Like
 * those extensions, the app sends many texts per request and retries short outages. A line Google
 * leaves blank is asked again alone and otherwise translated on the device by the caller; the other
 * lines keep Google's translation. When Google still fails, the player translates that video on the
 * device and checks Google again later.
 */

internal const val MAX_GOOGLE_RESPONSE_BYTES = 1024 * 1024
private const val GOOGLE_REQUEST_TIMEOUT_MS = 15_000L

/** An address that cannot be connected to hands over to the next one after this long, not the full request time. */
private const val GOOGLE_CONNECT_TIMEOUT_MS = 5_000L

/** One request carries at most this many texts and characters, well under the endpoints' limits. */
internal const val MAX_GOOGLE_BATCH_TEXTS = 128
internal const val MAX_GOOGLE_BATCH_CHARS = 5_000

/**
 * Pauses before retrying a failing or unreachable Google; after the last one the player switches to
 * on-device translation. A block (every endpoint answered 403/429) is not retried: it lasts longer.
 */
internal val GOOGLE_RETRY_DELAYS_MS = listOf(1_000L, 3_000L, 7_000L)

/** While a video translates on the device after a Google failure, Google is tried again this often. */
internal const val GOOGLE_RECHECK_INTERVAL_MS = 120_000L

/**
 * Endpoints in the order they are tried. A refused (HTTP 403/429) or unreachable one hands over to the next, and the
 * one that last worked is tried first. The batch endpoints translate many texts in one request.
 */
internal enum class GoogleEndpoint(
    val url: String,
    val client: String,
    val batch: Boolean,
) {
    BATCH("https://translate.googleapis.com/translate_a/t", "gtx", batch = true),
    EXTENSION_BATCH("https://clients5.google.com/translate_a/t", "dict-chrome-ex", batch = true),

    /** One text per request; since September 2026 `gtx` is refused here for some users, so it uses `at`. */
    SINGLE("https://translate.googleapis.com/translate_a/single", "at", batch = false),

    /** Google Translate's own web host, another way in when the others cannot be reached (2026-10-19). */
    WEB_BATCH("https://translate.google.com/translate_a/t", "gtx", batch = true),
    ;

    /** Host and path, so the problem details say which address failed. */
    val label: String get() = url.removePrefix("https://")
}

class GoogleTranslateException(
    message: String,
    cause: Throwable? = null,
    /** A server error or no connection: worth retrying after a pause. */
    val retryable: Boolean = false,
    /** The endpoint refused the client (HTTP 403/429) or left every line blank; another endpoint may still work. */
    val blocked: Boolean = false,
    /** The HTTP status Google answered with, when it answered with an error. */
    val status: Int? = null,
    /** The address could not be reached at all; another address may still work. */
    val unreachable: Boolean = false,
) : IOException(message, cause)

/** The same error naming [endpoint], so the problem details say which Google address failed. */
private fun GoogleTranslateException.at(endpoint: GoogleEndpoint): GoogleTranslateException =
    GoogleTranslateException("${message.orEmpty().removeSuffix(".")} (${endpoint.label}).", cause, retryable, blocked, status, unreachable)

/** Why the phone could not reach an address, in words, so the problem details say more than "could not be reached". */
internal fun connectionProblem(error: IOException): String =
    when (error) {
        is UnknownHostException -> "address lookup (DNS) failed"
        is ConnectException -> "connection refused"
        is SSLException -> "secure connection failed: ${error.message}"
        is InterruptedIOException ->
            if (error.message.orEmpty().contains("connect", ignoreCase = true)) {
                "no connection within ${GOOGLE_CONNECT_TIMEOUT_MS / 1_000} s"
            } else {
                "no reply within ${GOOGLE_REQUEST_TIMEOUT_MS / 1_000} s"
            }
        else -> "${error.javaClass.simpleName}: ${error.message}"
    }

/** What each tried address did, such as "translate.googleapis.com/translate_a/t: connection refused". */
internal fun googleFailureList(failures: List<Pair<GoogleEndpoint, GoogleTranslateException>>): String =
    failures.joinToString("; ") { (endpoint, error) ->
        val reason = error.status?.let { "HTTP $it" } ?: (error.cause as? IOException)?.let(::connectionProblem) ?: "blank reply"
        "${endpoint.label}: $reason"
    }

/** Every address failed and at least one could not be reached: worth retrying, and the detail says why each failed. */
internal fun googleUnreachableEverywhere(failures: List<Pair<GoogleEndpoint, GoogleTranslateException>>): GoogleTranslateException =
    GoogleTranslateException(
        "Google Translate could not be reached on any address: ${googleFailureList(failures)}.",
        retryable = true,
        unreachable = true,
    )

/** Every address refused or answered blank: the detail lists each one with its status. */
internal fun googleRefusedEverywhere(refusals: List<Pair<GoogleEndpoint, GoogleTranslateException>>): GoogleTranslateException {
    val answers = refusals.map { (endpoint, error) -> "${endpoint.label} ${error.status?.let { "HTTP $it" } ?: "blank reply"}" }
    return GoogleTranslateException("Google Translate refused on every address: ${answers.joinToString(", ")}.", blocked = true)
}

/** Google's language codes match the app's except for Chinese: Simplified is zh-CN, Traditional keeps zh-TW. */
internal fun googleLanguageCode(appCode: String): String =
    when (val normalized = TranslationLanguages.targetCode(appCode)) {
        "zh" -> "zh-CN"
        else -> normalized
    }

/**
 * The `sl` Google is asked to translate from. A video whose captions are already in the language to
 * translate to still has lines in other languages, such as an English clip inside a Vietnamese video
 * (Kien's screenshot, 2026-12-09): Google detects each line's language, translates the foreign ones
 * and sends the others back as they are.
 */
internal fun googleSourceCode(
    source: String,
    target: String,
): String = if (TranslationLanguages.targetCode(source) == TranslationLanguages.targetCode(target)) "auto" else googleLanguageCode(source)

/**
 * The `sl` for one line. A line mostly written in letters the caption language does not use, such as
 * Chinese speech inside an English video's captions (Kien's screenshot, 2026-12-12), is sent with
 * "auto": told it is English, Google sends the Chinese back as it is, and the device then guessed.
 */
internal fun googleSourceCode(
    source: String,
    target: String,
    text: String,
): String = if (isInOtherWritingSystem(text, source)) "auto" else googleSourceCode(source, target)

/** Whether most of [text]'s letters are in writing systems [language] does not use. */
internal fun isInOtherWritingSystem(
    text: String,
    language: String,
): Boolean {
    val letters = text.codePoints().filter(Character::isLetter).toArray()
    if (letters.isEmpty()) return false
    val own = writingSystems(TranslationLanguages.targetCode(language))
    val foreign = letters.count { Character.UnicodeScript.of(it) !in own }
    return foreign * 2 > letters.size
}

/** Google answers a refused client with 403 or 429 ("automated queries"); another endpoint may still work. */
internal fun isBlockedGoogleStatus(code: Int): Boolean = code == 403 || code == 429

/** The addresses in a remote switch's order (only names the app knows), or every address in the app's order. */
internal fun googleEndpointsFor(names: List<String>?): List<GoogleEndpoint> =
    names
        ?.mapNotNull { name -> GoogleEndpoint.entries.firstOrNull { it.name == name } }
        ?.distinct()
        ?.takeIf { it.isNotEmpty() }
        ?: GoogleEndpoint.entries

/**
 * How many requests in a row met a refusal (HTTP 403/429) at some address, even when another address
 * then worked: Google is limiting this network, so background requests slow down. A request that no
 * address refused starts over at 0; one that could not reach Google leaves it as it was.
 */
internal fun nextRefusalStreak(
    streak: Int,
    refused: Boolean,
    reached: Boolean,
): Int =
    when {
        refused -> streak + 1
        reached -> 0
        else -> streak
    }

/** Endpoint indices to try, starting with the one that last worked. */
internal fun googleClientOrder(
    preferred: Int,
    count: Int,
): List<Int> = (0 until count).map { (it + preferred.coerceIn(0, maxOf(0, count - 1))) % count }

/** Splits [texts] into requests of at most [maxTexts] texts and [maxChars] characters (a longer text goes alone). */
internal fun googleBatches(
    texts: List<String>,
    maxTexts: Int = MAX_GOOGLE_BATCH_TEXTS,
    maxChars: Int = MAX_GOOGLE_BATCH_CHARS,
): List<List<String>> {
    val batches = mutableListOf<List<String>>()
    var current = mutableListOf<String>()
    var chars = 0
    for (text in texts) {
        if (current.isNotEmpty() && (current.size >= maxTexts || chars + text.length > maxChars)) {
            batches += current
            current = mutableListOf()
            chars = 0
        }
        current += text
        chars += text.length
    }
    if (current.isNotEmpty()) batches += current
    return batches
}

/**
 * Reads a batch reply: one entry per text, either the translation or `[translation, detected language]`.
 * A line Google left blank is null, so the other lines are kept.
 */
internal fun parseGoogleBatchTranslation(
    body: String,
    count: Int,
): List<String?> {
    val trimmed = body.trimStart()
    if (!trimmed.startsWith("[")) throw GoogleTranslateException("Google Translate returned a web page instead of a translation.")
    val entries =
        try {
            JSONArray(trimmed)
        } catch (error: JSONException) {
            throw GoogleTranslateException("Google Translate returned an unreadable reply.", error)
        }
    if (entries.length() != count) throw GoogleTranslateException("Google Translate returned ${entries.length()} of $count translations.")
    return (0 until count).map { index ->
        val entry = entries.opt(index)
        val text = (if (entry is JSONArray) entry.opt(0) else entry) as? String
        text?.trim()?.takeIf { it.isNotEmpty() }
    }
}

/**
 * Whether Google sent [text] back as its own translation into [target]: the same letters, mostly in a
 * writing system [target] does not use. A Chinese line came back as the same Chinese for English
 * (Kien's screenshot, 2026-12-01). Names and words kept in Latin letters ("OK", "iPhone") are not echoes.
 */
internal fun isSourceEcho(
    text: String,
    translation: String,
    target: String,
): Boolean {
    val letters = text.codePoints().filter(Character::isLetter).toArray()
    if (letters.isEmpty() || comparable(text) != comparable(translation)) return false
    val targetScripts = writingSystems(target)
    val foreign =
        letters.count { codePoint ->
            val script = Character.UnicodeScript.of(codePoint)
            script != Character.UnicodeScript.LATIN && script !in targetScripts
        }
    return foreign * 2 > letters.size
}

/** [text]'s letters and digits, lower case, without spaces or punctuation. */
private fun comparable(text: String): String =
    buildString {
        text
            .lowercase()
            .codePoints()
            .filter(Character::isLetterOrDigit)
            .forEach(::appendCodePoint)
    }

/** Joins the translated text of every sentence segment in Google's `[[["text","source",…],…],…]` reply; null when blank. */
internal fun parseGoogleTranslation(body: String): String? = googleReplyArray(body).translationText()

internal fun googleReplyArray(body: String): JSONArray {
    val trimmed = body.trimStart()
    if (!trimmed.startsWith("[")) throw GoogleTranslateException("Google Translate returned a web page instead of a translation.")
    return try {
        JSONArray(trimmed)
    } catch (error: JSONException) {
        throw GoogleTranslateException("Google Translate returned an unreadable reply.", error)
    }
}

internal fun JSONArray.translationText(): String? {
    val segments = optJSONArray(0) ?: return null
    val translated =
        buildString {
            for (index in 0 until segments.length()) {
                val segment = segments.optJSONArray(index) ?: continue
                if (!segment.isNull(0)) append(segment.optString(0))
            }
        }.trim()
    return translated.takeIf { it.isNotEmpty() }
}

internal fun googleTranslateUrl(
    endpoint: GoogleEndpoint,
    source: String,
    target: String,
    // What a single-text reply holds: t the translation, at alternatives, bd the dictionary.
    parts: List<String> = listOf("t"),
): HttpUrl =
    endpoint.url
        .toHttpUrl()
        .newBuilder()
        .addQueryParameter("client", endpoint.client)
        .addQueryParameter("sl", source)
        .addQueryParameter("tl", target)
        .apply { if (!endpoint.batch) parts.forEach { addQueryParameter("dt", it) } }
        .build()

class GoogleWebTranslator(
    cacheDirectory: File? = null,
    private val retryDelaysMs: List<Long> = GOOGLE_RETRY_DELAYS_MS,
    private val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(GOOGLE_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(GOOGLE_REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(GOOGLE_REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build(),
    /** Keeps the address that last worked across restarts; null keeps it only while this translator lives. */
    private val addressMemory: GoogleAddressMemory? = null,
    /** The address names to try, in order (see [googleEndpointsFor]): a remote switch may reorder them or leave some out. */
    private val addressNames: () -> List<String>? = { RemoteSwitchState.switches.value.googleTranslateAddresses },
) {
    private fun addresses(): List<GoogleEndpoint> = googleEndpointsFor(addressNames())

    // Separate from the on-device caches, so switching engines never shows the other engine's result.
    private val diskCache = cacheDirectory?.let { TranslationDiskCache(it) }

    // Five minutes ahead, with row prefixes, is a few hundred texts; keep them all in memory.
    private val cache = TranslationCache(maxEntries = 1_024, maxCharacters = 256_000)

    // Answers of [otherMeanings] by languages and word, so tapping a word again sends nothing.
    private val otherMeanings = TranslationCache(maxEntries = 200, maxCharacters = 32_000)

    @Volatile private var preferredEndpoint = rememberedAddress(addressMemory, GoogleEndpoint.entries)

    private val failures = MutableStateFlow<String?>(null)

    /** See [nextRefusalStreak]; the background translation waits longer while it is above 0. */
    @Volatile var refusalStreak = 0
        private set

    /**
     * What the addresses tried by the latest request did so far (see [googleFailureList]); null while
     * it has not failed anywhere yet. The player shows it while it waits for Google in the background.
     */
    val problems: StateFlow<String?> = failures.asStateFlow()

    /** A selected word has its own cache key so a prefetched subtitle cannot supply its dictionary meaning or vice versa. */
    internal suspend fun translateSelection(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        text: String,
    ): String? {
        if (!isDictionaryWord(text) || IS_PLAY_BUILD || GoogleEndpoint.SINGLE !in addresses()) {
            return translate(sourceLanguageCode, targetLanguageCode, text)
        }
        val source = TranslationLanguages.targetCode(sourceLanguageCode)
        val target = TranslationLanguages.targetCode(targetLanguageCode)
        val wordKey = "word:$source"
        cached(wordKey, target, text)?.let { return it }
        val result = lookUpWord(source, target, text) ?: return translate(source, target, text)
        remember(wordKey, target, listOf(text), listOf(result.main))
        otherMeanings.put(source, target, text, result.meanings.joinToString("\n"))
        return result.main
    }

    /** A slow or unavailable dictionary should leave the normal cache, address order and subtitle fallback usable. */
    private suspend fun lookUpWord(
        source: String,
        target: String,
        word: String,
    ): GoogleWordResult? {
        if (refusalStreak > 0) return null
        val code = googleSourceCode(source, target, word)
        val url = googleTranslateUrl(GoogleEndpoint.SINGLE, code, googleLanguageCode(target), listOf("t", "at", "bd"))
        return try {
            val body = withTimeoutOrNull(GOOGLE_WAIT_MOBILE_MS) { send(url, listOf(word)) } ?: return null
            parseGoogleWord(body, word)?.takeUnless { isSourceEcho(word, it.main, target) }
        } catch (_: GoogleTranslateException) {
            null
        }
    }

    /** [text] through Google, or null when every Google address leaves it blank. */
    suspend fun translate(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        text: String,
    ): String? {
        val source = TranslationLanguages.targetCode(sourceLanguageCode)
        val target = TranslationLanguages.targetCode(targetLanguageCode)
        if (text.isBlank()) return text
        cached(source, target, text)?.let { return it }
        val first = requestWithRetry(googleSourceCode(source, target, text), googleLanguageCode(target), listOf(text))
        val translated = first.lines.single() ?: askOtherAddresses(source, target, text, first.hadEcho) ?: return null
        remember(source, target, listOf(text), listOf(translated))
        return translated
    }

    /**
     * Translates [texts] in as few requests as possible; cached and repeated texts are not sent again.
     * A line Google left blank is null and stays uncached, so a later call asks for it again.
     */
    suspend fun translateAll(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        texts: List<String>,
    ): List<String?> {
        val source = TranslationLanguages.targetCode(sourceLanguageCode)
        val target = TranslationLanguages.targetCode(targetLanguageCode)
        val results = HashMap<String, String>()
        val missing = LinkedHashSet<String>()
        for (text in texts.distinct()) {
            val known = if (text.isBlank()) text else cached(source, target, text)
            if (known != null) results[text] = known else missing += text
        }
        for (batch in googleBatches(missing.toList())) {
            val translated =
                bySourceCode(source, target, batch) { code, texts -> requestWithRetry(code, googleLanguageCode(target), texts) }
            batch.zip(translated).forEach { (text, translation) -> if (translation != null) results[text] = translation }
            remember(source, target, batch, translated)
        }
        return texts.map(results::get)
    }

    /**
     * Sends one batch at most: the first [texts] not cached yet, without retries, and returns the texts it
     * sent (none when every text was cached). A background prefetch calls this a step at a time.
     */
    suspend fun translateNextBatch(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        texts: List<String>,
    ): List<String> {
        val source = TranslationLanguages.targetCode(sourceLanguageCode)
        val target = TranslationLanguages.targetCode(targetLanguageCode)
        val missing = texts.distinct().filter { !it.isBlank() && cached(source, target, it) == null }
        val batch = googleBatches(missing).firstOrNull() ?: return emptyList()
        remember(
            source,
            target,
            batch,
            bySourceCode(source, target, batch) { code, texts -> request(code, googleLanguageCode(target), texts) },
        )
        return batch
    }

    /**
     * Sends [texts] in one request per `sl` they need (see [googleSourceCode]): usually one, a second
     * only for lines in another writing system. The answers come back in [texts]' order.
     */
    private suspend fun bySourceCode(
        source: String,
        target: String,
        texts: List<String>,
        send: suspend (sourceCode: String, texts: List<String>) -> GoogleReply,
    ): List<String?> {
        val answers = arrayOfNulls<String>(texts.size)
        texts.indices.groupBy { googleSourceCode(source, target, texts[it]) }.forEach { (code, indices) ->
            indices.zip(send(code, indices.map(texts::get)).lines).forEach { (index, answer) -> answers[index] = answer }
        }
        return answers.toList()
    }

    /** A line the last working address left blank, sent alone to each other address until one translates it. */
    private suspend fun askOtherAddresses(
        source: String,
        target: String,
        text: String,
        firstWasEcho: Boolean,
    ): String? {
        val endpoints = addresses()
        var hadEcho = firstWasEcho
        for (index in googleClientOrder(startIndex(endpoints), endpoints.size).drop(1)) {
            // A mislabeled line can share the track's script. Let Google detect it on the next attempt.
            val code = if (hadEcho) "auto" else googleSourceCode(source, target, text)
            val reply =
                try {
                    sendAll(endpoints[index], code, googleLanguageCode(target), listOf(text))
                } catch (_: GoogleTranslateException) {
                    continue
                }
            reply.lines.single()?.let { return it }
            hadEcho = hadEcho || reply.hadEcho
        }
        if (hadEcho) ProblemLog.record(ProblemArea.GOOGLE_TRANSLATE, "Line still untranslated after Google retries")
        return null
    }

    /** What Google translated earlier for [text], or null; never sends a request. */
    suspend fun cachedTranslation(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        text: String,
    ): String? {
        val source = TranslationLanguages.targetCode(sourceLanguageCode)
        val target = TranslationLanguages.targetCode(targetLanguageCode)
        if (text.isBlank()) return text
        return cached(source, target, text)
    }

    /**
     * Google's meanings of [word], best first, its usual translation among them (see
     * [parseGoogleOtherMeanings]). An extra under the translation: one request to one address, none while
     * Google is refusing requests, and a failure is only an empty list, kept out of [refusalStreak].
     */
    suspend fun otherMeanings(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        word: String,
    ): List<String> {
        if (IS_PLAY_BUILD || word.isBlank() || refusalStreak > 0 || GoogleEndpoint.SINGLE !in addresses()) return emptyList()
        val source = googleSourceCode(sourceLanguageCode, targetLanguageCode, word)
        val target = googleLanguageCode(targetLanguageCode)
        otherMeanings.get(source, target, word)?.let { return it.lines().filter(String::isNotEmpty) }
        return try {
            val url = googleTranslateUrl(GoogleEndpoint.SINGLE, source, target, listOf("at", "bd"))
            parseGoogleOtherMeanings(send(url, listOf(word))).also { otherMeanings.put(source, target, word, it.joinToString("\n")) }
        } catch (_: GoogleTranslateException) {
            emptyList()
        }
    }

    /** Sends [text] once, past the cache and without retries: whether Google translates again. */
    suspend fun responds(
        sourceLanguageCode: String,
        targetLanguageCode: String,
        text: String,
    ): Boolean {
        val source = TranslationLanguages.targetCode(sourceLanguageCode)
        val target = TranslationLanguages.targetCode(targetLanguageCode)
        if (text.isBlank()) return true
        return try {
            val translated = request(googleSourceCode(source, target, text), googleLanguageCode(target), listOf(text)).lines
            remember(source, target, listOf(text), translated)
            translated.single() != null
        } catch (_: GoogleTranslateException) {
            false
        }
    }

    private suspend fun remember(
        source: String,
        target: String,
        texts: List<String>,
        translated: List<String?>,
    ) {
        val found = texts.zip(translated).mapNotNull { (text, translation) -> translation?.let { text to it } }
        found.forEach { (text, translation) -> cache.put(source, target, text, translation) }
        withContext(Dispatchers.IO) {
            found.forEach { (text, translation) -> diskCache?.put(source, target, text, translation) }
        }
    }

    private suspend fun cached(
        source: String,
        target: String,
        text: String,
    ): String? =
        (
            cache.get(source, target, text)
                ?: withContext(Dispatchers.IO) { diskCache?.get(source, target, text) }?.also { cache.put(source, target, text, it) }
        )?.takeUnless { isSourceEcho(text, it, target) } // kept by versions before 1.9.34

    private data class GoogleReply(
        val lines: List<String?>,
        val hadEcho: Boolean,
    )

    private suspend fun requestWithRetry(
        source: String,
        target: String,
        texts: List<String>,
    ): GoogleReply {
        var attempt = 0
        while (true) {
            try {
                return request(source, target, texts)
            } catch (error: GoogleTranslateException) {
                if (!error.retryable || attempt >= retryDelaysMs.size) throw error
                delay(retryDelaysMs[attempt++])
            }
        }
    }

    private suspend fun request(
        source: String,
        target: String,
        texts: List<String>,
    ): GoogleReply {
        if (IS_PLAY_BUILD) throw GoogleTranslateException("Web translation unavailable in this build")
        val refusals = mutableListOf<Pair<GoogleEndpoint, GoogleTranslateException>>()
        val endpoints = addresses()
        failures.value = null
        for (index in googleClientOrder(startIndex(endpoints), endpoints.size)) {
            val translated =
                try {
                    sendAll(endpoints[index], source, target, texts)
                } catch (error: GoogleTranslateException) {
                    if (!error.blocked && !error.unreachable) throw error
                    refusals += endpoints[index] to error
                    failures.value = googleFailureList(refusals)
                    continue
                }
            if (endpoints[index].ordinal != preferredEndpoint) {
                preferredEndpoint = endpoints[index].ordinal
                addressMemory?.write(endpoints[index].name)
            }
            noteRefusals(refusals, reached = true)
            if (refusals.any { (_, error) -> error.status != null }) {
                ProblemLog.record(ProblemArea.GOOGLE_TRANSLATE, "worked after " + googleFailureList(refusals))
            }
            return translated
        }
        noteRefusals(refusals, reached = refusals.any { (_, error) -> !error.unreachable })
        ProblemLog.record(ProblemArea.GOOGLE_TRANSLATE, googleFailureList(refusals))
        // An address that could not be reached is worth retrying after a pause; refusals are not.
        throw if (refusals.any { (_, error) ->
                error.unreachable
            }
        ) {
            googleUnreachableEverywhere(refusals)
        } else {
            googleRefusedEverywhere(refusals)
        }
    }

    /** Where in [endpoints] to start: the address that last worked, when it is still in the list. */
    private fun startIndex(endpoints: List<GoogleEndpoint>): Int =
        endpoints.indexOf(GoogleEndpoint.entries[preferredEndpoint]).coerceAtLeast(0)

    private fun noteRefusals(
        refusals: List<Pair<GoogleEndpoint, GoogleTranslateException>>,
        reached: Boolean,
    ) {
        refusalStreak =
            nextRefusalStreak(refusalStreak, refusals.any { (_, error) -> error.status?.let(::isBlockedGoogleStatus) == true }, reached)
    }

    /** One request for a batch endpoint, one per text for the other. Errors name the address. */
    private suspend fun sendAll(
        endpoint: GoogleEndpoint,
        source: String,
        target: String,
        texts: List<String>,
    ): GoogleReply {
        val url = googleTranslateUrl(endpoint, source, target)
        val translated =
            try {
                if (endpoint.batch) {
                    parseGoogleBatchTranslation(send(url, texts), texts.size)
                } else {
                    texts.map { text -> parseGoogleTranslation(send(url, listOf(text))) }
                }
            } catch (error: GoogleTranslateException) {
                throw error.at(endpoint)
            }
        // Every line blank is a broken answer rather than untranslatable lines: another address may still work.
        if (texts.size > 1 && translated.all { it == null }) {
            throw GoogleTranslateException("Google Translate answered with only blank lines (${endpoint.label}).", blocked = true)
        }
        // Keep echoes out of the cache. Only report a line once its individual retries run out.
        val lines = translated.mapIndexed { index, line -> line?.takeUnless { isSourceEcho(texts[index], it, target) } }
        return GoogleReply(lines, hadEcho = lines != translated)
    }

    /** The reply body; a refusal throws a [GoogleTranslateException] marked [GoogleTranslateException.blocked]. */
    private suspend fun send(
        url: HttpUrl,
        texts: List<String>,
    ): String {
        val form = FormBody.Builder().apply { texts.forEach { add("q", it) } }.build()
        val request =
            Request
                .Builder()
                .url(url)
                .post(form)
                .build()
        val (code, body) = execute(request)
        if (isBlockedGoogleStatus(code)) {
            throw GoogleTranslateException("Google Translate refused the request with HTTP $code.", blocked = true, status = code)
        }
        if (code !in
            200..299
        ) {
            throw GoogleTranslateException("Google Translate returned HTTP $code.", retryable = code >= 500, status = code)
        }
        return body
    }

    private suspend fun execute(request: Request): Pair<Int, String> =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        error: IOException,
                    ) {
                        if (continuation.isActive) continuation.resumeWithException(unreachableError(error))
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        val result = runCatching { response.use(::readReply) }
                        if (continuation.isActive) result.fold({ continuation.resume(it) }, { continuation.resumeWithException(it) })
                    }
                },
            )
        }

    private fun readReply(response: Response): Pair<Int, String> {
        if (!response.isSuccessful) return response.code to ""
        val body = response.body ?: throw GoogleTranslateException("Google Translate returned an empty reply.")
        return try {
            response.code to body.byteStream().use { readUtf8WithLimit(it, MAX_GOOGLE_RESPONSE_BYTES) }
        } catch (error: ResponseLimitExceededException) {
            throw GoogleTranslateException("Google Translate returned a reply larger than 1 MiB.", error)
        } catch (error: IOException) {
            // The connection can still be lost, or time out, while the reply is being read.
            throw unreachableError(error)
        }
    }

    private fun unreachableError(error: IOException) =
        GoogleTranslateException(
            "Google Translate could not be reached, ${connectionProblem(error)}.",
            error,
            retryable = true,
            unreachable = true,
        )
}
