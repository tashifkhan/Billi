package sh.taf.billi.widget

import android.content.Context
import kotlinx.coroutines.flow.first
import org.koin.mp.KoinPlatform
import sh.taf.billi.data.TransactionWithDetails
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.BudgetRepository
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.DebtRepository
import sh.taf.billi.data.repository.SettingsRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.ui.components.markdown.Markdown
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.theme.BadgeShape
import sh.taf.billi.ui.theme.BilliPalette
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Everything the widgets show, read once per `provideGlance` pass. Widgets are
 * redrawn by an explicit `updateAll` (see [BilliWidgets]), not by observing flows.
 */
internal data class WidgetSnapshot(
    val currency: String,
    val palette: BilliPalette,
    val badgeShape: BadgeShape,
    val hideBalancesByDefault: Boolean,
    val aiEnabled: Boolean,
    /** "November". */
    val monthName: String,
    val totalBalance: Double,
    val monthIncome: Double,
    val monthExpense: Double,
    /** Last month's spending up to the same day of the month. */
    val lastMonthToDate: Double,
    /** Running total of this month's spending, one value per day so far. */
    val spendByDay: List<Double>,
    /** Running total of last month's spending over the whole month, for a ghost line. */
    val lastMonthByDay: List<Double>,
    val accounts: List<WidgetAccount>,
    val cards: List<WidgetCard>,
    val budgets: List<WidgetBudget>,
    /** This month's spending by category, largest first. */
    val categories: List<WidgetCategory>,
    val owedToMe: Double,
    val iOwe: Double,
    /** People with an open balance, largest first. > 0: they owe me. */
    val people: List<WidgetPerson>,
    val recent: List<WidgetTransaction>
) {
    val cardsOwed: Double get() = cards.sumOf { it.owed }
    val cardsLimit: Double get() = cards.sumOf { it.limit ?: 0.0 }
}

internal data class WidgetAccount(val name: String, val balance: Double, val colorHex: String)
internal data class WidgetCard(val name: String, val owed: Double, val limit: Double?)
internal data class WidgetBudget(val name: String, val spent: Double, val limit: Double, val colorHex: String?) {
    val fraction: Float get() = if (limit <= 0.0) 0f else (spent / limit).toFloat()
    val left: Double get() = limit - spent
}
internal data class WidgetCategory(val name: String, val amount: Double, val colorHex: String)
internal data class WidgetPerson(val name: String, val balance: Double)
internal data class WidgetTransaction(
    val id: Int,
    val title: String,
    val amount: Double,
    val isIncome: Boolean,
    val dayLabel: String,
    val colorHex: String
)

