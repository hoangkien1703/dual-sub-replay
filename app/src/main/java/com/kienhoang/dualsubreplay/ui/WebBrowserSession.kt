package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.data.AnalyzedToken
import com.kienhoang.dualsubreplay.data.MyTranscriptFormat
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.learningSelection
import com.kienhoang.dualsubreplay.data.parseMyTranscript
import com.kienhoang.dualsubreplay.data.parseWebSubtitleDocument
import com.kienhoang.dualsubreplay.data.subtitleFileLanguage
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Locale

internal const val WEB_BROWSER_LIVE_VIDEO_ID = "web_browser_live"

/** Step size for subtitle timing sync nudges (`-0.5s` / `+0.5s`). */
internal const val SUBTITLE_SYNC_STEP_MS = 500L

/** Maximum subtitle timing offset in either direction (`±30s`). */
internal const val SUBTITLE_SYNC_MAX_MS = 30_000L

private const val MAX_WEB_TRANSLATE_BATCH = 40

/** Which subtitle tier is currently supplying captions for a web video. */
internal enum class WebSubtitleTier { NONE, TRACK, FILE, DOM, LIVE_AI }

/**
 * Applies a subtitle timing [offsetMs] to [positionMs] (clamped at 0).
 * Positive [offsetMs] shows cues earlier; negative [offsetMs] delays cues.
 */
internal fun shiftedPositionMs(
    positionMs: Long,
    offsetMs: Long,
): Long = (positionMs + offsetMs).coerceAtLeast(0L)

/** Formats [offsetMs] as a compact signed second label such as `+0.5s`, `-1.0s`, or `0.0s`. */
internal fun formatSubtitleOffset(offsetMs: Long): String {
    val seconds = offsetMs / 1_000.0
    return if (offsetMs > 0L) {
        String.format(Locale.US, "+%.1fs", seconds)
    } else {
        String.format(Locale.US, "%.1fs", seconds)
    }
}

/**
 * Holds multi-tier video subtitle state (intercepted track, user-attached local subtitle file,
 * DOM captions, or optional Live AI) and Bilingual Article Reader translation state for an active
 * in-app Web Browser tab. All translations run through the user's selected translation engine
 * via [ExploreActions.translate].
 */
