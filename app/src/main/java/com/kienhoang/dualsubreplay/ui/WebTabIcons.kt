package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kienhoang.dualsubreplay.data.BackgroundMemory
import com.kienhoang.dualsubreplay.data.Releasable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

private const val WEB_TAB_ICON_CACHE_SIZE = 32
private const val WEB_TAB_ICON_MAX_PX = 96
private const val WEB_TAB_ICON_MAX_BYTES = 128 * 1024L
private const val WEB_TAB_ICON_DIR_NAME = "web-tab-icons"
private const val OPAQUE_ALPHA_THRESHOLD = 250
private const val VISIBLE_ALPHA_THRESHOLD = 32
private const val TRANSPARENT_FRACTION_MIN = 0.05f
private const val DARK_LUMA_MAX = 0.22f
private const val DARK_VALUE_MAX = 0.35f
private const val LIGHT_LUMA_MIN = 0.85f
private const val LIGHT_CHANNEL_MIN = 0.78f
private const val LUMA_RED_WEIGHT = 0.2126f
private const val LUMA_GREEN_WEIGHT = 0.7152f
private const val LUMA_BLUE_WEIGHT = 0.0722f
private const val CHANNEL_MAX = 255f
private const val ICON_HASH_BYTES = 16
private const val BACKING_LIGHT_ALPHA = 0.92f
private const val BACKING_DARK_ALPHA = 0.85f

internal enum class WebIconContrast {
    OPAQUE,
    NEUTRAL,
    DARK_ON_TRANSPARENT,
    LIGHT_ON_TRANSPARENT,
}

internal data class WebTabIcon(
    val image: ImageBitmap,
    val contrast: WebIconContrast = WebIconContrast.NEUTRAL,
)

/**
 * Normalizes a web browser URL to the site host key used to cache its favicon.
 * Strips a leading `www.` when at least two domain labels remain (so `google.com` and
 * `www.google.com` share one logo while subdomains like `docs.google.com` keep their own).
 */
internal fun webTabIconKey(url: String?): String? {
    if (!isWebBrowserUrl(url)) return null
    val rawHost =
        runCatching { URI(url!!.trim()).host }
            .getOrNull()
            ?.lowercase(Locale.US)
            ?.removeSuffix(".")
            .orEmpty()
    if (rawHost.isBlank()) return null
    val stripped = rawHost.removePrefix("www.")
    return if (stripped != rawHost && '.' in stripped) stripped else rawHost
}

/** Host keys currently open in Explore web tabs, used to prune closed-tab icons from disk. */
internal fun activeWebTabIconKeys(tabs: BrowserTabs): Set<String> =
    tabs.tabs
        .asSequence()
        .filter { it.webBrowser }
        .mapNotNull { webTabIconKey(it.url) }
        .toSet()

/** Hashed filename under `noBackupFilesDir/web-tab-icons` so hostnames are not stored in paths. */
internal fun webTabIconFileName(key: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
    return digest.take(ICON_HASH_BYTES).joinToString("") { "%02x".format(Locale.US, it) } + ".png"
}

/**
 * Classifies a favicon's contrast against dark and light themes from ARGB pixels so dark
 * transparent logos stay legible on dark themes and white transparent logos stay legible on
 * light themes, without adding an unnecessary box around colorful or opaque icons.
 */
