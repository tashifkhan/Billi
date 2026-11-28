package sh.taf.billi.ui.debts.split

import androidx.compose.runtime.Composable
import sh.taf.billi.export.SplitReceipt

/** The web has no PDF renderer, so the receipt goes out as text: the share sheet where there is one, else the clipboard. */
@Composable
internal actual fun rememberReceiptSharer(): (SplitReceipt) -> Unit = { receipt ->
    jsShareText(receipt.title, receipt.toText())
}

private fun jsShareText(title: String, text: String): Unit = js(
    """{
    if (navigator.share) {
        navigator.share({ title: title, text: text }).catch(function () {});
    } else if (navigator.clipboard) {
        navigator.clipboard.writeText(text).then(function () {
            window.alert('Receipt copied. Paste it in a chat to send it.');
        }, function () {});
    }
}"""
)
