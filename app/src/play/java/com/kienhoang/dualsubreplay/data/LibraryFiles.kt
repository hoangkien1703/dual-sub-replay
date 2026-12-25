package com.kienhoang.dualsubreplay.data

import android.content.Context

/** The database file that holds the open word library; this build has only one library. */
@Suppress("UNUSED_PARAMETER")
internal fun libraryDatabase(
    context: Context,
    name: String,
): String = name

/** Saved words kept on this phone outside the open library, or null when they can't be read. */
@Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
internal suspend fun setAsideWords(context: Context): List<SavedWord>? = emptyList()
