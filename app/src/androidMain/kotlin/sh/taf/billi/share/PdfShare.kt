package sh.taf.billi.share

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Shareable PDFs are only kept long enough for the app they went to to read them. */
private const val KEEP_MILLIS = 24L * 60 * 60 * 1000

/**
 * Writes the PDF [render] makes to cache/receipts (served by the FileProvider)
 * and opens the system share sheet with it, [text] alongside for chat apps
 * that show text first. Billi's own "Add with AI" target is left out, since
 * these go to other people.
 */
internal suspend fun sharePdf(
    context: Context,
    title: String,
    fileName: String,
    text: String,
    render: suspend () -> ByteArray
) {
    val file = try {
        val bytes = render()
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - KEEP_MILLIS
            dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
            File(dir, safeFileName(fileName)).apply { writeBytes(bytes) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        Toast.makeText(context, "Couldn't make the PDF", Toast.LENGTH_SHORT).show()
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TITLE, title)
        // ClipData lets the share sheet show the PDF and grants the read to the chosen app.
        clipData = ClipData.newRawUri(title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, title).apply {
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, ShareActivity::class.java)))
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}

/** "Billi receipt, Dinner at Toit.pdf", without characters chat apps choke on. */
private fun safeFileName(name: String): String {
    val base = name.removeSuffix(".pdf").replace(Regex("[^\\p{L}\\p{N} ,._-]"), "").trim().take(80).ifEmpty { "Billi" }
    return "$base.pdf"
}
