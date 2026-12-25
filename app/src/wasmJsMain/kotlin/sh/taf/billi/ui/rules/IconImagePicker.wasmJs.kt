package sh.taf.billi.ui.rules

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import sh.taf.billi.ui.statement.rememberPhotoPicker

@Composable
internal actual fun rememberIconImagePicker(onPicked: (ByteArray?) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    return rememberPhotoPicker { files ->
        scope.launch { picked(runCatching { files.first().readBytes(MAX_FILE)?.let(::squareIcon) }.getOrNull()) }
    }
}

private const val MAX_FILE = 30 * 1024 * 1024

/** The middle square of [bytes] at [ICON_IMAGE_SIZE], as PNG. */
private fun squareIcon(bytes: ByteArray): ByteArray? {
    val source = Image.makeFromEncoded(bytes)
    val side = minOf(source.width, source.height).toFloat()
    val surface = Surface.makeRasterN32Premul(ICON_IMAGE_SIZE, ICON_IMAGE_SIZE)
    surface.canvas.drawImageRect(
        source,
        Rect.makeXYWH((source.width - side) / 2, (source.height - side) / 2, side, side),
        Rect.makeWH(ICON_IMAGE_SIZE.toFloat(), ICON_IMAGE_SIZE.toFloat()),
        SamplingMode.LINEAR,
        null,
        true
    )
    return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)?.bytes
}