@Stable
internal class WebBrowserSession(
    private val actions: ExploreActions,
    private val scope: CoroutineScope,
    initialSource: String?,
    initialTarget: String,
    private val onApplyBilingualDom: (Map<String, String>) -> Unit,
) {
    var sourceLanguage by mutableStateOf(initialSource?.takeIf { it != AUTO_LIVE_LANGUAGE && TranslationLanguages.isSupported(it) })
        private set
    var targetLanguage by mutableStateOf(initialTarget)
        private set

    var hasVideo by mutableStateOf(false)
        private set
    var videoPositionMs by mutableLongStateOf(0L)
        private set
    var videoDurationMs by mutableLongStateOf(0L)
        private set
    var videoPaused by mutableStateOf(true)
        private set

    var tier by mutableStateOf(WebSubtitleTier.NONE)
        private set
    var trackCues by mutableStateOf<List<RawCaptionCue>>(emptyList())
        private set
    var activeCueText by mutableStateOf("")
        private set
    var domCaptionText by mutableStateOf("")
        private set
    var liveAiText by mutableStateOf("")
        private set
    var liveAiEnabled by mutableStateOf(false)
        private set
    var bilingualReadEnabled by mutableStateOf(false)
        private set
    var translations by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var subtitleOffsetMs by mutableLongStateOf(0L)
        private set
    var fileProblem by mutableStateOf<Int?>(null)
        private set

    private var trackTranslateJob: Job? = null
    private var liveTranslateJob: Job? = null

    fun updateLanguages(
        source: String?,
        target: String,
    ) {
        val cleanSource = source?.takeIf { it != AUTO_LIVE_LANGUAGE && TranslationLanguages.isSupported(it) }
        if (cleanSource != null && sourceLanguage == null) sourceLanguage = cleanSource
        if (target != targetLanguage) {
            targetLanguage = target
            translations = emptyMap()
            if (trackCues.isNotEmpty()) translateTrackCues()
        }
    }

    fun chooseSourceLanguage(code: String) {
        if (!TranslationLanguages.isSupported(code)) return
        val normalized = TranslationLanguages.normalize(code)
        if (normalized != sourceLanguage) {
            sourceLanguage = normalized
            translations = emptyMap()
            if (trackCues.isNotEmpty()) translateTrackCues()
        }
    }

    fun chooseTargetLanguage(code: String) {
        if (code != targetLanguage) {
            targetLanguage = code
            translations = emptyMap()
            if (trackCues.isNotEmpty()) translateTrackCues()
        }
    }

    fun setBilingualRead(enabled: Boolean) {
        bilingualReadEnabled = enabled
    }

    /** Clears page-scoped video cues when navigating to a new page. */
    fun onPageNavigated() {
        trackTranslateJob?.cancel()
        liveTranslateJob?.cancel()
        hasVideo = false
        videoPositionMs = 0L
        videoDurationMs = 0L
        videoPaused = true
        trackCues = emptyList()
        activeCueText = ""
        domCaptionText = ""
        liveAiText = ""
        subtitleOffsetMs = 0L
        fileProblem = null
        if (liveAiEnabled) stopLiveAi()
        tier = WebSubtitleTier.NONE
    }

    fun onVideoState(
        present: Boolean,
        positionMs: Long,
        durationMs: Long,
        paused: Boolean,
    ) {
        hasVideo = present
        videoPositionMs = positionMs
        videoDurationMs = durationMs
        videoPaused = paused
        if (!present && liveAiEnabled) stopLiveAi()
        if (liveAiEnabled && present) {
            WebVideoBridge.publish(
                WebVideoPlayback(
                    videoId = WEB_BROWSER_LIVE_VIDEO_ID,
                    title = "",
                    paused = paused,
                    positionMs = positionMs,
                    durationMs = durationMs.takeIf { it > 0L },
                    playbackRate = 1f,
                ),
            )
        }
    }

    /** Tier 1: intercepted `.vtt` / `.srt` / `.ttml` subtitle file payload. */
    fun onSubtitlePayload(
        lang: String,
        content: String,
    ) {
        if (tier == WebSubtitleTier.FILE) return
        val cues = parseWebSubtitleDocument(content)
        if (cues.isEmpty()) return
        adoptPageLanguage(lang)
        trackCues = cues
        tier = WebSubtitleTier.TRACK
        translateTrackCues()
    }

    /** Tier 1: cues read directly from `video.textTracks`. */
    fun onTextTrackCues(
        lang: String,
        cuesJson: String,
    ) {
        if (tier == WebSubtitleTier.FILE) return
        val parsed = parseJsonTrackCues(cuesJson)
        if (parsed.isEmpty()) return
        adoptPageLanguage(lang)
        trackCues = parsed
        tier = WebSubtitleTier.TRACK
        translateTrackCues()
    }

    /** Tier 1: active cue text reported directly from `video.textTracks.activeCues`. */
    fun onActiveCue(
        text: String,
        lang: String,
    ) {
        if (tier == WebSubtitleTier.FILE) return
        val clean = text.trim()
        if (clean.isEmpty()) return
        adoptPageLanguage(lang)
        activeCueText = clean
        if (tier == WebSubtitleTier.NONE || tier == WebSubtitleTier.DOM) tier = WebSubtitleTier.TRACK
        translateSingleLine(clean)
    }

    /** Attaches a local `.srt` / `.vtt` / `.lrc` file to the active web video without AI. */
    fun useSubtitleFile(
        context: Context,
        uri: Uri,
        fileName: String?,
    ) {
        scope.launch {
            fileProblem =
                when (val picked = withContext(Dispatchers.IO) { readTranscriptFile(context, uri) }) {
                    PickedTranscriptFile.TooBig -> R.string.my_transcript_file_too_big
                    PickedTranscriptFile.Unreadable -> R.string.my_transcript_file_failed
                    is PickedTranscriptFile.Text -> useSubtitleText(picked.text, fileName)
                }
        }
    }

    /** Parses [text] as a timed subtitle file and binds it to the active web video. */
    fun useSubtitleText(
        text: String,
        fileName: String?,
    ): Int? {
        val parsed = parseMyTranscript(text, videoDurationMs.takeIf { it > 0L }) ?: return R.string.my_transcript_file_no_lines
        if (parsed.format == MyTranscriptFormat.PLAIN) return R.string.explore_file_no_times
        if (liveAiEnabled) stopLiveAi()
        val fileLang = fileName?.let(::subtitleFileLanguage)
        if (fileLang != null && fileLang != sourceLanguage) {
            sourceLanguage = fileLang
            translations = emptyMap()
        }
        trackCues = parsed.cues
        activeCueText = ""
        subtitleOffsetMs = 0L
        fileProblem = null
        tier = WebSubtitleTier.FILE
        translateTrackCues()
        return null
    }

    /** Removes a manually attached subtitle file and falls back to page captions if present. */
    fun clearFileSubtitles() {
        trackTranslateJob?.cancel()
        trackCues = emptyList()
        subtitleOffsetMs = 0L
        fileProblem = null
        tier =
            when {
                liveAiEnabled -> WebSubtitleTier.LIVE_AI
                activeCueText.isNotBlank() -> WebSubtitleTier.TRACK
                domCaptionText.isNotBlank() -> WebSubtitleTier.DOM
                else -> WebSubtitleTier.NONE
            }
    }

    /** Nudges subtitle timing by [deltaMs], clamped to `±30s`. */
    fun shiftSubtitleOffset(deltaMs: Long) {
        subtitleOffsetMs = (subtitleOffsetMs + deltaMs).coerceIn(-SUBTITLE_SYNC_MAX_MS, SUBTITLE_SYNC_MAX_MS)
    }

    fun resetSubtitleOffset() {
        subtitleOffsetMs = 0L
    }

    /** Tier 2: DOM-rendered caption observed via `MutationObserver`. */
    fun onDomCaption(text: String) {
        if (tier == WebSubtitleTier.TRACK || tier == WebSubtitleTier.FILE || liveAiEnabled) return
        val clean = text.trim()
        domCaptionText = clean
        if (clean.isNotEmpty()) {
            tier = WebSubtitleTier.DOM
            translateSingleLine(clean)
        }
    }

    /** Tier 3: toggles the existing Live AI audio caption flow for the active web video. */
    fun toggleLiveAi() {
        if (liveAiEnabled) {
            stopLiveAi()
        } else {
            if (!LIVE_AUDIO_CAPTIONS_BUILT) return
            liveAiEnabled = true
            tier = WebSubtitleTier.LIVE_AI
            LiveAudioCaptionBridge.start(
                LiveAudioRequest(
                    videoId = WEB_BROWSER_LIVE_VIDEO_ID,
                    language = sourceLanguage,
                    anyWebHost = true,
                ),
            )
        }
    }

    fun stopLiveAi() {
        liveAiEnabled = false
        liveAiText = ""
        if (LiveAudioCaptionBridge.request.value?.videoId == WEB_BROWSER_LIVE_VIDEO_ID) {
            LiveAudioCaptionBridge.stop()
        }
        WebVideoBridge.publish(null)
        tier =
            when {
                trackCues.isNotEmpty() || activeCueText.isNotBlank() -> WebSubtitleTier.TRACK
                domCaptionText.isNotBlank() -> WebSubtitleTier.DOM
                else -> WebSubtitleTier.NONE
            }
    }

    /** Receives live AI transcription lines from [LiveAudioCaptionBridge]. */
    fun onLiveAiLine(
        text: String,
        language: String?,
    ) {
        if (!liveAiEnabled) return
        adoptPageLanguage(language.orEmpty())
        liveAiText = text
        if (text.isNotBlank()) translateSingleLine(text)
    }

    fun toggleBilingualRead(): Boolean {
        bilingualReadEnabled = !bilingualReadEnabled
        return bilingualReadEnabled
    }

    /** Translates visible article blocks reported by `IntersectionObserver` and injects them back. */
    fun onBilingualBlocks(
        pageLang: String,
        blocksJson: String,
    ) {
        if (!bilingualReadEnabled) return
        adoptPageLanguage(pageLang)
        val blocks = parseBilingualBlocks(blocksJson)
        if (blocks.isEmpty()) return
        val source = resolvedSourceCode()
        if (TranslationLanguages.targetCode(source) == TranslationLanguages.targetCode(targetLanguage)) return
        scope.launch {
            val texts = blocks.map { it.second }
            val translated = translateBatchSafe(source, targetLanguage, texts) ?: return@launch
            val map = LinkedHashMap<String, String>()
            blocks.forEachIndexed { index, (id, _) ->
                translated.getOrNull(index)?.takeIf { it.isNotBlank() }?.let { map[id] = it }
            }
            if (map.isNotEmpty() && bilingualReadEnabled) onApplyBilingualDom(map)
        }
    }

    /** Opens the existing word-lookup / AnkiDroid export dialog for a tapped article or subtitle word. */
    fun onArticleWordTap(
        word: String,
        sentence: String,
        pageLang: String,
    ) {
        val cleanWord = word.trim()
        if (cleanWord.isEmpty()) return
        adoptPageLanguage(pageLang)
        val source = resolvedSourceCode()
        val startIdx = sentence.indexOf(cleanWord).coerceAtLeast(0)
        val token = AnalyzedToken(cleanWord, startIdx, startIdx + cleanWord.length, PartOfSpeech.OTHER)
        val segment = SubtitleSegment(0L, 0L, 0L, sentence.ifBlank { cleanWord }, translations[sentence])
        val tap = WordTap(token = token, segment = segment, translated = false)
        actions.selectWord(learningSelection(tap, source, targetLanguage, videoId = null))
    }

    fun onSubtitleWordTap(tap: WordTap) {
        actions.selectWord(learningSelection(tap, resolvedSourceCode(), targetLanguage, videoId = null))
    }

    /** The current dual-subtitle segment to show over the web video, or null when idle. */
    fun currentOverlaySegment(): SubtitleSegment? {
        if (!hasVideo) return null
        return when (tier) {
            WebSubtitleTier.LIVE_AI ->
                liveAiText.takeIf { it.isNotBlank() }?.let { text ->
                    SubtitleSegment(0L, videoPositionMs, videoPositionMs + 3_000L, text, translations[text])
                }
            WebSubtitleTier.TRACK, WebSubtitleTier.FILE -> currentTrackSegment()
            WebSubtitleTier.DOM ->
                domCaptionText.takeIf { it.isNotBlank() }?.let { text ->
                    SubtitleSegment(0L, videoPositionMs, videoPositionMs + 3_000L, text, translations[text])
                }
            WebSubtitleTier.NONE -> null
        }
    }

    fun resolvedSourceCode(): String = TranslationLanguages.normalize(sourceLanguage ?: "en")

    private fun currentTrackSegment(): SubtitleSegment? {
        val lookupMs = shiftedPositionMs(videoPositionMs, subtitleOffsetMs)
        if (trackCues.isNotEmpty()) {
            val segments =
                trackCues.mapIndexed { index, cue ->
                    SubtitleSegment(index.toLong(), cue.startMs, cue.endMs, cue.text, translations[cue.text])
                }
            val activeIndex = activeLine(segments, lookupMs)
            if (activeIndex >= 0) return segments[activeIndex]
        }
        return activeCueText.takeIf { it.isNotBlank() }?.let { text ->
            SubtitleSegment(0L, videoPositionMs, videoPositionMs + 3_000L, text, translations[text])
        }
    }

    private fun adoptPageLanguage(raw: String) {
        val code =
            raw
                .trim()
                .substringBefore('-')
                .substringBefore('_')
                .lowercase()
        if (code.isNotEmpty() && TranslationLanguages.isSupported(code)) {
            sourceLanguage = TranslationLanguages.normalize(code)
        }
    }

    private fun translateTrackCues() {
        val source = resolvedSourceCode()
        if (TranslationLanguages.targetCode(source) == TranslationLanguages.targetCode(targetLanguage)) return
        val cues = trackCues
        if (cues.isEmpty()) return
        val lookupMs = shiftedPositionMs(videoPositionMs, subtitleOffsetMs)
        trackTranslateJob?.cancel()
        trackTranslateJob =
            scope.launch {
                val from = cues.indexOfFirst { it.endMs >= lookupMs }.coerceAtLeast(0)
                val ordered = (cues.drop(from) + cues.take(from)).map { it.text }.distinct()
                for (batch in ordered.filterNot(translations::containsKey).chunked(MAX_WEB_TRANSLATE_BATCH)) {
                    val done = translateBatchSafe(source, targetLanguage, batch) ?: break
                    translations = translations + batch.zip(done).mapNotNull { (orig, tr) -> tr?.let { orig to it } }
                }
            }
    }

    private fun translateSingleLine(line: String) {
        if (line.isBlank() || translations.containsKey(line)) return
        val source = resolvedSourceCode()
        if (TranslationLanguages.targetCode(source) == TranslationLanguages.targetCode(targetLanguage)) return
        liveTranslateJob?.cancel()
        liveTranslateJob =
            scope.launch {
                val done = translateBatchSafe(source, targetLanguage, listOf(line))?.firstOrNull()
                if (!done.isNullOrBlank()) translations = translations + (line to done)
            }
    }

    private suspend fun translateBatchSafe(
        source: String,
        target: String,
        lines: List<String>,
    ): List<String?>? =
        try {
            actions.translate(source, target, lines)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
}

private fun parseJsonTrackCues(cuesJson: String): List<RawCaptionCue> =
    runCatching {
        val array = JSONArray(cuesJson)
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val text = obj.optString("t").trim()
            val start = obj.optLong("s", -1L)
            val end = obj.optLong("e", start + 3_000L)
            if (text.isEmpty() || start < 0L) null else RawCaptionCue(start, end.coerceAtLeast(start + 200L), text)
        }
    }.getOrDefault(emptyList())

private fun parseBilingualBlocks(blocksJson: String): List<Pair<String, String>> =
    runCatching {
        val array = JSONArray(blocksJson)
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val id = obj.optString("id").trim()
            val text = obj.optString("text").trim()
            if (id.isEmpty() || text.isEmpty()) null else id to text
        }
    }.getOrDefault(emptyList())
