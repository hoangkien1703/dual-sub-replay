package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kienhoang.dualsubreplay.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.text.BreakIterator
import java.util.Locale

internal data class SpokenPart(
    val row: Int,
    val start: Int,
    val end: Int,
)

@Composable
internal fun spokenPart(
    study: NovelStudy,
    rows: List<String>,
    list: LazyListState,
    context: Context,
): SpokenPart? {
    var part by remember(study) { mutableStateOf<SpokenPart?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { study.speaking = null }
    LaunchedEffect(study, study.speaking) {
        val start = study.speaking ?: return@LaunchedEffect
        val ready = CompletableDeferred<Int>()
        val tts = TextToSpeech(context.applicationContext) { ready.complete(it) }
        try {
            check(ready.await() == TextToSpeech.SUCCESS)
            val locale = Locale.forLanguageTag(study.from)
            check(tts.setLanguage(locale) >= 0)
            val splitter = BreakIterator.getSentenceInstance(locale)
            for (i in start until rows.size) {
                list.scrollToItem(i)
                splitter.setText(rows[i])
                var a = splitter.first()
                var b = splitter.next()
                while (b != BreakIterator.DONE) {
                    part = SpokenPart(i, a, b)
                    tts.readSentence(rows[i].substring(a, b), "$i-$a")
                    a = b
                    b = splitter.next()
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            study.problem = R.string.novel_speech_failed
        } finally {
            tts.stop()
            tts.shutdown()
            part = null
            study.speaking = null
        }
    }
    return part
}

private suspend fun TextToSpeech.readSentence(
    text: String,
    id: String,
) {
    val done = CompletableDeferred<Boolean>()
    setOnUtteranceProgressListener(
        object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit

            override fun onDone(utteranceId: String) {
                if (utteranceId == id) done.complete(true)
            }

            @Deprecated("Required by Android")
            override fun onError(utteranceId: String) {
                if (utteranceId == id) done.complete(false)
            }
        },
    )
    check(speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS && done.await())
}
