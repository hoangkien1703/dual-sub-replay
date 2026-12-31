package com.kienhoang.dualsubreplay.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The phone's clock in a time zone; tests set one to move through midnight. */
internal val LocalPhoneClock = staticCompositionLocalOf<(ZoneId) -> ZonedDateTime> { { zone -> ZonedDateTime.now(zone) } }

/**
 * Today by the phone's own clock, kept right while the app stays open: it changes at midnight, when the app comes back
 * to the front, and when the time or the time zone is changed. It waits for midnight once a day instead of checking
 * the clock, and does nothing while the app is in the background.
 */
@Composable
internal fun rememberPhoneDate(): LocalDate {
    // The app, not the screen: a closed screen drops its receivers by itself, and dropping one twice crashes.
    val context = LocalContext.current.applicationContext
    val clock = LocalPhoneClock.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var date by remember(clock) { mutableStateOf(clock(ZoneId.systemDefault()).toLocalDate()) }
    LaunchedEffect(context, clock, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            clockChanges(context).collectLatest { zone -> followDays({ clock(zone) }) { date = it } }
        }
    }
    return date
}

/** Gives [onDay] today's date now and again at every midnight of [now]'s time zone, until cancelled. */
internal suspend fun followDays(
    now: () -> ZonedDateTime,
    onDay: (LocalDate) -> Unit,
) {
    while (true) {
        val time = now()
        onDay(time.toLocalDate())
        delay(millisToNextDay(time))
    }
}

/** From [time] until its date changes, also on days that are longer or shorter for summer time; at least 1 ms. */
internal fun millisToNextDay(time: ZonedDateTime): Long {
    val nextDay = time.toLocalDate().plusDays(1).atStartOfDay(time.zone)
    // Rounded up, so the wait never ends just before midnight.
    return Duration.between(time, nextDay).toMillis() + 1
}

/** The phone's time zone, at once and after each change of its time or time zone. */
private fun clockChanges(context: Context): Flow<ZoneId> =
    callbackFlow {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    trySend(changedZone(intent.getStringExtra(EXTRA_TIME_ZONE)))
                }
            }
        val filter = IntentFilter(Intent.ACTION_TIME_CHANGED).apply { addAction(Intent.ACTION_TIMEZONE_CHANGED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(ZoneId.systemDefault())
        awaitClose { context.unregisterReceiver(receiver) }
    }.buffer(Channel.CONFLATED)

/** The zone named by Android's change message ([id]), which can arrive before this app's own default zone changes. */
internal fun changedZone(id: String?): ZoneId = id?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()

/** `Intent.EXTRA_TIMEZONE`, which has a name only since Android 11 but was always sent. */
private const val EXTRA_TIME_ZONE = "time-zone"
