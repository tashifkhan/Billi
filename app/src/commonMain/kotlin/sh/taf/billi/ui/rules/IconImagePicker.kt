package sh.taf.billi.ui.rules

import androidx.compose.runtime.Composable

/** Side of an imported icon, in pixels. Sharp at the largest size Billi draws one, and small enough to sync. */
internal const val ICON_IMAGE_SIZE = 192

/**
 * Picks one picture and hands it over cropped to a [ICON_IMAGE_SIZE] square,
 * encoded, or null when the file isn't a picture. Nothing is called when the
 * user picks nothing. Android uses the system photo picker, the web a file input.
 */
@Composable
internal expect fun rememberIconImagePicker(onPicked: (ByteArray?) -> Unit): () -> Unit
