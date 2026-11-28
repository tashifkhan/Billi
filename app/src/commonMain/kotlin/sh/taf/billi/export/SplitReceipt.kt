package sh.taf.billi.export

import sh.taf.billi.platform.formatDate
import sh.taf.billi.platform.parseDate
import sh.taf.billi.ui.debts.split.SplitMode
import sh.taf.billi.ui.debts.split.SplitOutcome
import sh.taf.billi.ui.debts.split.SplitPerson
import sh.taf.billi.ui.debts.split.SplitPlan
import sh.taf.billi.ui.debts.split.toPaise
import sh.taf.billi.ui.format.formatMoneyAmount

/**
 * A split written up for the people in it: what the bill was, who paid, and
 * each person's share. The sender is "Me", since a friend reads it.
 */
data class SplitReceipt(
    val title: String,
    /** "Sat, 28 Nov 2026". */
    val dateLabel: String,
    val currency: String,
    val total: Double,
    /** Null when I paid. */
    val paidBy: String?,
    /** "Split equally", "Split by item"... */
    val method: String,
    /** The bill's lines, for an itemised split. Empty otherwise. */
    val items: List<ReceiptItem>,
    /** What the total has beyond the items: tax, tip, service. Zero when not itemised. */
    val charges: Double,
    /** Everyone's share, me last. */
    val shares: List<ReceiptShare>,
    /** What no one has been given yet. */
    val unassigned: Double
) {
    val payee: String get() = paidBy ?: ME

    /** The people who pay [payee] back, with what each sends. */
    val owing: List<ReceiptShare>
        get() = shares.filter { it.amount > 0.0 && it.name != payee }

    fun money(amount: Double): String = formatMoneyAmount(currency, amount)

    /** The receipt as a message, for chat apps that drop the PDF or show text first. */
    fun toText(): String = buildString {
        appendLine("$title · $dateLabel")
        appendLine("Total ${money(total)}, paid by ${if (paidBy == null) "me" else paidBy}")
        appendLine()
        shares.forEach { appendLine("${it.name}: ${money(it.amount)}") }
        if (unassigned > 0.004) appendLine("Not split yet: ${money(unassigned)}")
        if (owing.isNotEmpty()) {
            appendLine()
            append(if (paidBy == null) "Please pay me back" else "Please pay $paidBy back")
            appendLine(".")
        }
        append("Split with Billi")
    }

    companion object {
        const val ME = "Me"
    }
}

data class ReceiptItem(val name: String, val amount: Double, val sharedBy: List<String>)

data class ReceiptShare(val name: String, val amount: Double, val isMe: Boolean = false)

/**
 * The receipt for [outcome], worked out from [plan] for a bill of [total].
 * [entryDate] is ISO-8601. [payer] is null when I paid.
 */
fun splitReceipt(
    title: String,
    entryDate: String,
    currency: String,
    total: Double,
    plan: SplitPlan,
    outcome: SplitOutcome,
    payer: SplitPerson? = null
): SplitReceipt {
    val names = plan.people.associate { it.key to it.name.trim() } + (SplitPlan.ME_KEY to SplitReceipt.ME)
    val itemised = plan.mode == SplitMode.ITEMS
    val items = if (itemised) {
        plan.items.filter { it.amount > 0.0 }.map { item ->
            ReceiptItem(
                name = item.name.trim().ifEmpty { "Item" },
                amount = item.amount,
                sharedBy = plan.keys.filter { it in item.who }.mapNotNull { names[it] }
            )
        }
    } else {
        emptyList()
    }
    val shares = outcome.shares.map { ReceiptShare(it.person.name.trim(), it.amount) } +
        if (plan.includeMe) listOf(ReceiptShare(SplitReceipt.ME, outcome.myShare, isMe = true)) else emptyList()
    return SplitReceipt(
        title = title.trim().ifEmpty { "Split bill" },
        dateLabel = receiptDate(entryDate),
        currency = currency,
        total = toPaise(total),
        paidBy = payer?.name?.trim(),
        method = when (plan.mode) {
            SplitMode.EQUAL -> "Split equally"
            SplitMode.CUSTOM -> "Split by amount"
            SplitMode.PERCENT -> "Split by percent"
            SplitMode.ITEMS -> "Split by item"
        },
        items = items,
        charges = if (itemised && items.isNotEmpty()) toPaise(total - plan.itemsTotal).coerceAtLeast(0.0) else 0.0,
        shares = shares,
        unassigned = outcome.left.coerceAtLeast(0.0)
    )
}

/** "2026-11-28T19:30:00" to "Sat, 28 Nov 2026". Unparseable dates pass through. */
private fun receiptDate(iso: String): String {
    val day = iso.take(10)
    val millis = parseDate(day, "yyyy-MM-dd", machine = true) ?: return day
    return formatDate(millis, "EEE, d MMM yyyy")
}