internal fun classifyWebIconContrast(pixels: IntArray): WebIconContrast {
    if (pixels.isEmpty()) return WebIconContrast.NEUTRAL
    var transparentCount = 0
    var totalWeight = 0f
    var weightedLuma = 0f
    var weightedValue = 0f
    var weightedMinChannel = 0f
    for (argb in pixels) {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < OPAQUE_ALPHA_THRESHOLD) transparentCount++
        if (alpha < VISIBLE_ALPHA_THRESHOLD) continue
        val r = ((argb ushr 16) and 0xFF) / CHANNEL_MAX
        val g = ((argb ushr 8) and 0xFF) / CHANNEL_MAX
        val b = (argb and 0xFF) / CHANNEL_MAX
        val weight = alpha / CHANNEL_MAX
        weightedLuma += (LUMA_RED_WEIGHT * r + LUMA_GREEN_WEIGHT * g + LUMA_BLUE_WEIGHT * b) * weight
        weightedValue += maxOf(r, g, b) * weight
        weightedMinChannel += minOf(r, g, b) * weight
        totalWeight += weight
    }
    if (totalWeight <= 0f) return WebIconContrast.NEUTRAL
    val transparentFraction = transparentCount.toFloat() / pixels.size
    if (transparentFraction < TRANSPARENT_FRACTION_MIN) return WebIconContrast.OPAQUE
    val avgLuma = weightedLuma / totalWeight
    val avgValue = weightedValue / totalWeight
    val avgMinChannel = weightedMinChannel / totalWeight
    return when {
        avgLuma < DARK_LUMA_MAX && avgValue < DARK_VALUE_MAX -> WebIconContrast.DARK_ON_TRANSPARENT
        avgLuma > LIGHT_LUMA_MIN && avgMinChannel > LIGHT_CHANNEL_MIN -> WebIconContrast.LIGHT_ON_TRANSPARENT
        else -> WebIconContrast.NEUTRAL
    }
}

/** True when [contrast] needs a contrasting backing tile on a theme with [lightTheme]. */
internal fun webIconNeedsBacking(
    contrast: WebIconContrast,
    lightTheme: Boolean,
): Boolean =
    when (contrast) {
        WebIconContrast.DARK_ON_TRANSPARENT -> !lightTheme
        WebIconContrast.LIGHT_ON_TRANSPARENT -> lightTheme
        WebIconContrast.OPAQUE, WebIconContrast.NEUTRAL -> false
    }

/** Scaled dimensions capped at [maxSide] while preserving aspect ratio. */
internal fun scaledWebIconSize(
    width: Int,
    height: Int,
    maxSide: Int = WEB_TAB_ICON_MAX_PX,
): Pair<Int, Int> {
    val longest = maxOf(width, height)
    if (longest <= maxSide || longest <= 0) return width to height
    val scale = maxSide.toFloat() / longest
    return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
}

/**
 * In-memory and `noBackupFilesDir` cache for Explore web tab favicons captured directly from
 * `WebView`. Registers with [BackgroundMemory] so RAM bitmaps are released in the background
 * and reloaded from local disk when needed again; closed hosts are pruned from disk.
 */
internal object WebTabIcons : Releasable {
    private val cache = LruCache<String, WebTabIcon>(WEB_TAB_ICON_CACHE_SIZE)
    private val diskIo = Dispatchers.IO.limitedParallelism(1)
    private val diskScope = CoroutineScope(SupervisorJob() + diskIo)
    private val mutableRevision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = mutableRevision.asStateFlow()

    init {
        BackgroundMemory.register(this)
    }

    override fun releaseMemory() {
        cache.evictAll()
    }

    fun cached(key: String?): WebTabIcon? = key?.let { cache.get(it) }

    fun iconDir(context: Context): File = File(context.noBackupFilesDir, WEB_TAB_ICON_DIR_NAME)

    /** Records a favicon delivered by WebView for [url] without making extra network requests. */
    fun remember(
        context: Context,
        url: String?,
        bitmap: Bitmap?,
    ) {
        val key = webTabIconKey(url) ?: return
        val source = bitmap ?: return
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return
        val snapshot = copySoftwareBitmap(source) ?: return
        val appContext = context.applicationContext
        diskScope.launch {
            storeBitmap(appContext, key, snapshot)
        }
    }

    /** Loads a previously saved icon from local `noBackupFilesDir` after a restart or memory trim. */
    suspend fun loadFromDisk(
        context: Context,
        key: String,
    ): WebTabIcon? =
        withContext(diskIo) {
            cache.get(key)?.let { return@withContext it }
            val file = File(iconDir(context), webTabIconFileName(key))
            if (!file.isFile || file.length() !in 1..WEB_TAB_ICON_MAX_BYTES) return@withContext null
            val decoded = runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() ?: return@withContext null
            val software = ensureSoftwareArgb(decoded) ?: return@withContext null
            val icon = toWebTabIcon(software)
            cache.put(key, icon)
            icon
        }

