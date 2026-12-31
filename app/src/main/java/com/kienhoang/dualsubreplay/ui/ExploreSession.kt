package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.assistant.AiSubtitleException
import com.kienhoang.dualsubreplay.assistant.AiSubtitleProblem
import com.kienhoang.dualsubreplay.data.AiSubtitlePart
import com.kienhoang.dualsubreplay.data.LearningWordSelection
import com.kienhoang.dualsubreplay.data.LocalTranscript
import com.kienhoang.dualsubreplay.data.LocalTranscriptSource
import com.kienhoang.dualsubreplay.data.LocalVideo
import com.kienhoang.dualsubreplay.data.LocalVideoStore
import com.kienhoang.dualsubreplay.data.MyTranscriptFormat
import com.kienhoang.dualsubreplay.data.SubtitleSegment
import com.kienhoang.dualsubreplay.data.cuesInVideo
import com.kienhoang.dualsubreplay.data.isNearlySilent
import com.kienhoang.dualsubreplay.data.joinClipCues
import com.kienhoang.dualsubreplay.data.localAudioParts
import com.kienhoang.dualsubreplay.data.parseMyTranscript
import com.kienhoang.dualsubreplay.data.subtitleFileLanguage
import com.kienhoang.dualsubreplay.data.wavFile
import com.kienhoang.dualsubreplay.playback.LocalAudioDecoder
import com.kienhoang.dualsubreplay.playback.NoAudioTrackException
import com.kienhoang.dualsubreplay.translation.TranslationLanguages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** What Explore needs from the rest of the app; the view model gives the real ones. */
internal class ExploreActions(
    /** Gemini's subtitles for one WAV clip of a local video's sound, times counted from the clip's start. */
    val transcribe: suspend (wav: ByteArray, lengthMs: Long) -> AiSubtitlePart,
    /** The lines translated with the learner's translator, or null when it couldn't. */
    val translate: suspend (source: String, target: String, lines: List<String>) -> List<String?>?,
    val selectWord: (LearningWordSelection) -> Unit,
    /** Translates one word or phrase between two explicit languages for Explore's tap bar. */
    val translateText: suspend (source: String, target: String, text: String) -> String = { source, target, text ->
        translate(source, target, listOf(text))?.firstOrNull().orEmpty()
    },
    /** Contextual AI meaning for a selection and its local subtitle list. */
    val meaningInContext: suspend (LearningWordSelection, List<SubtitleSegment>) -> ContextMeaning = { _, _ -> ContextMeaning.None },
    /** Saves a tap-bar selection from Explore to Practice. */
    val saveSelection: (suspend (LearningWordSelection, String) -> com.kienhoang.dualsubreplay.data.SavedWord)? = null,
    val onThirdLineChange: (ThirdLineChoice) -> Unit = {},
    val onCaptionVisibilityChange: (Boolean, CaptionVisibility) -> Unit = { _, _ -> },
)

/** How far Gemini got with a local video's sound. */
internal data class ExploreAiProgress(
    val doneMs: Long,
    val totalMs: Long,
)

/** Lines sent to the translator at a time. */
private const val TRANSLATE_LINES_AT_ONCE = 60

/**
 * One local video's subtitles in Explore: from a subtitle file or from Gemini, their translations,
 * and the spoken and translation languages. Work runs in [scope], so it stops when the video closes;
 * Gemini's subtitles are saved after each clip and continue from there on the next tap.
 */
