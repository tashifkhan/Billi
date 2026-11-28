package sh.taf.billi.ui.debts.split

import androidx.compose.runtime.Composable
import sh.taf.billi.export.SplitReceipt

/** The web has no PDF renderer, so the receipt goes out as text. */
@Composable
internal actual fun rememberReceiptSharer(): (SplitReceipt) -> Unit = { receipt ->
    shareTextOnWeb(receipt.title, receipt.toText())
}

/** The share sheet where the browser has one, else the clipboard. */
internal fun shareTextOnWeb(title: String, text: String) = jsShareText(title, text)

private fun jsShareText(title: String, text: String): Unit = js(
    """{
    if (navigator.share) {
        navigator.share({ title: title, text: text }).catch(function () {});
    } else if (navigator.clipboard) {
        navigator.clipboard.writeText(text).then(function () {
            window.alert('Copied. Paste it in a chat to send it.');
        }, function () {});
    }
}"""
)