internal suspend fun loadWidgetSnapshot(context: Context): WidgetSnapshot {
    // Glance creates widgets itself, so they pull dependencies from Koin.
    val koin = KoinPlatform.getKoin()
    val settings = koin.get<SettingsRepository>().getSettings()
    val accounts = koin.get<AccountRepository>().allAccounts.first()
    val transactions = koin.get<TransactionRepository>().allTransactions.first()
    val categories = koin.get<CategoryRepository>().allCategories.first()
    val people = koin.get<DebtRepository>().debtPeople.first()

    val now = Calendar.getInstance()
    val month = now.get(Calendar.MONTH) + 1
    val year = now.get(Calendar.YEAR)
    val today = now.get(Calendar.DAY_OF_MONTH)
    val budgets = koin.get<BudgetRepository>().getBudgetsForPeriod(month, year).first()

    val monthPrefix = String.format(Locale.US, "%04d-%02d", year, month)
    val last = (now.clone() as Calendar).apply { add(Calendar.MONTH, -1) }
    val lastPrefix = String.format(Locale.US, "%04d-%02d", last.get(Calendar.YEAR), last.get(Calendar.MONTH) + 1)
    val lastDays = last.getActualMaximum(Calendar.DAY_OF_MONTH)

    val expenses = transactions.filter { it.type == "expense" }
    val monthTx = transactions.filter { it.transactionDate.startsWith(monthPrefix) }
    val monthExpenses = expenses.filter { it.transactionDate.startsWith(monthPrefix) }
    val lastExpenses = expenses.filter { it.transactionDate.startsWith(lastPrefix) }

    // Mirrors HomeViewModel.homeSummary: cards are debt, not spendable balance.
    val (creditCards, bankAccounts) = accounts.partition { it.type == "Credit Card" }

    return WidgetSnapshot(
        currency = settings?.currency ?: "₹",
        palette = BilliPalette.fromId(settings?.colorPalette),
        badgeShape = BadgeShape.fromId(settings?.badgeShape),
        hideBalancesByDefault = settings?.hideBalancesByDefault ?: true,
        aiEnabled = settings?.aiEnabled != false,
        monthName = SimpleDateFormat("MMMM", Locale.getDefault()).format(Date()),
        totalBalance = bankAccounts.sumOf { it.currentBalance },
        monthIncome = monthTx.filter { it.type == "income" }.sumOf { it.amount },
        monthExpense = monthExpenses.sumOf { it.amount },
        lastMonthToDate = lastExpenses.filter { dayOf(it) <= today }.sumOf { it.amount },
        spendByDay = runningTotal(monthExpenses, today),
        lastMonthByDay = runningTotal(lastExpenses, lastDays),
        accounts = bankAccounts
            .sortedByDescending { it.currentBalance }
            .map { WidgetAccount(it.name, it.currentBalance, it.color) },
        cards = creditCards.map {
            WidgetCard(it.name, (-it.currentBalance).coerceAtLeast(0.0), it.creditLimit?.takeIf { l -> l > 0.0 })
        },
        budgets = budgets.map { budget ->
            val category = budget.categoryId?.let { id -> categories.firstOrNull { it.id == id } }
            // Same rule as the Budgets screen: this month's expenses, in the budget's category if it has one.
            val spent = monthExpenses
                .filter { budget.categoryId == null || it.categoryId == budget.categoryId }
                .sumOf { it.amount }
            WidgetBudget(
                name = budget.budgetName ?: category?.name ?: "Overall",
                spent = spent,
                limit = budget.budgetAmount,
                colorHex = category?.color
            )
        }.sortedByDescending { it.fraction },
        categories = monthExpenses
            .groupBy { it.categoryName }
            .map { (name, rows) -> WidgetCategory(name, rows.sumOf { it.amount }, rows.first().categoryColor) }
            .sortedByDescending { it.amount },
        owedToMe = people.filter { it.balance > 0 }.sumOf { it.balance },
        iOwe = people.filter { it.balance < 0 }.sumOf { -it.balance },
        people = people
            .filter { abs(it.balance) >= 0.005 }
            .sortedByDescending { abs(it.balance) }
            .map { WidgetPerson(it.person.name, it.balance) },
        recent = transactions.filter { it.type != "transfer" }.take(6).map { tx ->
            WidgetTransaction(
                id = tx.id,
                title = tx.merchantName?.takeIf { it.isNotBlank() }
                    ?: Markdown.plainText(tx.note).ifBlank { tx.categoryName },
                amount = tx.amount,
                isIncome = tx.type == "income",
                dayLabel = dayLabel(tx.transactionDate.take(10)),
                colorHex = tx.categoryColor
            )
        }
    )
}

private fun dayOf(tx: TransactionWithDetails): Int = tx.transactionDate.substring(8, 10).toIntOrNull() ?: 1

/** Day-by-day running total of [rows] over days 1..[days]. */
private fun runningTotal(rows: List<TransactionWithDetails>, days: Int): List<Double> {
    val perDay = DoubleArray(days.coerceAtLeast(1))
    rows.forEach { perDay[(dayOf(it) - 1).coerceIn(0, perDay.size - 1)] += it.amount }
    var sum = 0.0
    return perDay.map { sum += it; sum }
}

/**
 * Made-up numbers for the widget picker, so a real balance never shows on a
 * preview, and a widget looks full even before Billi has any data.
 */
