package sh.taf.billi.ui.reading

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import sh.taf.billi.ai.aiIoDispatcher
import sh.taf.billi.statement.StatementSource

/**
 * A photo small enough to show on screen, with a line around what's in it.
 * [outline] is null when nothing in the photo stands out.
 */
class PhotoPreview(val image: ImageBitmap, val outline: List<OutlinePoint>?)

/** Decodes [bytes] upright, no longer than about [maxEdge] on a side. Null when it isn't a picture this device reads. */
internal expect fun decodePhoto(bytes: ByteArray, maxEdge: Int): ImageBitmap?

/** The preview for [source], or null when it can't be read. Only for show, so it never throws. */
internal suspend fun loadPhotoPreview(source: StatementSource): PhotoPreview? = withContext(aiIoDispatcher) {
    try {
        source.readBytes(MAX_FILE)?.let { decodePhoto(it, PREVIEW_EDGE) }?.let(::previewOf)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

internal fun previewOf(image: ImageBitmap): PhotoPreview {
    val pixels = image.toPixelMap()
    val scale = (GRID_EDGE.toFloat() / maxOf(image.width, image.height)).coerceAtMost(1f)
    val w = (image.width * scale).toInt().coerceAtLeast(1)
    val h = (image.height * scale).toInt().coerceAtLeast(1)
    val grid = IntArray(w * h) { i ->
        // The mean of a few pixels per cell, so noise and print don't decide a cell.
        var r = 0f
        var g = 0f
        var b = 0f
        for (sy in 0..2) for (sx in 0..2) {
            val x = ((i % w + (sx + 0.5f) / 3f) / w * image.width).toInt().coerceIn(0, image.width - 1)
            val y = ((i / w + (sy + 0.5f) / 3f) / h * image.height).toInt().coerceIn(0, image.height - 1)
            val c = pixels[x, y]
            r += c.red
            g += c.green
            b += c.blue
        }
        androidx.compose.ui.graphics.Color(r / 9f, g / 9f, b / 9f).toArgb()
    }
    return PhotoPreview(image, findSubjectOutline(grid, w, h))
}

private const val MAX_FILE = 30 * 1024 * 1024
private const val PREVIEW_EDGE = 800
private const val GRID_EDGE = 96
