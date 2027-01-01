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
import com.kienhoang.dualsubreplay.data.LanguageAwareTokenizer
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.MyTranscriptFormat
import com.kienhoang.dualsubreplay.data.PartOfSpeech
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.WordTap
import com.kienhoang.dualsubreplay.data.cleanSubtitleText
import com.kienhoang.dualsubreplay.data.learningSelection
import com.kienhoang.dualsubreplay.data.pageTextLanguage
import com.kienhoang.dualsubreplay.data.parseMyTranscript
import com.kienhoang.dualsubreplay.data.parseWebSubtitleDocument
import com.kienhoang.dualsubreplay.data.subtitleFileLanguage
import com.kienhoang.dualsubreplay.data.webVttClockMs
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.WebVideoPlayback
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray

internal const val WEB_BROWSER_LIVE_VIDEO_ID = "web_browser_live"

private const val MAX_WEB_TRANSLATE_BATCH = 40

/** A page shows a line just after it is said, and live captions write it seconds later, so a replay starts a little earlier. */
private const val PAGE_LINE_LEAD_MS = 300L
private const val LIVE_LINE_LEAD_MS = 3_000L

/** A video this much longer or shorter, back at its start, is another one. */
private const val OTHER_VIDEO_LENGTH_MS = 2_000L
private const val VIDEO_START_MS = 5_000L

/** A line whose translation failed is asked for again beside the next ones, but not for ever. */
private const val MAX_LINE_TRIES = 3

/** Which subtitle tier is currently supplying captions for a web video. */
internal enum class WebSubtitleTier(
    val label: Int,
) {
    NONE(R.string.web_browser_subs_none),
    TRACK(R.string.web_browser_subs_track),
    FILE(R.string.web_browser_subs_file),
    DOM(R.string.web_browser_subs_dom),
    LIVE_AI(R.string.web_browser_subs_live_ai),
}

/**
 * Holds multi-tier video subtitle state (intercepted track, user-attached local subtitle file,
 * DOM captions, or optional Live AI) and Bilingual Article Reader translation state for an active
 * in-app Web Browser tab. All translations run through the user's selected translation engine
 * via [ExploreActions.translate].
 */
