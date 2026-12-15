package com.kienhoang.dualsubreplay

import android.app.Application
import android.util.Log
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import com.kienhoang.dualsubreplay.ui.keepBoxedLinesForEarlierInstall
import com.kienhoang.dualsubreplay.ui.keepColorsForEarlierInstall
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val STARTUP_LOG_TAG = "DualSubStartup"

/**
 * Starts Android WebView initialization asynchronously at process launch so Chromium's background
 * setup runs in parallel with [MainActivity] and the first Compose frame instead of blocking the
 * main thread when [com.kienhoang.dualsubreplay.ui.SingleYouTubePage] first inflates.
 */
class DualSubApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Before any screen reads the colors: an install set up before Ocean keeps the colors it had,
        // and one set up before flat subtitle lines keeps its boxed lines.
        val preferences = getSharedPreferences("dual_sub_preferences", MODE_PRIVATE)
        keepColorsForEarlierInstall(preferences)
        keepBoxedLinesForEarlierInstall(preferences)
        warmUpWebViewAsync(this)
    }

    internal companion object {
        private val started = AtomicBoolean(false)

        fun warmUpWebViewAsync(application: Application) {
            if (!started.compareAndSet(false, true)) return
            val executor =
                Executors.newSingleThreadExecutor { runnable ->
                    Thread(runnable, "dualsub-webview-startup").apply { isDaemon = true }
                }
            runCatching {
                val config = WebViewStartUpConfig.Builder(executor).build()
                WebViewCompat.startUpWebView(
                    application,
                    config,
                    object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                        override fun onResult(result: WebViewStartUpResult) {
                            executor.shutdown()
                        }

                        override fun onError(error: WebViewStartupException) {
                            executor.shutdown()
                            Log.w(
                                STARTUP_LOG_TAG,
                                "Async WebView startup failed; falling back to default startup.",
                                error,
                            )
                        }
                    },
                )
            }.onFailure { error ->
                executor.shutdown()
                Log.w(
                    STARTUP_LOG_TAG,
                    "Async WebView startup unavailable; falling back to default startup.",
                    error,
                )
            }
        }
    }
}
