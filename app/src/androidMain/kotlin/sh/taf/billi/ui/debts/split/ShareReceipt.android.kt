package sh.taf.billi.ui.debts.split

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.taf.billi.export.AndroidReceiptRenderer
import sh.taf.billi.export.SplitReceipt
import sh.taf.billi.share.ShareActivity
import sh.taf.billi.ui.theme.BadgeShape
import sh.taf.billi.ui.theme.LocalBadgeShapeStyle
import java.io.File

@Composable
internal actual fun rememberReceiptSharer(): (SplitReceipt) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val badge = LocalBadgeShapeStyle.current
    return remember(context, scope, badge) {
        { receipt -> scope.launch { shareReceipt(context, receipt, badge) } }
    }
}

/** Old receipts are only kept long enough for the app they went to to read them. */
private const val KEEP_MILLIS = 24L * 60 * 60 * 1000

private suspend fun shareReceipt(context: Context, receipt: SplitReceipt, badge: BadgeShape) {
    val file = try {
        val bytes = AndroidReceiptRenderer.render(context, receipt, badge)
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - KEEP_MILLIS
            dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
            File(dir, fileName(receipt)).apply { writeBytes(bytes) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.printStackTrace()
        Toast.makeText(context, "Couldn't make the receipt", Toast.LENGTH_SHORT).show()
        return
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, receipt.toText())
        putExtra(Intent.EXTRA_SUBJECT, receipt.title)
        putExtra(Intent.EXTRA_TITLE, receipt.title)
        // ClipData lets the share sheet show the PDF and grants the read to the chosen app.
        clipData = ClipData.newRawUri(receipt.title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, "Share receipt").apply {
        // The receipt is for a friend, so Billi's own "Add with AI" target is left out.
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, ShareActivity::class.java)))
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}

/** "Billi receipt, Dinner at Toit.pdf", without characters chat apps choke on. */
private fun fileName(receipt: SplitReceipt): String {
    val safe = receipt.title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().take(60).ifEmpty { "Split bill" }
    return "Billi receipt, $safe.pdf"
}
