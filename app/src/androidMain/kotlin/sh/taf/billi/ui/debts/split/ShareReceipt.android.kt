package sh.taf.billi.ui.debts.split

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import sh.taf.billi.export.AndroidReceiptRenderer
import sh.taf.billi.export.SplitReceipt
import sh.taf.billi.share.sharePdf
import sh.taf.billi.ui.theme.LocalBadgeShapeStyle

@Composable
internal actual fun rememberReceiptSharer(): (SplitReceipt) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val badge = LocalBadgeShapeStyle.current
    return remember(context, scope, badge) {
        { receipt ->
            scope.launch {
                sharePdf(context, "Share receipt", "Billi receipt, ${receipt.title}", receipt.toText()) {
                    AndroidReceiptRenderer.render(context, receipt, badge)
                }
            }
        }
    }
}
