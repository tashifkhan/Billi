package sh.taf.billi.ui.debts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import sh.taf.billi.export.AndroidDebtStatementRenderer
import sh.taf.billi.export.DebtStatement
import sh.taf.billi.share.sharePdf
import sh.taf.billi.ui.theme.LocalBadgeShapeStyle

@Composable
internal actual fun rememberStatementSharer(): (DebtStatement) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val badge = LocalBadgeShapeStyle.current
    return remember(context, scope, badge) {
        { statement ->
            scope.launch {
                sharePdf(context, "Share statement", "Billi statement, ${statement.name}", statement.toText()) {
                    AndroidDebtStatementRenderer.render(context, statement, badge)
                }
            }
        }
    }
}
