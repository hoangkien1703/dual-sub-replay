package com.kienhoang.dualsubreplay.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.R
import com.kienhoang.dualsubreplay.ui.theme.OutlinedButton
import com.kienhoang.dualsubreplay.ui.theme.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Settings → Subtitle text → Subtitle font (asked for by two learners, 2026-12-23): the learner's own .ttf or .otf
 * file for the subtitle lines. The app copies the file, so the original can be moved or deleted. A letter the font does
 * not have comes from the phone's fonts, and a missing or broken copy falls back to the app's font.
 */
internal const val SUBTITLE_FONT_PREFERENCE = "subtitle_font"

/** Holds the copied font file; left out of cloud backups (backup_rules.xml), which have a size limit. */
internal const val SUBTITLE_FONT_DIRECTORY = "subtitle-font"

/** Big enough for a Chinese, Japanese and Korean font. */
internal const val SUBTITLE_FONT_MAX_BYTES = 40L * 1024 * 1024

/** What file pickers call a font; many know none of the names and say "any data". */
private val FONT_FILE_TYPES =
    arrayOf(
        "font/*",
        "application/x-font-ttf",
        "application/x-font-otf",
        "application/x-font-truetype",
        "application/x-font-opentype",
        "application/font-sfnt",
        "application/vnd.ms-opentype",
        "application/octet-stream",
    )

/** The picked font as stored: the copy's file name and the name the learner knows it by. */
internal data class StoredSubtitleFont(
    val id: String,
    val name: String,
) {
    fun asPreference(): String = "$id/$name"
}

/** Reads what [StoredSubtitleFont.asPreference] wrote; null for anything else, so it can never name another file. */
internal fun storedSubtitleFont(stored: String?): StoredSubtitleFont? {
    val id = stored.orEmpty().substringBefore('/', "")
    val name = stored.orEmpty().substringAfter('/', "")
    return if (id.isNotEmpty() && id.all { it in '0'..'9' } && name.isNotBlank()) StoredSubtitleFont(id, name) else null
}

/** The name shown for a font file: its file name without .ttf or .otf. */
internal fun subtitleFontName(fileName: String?): String {
    val name = fileName.orEmpty().substringAfterLast('/').trim()
    return name
        .replace(FONT_FILE_ENDING, "")
        .ifBlank { name }
        .ifBlank { "Font" }
        .take(FONT_NAME_MAX_LENGTH)
}

private val FONT_FILE_ENDING = Regex("\\.(ttf|otf|ttc|otc)$", RegexOption.IGNORE_CASE)
private const val FONT_NAME_MAX_LENGTH = 60

/** Copies at most [maxBytes] of this stream; false when there is more. */
internal fun InputStream.copyFontTo(
    file: File,
    maxBytes: Long = SUBTITLE_FONT_MAX_BYTES,
): Boolean {
    var copied = 0L
    file.outputStream().use { output ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = read(buffer)
            if (read < 0) return true
            copied += read
            if (copied > maxBytes) return false
            output.write(buffer, 0, read)
        }
    }
}

/** A loaded font: what the setting shows and what the subtitle lines are drawn with. */
internal class SubtitleFont(
    val stored: StoredSubtitleFont,
    typeface: Typeface,
) {
    val family = FontFamily(PickedFont(typeface))
}

/**
 * The already loaded typeface as a regular font, so Compose still makes the playing line bolder, and nothing is read
 * from storage (or can fail) while a line is drawn.
 */
private class PickedFont(
    val typeface: Typeface,
) : AndroidFont(FontLoadingStrategy.Blocking, PickedFontLoader, FontVariation.Settings()) {
    override val weight = FontWeight.Normal
    override val style = FontStyle.Normal
}

private object PickedFontLoader : AndroidFont.TypefaceLoader {
    override fun loadBlocking(
        context: Context,
        font: AndroidFont,
    ): Typeface? = (font as? PickedFont)?.typeface

