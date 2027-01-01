package com.kienhoang.dualsubreplay.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.webkit.WebView
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class NovelKind { PAGE, SCREEN, FILE }

internal data class NovelSource(
    val kind: NovelKind,
    val uri: Uri? = null,
    val page: Int = 0,
)

internal data class NovelPage(
    val book: NovelBook,
    val bitmap: Bitmap? = null,
    val regions: List<Rect> = emptyList(),
    val pages: Int = 1,
)

private const val MAX_EDGE = 2048

private fun still(
    width: Int,
    height: Int,
): Bitmap {
    require(width > 0 && height > 0)
    val scale = MAX_EDGE.toDouble() / max(width, height)
    return Bitmap.createBitmap(max(1, (width * scale).toInt()), max(1, (height * scale).toInt()), Bitmap.Config.ARGB_8888)
}

private fun WebView.visiblePage(): Bitmap {
    val bitmap = still(width, height)
    val canvas = Canvas(bitmap)
    canvas.scale(bitmap.width.toFloat() / width, bitmap.height.toFloat() / height)
    canvas.translate(-scrollX.toFloat(), -scrollY.toFloat())
    draw(canvas)
    return bitmap
}

private fun Context.image(uri: Uri): Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) uprightImage(uri) else sampledImage(uri)

/** Turns a photo the way the camera held it, so its text can be read. */
@RequiresApi(Build.VERSION_CODES.P)
internal fun Context.uprightImage(uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
        val scale = (MAX_EDGE.toFloat() / max(info.size.width, info.size.height)).coerceAtMost(1f)
        decoder.setTargetSize(
            (info.size.width * scale).roundToInt().coerceAtLeast(1),
            (info.size.height * scale).roundToInt().coerceAtLeast(1),
        )
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }

private fun Context.sampledImage(uri: Uri): Bitmap {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }
    require(options.outWidth in 1..65536 && options.outHeight in 1..65536)
    options.inJustDecodeBounds = false
    while (max(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > MAX_EDGE) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    return contentResolver.openInputStream(uri)!!.use { requireNotNull(BitmapFactory.decodeStream(it, null, options)) }
}

private fun Context.pdf(
    uri: Uri,
    index: Int,
): Pair<Bitmap, Int> =
    contentResolver.openFileDescriptor(uri, "r")!!.use { descriptor ->
        PdfRenderer(descriptor).use { pdf ->
            pdf.openPage(index).use { page ->
                val bitmap = still(page.width, page.height)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap to pdf.pageCount
            }
        }
    }

internal suspend fun loadNovel(
    view: WebView,
    url: String,
    source: NovelSource,
    language: String,
): NovelPage {
    val context = view.context
    if (source.kind == NovelKind.PAGE) return NovelPage(view.chapter(url))
    val uri = source.uri
    val (bitmap, count) =
        if (uri == null) {
            view.visiblePage() to 1
        } else {
            require(uri.scheme == "content")
            val type =
                withContext(Dispatchers.IO) {
                    val extension = displayName(context, uri)?.substringAfterLast('.')?.lowercase()
                    val mime = context.contentResolver.getType(uri)
                    when {
                        mime == "application/pdf" || extension == "pdf" -> "pdf"
                        mime?.startsWith("image/") == true -> "image"
                        mime == "application/epub+zip" || extension == "epub" -> "epub"
                        else -> "txt"
                    }
                }
            if (type == "txt" || type == "epub") {
                return withContext(Dispatchers.IO) {
                    NovelPage(context.contentResolver.openInputStream(uri)!!.use { readNovel(it, type == "epub") })
                }
            }
            withContext(Dispatchers.IO) {
                if (type == "pdf") context.pdf(uri, source.page) else context.image(uri) to 1
            }
        }
    val blocks = recognizeStill(context, bitmap, language).textBlocks.filter { it.boundingBox != null && it.text.isNotBlank() }.take(120)
    return NovelPage(NovelBook(blocks.map { it.text.take(1000) }), bitmap, blocks.map { it.boundingBox!! }, count)
}
