package com.kienhoang.dualsubreplay.ui

import android.app.Application
import android.webkit.WebResourceResponse
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.kienhoang.dualsubreplay.data.CaptionProvider
import com.kienhoang.dualsubreplay.data.CaptionTrackResult
import com.kienhoang.dualsubreplay.data.RawCaptionCue
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import java.io.ByteArrayInputStream

private const val VIDEO_ID = "benchmark01"

/**
 * The whole player as a learner sees it after setup: the YouTube page (an offline stand-in), the
 * subtitle panel with ten minutes of lines, word learning on. The start-up profile and the player
 * benchmarks use it, so neither needs the network or a real video.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PlayerJourney() {
    val application = LocalContext.current.applicationContext as Application
    val model =
        remember {
            finishSetup(application)
            AppViewModel(application, FixtureCaptions)
        }
    DualSubTheme {
        CompositionLocalProvider(
            LocalYouTubeRequestInterceptor provides { _, request ->
                val html = if (request.isForMainFrame) WATCH_PAGE else ""
                WebResourceResponse("text/html", "UTF-8", ByteArrayInputStream(html.toByteArray()))
            },
        ) {
            Box(Modifier.semantics { testTagsAsResourceId = true }) { LearningPlayerRoot(model) }
        }
    }
}

/** Only the benchmark package's own settings: the app installed for daily use keeps its own. */
private fun finishSetup(application: Application) {
    application
        .getSharedPreferences("dual_sub_preferences", 0)
        .edit()
        .putBoolean("onboarding_completed", true)
        .putBoolean(GUIDE_COMPLETED_PREFERENCE, true)
        .putBoolean(PRELOAD_MODELS_ENABLED_PREFERENCE, false)
        .putBoolean(WORD_HIGHLIGHT_ENABLED_PREFERENCE, true)
        .putBoolean(WORD_LEARNING_ENABLED_PREFERENCE, true)
        .putBoolean(TAP_TO_LEARN_PREFERENCE, true)
        .putString(PLAYER_EXPERIENCE_MODE_PREFERENCE, PlayerExperienceMode.TRANSCRIPT_PANEL.storageValue)
        .putString("last_browser_url", "https://m.youtube.com/watch?v=$VIDEO_ID")
        .putString("preferred_caption_language", "en")
        .putString("target_language", "en")
        .commit()
}

private object FixtureCaptions : CaptionProvider {
    override suspend fun fetch(
        videoId: String,
        preferredLanguages: List<String>,
        learningLanguage: String?,
        preferredTrack: String?,
    ): CaptionTrackResult =
        CaptionTrackResult(
            "en",
            false,
            List(300) { line -> RawCaptionCue(line * 2_000L, line * 2_000L + 2_000L, "This is line number $line of the video.") },
        )
}

/** Just enough of a watch page for the app to find a playing video with captions. */
private val WATCH_PAGE =
    """
    <!doctype html>
    <html><head><meta name="viewport" content="width=device-width"></head><body>
    <div id="movie_player" class="html5-video-player" style="position:relative;height:200px">
      <video style="width:100%;height:200px"></video>
    </div>
    <script>
    const video = document.querySelector('video');
    const started = performance.now();
    Object.defineProperties(video, {
      currentTime: {get: () => (performance.now() - started) / 1000, set: () => {}},
      readyState: {get: () => 4}, paused: {get: () => false}, ended: {get: () => false},
      seeking: {get: () => false}, duration: {get: () => 600}
    });
    video.play = () => Promise.resolve();
    video.pause = () => {};
    const track = {languageCode: 'en', kind: '', vssId: '.en'};
    const player = document.getElementById('movie_player');
    player.getOption = (module, key) => key === 'tracklist' ? [track] : track;
    player.setOption = () => {};
    player.loadModule = () => {};
    player.getPlayerResponse = () => ({
      videoDetails: {videoId: '$VIDEO_ID', title: 'A long video', shortDescription: 'About this video.'},
      captions: {playerCaptionsTracklistRenderer: {captionTracks: [track], audioTracks: []}}
    });
    </script></body></html>
    """.trimIndent()
