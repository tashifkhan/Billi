package sh.taf.billi.ui.debts

import androidx.compose.runtime.Composable
import sh.taf.billi.export.DebtStatement

/**
 * Opens the system share sheet with one person's [DebtStatement]: a PDF and
 * the same thing as text on Android, the text alone on the web.
 */
@Composable
internal expect fun rememberStatementSharer(): (DebtStatement) -> Unit
