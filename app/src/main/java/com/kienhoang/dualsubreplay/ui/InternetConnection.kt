package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.webkit.WebViewClient
import com.kienhoang.dualsubreplay.data.VideoKeys
import com.kienhoang.dualsubreplay.translation.TranslationEngine
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * How long the internet must stay back before the app reloads or retries, so a network that drops
 * again at once (switching Wi-Fi to mobile data, a weak signal) does not cause a burst of reloads.
 */
internal const val INTERNET_SETTLE_MS = 1_500L

/** The phone's network reaches the internet: Android's own check of it passed. */
private fun NetworkCapabilities.reachesInternet(): Boolean =
    hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

/** Whether the phone is online right now; true when Android cannot tell, so nothing claims it is offline by mistake. */
internal fun Context.hasInternetNow(): Boolean {
    val manager = getSystemService(ConnectivityManager::class.java) ?: return true
    val network = manager.activeNetwork ?: return false
    return manager.getNetworkCapabilities(network)?.reachesInternet() == true
}

/**
 * [hasInternetNow] as it changes, starting with its current value. Android tells the app about
 * network changes itself, so nothing polls while the phone stays online.
 */
internal fun Context.internetOnline(): Flow<Boolean> =
    callbackFlow {
        val manager = getSystemService(ConnectivityManager::class.java)
        trySend(hasInternetNow())
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    trySend(capabilities.reachesInternet())
                }

                override fun onLost(network: Network) {
                    trySend(false)
                }
            }
        // Some phones refuse network callbacks; the app then only misses the automatic retry.
        val registered = manager != null && runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        awaitClose { if (registered) runCatching { manager?.unregisterNetworkCallback(callback) } }
    }.conflate().distinctUntilChanged()

/**
 * Runs [action] whenever the internet comes back after it was away, once it has stayed back
 * [settleMs]. The first value only says where things start, so being online already runs nothing.
 */
internal suspend fun Flow<Boolean>.onInternetBack(
    settleMs: Long = INTERNET_SETTLE_MS,
    action: suspend () -> Unit,
) {
    var wasOnline: Boolean? = null
    collectLatest { online ->
        val cameBack = online && wasOnline == false
        wasOnline = online
        if (cameBack) {
            delay(settleMs)
            action()
        }
    }
}

/** Runs [action] each time the phone is online, now or later, for [settleMs] in a row. */
internal suspend fun Flow<Boolean>.whileOnline(
    settleMs: Long = INTERNET_SETTLE_MS,
    action: suspend () -> Unit,
) {
    collectLatest { online ->
        if (online) {
            delay(settleMs)
            action()
        }
    }
}

/** WebView's error codes for a page that never reached its server. */
private val CONNECTION_ERROR_CODES =
    setOf(
        WebViewClient.ERROR_HOST_LOOKUP,
        WebViewClient.ERROR_CONNECT,
        WebViewClient.ERROR_TIMEOUT,
        WebViewClient.ERROR_IO,
        WebViewClient.ERROR_UNKNOWN,
    )

/**
 * The page failed because the phone is offline, so the card says "No internet connection" instead
 * of WebView's own words (such as net::ERR_INTERNET_DISCONNECTED). Only connection failures count,
 * and only while the phone is offline: a blocked or broken site still shows its real error.
 */
internal fun pageFailedOffline(
    errorCode: Int,
    online: Boolean,
): Boolean = !online && errorCode in CONNECTION_ERROR_CODES

/** What the app tries again by itself once the internet is back. */
internal enum class InternetBackRetry { NONE, CAPTIONS, TRANSLATION, GOOGLE }

/**
 * The open video's subtitles or translation failed, perhaps because the phone went offline: once
 * it is back online they load again, as if the person tapped Retry or "Try Google again".
 */
internal fun internetBackRetry(state: DualSubUiState): InternetBackRetry {
    val videoId = state.activeVideoId ?: return InternetBackRetry.NONE
    return when {
        onlyTranslationFailed(state) -> InternetBackRetry.TRANSLATION
        state.stage == LoadStage.ERROR -> InternetBackRetry.CAPTIONS
        // The track list was found but the captions did not load; a video without captions stays as it is.
        state.liveFallback && !state.noCaptions && !state.retryingTranscript && !state.liveStream &&
            !VideoKeys.isBilibili(videoId) -> InternetBackRetry.CAPTIONS
        state.onDeviceFallback && state.translationEngine == TranslationEngine.GOOGLE_WEB -> InternetBackRetry.GOOGLE
        else -> InternetBackRetry.NONE
    }
}
