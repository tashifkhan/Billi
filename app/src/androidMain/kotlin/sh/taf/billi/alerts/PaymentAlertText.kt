package sh.taf.billi.alerts

import sh.taf.billi.data.Account
import sh.taf.billi.data.Budget
import sh.taf.billi.data.Category
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.TransactionWithDetails
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoneyAmount

/** The words on a payment alert. Pure, so every line is tested without a phone. */
internal object PaymentAlertText {
    private const val UNKNOWN = "Unknown Merchant"
    private const val CHIPS = 3

    /** "₹240", or "₹240.50" when there are paise. A foreign charge shows its own currency code. */
    fun money(amount: Double, currencyCode: String, symbol: String): String {
        val unit = if (currencyCode.isBlank() || currencyCode == "INR" || currencyCode == symbol) symbol else "$currencyCode "
        return formatMoneyAmount(unit, amount).replace(Regex("""[.,٫]00$"""), "")
    }

    /** "₹240 at Chaayos", "₹5,000 from Acme payroll", or "₹240 spent" when nobody is named. */
    fun title(tx: TransactionWithDetails, symbol: String): String {
        val money = money(tx.amount, tx.currency, symbol)
        val who = tx.merchantName?.trim()?.takeIf { it.isNotEmpty() && it != UNKNOWN }
        return when {
            tx.type == "income" -> if (who != null) "$money from $who" else "$money received"
            who != null -> "$money at $who"
            else -> "$money spent"
        }
    }

    fun place(tx: TransactionWithDetails): String = "${tx.categoryName} · ${tx.accountName}"

    fun accountQuestion(tx: TransactionWithDetails): String =
        if (tx.type == "income") "Which account got this?" else "Which account paid?"

    /**
     * What this payment does to the month: its budget when there is one, else
     * the category's total. Null for income, and for a payment from another month.
     */
    fun month(tx: TransactionWithDetails, all: List<TransactionWithDetails>, budgets: List<Budget>, symbol: String, today: String): String? {
        val month = today.take(7)
        if (tx.type != "expense" || tx.transactionDate.take(7) != month) return null
        val spent = all.filter { !it.isDeleted && it.type == "expense" && it.transactionDate.take(7) == month && it.categoryId == tx.categoryId }
            .sumOf { it.amount }
        fun m(value: Double) = money(value, "", symbol)
        val limit = budgets.firstOrNull { it.categoryId == tx.categoryId }?.budgetAmount
        return when {
            limit == null -> "${m(spent)} on ${tx.categoryName} this month"
            spent > limit -> "${m(spent - limit)} over your ${tx.categoryName} budget"
            else -> "${m(limit - spent)} left of your ${m(limit)} ${tx.categoryName} budget"
        }
    }

    /** One-tap replies: where this merchant's payments went before, then the categories used most. */
    fun categoryChips(tx: TransactionWithDetails, all: List<TransactionWithDetails>, categories: List<Category>): List<String> {
        val others = all.filter { !it.isDeleted && it.id != tx.id && it.type == tx.type }
        val sameShop = others.filter { it.merchantName != null && it.merchantName.equals(tx.merchantName, ignoreCase = true) }
        fun ranked(rows: List<TransactionWithDetails>) =
            rows.groupingBy { it.categoryName }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        val rest = categories.filter { it.type == tx.type }.sortedBy { it.orderIndex }.map { it.name }
        return (ranked(sameShop) + ranked(others) + rest).distinct()
            .filter { it != tx.categoryName && it != "Other" }
            .take(CHIPS)
    }

    /** Names the parser reads back to exactly one account. */
    fun accountChips(accounts: List<Account>): List<String> =
        accounts.groupBy { it.name.lowercase() }.values.mapNotNull { it.singleOrNull() }.map { it.name }.take(CHIPS)

    /** "Changed to Groceries, ₹450": the new value of every field that moved. */
    fun changed(before: Transaction, after: TransactionWithDetails, symbol: String): String {
        val parts = listOfNotNull(
            after.merchantName?.takeIf { it != before.merchantName },
            after.categoryName.takeIf { after.categoryId != before.categoryId },
            money(after.amount, after.currency, symbol).takeIf { after.amount != before.amount },
            after.accountName.takeIf { after.accountId != before.accountId },
            dayLabel(after.transactionDate.take(10)).takeIf { after.transactionDate != before.transactionDate },
        )
        val note = after.note != before.note
        return when {
            parts.isEmpty() -> if (note) "Note saved" else "Saved"
            note -> "Changed to ${parts.joinToString(", ")}. Note saved"
            else -> "Changed to ${parts.joinToString(", ")}"
        }
    }
}