    /** Deletes disk-cached icons for hosts no longer open in any Explore web tab. */
    fun prune(
        context: Context,
        activeKeys: Set<String>,
    ) {
        val appContext = context.applicationContext
        diskScope.launch {
            pruneSync(appContext, activeKeys)
        }
    }

    internal fun pruneSync(
        context: Context,
        activeKeys: Set<String>,
    ) {
        val dir = iconDir(context)
        val keep = activeKeys.mapTo(HashSet(activeKeys.size), ::webTabIconFileName)
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name !in keep) file.delete()
        }
    }

    @VisibleForTesting
    fun put(
        url: String,
        icon: WebTabIcon,
    ) {
        val key = webTabIconKey(url) ?: return
        cache.put(key, icon)
        mutableRevision.update { it + 1L }
    }

    @VisibleForTesting
    fun clear(context: Context? = null) {
        cache.evictAll()
        context?.let { iconDir(it).listFiles()?.forEach(File::delete) }
        mutableRevision.update { it + 1L }
    }

    private fun storeBitmap(
        context: Context,
        key: String,
        snapshot: Bitmap,
    ) {
        val existing = cache.get(key)
        if (existing != null && snapshot.width < existing.image.width && snapshot.height < existing.image.height) {
            return
        }
        val icon = toWebTabIcon(snapshot)
        cache.put(key, icon)
        writePngAtomically(iconDir(context), webTabIconFileName(key), snapshot)
        mutableRevision.update { it + 1L }
    }

    private fun copySoftwareBitmap(source: Bitmap): Bitmap? =
        runCatching {
            val software = source.copy(Bitmap.Config.ARGB_8888, false) ?: return@runCatching null
            val (targetW, targetH) = scaledWebIconSize(software.width, software.height)
            if (software.width == targetW && software.height == targetH) {
                software
            } else {
                Bitmap.createScaledBitmap(software, targetW, targetH, true).also { scaled ->
                    if (scaled !== software) software.recycle()
                }
            }
        }.getOrNull()

    private fun ensureSoftwareArgb(source: Bitmap): Bitmap? =
        if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
        }

    private fun toWebTabIcon(bitmap: Bitmap): WebTabIcon {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return WebTabIcon(bitmap.asImageBitmap(), classifyWebIconContrast(pixels))
    }

    private fun writePngAtomically(
        dir: File,
        fileName: String,
        bitmap: Bitmap,
    ) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, fileName)
            val temp = File(dir, "$fileName.tmp")
            FileOutputStream(temp).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    temp.delete()
                    return
                }
            }
            if (temp.length() > WEB_TAB_ICON_MAX_BYTES) {
                temp.delete()
                return
            }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }
}

/** Observes the cached favicon for [url], reloading from local disk if RAM was trimmed. */
@Composable
internal fun rememberWebTabIcon(url: String): WebTabIcon? {
    val key = webTabIconKey(url)
    val context = LocalContext.current
    val revision by WebTabIcons.revision.collectAsState()
    val icon by produceState(WebTabIcons.cached(key), key, revision) {
        val inMemory = WebTabIcons.cached(key)
        value = inMemory
        if (inMemory == null && key != null) value = WebTabIcons.loadFromDisk(context, key)
    }
    return icon
}

/** Renders a website's logo square and uncropped, with subtle theme contrast backing only when needed. */
@Composable
internal fun WebTabLogo(
    icon: WebTabIcon,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val lightTheme = appThemeIsLight()
    val needsBacking = webIconNeedsBacking(icon.contrast, lightTheme)
    if (needsBacking) {
        val backingAlpha = if (lightTheme) BACKING_DARK_ALPHA else BACKING_LIGHT_ALPHA
        Box(
            modifier =
                modifier
                    .size(size)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = backingAlpha))
                    .padding(2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = icon.image,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(4.dp)),
            )
        }
    } else {
        Image(
            bitmap = icon.image,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier.size(size).clip(RoundedCornerShape(5.dp)),
        )
    }
}
