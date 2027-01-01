package sh.taf.billi.ui.reading

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

internal actual fun decodePhoto(bytes: ByteArray, maxEdge: Int): ImageBitmap? {
    val source = Image.makeFromEncoded(bytes)
    val scale = maxEdge.toFloat() / maxOf(source.width, source.height)
    if (scale >= 1f) return source.toComposeImageBitmap()
    val w = (source.width * scale).toInt().coerceAtLeast(1)
    val h = (source.height * scale).toInt().coerceAtLeast(1)
    val surface = Surface.makeRasterN32Premul(w, h)
    surface.canvas.drawImageRect(
        source,
        Rect.makeWH(source.width.toFloat(), source.height.toFloat()),
        Rect.makeWH(w.toFloat(), h.toFloat()),
        SamplingMode.LINEAR,
        null,
        true
    )
    return surface.makeImageSnapshot().toComposeImageBitmap()
}
