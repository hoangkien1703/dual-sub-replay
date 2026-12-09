package com.kienhoang.dualsubreplay.update

import com.kienhoang.dualsubreplay.data.AppUpdate
import com.kienhoang.dualsubreplay.data.UpdateChannel
import java.io.File

/** Settings → Updates & messages → Update automatically, off by default (owner request 2026-10-20). */
internal const val APP_AUTO_UPDATE_PREFERENCE = "app_auto_update"

/**
 * Settings → Updates & messages → Tell me about new versions, on by default (owner request 2026-10-30): once a
 * day the app reads the latest release's `update-info.json` (and the remote switches) and shows a
 * reminder for a newer version. Off, it asks GitHub only when Check for updates is tapped.
 */
internal const val UPDATE_REMINDERS_PREFERENCE = "update_reminders"

private const val DAY_MS = 24L * 60 * 60 * 1000

/** The daily check asks GitHub at most once a day. */
internal fun isAutoUpdateCheckDue(
    lastCheckMs: Long,
    nowMs: Long,
): Boolean = lastCheckMs <= 0 || nowMs - lastCheckMs >= DAY_MS || nowMs < lastCheckMs

/** The remote switches are read again an hour after the last read (or at once if the clock went back). */
internal const val REMOTE_SWITCH_CHECK_MS = 60L * 60 * 1000

internal fun isRemoteSwitchCheckDue(
    lastCheckMs: Long,
    nowMs: Long,
): Boolean = lastCheckMs <= 0 || nowMs - lastCheckMs >= REMOTE_SWITCH_CHECK_MS || nowMs < lastCheckMs

/** What went wrong, shown in the update dialog. */
internal enum class UpdateProblem { OFFLINE, INTERRUPTED, GITHUB_BUSY, GITHUB_ERROR, CHECKSUM, WRONG_APP, INSTALL_FAILED, CANCELLED }

internal sealed interface UpdateState {
    data object Idle : UpdateState

    data object Checking : UpdateState

    data object UpToDate : UpdateState

    data class Available(
        val update: AppUpdate,
    ) : UpdateState

    /** [progress] is 0..1, or null while the size is unknown. */
    data class Downloading(
        val update: AppUpdate,
        val progress: Float?,
    ) : UpdateState

    /** Downloaded and verified, waiting for Install (or for the user to leave the app). */
    data class Ready(
        val update: AppUpdate,
        val file: File,
    ) : UpdateState

    data class Installing(
        val update: AppUpdate,
    ) : UpdateState

    data class Failed(
        val problem: UpdateProblem,
        /** What Install or Try again retries. */
        val update: AppUpdate?,
        val file: File? = null,
    ) : UpdateState
}

/** Official and preview builds find newer versions of themselves; the others only open GitHub. */
internal fun canUpdateItself(channel: UpdateChannel): Boolean = channel is UpdateChannel.Official || channel is UpdateChannel.Preview
