package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.kienhoang.dualsubreplay.data.OcrLine
import com.kienhoang.dualsubreplay.data.ScreenTextFrame
import com.kienhoang.dualsubreplay.data.ScreenTextLine
import com.kienhoang.dualsubreplay.data.ScreenTextScript
import com.kienhoang.dualsubreplay.data.ScreenTextStabilizer
import com.kienhoang.dualsubreplay.data.parseScreenTextFrame
import com.kienhoang.dualsubreplay.data.screenTextLine
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** How often the page is asked for the bottom of the picture while the video plays. */
internal const val SCREEN_TEXT_INTERVAL_MS = 600L
private const val SCREEN_TEXT_MODULE_CHECK_MS = 2_000L
private const val SCREEN_TEXT_MODULE_WAIT_MS = 5 * 60_000L
private const val SCREEN_TEXT_UNREADABLE_LIMIT = 5

/** Read samples get revisions far from the page's own live caption revisions, so the two never collide. */
private const val SCREEN_TEXT_REVISION_BASE = 1_000_000_000_000L

enum class ScreenTextPhase { PREPARING, READING, UNAVAILABLE }

/** Reading the open video's text: [script] picks the recognizer, [fallbackLanguage] names Latin text ML Kit can't place. */
internal data class ScreenTextRequest(
    val videoId: String,
    val script: ScreenTextScript,
    val fallbackLanguage: String,
    /** Picked in the Original language list over the video's own captions, not offered for lack of them. */
    val replacesCaptions: Boolean = false,
)

data class ScreenTextStatus(
    val videoId: String,
    val phase: ScreenTextPhase,
    val replacesCaptions: Boolean = false,
)

internal data class ScreenTextReading(
    val videoId: String,
    val line: ScreenTextLine?,
    val revision: Long,
    val mediaTimeMs: Long,
)

/**
 * Between the view model, which starts and stops reading a video's text (owner OK 2026-12-08,
 * docs/specs/2026-12-08-read-text-on-the-video.md), and [ScreenTextReader] in the YouTube page, which
 * reads it. The playback ticker hands [liveSample] to the live subtitle path when the page has no
 * captions of its own.
 */
internal object ScreenTextBridge {
    private val mutableRequest = MutableStateFlow<ScreenTextRequest?>(null)
    private val mutableStatus = MutableStateFlow<ScreenTextStatus?>(null)
    private val mutableReading = MutableStateFlow<ScreenTextReading?>(null)
    private val stabilizer = ScreenTextStabilizer()

    val request: StateFlow<ScreenTextRequest?> = mutableRequest.asStateFlow()
    val status: StateFlow<ScreenTextStatus?> = mutableStatus.asStateFlow()

    @Synchronized
    fun start(request: ScreenTextRequest) {
        stabilizer.reset()
        mutableReading.value = null
        mutableStatus.value = ScreenTextStatus(request.videoId, ScreenTextPhase.READING, request.replacesCaptions)
        mutableRequest.value = request
    }

    @Synchronized
    fun stop() {
        mutableRequest.value = null
        mutableStatus.value = null
        mutableReading.value = null
        stabilizer.reset()
    }

    fun phase(
        videoId: String,
        phase: ScreenTextPhase,
    ) {
        val request = mutableRequest.value?.takeIf { it.videoId == videoId } ?: return
        mutableStatus.value = ScreenTextStatus(videoId, phase, request.replacesCaptions)
        if (phase == ScreenTextPhase.UNAVAILABLE) {
            mutableRequest.value = null
            mutableReading.value = null
        }
    }

    @Synchronized
    fun read(
        videoId: String,
        line: ScreenTextLine?,
        mediaTimeMs: Long,
    ) {
        if (mutableRequest.value?.videoId != videoId) return
        if (stabilizer.accept(line)) {
            mutableReading.value = ScreenTextReading(videoId, stabilizer.current, stabilizer.revision, mediaTimeMs)
        }
    }

    /** True while [videoId]'s picture text is read in place of its own captions. */
    fun replacesCaptions(videoId: String?): Boolean = mutableRequest.value?.let { it.videoId == videoId && it.replacesCaptions } == true

    /** The line read from [videoId]'s picture, as a live caption; null when nothing is read or shown. */
    fun liveSample(videoId: String): LiveCaptionSample? {
        val reading = mutableReading.value?.takeIf { it.videoId == videoId } ?: return null
        val line = reading.line ?: return null
        return LiveCaptionSample(
            text = line.text,
            revision = SCREEN_TEXT_REVISION_BASE + reading.revision,
            mediaTimeMs = reading.mediaTimeMs,
            present = true,
            videoId = videoId,
            languageCode = line.language,
            screenText = true,
        )
    }
}

/**
 * Reads the text at the bottom of the page video while it plays on screen and the open video asked for
 * it: one band about every [SCREEN_TEXT_INTERVAL_MS], and ML Kit only for bands that changed. Paused,
 * off screen or during an ad it does nothing; the last line stays.
 */
@Composable
internal fun ScreenTextReader(
    webView: WebView,
    onScreen: StateFlow<Boolean>,
) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(webView) {
        combine(ScreenTextBridge.request, onScreen, WebVideoBridge.playback) { request, shown, playback ->
            request?.takeIf { shown && playback?.videoId == it.videoId && playback.isPlaying() && !playback.ad }
        }.distinctUntilChanged().collectLatest { request ->
            if (request != null) readContained(context, webView, request)
        }
    }
}

/**
 * An optional feature must never close the app (owner OK 2026-12-08): anything the reader throws,
 * even a library part missing from the build, ends in "This phone can't read the text on this video".
 */