    override suspend fun awaitLoad(
        context: Context,
        font: AndroidFont,
    ): Typeface? = loadBlocking(context, font)
}

/**
 * A fresh numeric file id in [folder], never matching an existing copy (even within the same
 * millisecond or after a clock step), so a failed pick can never overwrite or delete the active font.
 */
internal fun nextSubtitleFontId(
    folder: File,
    nowMs: Long = System.currentTimeMillis(),
): String {
    var candidate = nowMs.coerceAtLeast(1L)
    while (File(folder, candidate.toString()).exists()) candidate++
    return candidate.toString()
}

/**
 * Deletes older font copies only after [savePreference] has persisted the new choice; if saving
 * fails, removes [newCopy] and leaves the previous copy intact.
 */
internal fun commitSubtitleFontCopy(
    folder: File,
    newCopy: File,
    savePreference: () -> Boolean,
): Boolean {
    if (!savePreference()) {
        newCopy.delete()
        return false
    }
    folder.listFiles()?.forEach { if (it != newCopy) it.delete() }
    return true
}

/**
 * Deletes leftover files in [folder]: the whole folder when no font is active ([keepId] is null),
 * or every entry except [keepId] when one is active. Call only while holding the [SubtitleFonts]
 * lock so a font being copied is never removed.
 */
internal fun cleanSubtitleFontFolder(
    folder: File,
    keepId: String?,
) {
    if (!folder.exists()) return
    if (keepId == null) {
        folder.deleteRecursively()
        return
    }
    folder.listFiles()?.forEach { entry ->
        if (entry.name != keepId) entry.deleteRecursively()
    }
}

/** Copies the font stream opened by [openStream] into [copy]; false when the provider fails or the file is too large. */
internal fun copySubtitleFont(
    copy: File,
    maxBytes: Long = SUBTITLE_FONT_MAX_BYTES,
    openStream: () -> InputStream?,
): Boolean =
    try {
        openStream()?.use { it.copyFontTo(copy, maxBytes) } ?: false
    } catch (_: IOException) {
        // The file can't be read, or the phone is full.
        false
    } catch (_: SecurityException) {
        // The other app no longer shares the file.
        false
    } catch (_: IllegalArgumentException) {
        // Another app's file provider rejected the URI or query.
        false
    }

/** The learner's font file. [load] and [pick] read or write storage: call them off the main thread. */
internal object SubtitleFonts {
    @Volatile
    private var loaded: SubtitleFont? = null

    /** The font for [stored] when it is already in memory, so a screen opens with it at once. */
    fun ready(stored: String?): SubtitleFont? = loaded?.takeIf { it.stored == storedSubtitleFont(stored) }

    @Synchronized
    fun load(context: Context): SubtitleFont? {
        val stored = preferences(context).getString(SUBTITLE_FONT_PREFERENCE, null)
        val picked = storedSubtitleFont(stored)
        val dir = folder(context)
        if (picked == null) {
            // Taken off here, by "Reset all settings", or left behind if the app was killed mid-copy.
            loaded = null
            cleanSubtitleFontFolder(dir, keepId = null)
            return null
        }
        cleanSubtitleFontFolder(dir, keepId = picked.id)
        ready(stored)?.let { return it }
        loaded = typefaceOf(File(dir, picked.id))?.let { SubtitleFont(picked, it) }
        return loaded
    }

    /** Copies and checks the font at [uri], then uses it; false, with nothing changed, when it is not a usable font. */
    @Synchronized
    fun pick(
        context: Context,
        uri: Uri,
    ): Boolean = pick(context, uri, System.currentTimeMillis())

