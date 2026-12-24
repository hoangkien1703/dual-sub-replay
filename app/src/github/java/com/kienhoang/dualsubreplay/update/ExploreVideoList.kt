package com.kienhoang.dualsubreplay.update

import android.content.Context
import com.kienhoang.dualsubreplay.data.EXPLORE_VIDEOS_URL
import com.kienhoang.dualsubreplay.data.ExploreVideo
import com.kienhoang.dualsubreplay.data.MAX_EXPLORE_VIDEOS_BYTES
import com.kienhoang.dualsubreplay.data.ProblemArea
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.data.parseExploreVideos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val LIST_FILE = "explore-videos.json"

/** Its own preferences file, like the remote switches: Reset all settings never touches it. */
private const val LIST_PREFERENCES = "explore_video_list"
private const val LAST_CHECK_KEY = "last_check"
private val CHECK_EVERY_MS = TimeUnit.DAYS.toMillis(1)

/**
 * Explore's list of videos (GitHub build, docs/specs/2026-12-24-explore-video-shelves.md). The APK carries a copy, so
 * the shelves work at once and offline. Opening Explore also reads the newest list from the project's `main` branch,
 * at most once a day and only while Tell me about new versions is on, like the remote switches: no cookies, no
 * identifiers. It shows the next time Explore opens, so shelves never move under a finger.
 */
internal object ExploreVideoList {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    suspend fun load(context: Context): List<ExploreVideo> {
        val app = context.applicationContext
        val videos =
            withContext(Dispatchers.IO) {
                val saved = savedFile(app)
                // An app update can carry a newer list than the one saved before it.
                val newer = saved.lastModified() > installedAt(app)
                val downloaded = if (newer) read { saved.readText() } else emptyList()
                downloaded.ifEmpty { read { app.assets.open(LIST_FILE).use { it.readBytes().decodeToString() } } }
            }
        refresh(app)
        return videos
    }

    private fun read(text: () -> String): List<ExploreVideo> =
        try {
            parseExploreVideos(text())
        } catch (_: IOException) {
            emptyList()
        }

    private fun refresh(app: Context) {
        if (job?.isActive == true || !AppUpdater.remindersEnabled(app)) return
        val preferences = app.getSharedPreferences(LIST_PREFERENCES, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!isVideoListCheckDue(preferences.getLong(LAST_CHECK_KEY, 0), installedAt(app), now)) return
        preferences.edit().putLong(LAST_CHECK_KEY, now).apply()
        job =
            scope.launch {
                try {
                    val json = RemoteSwitchFetcher.fetch(EXPLORE_VIDEOS_URL, MAX_EXPLORE_VIDEOS_BYTES)
                    if (parseExploreVideos(json).isEmpty()) throw IOException("No usable video")
                    // Written beside the old copy first, so a full disk or a stopped app never leaves half a list.
                    val part = File(app.noBackupFilesDir, "$LIST_FILE.part")
                    part.writeText(json)
                    if (!part.renameTo(savedFile(app))) throw IOException("List not saved")
                } catch (error: IOException) {
                    ProblemLog.record(ProblemArea.REMOTE_SWITCHES, "Explore list ${error.javaClass.simpleName}")
                }
            }
    }

    private fun savedFile(app: Context) = File(app.noBackupFilesDir, LIST_FILE)

    private fun installedAt(app: Context): Long = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
}

/** Once a day, right after an app update, and again when the phone's clock went back. */
internal fun isVideoListCheckDue(
    lastCheckMs: Long,
    installedAtMs: Long,
    nowMs: Long,
): Boolean = lastCheckMs < installedAtMs || nowMs < lastCheckMs || nowMs - lastCheckMs >= CHECK_EVERY_MS