@Stable
internal class ExploreSession(
    private val context: Context,
    val video: LocalVideo,
    private val store: LocalVideoStore,
    private val actions: ExploreActions,
    private val scope: CoroutineScope,
    learnerLanguage: String?,
    target: String,
) {
    var transcript by mutableStateOf<LocalTranscript?>(null)
        private set
    var spoken by mutableStateOf(learnerLanguage)
        private set
    var target by mutableStateOf(target)
        private set

    /** Translations by line text, for [spoken] into [target]. */
    var translations by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var aiProgress by mutableStateOf<ExploreAiProgress?>(null)
        private set

    /** The message about the last thing that went wrong, as a string resource. */
    var problem by mutableStateOf<Int?>(null)
        private set

    private val places = context.getSharedPreferences("explore_places", Context.MODE_PRIVATE)
    private val syncKey = "sync_${video.id}"

    /** Timing offset applied when matching cues to video playback, clamped to `±30s`. */
    var subtitleOffsetMs by mutableLongStateOf(0L)
        private set

    /** Where the video is now, so the lines around it are translated first. */
    var positionMs = 0L

    /** The video's length once the player knows it. */
    var durationMs = video.durationMs

    private var aiJob: Job? = null
    private var translateJob: Job? = null

    val makingAi: Boolean get() = aiJob?.isActive == true

    suspend fun load() {
        val saved = withContext(Dispatchers.IO) { store.transcript(video.id) }
        transcript = saved
        if (saved != null) subtitleOffsetMs = places.getLong(syncKey, 0L).coerceIn(-SUBTITLE_SYNC_MAX_MS, SUBTITLE_SYNC_MAX_MS)
        saved?.language?.let { spoken = it }
        translateMissing()
    }

    /** The lines as subtitle rows, with the translations found so far. */
    fun segments(): List<SubtitleSegment> =
        transcript?.cues.orEmpty().mapIndexed { index, cue ->
            SubtitleSegment(index.toLong(), cue.startMs, cue.endMs, cue.text, translations[cue.text], liveCaptionWords(cue.text))
        }

    fun chooseSpoken(code: String) {
        if (code == spoken) return
        spoken = code
        transcript?.let { save(it.copy(language = code)) }
        translations = emptyMap()
        translateMissing()
    }

    fun chooseTarget(code: String) {
        if (code == target) return
        target = code
        translations = emptyMap()
        translateMissing()
    }

    fun shiftSubtitleOffset(deltaMs: Long) {
        subtitleOffsetMs = (subtitleOffsetMs + deltaMs).coerceIn(-SUBTITLE_SYNC_MAX_MS, SUBTITLE_SYNC_MAX_MS)
        places.edit().putLong(syncKey, subtitleOffsetMs).apply()
    }

    fun resetSubtitleOffset() {
        subtitleOffsetMs = 0L
        places.edit().remove(syncKey).apply()
    }

    /** Uses the subtitle file [uri] (named [fileName]); its name may say the spoken language. */
    fun useSubtitleFile(
        uri: Uri,
        fileName: String?,
    ) {
        scope.launch {
            problem =
                when (val picked = withContext(Dispatchers.IO) { readTranscriptFile(context, uri) }) {
                    PickedTranscriptFile.TooBig -> R.string.my_transcript_file_too_big
                    PickedTranscriptFile.Unreadable -> R.string.my_transcript_file_failed
                    is PickedTranscriptFile.Text -> useSubtitleText(picked.text, fileName)
                }
        }
    }

    private fun useSubtitleText(
        text: String,
        fileName: String?,
    ): Int? {
        val parsed = parseMyTranscript(text, durationMs.takeIf { it > 0 }) ?: return R.string.my_transcript_file_no_lines
        if (parsed.format == MyTranscriptFormat.PLAIN) return R.string.explore_file_no_times
        aiJob?.cancel()
        val language = fileName?.let(::subtitleFileLanguage) ?: spoken
        if (language != spoken) translations = emptyMap()
        spoken = language
        resetSubtitleOffset()
        save(LocalTranscript(LocalTranscriptSource.FILE, language, parsed.cues))
        translateMissing()
        return null
    }

    fun removeSubtitles() {
        aiJob?.cancel()
        translationFailed = false
        translateJob?.cancel()
        transcript = null
        translations = emptyMap()
        resetSubtitleOffset()
        problem = null
        scope.launch(Dispatchers.IO) { store.deleteTranscript(video.id) }
    }

    /** Has Gemini write subtitles from the video's sound, a clip at a time, from where it stopped before. */
    fun makeWithAi() {
        if (makingAi) return
        problem = null
        aiJob =
            scope.launch {
                problem =
                    try {
                        transcribe()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: AiSubtitleException) {
                        exploreAiProblemText(error.problem)
                    } catch (_: NoAudioTrackException) {
                        R.string.explore_no_sound
                    } catch (_: IOException) {
                        R.string.explore_sound_failed
                    } finally {
                        aiProgress = null
                    }
            }
    }

    fun stopAi() {
        aiJob?.cancel()
        aiProgress = null
    }

    /** Returns the message to show when it ends without lines, or null. */
    private suspend fun transcribe(): Int? {
        val decoder = LocalAudioDecoder(context, Uri.parse(video.uri))
        val total = durationMs.takeIf { it > 0 } ?: decoder.durationMs()
        if (total <= 0) return R.string.explore_sound_failed
        val earlier = transcript?.takeIf { it.source == LocalTranscriptSource.AI }
        var cues = earlier?.cues.orEmpty()
        var language = earlier?.language
        // Gemini's word on a new video's language goes over the learner's usual one.
        var adoptLanguage = earlier == null
        val parts = localAudioParts(total, earlier?.aiDoneUntilMs ?: 0L)
        parts.forEachIndexed { index, range ->
            aiProgress = ExploreAiProgress(range.first, total)
            val samples = decoder.clip(range.first, range.last)
            if (!isNearlySilent(samples)) {
                val part = actions.transcribe(withContext(Dispatchers.Default) { wavFile(samples) }, range.last - range.first)
                cues = joinClipCues(cues, cuesInVideo(part.cues, range.first))
                if (language == null) language = part.language.takeIf { it.isNotBlank() && TranslationLanguages.isSupported(it) }
            }
            val heard = language
            if (heard != null && (adoptLanguage || spoken == null)) {
                adoptLanguage = false
                if (heard != spoken) translations = emptyMap()
                spoken = heard
            }
            save(LocalTranscript(LocalTranscriptSource.AI, spoken ?: language, cues, range.last, complete = index == parts.lastIndex))
            translateMissing()
        }
        return if (cues.isEmpty()) R.string.ai_subtitles_problem_no_speech else null
    }

    private fun save(next: LocalTranscript) {
        transcript = next
        scope.launch(Dispatchers.IO) { store.saveTranscript(video.id, next) }
    }

    /** Translates the lines without a translation yet, those after the video's position first. */
    var translationFailed by mutableStateOf(false)
        private set

    fun translateMissing() {
        translateJob?.cancel()
        translationFailed = false
        val source = spoken ?: return
        if (TranslationLanguages.targetCode(source) == TranslationLanguages.targetCode(target)) return
        val cues = transcript?.cues.orEmpty()
        if (cues.isEmpty()) return
        translateJob =
            scope.launch {
                val from = cues.indexOfFirst { it.endMs >= positionMs }.coerceAtLeast(0)
                val ordered = (cues.drop(from) + cues.take(from)).map { it.text }.distinct()
                for (batch in ordered.filterNot(translations::containsKey).chunked(TRANSLATE_LINES_AT_ONCE)) {
                    val done =
                        try {
                            actions.translate(source, target, batch)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            null
                        }
                    if (done == null || done.size != batch.size || done.any { it.isNullOrBlank() }) translationFailed = true
                    if (done == null) break
                    translations = translations +
                        batch.zip(done).mapNotNull { (line, text) ->
                            text?.takeIf { it.isNotBlank() }?.let { line to it }
                        }
                }
            }
    }
}

/** The message under Explore's AI button for [problem]. */
internal fun exploreAiProblemText(problem: AiSubtitleProblem): Int =
    when (problem) {
        AiSubtitleProblem.NO_KEY -> R.string.ai_subtitles_needs_key
        AiSubtitleProblem.LIMIT -> R.string.ai_subtitles_problem_limit
        AiSubtitleProblem.BUSY -> R.string.ai_subtitles_problem_busy
        AiSubtitleProblem.NETWORK -> R.string.ai_subtitles_problem_network
        AiSubtitleProblem.REFUSED -> R.string.ai_subtitles_problem_refused
        AiSubtitleProblem.NO_SPEECH -> R.string.ai_subtitles_problem_no_speech
        else -> R.string.ai_subtitles_problem_failed
    }