@Stable
internal class WebBrowserSession(
    val actions: ExploreActions,
    private val scope: CoroutineScope,
    initialSource: String?,
    initialTarget: String,
    private val onApplyBilingualDom: (Map<String, String>) -> Unit,
) {
    private val tracks = WebSubtitleTracks()
    private var preferredSource = webTrackLanguage(initialSource.orEmpty())
    private var sourceLanguage by mutableStateOf(preferredSource)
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

    /** The lines seen so far on a page that gives no list of its own. */
    private val heard = WebHeardLines()
    private var trackTranslateJob: Job? = null
    private var heardTranslateJobs = emptyList<Job>()
    private var heardBatch = emptyList<String>()
    private val heardTries = mutableMapOf<String, Int>()
    private val heardAsked = mutableSetOf<String>()

    fun updateLanguages(
        source: String?,
        target: String,
    ) {
        val preference = webTrackLanguage(source.orEmpty())
        if (preferredSource == preference && targetLanguage == target) return
        val sourceChanged = preferredSource != preference
        preferredSource = preference
        targetLanguage = target
        resetTranslations()
        if (tier == WebSubtitleTier.FILE || liveAiEnabled) {
            if (sourceChanged) sourceLanguage = preference
            retrySubtitles()
        } else {
            selectTrack()
            if (tier == WebSubtitleTier.DOM) translateHeardLines()
        }
    }

    private fun resetTranslations() {
        trackTranslateJob?.cancel()
        heardTranslateJobs.forEach { it.cancel() }
        heardTranslateJobs = emptyList()
        heardAsked.clear()
        heardTries.clear()
        translations = emptyMap()
        translationFailed = false
    }

    // Article controls belong to this tab. They must never switch the video's track.
    val novel = NovelController()
    var readerSource by mutableStateOf(preferredSource ?: "en")
        private set
    var readerTarget by mutableStateOf(initialTarget)
        private set

    fun chooseSourceLanguage(code: String) {
        if (!TranslationLanguages.isSupported(code)) return
        manualSource = true
        readerSource = TranslationLanguages.normalize(code)
        novel.rememberLanguages(readerSource, readerTarget)
    }

    fun chooseTargetLanguage(code: String) {
        readerTarget = code
        novel.rememberLanguages(readerSource, readerTarget)
    }

    var readerRun by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    var readerMode by androidx.compose.runtime.mutableIntStateOf(0)
    var readerScale by androidx.compose.runtime.mutableIntStateOf(105)
    var readerStatus by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    private val requests = Semaphore(2)
    private val readerJobs = mutableListOf<Job>()
    private var busy = 0
    private var failed = false
    private var rendered = false
    var autoHost by mutableStateOf<String?>(null)
    private var manualSource = false
    private var proseRun = -1

    /** A new page began to load. [host] is known at once, so a choice made while it loads belongs to this site. */
    fun pageStarted(host: String?) {
        onPageNavigated()
        useSiteLanguages(host)
    }

    private fun useSiteLanguages(host: String?) {
        novel.host = host
        novel.host?.let { novel.languages[it] }?.let { (from, to) ->
            manualSource = true
            readerSource = from
            readerTarget = to
        }
    }

    fun pageReady(
        url: String,
        view: android.webkit.WebView,
    ) {
        val uri = Uri.parse(url)
        useSiteLanguages(httpsHost(url))
        novel.ready(url)
        if (novel.source == null && !bilingualReadEnabled && uri.scheme == "https" && autoHost != null &&
            autoHost == uri.host
        ) {
            setBilingualRead(true)
        }
        ExplorePlaces.restore(view, url)
    }

    fun setBilingualRead(enabled: Boolean) {
        readerJobs.forEach { it.cancel() }
        readerJobs.clear()
        readerRun++
        busy = 0
        failed = false
        rendered = false
        readerStatus = if (enabled) R.string.player_translating else 0
        if (enabled) {
            readerJobs +=
                scope.launch {
                    delay(2500)
                    if (busy == 0 && readerStatus == R.string.player_translating) readerStatus = R.string.reader_empty
                }
        }
        bilingualReadEnabled = enabled
    }

    /** Clears page-scoped video cues when navigating to a new page. */
    var pageId by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun onPageNavigated() {
        novel.navigate()
        pageId++
        resetTranslations()
        tracks.clear()
        heard.clear()
        sourceLanguage = preferredSource
        setBilingualRead(false)
        manualSource = false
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
        val lengthChange = kotlin.math.abs(durationMs - videoDurationMs)
        val otherVideo = videoDurationMs > 0L && durationMs > 0L && lengthChange > OTHER_VIDEO_LENGTH_MS && positionMs < VIDEO_START_MS
        if (otherVideo) heard.clear()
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

    /** Tier 1: intercepted WebVTT, SRT, TTML or ASS/SSA subtitle file payload. */
    fun onSubtitlePayload(
        lang: String,
        content: String,
        url: String = "",
    ) {
        if (tier == WebSubtitleTier.FILE || liveAiEnabled) return
        val cues = parseWebSubtitleDocument(content)
        // A part without lines still tells where its stream begins.
        val clockMs = webVttClockMs(content)
        if (cues.isNotEmpty() || clockMs != null) acceptTrack(webTrackLanguage(lang, url), cues, webTrackSource(url), clockMs)
    }

    /** Cues of one of the video's own text tracks; [track] tells apart two of them in one language. */
    fun onTextTrackCues(
        lang: String,
        cuesJson: String,
        track: String = "",
    ) {
        if (tier == WebSubtitleTier.FILE || liveAiEnabled) return
        val cues = parseJsonTrackCues(cuesJson)
        if (cues.isNotEmpty()) acceptTrack(webTrackLanguage(lang), cues, "player:$track")
    }

    private fun acceptTrack(
        language: String?,
        cues: List<RawCaptionCue>,
        source: String,
        clockMs: Long? = null,
    ) {
        tracks.put(language, cues, preferredSource ?: sourceLanguage, source, clockMs)
        val selected = tracks.select(preferredSource, targetLanguage) ?: return
        if (selected.second === trackCues) return
        val sameLanguage = sourceLanguage == (preferredSource ?: selected.first)
        if (tier == WebSubtitleTier.TRACK && trackCues.isNotEmpty() && sameLanguage) {
            // The same track in more parts: keep its translations, and let a running job pick up the new lines.
            trackCues = selected.second
            if (trackTranslateJob?.isActive != true) translateTrackCues()
        } else {
            selectTrack()
        }
    }

    private fun selectTrack() {
        val selected = tracks.select(preferredSource, targetLanguage)
        sourceLanguage = preferredSource ?: selected?.first
        // Lines of the language shown until now don't belong in the new one's list.
        if (tier == WebSubtitleTier.TRACK) heard.clear()
        activeCueText = ""
        trackCues = selected?.second.orEmpty()
        tier =
            when {
                trackCues.isNotEmpty() -> WebSubtitleTier.TRACK
                domCaptionText.isNotBlank() -> WebSubtitleTier.DOM
                else -> WebSubtitleTier.NONE
            }
        if (tier == WebSubtitleTier.TRACK) {
            resetTranslations()
            translateTrackCues()
        }
        if (tier == WebSubtitleTier.DOM && heard.cues.isEmpty()) hearPageLine(domCaptionText)
    }

    fun onActiveCue(
        text: String,
        lang: String,
        startMs: Long = videoPositionMs,
        endMs: Long? = null,
    ) {
        if (tier == WebSubtitleTier.FILE || liveAiEnabled || trackCues.isNotEmpty()) return
        val code = webTrackLanguage(lang)
        if (code != null && sourceLanguage != null && code != sourceLanguage) return
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (code != null) sourceLanguage = code
        activeCueText = clean
        tier = WebSubtitleTier.TRACK
        heard.hear(clean, startMs, endMs)
        translateHeardLines()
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
        resetTranslations()
        val fileLang = fileName?.let(::subtitleFileLanguage)
        if (fileLang != null && fileLang != sourceLanguage) {
            sourceLanguage = fileLang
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
        resetTranslations()
        subtitleOffsetMs = 0L
        fileProblem = null
        selectTrack()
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
            hearPageLine(clean)
        } else {
            heard.quiet(videoPositionMs)
        }
    }

    private fun hearPageLine(text: String) {
        val grew = heard.hear(text, videoPositionMs - PAGE_LINE_LEAD_MS)
        translateHeardLines(grew)
    }

    /** Tier 3: toggles the existing Live AI audio caption flow for the active web video. */
    fun toggleLiveAi() {
        if (liveAiEnabled) {
            stopLiveAi()
        } else {
            if (!LIVE_AUDIO_CAPTIONS_BUILT) return
            liveAiEnabled = true
            tier = WebSubtitleTier.LIVE_AI
            heard.clear()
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
        if (liveAiEnabled) heard.clear()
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
        if (tier == WebSubtitleTier.DOM && heard.cues.isEmpty()) hearPageLine(domCaptionText)
    }

    /** Receives live AI transcription lines from [LiveAudioCaptionBridge]. */
    fun onLiveAiLine(
        text: String,
        language: String?,
    ) {
        if (!liveAiEnabled) return
        if (preferredSource == null) sourceLanguage = webTrackLanguage(language.orEmpty())
        liveAiText = text
        if (text.isBlank()) {
            heard.quiet(videoPositionMs)
        } else {
            val grew = heard.hear(text, videoPositionMs - LIVE_LINE_LEAD_MS, sameLine = ::sameLiveLine)
            translateHeardLines(grew)
        }
    }

    fun onRendered(
        run: Int,
        count: Int,
    ) {
        if (run != readerRun || !bilingualReadEnabled) return
        if (count > 0) rendered = true
        updateStatus()
    }

    private fun updateStatus() {
        readerStatus =
            when {
                busy > 0 -> R.string.player_translating
                failed && rendered -> R.string.reader_partial
                failed -> R.string.status_translation_unavailable_retry
                rendered -> R.string.reader_done
                else -> R.string.reader_empty
            }
    }

    fun onBilingualBlocks(
        run: Int,
        pageLang: String,
        blocksJson: String,
    ) {
        if (!bilingualReadEnabled || run != readerRun || blocksJson.length > 64000) return
        val blocks = parseBilingualBlocks(blocksJson).take(8).filter { it.first.startsWith("${run}_") && it.second.length <= 1000 }
        if (blocks.isEmpty()) return
        if (proseRun != run) adoptPageLanguage(pageLang)
        // A language picked by hand stays. Otherwise the text decides, not the language of the site's menus.
        // A short line that can't tell keeps what the lines before it showed.
        proseRun = run
        if (!manualSource) readerSource = pageTextLanguage("", "", blocks.joinToString("\n") { it.second }, readerSource)
        val source = readerSource
        val target = readerTarget
        if (TranslationLanguages.targetCode(source) == TranslationLanguages.targetCode(target)) {
            readerStatus = R.string.reader_same
            return
        }
        if (busy >= 32) {
            failed = true
            return
        }
        readerJobs.removeAll { it.isCompleted }
        busy++
        updateStatus()
        readerJobs +=
            scope.launch {
                val map = linkedMapOf<String, String>()
                requests.withPermit {
                    repeat(2) { attempt ->
                        val missing = blocks.filterNot { map.containsKey(it.first) }
                        if (missing.isNotEmpty()) {
                            if (attempt > 0) delay(600)
                            val result = withTimeoutOrNull(20000) { translateBatchSafe(source, target, missing.map { it.second }) }
                            missing.forEachIndexed { index, pair ->
                                result?.getOrNull(index)?.takeIf { it.isNotBlank() }?.let { map[pair.first] = it }
                            }
                        }
                    }
                }
                if (run != readerRun) return@launch
                busy--
                if (map.size != blocks.size) failed = true
                if (map.isNotEmpty()) onApplyBilingualDom(map)
                updateStatus()
            }
    }

    /** Opens the existing word-lookup / AnkiDroid export dialog for a tapped article or subtitle word. */
    fun onArticleWordTap(
        word: String,
        sentence: String,
        pageLang: String,
        translated: Boolean = false,
    ) {
        val cleanWord = word.trim()
        if (cleanWord.isEmpty()) return
        adoptPageLanguage(pageLang)
        actions.selectWord(articleSelection(cleanWord, sentence, pageLang, translated))
    }

    internal fun articleSelection(
        cleanWord: String,
        sentence: String,
        pageLang: String,
        translated: Boolean,
        nearby: String = "",
    ): LearningWordSelection {
        val line = sentence.takeIf { cleanWord in it } ?: cleanWord
        // The app's own translation is in the other language, so only the page's text around it can tell.
        val own = if (translated) "" else cleanWord
        val source = pageTextLanguage(own, if (translated) "" else line, nearby, resolvedReaderLanguage(pageLang))
        val startIdx = line.indexOf(cleanWord)
        val token = AnalyzedToken(cleanWord, startIdx, startIdx + cleanWord.length, PartOfSpeech.OTHER)
        val segment = if (translated) SubtitleSegment(0L, 0L, 0L, "", line) else SubtitleSegment(0L, 0L, 0L, line, null)
        val parts =
            LanguageAwareTokenizer.tokenizeWordsWithOffsets(cleanWord).map {
                it.copy(startIndex = it.startIndex + startIdx, endIndex = it.endIndex + startIdx)
            }
        val tap = WordTap(token, segment, translated, parts.takeIf { it.size > 1 } ?: listOf(token))
        return learningSelection(tap, source, readerTarget, videoId = null)
    }

    fun onSubtitleWordTap(tap: WordTap) {
        actions.selectWord(learningSelection(tap, resolvedSourceCode(), targetLanguage, videoId = null))
    }

    /** The lines of the video so far known, in order: the track's or file's, or those the page has shown. */
    private fun knownCues(): List<RawCaptionCue> =
        when (tier) {
            WebSubtitleTier.TRACK, WebSubtitleTier.FILE -> trackCues.ifEmpty { heard.cues }
            WebSubtitleTier.DOM, WebSubtitleTier.LIVE_AI -> heard.cues
            WebSubtitleTier.NONE -> emptyList()
        }

    /** Whether the whole list has times of its own, so study modes can follow it. */
    val timedLines: Boolean
        get() = trackCues.isNotEmpty() && (tier == WebSubtitleTier.TRACK || tier == WebSubtitleTier.FILE)

    /** Where the video itself is when a line starts at [lineMs]; the timing nudge is for lists with times of their own. */
    fun videoMsOf(lineMs: Long): Long = (lineMs - if (timedLines) subtitleOffsetMs else 0L).coerceAtLeast(0L)

    /** The video's subtitle lines, with the translations found so far. */
    fun trackSegments(): List<SubtitleSegment> =
        knownCues().mapIndexed { index, cue ->
            SubtitleSegment(index.toLong(), cue.startMs, cue.endMs, cue.text, translations[cue.text])
        }

    /** The line to show now, or the one just finished during a short pause; -1 in a long silence. */
    fun currentLineIndex(): Int =
        when {
            !hasVideo || tier == WebSubtitleTier.NONE -> -1
            timedLines -> heldLineIndex(trackCues, shiftedPositionMs(videoPositionMs, subtitleOffsetMs))
            else -> heard.indexAt(videoPositionMs)
        }

    /** The current dual-subtitle segment to show over the web video, or null when idle. */
    fun currentOverlaySegment(): SubtitleSegment? {
        val index = currentLineIndex()
        val cue = knownCues().getOrNull(index) ?: return null
        return SubtitleSegment(index.toLong(), cue.startMs, cue.endMs, cue.text, translations[cue.text])
    }

    fun resolvedSourceCode(): String = TranslationLanguages.normalize(sourceLanguage ?: "en")

    internal fun adoptPageLanguage(raw: String) {
        readerSource = resolvedReaderLanguage(raw)
    }

    internal fun resolvedReaderLanguage(raw: String): String {
        val code =
            raw
                .trim()
                .substringBefore('-')
                .substringBefore('_')
                .lowercase()
        if (!manualSource && code.isNotEmpty() && TranslationLanguages.isSupported(code)) {
            return TranslationLanguages.normalize(code)
        }
        return readerSource
    }

    var translationFailed by mutableStateOf(false)
        private set

    fun retrySubtitles() {
        if (timedLines) {
            translateTrackCues()
        } else {
            heardTries.clear()
            translateHeardLines()
        }
    }

    private fun translateTrackCues() {
        trackTranslateJob?.cancel()
        translationFailed = false
        val source = resolvedSourceCode()
        if (TranslationLanguages.targetCode(source) == TranslationLanguages.targetCode(targetLanguage)) return
        if (trackCues.isEmpty()) return
        trackTranslateJob =
            scope.launch {
                val asked = mutableSetOf<String>()
                while (true) {
                    val batch = nextLinesToTranslate(asked)
                    if (batch.isEmpty()) break
                    asked += batch
                    val done = translateBatchSafe(source, targetLanguage, batch)
                    if (done == null || done.size != batch.size || done.any { it.isNullOrBlank() }) translationFailed = true
                    if (done == null) break
                    translations =
                        translations + batch.zip(done).mapNotNull { (orig, tr) -> tr?.takeIf { it.isNotBlank() }?.let { orig to it } }
                }
            }
    }

    /** The next lines without a translation, from the playing one on. Read afresh, as a track can grow meanwhile. */
    private fun nextLinesToTranslate(asked: Set<String>): List<String> {
        val lookupMs = shiftedPositionMs(videoPositionMs, subtitleOffsetMs)
        val from = trackCues.indexOfFirst { it.endMs >= lookupMs }.coerceAtLeast(0)
        return (trackCues.drop(from) + trackCues.take(from))
            .map { it.text }
            .distinct()
            .filterNot { it in asked || it in translations }
            .take(MAX_WEB_TRANSLATE_BATCH)
    }

    /**
     * Translates the lines the page has shown that have no translation yet, the newest first. [grew] tells that
     * the newest one only got more words, so a request for its shorter text is dropped.
     */
    private fun translateHeardLines(grew: Boolean = false) {
        val source = resolvedSourceCode()
        if (TranslationLanguages.targetCode(source) == TranslationLanguages.targetCode(targetLanguage)) return
        if (grew) {
            heardTranslateJobs.lastOrNull()?.cancel()
            heardAsked -= heardBatch.toSet()
        }
        val batch =
            heard.cues
                .asReversed()
                .map { it.text }
                .distinct()
                .filterNot { it in heardAsked || it in translations || (heardTries[it] ?: 0) >= MAX_LINE_TRIES }
                .take(MAX_WEB_TRANSLATE_BATCH)
                .asReversed()
        if (batch.isEmpty()) return
        heardAsked += batch
        heardBatch = batch
        heardTranslateJobs = heardTranslateJobs.filter { it.isActive } +
            scope.launch {
                val done = translateBatchSafe(source, targetLanguage, batch)
                val found = batch.zip(done.orEmpty()).mapNotNull { (line, text) -> text?.takeIf { it.isNotBlank() }?.let { line to it } }
                translations = translations + found
                heardAsked -= batch.toSet()
                val missing = batch - found.map { it.first }.toSet()
                missing.forEach { heardTries[it] = (heardTries[it] ?: 0) + 1 }
                translationFailed = missing.isNotEmpty()
                if (missing.isEmpty()) translateHeardLines()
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

internal fun httpsHost(url: String?): String? = url?.let(Uri::parse)?.takeIf { it.scheme == "https" }?.host

private fun parseJsonTrackCues(cuesJson: String): List<RawCaptionCue> =
    runCatching {
        val array = JSONArray(cuesJson)
        (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            val text = cleanSubtitleText(obj.optString("t"))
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
