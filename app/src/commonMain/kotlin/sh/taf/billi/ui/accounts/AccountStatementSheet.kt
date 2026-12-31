package sh.taf.billi.ui.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import sh.taf.billi.data.Account
import sh.taf.billi.data.TransactionWithDetails
import sh.taf.billi.export.AccountStatement
import sh.taf.billi.ui.components.AdaptiveSheet
import sh.taf.billi.ui.export.ExportFormatRow
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.home.DateRangeDialog
import sh.taf.billi.ui.theme.spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountStatementSheet(
    account: Account,
    transactions: List<TransactionWithDetails>,
    currency: String,
    hidden: Boolean,
    supportsPdf: Boolean,
    onDismiss: () -> Unit,
    onExport: (AccountStatement, Boolean) -> Unit
) {
    var from by remember { mutableStateOf<String?>(null) }
    var to by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val statement = remember(account, transactions, currency, from, to) {
        AccountStatement(account, transactions, currency, from, to)
    }
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    AdaptiveSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.medium).padding(bottom = spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            Text("Account statement", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(account.name, style = MaterialTheme.typography.titleMedium, color = colors.primary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { picking = true }) {
                    Icon(Icons.Rounded.DateRange, null)
                    Text(statement.period, Modifier.padding(start = spacing.small))
                }
                if (from != null) TextButton(onClick = { from = null; to = null }) { Text("Reset") }
            }
            val count = statement.rows.size
            if (count == 0) {
                Text(if (transactions.isEmpty()) "No transactions in this account yet." else "No transactions in this period.")
            } else {
                Text(if (count == 1) "1 transaction" else "$count transactions", color = colors.onSurfaceVariant)
                listOf(
                    "Income" to statement.income,
                    "Expenses" to statement.expenses,
                    "Current balance" to account.currentBalance
                ).forEach { (label, amount) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label)
                        Text(formatMoney(currency, amount, hidden), fontWeight = FontWeight.SemiBold)
                    }
                }
                HorizontalDivider()
                if (hidden) Text("The saved file will show amounts.")
                if (supportsPdf) {
                    ExportFormatRow(
                        "PDF statement", "Summary and transaction history", Icons.Rounded.PictureAsPdf,
                        colors.secondaryContainer, colors.onSecondaryContainer
                    ) { onExport(statement, true) }
                }
                ExportFormatRow(
                    "CSV spreadsheet", "Transaction details for Excel or Sheets", Icons.Rounded.TableChart,
                    colors.tertiaryContainer, colors.onTertiaryContainer
                ) { onExport(statement, false) }
            }
        }
    }
    if (picking) {
        DateRangeDialog(from, to, onDismiss = { picking = false }) { start, end ->
            from = start
            to = end ?: start
            picking = false
        }
    }
}