    @Synchronized
    @SuppressLint("ApplySharedPref")
    fun pick(
        context: Context,
        uri: Uri,
        nowMs: Long,
    ): Boolean {
        val folder = folder(context)
        val id = nextSubtitleFontId(folder, nowMs)
        val copy = File(folder, id)
        folder.mkdirs()
        val whole = copySubtitleFont(copy) { context.contentResolver.openInputStream(uri) }
        val name = if (whole) subtitleFontName(displayName(context, uri) ?: uri.lastPathSegment) else ""
        val font = (if (whole) typefaceOf(copy) else null)?.let { SubtitleFont(StoredSubtitleFont(id, name), it) }
        // Only one copy stays: the new font, or after a file that can't be used the one before.
        if (font == null) {
            copy.delete()
            return false
        }
        val saved =
            commitSubtitleFontCopy(folder, copy) {
                preferences(context).edit().putString(SUBTITLE_FONT_PREFERENCE, font.stored.asPreference()).commit()
            }
        if (!saved) return false
        loaded = font
        return true
    }

    private fun preferences(context: Context) = context.getSharedPreferences("dual_sub_preferences", 0)

    private fun folder(context: Context) = File(context.filesDir, SUBTITLE_FONT_DIRECTORY)

    /** Null for a file Android can't read as a font; some versions answer with an exception. */
    private fun typefaceOf(file: File): Typeface? =
        if (file.length() == 0L) null else runCatching { Typeface.Builder(file).build() }.getOrNull()
}

/** The learner's own font for the subtitle lines, or null for the app's; `DualSubTheme` provides it from the setting. */
internal val LocalSubtitleFont = compositionLocalOf<SubtitleFont?> { null }

/** This style in the learner's own subtitle font, when they picked one. */
@Composable
@ReadOnlyComposable
internal fun TextStyle.withSubtitleFont(): TextStyle = LocalSubtitleFont.current?.let { copy(fontFamily = it.family) } ?: this

/** The setting's font, following changes from the settings page and "Reset all settings". */
@Composable
internal fun rememberSubtitleFont(): SubtitleFont? {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("dual_sub_preferences", 0) }
    var stored by remember { mutableStateOf(preferences.getString(SUBTITLE_FONT_PREFERENCE, null)) }
    var font by remember { mutableStateOf(SubtitleFonts.ready(stored)) }
    DisposableEffect(preferences) {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == SUBTITLE_FONT_PREFERENCE || key == null) stored = preferences.getString(SUBTITLE_FONT_PREFERENCE, null)
            }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    LaunchedEffect(stored) {
        font = withContext(Dispatchers.IO) { SubtitleFonts.load(context) }
    }
    return font
}

/** Settings → Subtitle text → Subtitle font. TVs have no file picker, so the TV layout leaves it out. */
@Composable
internal fun SubtitleFontSetting() {
    if (LocalTvLayout.current) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val font = LocalSubtitleFont.current
    var failed by remember { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch { failed = !withContext(Dispatchers.IO) { SubtitleFonts.pick(context, uri) } }
        }
    Column(Modifier.fillMaxWidth().settingAnchor(SUBTITLE_FONT_PREFERENCE)) {
        Text(stringResource(R.string.settings_subtitle_font_title))
        Text(
            font?.stored?.name ?: stringResource(R.string.settings_subtitle_font_default),
            modifier = Modifier.testTag("subtitle_font_name"),
            style = MaterialTheme.typography.bodyMedium.withSubtitleFont(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    failed =
                        try {
                            picker.launch(FONT_FILE_TYPES)
                            false
                        } catch (_: ActivityNotFoundException) {
                            true
                        }
                },
                modifier = Modifier.testTag("subtitle_font_choose"),
            ) { Text(stringResource(R.string.settings_subtitle_font_choose)) }
            if (font != null) {
                TextButton(
                    onClick = {
                        failed = false
                        context
                            .getSharedPreferences("dual_sub_preferences", 0)
                            .edit()
                            .remove(SUBTITLE_FONT_PREFERENCE)
                            .apply()
                    },
                    modifier = Modifier.testTag("subtitle_font_reset"),
                ) { Text(stringResource(R.string.settings_subtitle_font_reset)) }
            }
        }
        if (failed) {
            Text(
                stringResource(R.string.settings_subtitle_font_failed),
                modifier = Modifier.testTag("subtitle_font_failed"),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
