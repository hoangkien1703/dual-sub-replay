package com.kienhoang.dualsubreplay.mods

import android.content.Context
import com.kienhoang.dualsubreplay.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** Counts changes to the installed mods, so the look and the Mods page reread them. */
internal object ModChanges {
    val count = MutableStateFlow(0)

    fun changed() {
        count.value += 1
    }
}

/** The app's mods, next to Explore's other files and left out of backups (spec section 5.4). */
internal fun modStore(context: Context): ModStore = ModStore(File(context.noBackupFilesDir, "explore/mods"), BuildConfig.VERSION_CODE)
