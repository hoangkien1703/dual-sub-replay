package com.kienhoang.dualsubreplay.update

import android.content.Context
import com.kienhoang.dualsubreplay.data.AppUpdate
import com.kienhoang.dualsubreplay.data.UpdateChannel
import com.kienhoang.dualsubreplay.data.UpdateReminder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Google Play build stub: Play updates the app, so the Play bundle compiles out GitHub release checks,
 * APK downloads, delta patching, and PackageInstaller sessions (docs/specs/2026-12-06-play-strip-forbidden-code.md).
 */
internal object AppUpdater {
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()

    private val mutableDialogVisible = MutableStateFlow(false)
    val dialogVisible: StateFlow<Boolean> = mutableDialogVisible.asStateFlow()

    private val mutableReminder = MutableStateFlow(UpdateReminder.NONE)
    val reminder: StateFlow<UpdateReminder> = mutableReminder.asStateFlow()

    fun channel(context: Context): UpdateChannel = UpdateChannel.GooglePlay

    fun showDialog() = Unit

    fun hideDialog() = Unit

    fun check(context: Context) = Unit

    fun download(
        context: Context,
        update: AppUpdate,
    ) = Unit

    fun retryDownload(context: Context) = Unit

    fun install(
        context: Context,
        update: AppUpdate,
        file: File,
    ) = Unit

    fun onAppStarted(context: Context) = Unit

    fun onAppStopped(context: Context) = Unit

    fun onReminderShown(context: Context) = Unit

    fun dismissReminder() = Unit

    fun skipReminderVersion(context: Context) = Unit

    fun updateFromReminder(context: Context) = Unit

    /** RemoteSwitchFetcher still checks `remote-config/switches.json` once a day in the Play build. */
    fun remindersEnabled(context: Context): Boolean = true
}