private suspend fun readContained(
    context: Context,
    webView: WebView,
    request: ScreenTextRequest,
) {
    try {
        readWhilePlaying(context, webView, request)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: RuntimeException) {
        ScreenTextBridge.phase(request.videoId, ScreenTextPhase.UNAVAILABLE)
    } catch (_: LinkageError) {
        ScreenTextBridge.phase(request.videoId, ScreenTextPhase.UNAVAILABLE)
    }
}

private suspend fun readWhilePlaying(
    context: Context,
    webView: WebView,
    request: ScreenTextRequest,
) {
    if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
        ScreenTextBridge.phase(request.videoId, ScreenTextPhase.UNAVAILABLE)
        return
    }
    // A reader that can't even start (a missing ML Kit part) says so instead of closing the app.
    val recognizer =
        try {
            TextRecognition.getClient(recognizerOptions(request.script))
        } catch (_: RuntimeException) {
            ScreenTextBridge.phase(request.videoId, ScreenTextPhase.UNAVAILABLE)
            return
        }
    try {
        if (!textReaderReady(context, recognizer, request.videoId)) return
        ScreenTextBridge.phase(request.videoId, ScreenTextPhase.READING)
        pageScript(webView, WEB_SCREEN_TEXT_RESET_SCRIPT)
        var unreadable = 0
        while (currentCoroutineContext().isActive) {
            val frame = parseScreenTextFrame(pageScript(webView, webScreenTextFrameScript(request.videoId)))
            if (frame?.unreadable == true && ++unreadable >= SCREEN_TEXT_UNREADABLE_LIMIT) {
                ScreenTextBridge.phase(request.videoId, ScreenTextPhase.UNAVAILABLE)
                return
            }
            if (frame?.jpeg != null) readFrame(recognizer, request, frame)
            delay(SCREEN_TEXT_INTERVAL_MS)
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        ScreenTextBridge.phase(request.videoId, ScreenTextPhase.UNAVAILABLE)
    } finally {
        recognizer.close()
    }
}

private suspend fun readFrame(
    recognizer: TextRecognizer,
    request: ScreenTextRequest,
    frame: ScreenTextFrame,
) {
    val lines =
        withContext(Dispatchers.Default) {
            val bitmap = frame.jpeg?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: return@withContext null
            try {
                val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
                text.textBlocks.flatMap { block ->
                    block.lines.mapNotNull { line ->
                        val box = line.boundingBox ?: return@mapNotNull null
                        OcrLine(line.text, box.left, box.top, box.right, box.bottom, line.confidence, line.recognizedLanguage)
                    }
                }
            } catch (problem: MlKitException) {
                // The model is still on its way from Google Play services: try the next band.
                if (problem.errorCode == MlKitException.UNAVAILABLE) null else throw problem
            } finally {
                bitmap.recycle()
            }
        } ?: return
    val line = screenTextLine(lines, frame.width, frame.height, request.script, request.fallbackLanguage)
    ScreenTextBridge.read(request.videoId, line, frame.timeMs)
}

/** Waits until Google Play services has the recognizer's model, asking it to download it once; false when it can't. */
private suspend fun textReaderReady(
    context: Context,
    recognizer: TextRecognizer,
    videoId: String?,
): Boolean {
    val modules = ModuleInstall.getClient(context)
    if (modules.areModulesAvailable(recognizer).await().areModulesAvailable()) return true
    if (videoId != null) ScreenTextBridge.phase(videoId, ScreenTextPhase.PREPARING)
    modules.installModules(ModuleInstallRequest.newBuilder().addApi(recognizer).build()).await()
    var waited = 0L
    while (waited < SCREEN_TEXT_MODULE_WAIT_MS) {
        if (modules.areModulesAvailable(recognizer).await().areModulesAvailable()) return true
        delay(SCREEN_TEXT_MODULE_CHECK_MS)
        waited += SCREEN_TEXT_MODULE_CHECK_MS
    }
    if (videoId != null) ScreenTextBridge.phase(videoId, ScreenTextPhase.UNAVAILABLE)
    return false
}

private fun recognizerOptions(script: ScreenTextScript) =
    when (script) {
        ScreenTextScript.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
        ScreenTextScript.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
        ScreenTextScript.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
        ScreenTextScript.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
        ScreenTextScript.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
    }

private suspend fun pageScript(
    webView: WebView,
    script: String,
): String? =
    withContext(Dispatchers.Main) {
        if (!isYouTubeWebUrl(webView.url.orEmpty())) return@withContext null
        suspendCancellableCoroutine { continuation ->
            webView.evaluateJavascript(script) { value -> if (continuation.isActive) continuation.resume(value) }
        }
    }

private suspend fun <T> Task<T>.await(): T =
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { value -> if (continuation.isActive) continuation.resume(value) }
        addOnFailureListener { problem -> if (continuation.isActive) continuation.resumeWithException(problem) }
        addOnCanceledListener { continuation.cancel() }
    }

/** A user-selected still. This never changes the video reader's state. */
internal suspend fun recognizeStill(
    context: Context,
    bitmap: android.graphics.Bitmap,
    language: String,
): com.google.mlkit.vision.text.Text {
    val script =
        when (language.substringBefore('-')) {
            "zh" -> ScreenTextScript.CHINESE
            "ko" -> ScreenTextScript.KOREAN
            "ja" -> ScreenTextScript.JAPANESE
            "hi", "mr", "ne" -> ScreenTextScript.DEVANAGARI
            else -> ScreenTextScript.LATIN
        }
    val recognizer = TextRecognition.getClient(recognizerOptions(script))
    try {
        check(textReaderReady(context, recognizer, null))
        return recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
    } finally {
        recognizer.close()
    }
}
