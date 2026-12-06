package com.kienhoang.dualsubreplay.update

import android.app.Activity
import android.content.Context
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.kienhoang.dualsubreplay.data.AppUpdate
import com.kienhoang.dualsubreplay.data.PLAY_STORE_PAGE_URL
import com.kienhoang.dualsubreplay.data.UpdateChannel
import com.kienhoang.dualsubreplay.data.UpdateReminder
import com.kienhoang.dualsubreplay.playback.WebVideoBridge
import com.kienhoang.dualsubreplay.playback.isPlaying
import com.kienhoang.dualsubreplay.ui.findActivity
import com.kienhoang.dualsubreplay.ui.openExternalPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** When the Play build last opened Play's update offer by itself; not a setting, so Reset all settings keeps it. */
private const val PLAY_UPDATE_OFFERED_PREFERENCE = "play_update_offered_at"

/**
 * The Google Play build's updater: Play updates the app, so the Play bundle compiles out GitHub release
 * checks, APK downloads, delta patching, and PackageInstaller sessions
 * (docs/specs/2026-12-06-play-strip-forbidden-code.md). It only asks Google Play's in-app updates
 * (owner pick 2026-12-06, docs/specs/2026-12-06-play-in-app-updates.md): Play shows its own update
 * offer, downloads the new version in the background while the app keeps working, and
 * [PlayUpdateRestart]'s card lets the person restart into it. Play installs it; this app never does.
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

    private var manager: AppUpdateManager? = null

    private val installListener =
        InstallStateUpdatedListener { state ->
            when (state.installStatus()) {
                InstallStatus.DOWNLOADED -> manager?.let(::offerRestart)
                InstallStatus.INSTALLED, InstallStatus.FAILED, InstallStatus.CANCELED -> PlayUpdateRestart.clear()
                else -> Unit
            }
        }

    private fun manager(context: Context): AppUpdateManager =
        manager ?: AppUpdateManagerFactory.create(context.applicationContext).also { manager = it }

    private fun offerRestart(
        updates: AppUpdateManager,
        again: Boolean = false,
    ) {
        val restart: () -> Unit = { updates.completeUpdate() }
        if (again) PlayUpdateRestart.offerAgain(restart) else PlayUpdateRestart.offer(restart)
    }

    private fun flexibleUpdateWaiting(info: AppUpdateInfo): Boolean =
        info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)

    /** Play's own update offer; once accepted, Play downloads in the background and [installListener] hears when it is done. */
    private fun startFlexibleUpdate(
        activity: Activity,
        updates: AppUpdateManager,
        info: AppUpdateInfo,
    ) {
        activity
            .getSharedPreferences("dual_sub_preferences", 0)
            .edit()
            .putLong(PLAY_UPDATE_OFFERED_PREFERENCE, System.currentTimeMillis())
            .apply()
        updates.startUpdateFlow(info, activity, AppUpdateOptions.defaultOptions(AppUpdateType.FLEXIBLE))
    }

    /**
     * Check for updates: asks Play now. A downloaded update shows the restart card, a waiting one opens
     * Play's update offer, and anything else (up to date, a download under way, Play unreachable) opens
     * the app's Play Store page as before.
     */
    fun check(context: Context) {
        val activity = context.findActivity()
        if (activity == null) {
            openExternalPage(context, PLAY_STORE_PAGE_URL)
            return
        }
        val updates = manager(activity)
        updates.appUpdateInfo
            .addOnSuccessListener(activity) { info ->
                when {
                    info.installStatus() == InstallStatus.DOWNLOADED -> offerRestart(updates, again = true)
                    flexibleUpdateWaiting(info) -> startFlexibleUpdate(activity, updates, info)
                    else -> openExternalPage(activity, PLAY_STORE_PAGE_URL)
                }
            }.addOnFailureListener(activity) { openExternalPage(activity, PLAY_STORE_PAGE_URL) }
    }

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

    /**
     * Each time the app comes to the screen: a downloaded update shows the restart card, and an update
     * Play has known about for [PLAY_UPDATE_WAIT_DAYS] opens Play's offer at most once a week
     * ([playUpdateOfferDue]), never over a playing video.
     */
    fun onAppStarted(context: Context) {
        val activity = context.findActivity() ?: return
        val updates = manager(activity)
        updates.registerListener(installListener)
        updates.appUpdateInfo.addOnSuccessListener(activity) { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) {
                offerRestart(updates)
                return@addOnSuccessListener
            }
            val lastOffered = activity.getSharedPreferences("dual_sub_preferences", 0).getLong(PLAY_UPDATE_OFFERED_PREFERENCE, 0)
            val due = playUpdateOfferDue(info.clientVersionStalenessDays(), lastOffered, System.currentTimeMillis())
            if (due && flexibleUpdateWaiting(info) && !WebVideoBridge.playback.value.isPlaying()) {
                startFlexibleUpdate(activity, updates, info)
            }
        }
    }

    fun onAppStopped(context: Context) {
        manager?.unregisterListener(installListener)
    }

    fun onReminderShown(context: Context) = Unit

    fun dismissReminder() = Unit

    fun skipReminderVersion(context: Context) = Unit

    fun updateFromReminder(context: Context) = Unit

    /** RemoteSwitchFetcher still checks `remote-config/switches.json` once a day in the Play build. */
    fun remindersEnabled(context: Context): Boolean = true
}