internal fun demoSnapshot(palette: BilliPalette = BilliPalette.Billi): WidgetSnapshot {
    val spend = listOf(
        420.0, 1180.0, 1180.0, 2650.0, 3100.0, 3420.0, 5200.0, 5480.0, 6120.0, 6900.0,
        7350.0, 8800.0, 9240.0, 9900.0, 11200.0, 11950.0, 12400.0, 13850.0
    )
    val lastMonth = List(30) { i -> 900.0 * (i + 1) * (1 + (i % 4) * 0.08) }
    return WidgetSnapshot(
        currency = "₹",
        palette = palette,
        badgeShape = BadgeShape.Cookie9,
        hideBalancesByDefault = false,
        aiEnabled = true,
        monthName = SimpleDateFormat("MMMM", Locale.getDefault()).format(Date()),
        totalBalance = 84_250.0,
        monthIncome = 62_000.0,
        monthExpense = 13_850.0,
        lastMonthToDate = 16_540.0,
        spendByDay = spend,
        lastMonthByDay = lastMonth,
        accounts = listOf(
            WidgetAccount("HDFC Savings", 52_400.0, "#F2C1A0"),
            WidgetAccount("SBI Salary", 24_850.0, "#BFD8F2"),
            WidgetAccount("Cash", 7_000.0, "#CDE6C1")
        ),
        cards = listOf(
            WidgetCard("Amex MRCC", 18_400.0, 1_50_000.0),
            WidgetCard("HDFC Millennia", 6_250.0, 75_000.0)
        ),
        budgets = listOf(
            WidgetBudget("Food & Dining", 7_600.0, 9_000.0, "#F7B79B"),
            WidgetBudget("Shopping", 3_100.0, 6_000.0, "#C8B6F2"),
            WidgetBudget("Transport", 1_450.0, 4_000.0, "#A9D6F5"),
            WidgetBudget("Entertainment", 900.0, 2_500.0, "#F5D58A")
        ),
        categories = listOf(
            WidgetCategory("Food & Dining", 6_420.0, "#F7B79B"),
            WidgetCategory("Shopping", 3_100.0, "#C8B6F2"),
            WidgetCategory("Transport", 1_980.0, "#A9D6F5"),
            WidgetCategory("Bills", 1_450.0, "#B8E0C2"),
            WidgetCategory("Entertainment", 900.0, "#F5D58A")
        ),
        owedToMe = 5_450.0,
        iOwe = 1_200.0,
        people = listOf(
            WidgetPerson("Omar", 3_200.0),
            WidgetPerson("Radhika", 2_250.0),
            WidgetPerson("Sanat", -1_200.0)
        ),
        recent = listOf(
            WidgetTransaction(0, "Swiggy", 486.0, false, "Today", "#F7B79B"),
            WidgetTransaction(0, "Uber", 212.0, false, "Today", "#A9D6F5"),
            WidgetTransaction(0, "Salary", 62_000.0, true, "Yesterday", "#B8E0C2"),
            WidgetTransaction(0, "Amazon", 1_299.0, false, "Yesterday", "#C8B6F2"),
            WidgetTransaction(0, "PVR Cinemas", 640.0, false, "Thu, 26 Nov", "#F5D58A")
        )
    )
}

/**
 * Money for a home screen widget, where horizontal room is scarce: whole rupees
 * above 4 digits, two decimals below so small balances stay exact.
 */
internal fun formatWidgetMoney(currency: String, amount: Double): String {
    val pattern = if (abs(amount) >= 10_000) "%s%,.0f" else "%s%,.2f"
    return String.format(Locale.getDefault(), pattern, currency, amount)
}

/** Compact money for tight spots: ₹84.3k, ₹1.2L stays readable in a 2x1. */
internal fun formatShortMoney(currency: String, amount: Double): String = shortMoney(currency, amount).replace(".0", "")

private fun shortMoney(currency: String, amount: Double): String {
    val a = abs(amount)
    val sign = if (amount < 0) "-" else ""
    return when {
        a >= 1_00_00_000 && currency == "₹" -> String.format(Locale.getDefault(), "%s%s%.1fCr", sign, currency, a / 1_00_00_000)
        a >= 1_00_000 && currency == "₹" -> String.format(Locale.getDefault(), "%s%s%.1fL", sign, currency, a / 1_00_000)
        a >= 1_000_000 -> String.format(Locale.getDefault(), "%s%s%.1fM", sign, currency, a / 1_000_000)
        a >= 10_000 -> String.format(Locale.getDefault(), "%s%s%.1fk", sign, currency, a / 1_000)
        else -> String.format(Locale.getDefault(), "%s%s%,.0f", sign, currency, a)
    }
}

/** Placeholder shown instead of an amount while balances are hidden (text fallback). */
internal const val MASKED_AMOUNT = "••••••"
