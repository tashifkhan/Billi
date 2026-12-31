package sh.taf.billi.export

import sh.taf.billi.data.Account
import sh.taf.billi.data.TransactionWithDetails

/** A snapshot shared by the preview and the file, even if the account changes in the picker. */
class AccountStatement(
    val account: Account,
    transactions: List<TransactionWithDetails>,
    val currency: String,
    val from: String? = null,
    val to: String? = null
) {
    val rows = transactions.asSequence()
        .filter { it.accountId == account.id && !it.isDeleted }
        .filter {
            val day = it.transactionDate.take(10)
            (from == null || day >= from) && (to == null || day <= to)
        }
        .sortedWith(compareBy({ it.transactionDate }, { it.id }))
        .toList()
    val income = rows.sumOf { if (it.type == "income") it.amount else 0.0 }
    val expenses = rows.sumOf { if (it.type == "expense") it.amount else 0.0 }
    val period = when {
        from == null -> "All dates"
        to == null || to == from -> from
        else -> "$from to $to"
    }
    val fileName = "Statement_" + account.name.replace(Regex("[^A-Za-z0-9_-]+"), "_").take(48) +
        "_${account.id}_" + period.replace(' ', '_')
}
