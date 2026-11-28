package sh.taf.billi.ui.debts

import androidx.compose.runtime.Composable
import sh.taf.billi.export.DebtStatement
import sh.taf.billi.ui.debts.split.shareTextOnWeb

/** The web has no PDF renderer, so the statement goes out as text. */
@Composable
internal actual fun rememberStatementSharer(): (DebtStatement) -> Unit = { statement ->
    shareTextOnWeb("${statement.name} and me", statement.toText())
}
