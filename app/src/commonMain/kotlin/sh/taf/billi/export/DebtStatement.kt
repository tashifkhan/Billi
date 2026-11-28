package sh.taf.billi.export

import sh.taf.billi.data.DebtEntry
import sh.taf.billi.platform.formatDate
import sh.taf.billi.platform.nowMillis
import sh.taf.billi.platform.parseDate
import sh.taf.billi.ui.debts.split.toPaise
import sh.taf.billi.ui.format.formatMoneyAmount
import kotlin.math.abs

/**
 * Everything between me and one person, written up for them: where the
 * balance stands, what went each way, and every entry in order with the
 * balance after it. "Me" is the sender, since the person reads it.
 */
data class DebtStatement(
    val name: String,
    val currency: String,
    /** > 0: they owe me. < 0: I owe them. */
    val balance: Double,
    /** What I lent them or paid for them. */
    val lent: Double,
    /** What they paid back, or lent me. */
    val paidBack: Double,
    /** Oldest first. */
    val lines: List<StatementLine>,
    /** "Sun, 29 Nov 2026". */
    val generatedLabel: String,
    /** "3 Aug 2026", the first entry's day, or null with none. */
    val sinceLabel: String?
) {
    val settled: Boolean get() = abs(balance) < 0.005

    /** "Omar owes me", "I owe Omar", or "All settled". */
    val headline: String
        get() = when {
            settled -> "All settled"
            balance > 0 -> "$name owes me"
            else -> "I owe $name"
        }

    fun money(amount: Double): String = formatMoneyAmount(currency, amount)

    /** The statement as a message, for chat apps that drop the PDF or show text first. */
    fun toText(): String = buildString {
        appendLine("$name and me · as of $generatedLabel")
        appendLine(if (settled) "All settled." else "${headline}: ${money(abs(balance))}")
        if (lines.isNotEmpty()) {
            appendLine()
            lines.forEach { line ->
                appendLine("${line.dateLabel}  ${line.label}  ${if (line.amount >= 0) "+" else "−"}${money(abs(line.amount))}")
            }
        }
        if (balance > 0.004) {
            appendLine()
            appendLine("Please pay me back ${money(balance)}.")
        }
        append("Kept with Billi")
    }
}

/** One entry with the balance after it. [amount] > 0: they owe me more. */
data class StatementLine(val dateLabel: String, val label: String, val amount: Double, val balanceAfter: Double)

/** The statement for [name] from their [entries], in any order. */
fun debtStatement(name: String, currency: String, entries: List<DebtEntry>): DebtStatement {
    val ordered = entries.sortedWith(compareBy<DebtEntry> { it.entryDate }.thenBy { it.id })
    var running = 0.0
    val lines = ordered.map { entry ->
        running = toPaise(running + entry.amount)
        StatementLine(
            dateLabel = statementDate(entry.entryDate),
            label = entry.note.trim().ifEmpty { if (entry.amount >= 0) "Lent" else "Paid back" },
            amount = entry.amount,
            balanceAfter = running
        )
    }
    return DebtStatement(
        name = name.trim(),
        currency = currency,
        balance = running,
        lent = toPaise(entries.filter { it.amount > 0 }.sumOf { it.amount }),
        paidBack = toPaise(entries.filter { it.amount < 0 }.sumOf { -it.amount }),
        lines = lines,
        generatedLabel = formatDate(nowMillis(), "EEE, d MMM yyyy"),
        sinceLabel = ordered.firstOrNull()?.let { statementDate(it.entryDate) }
    )
}

/** "2026-11-28T19:30:00" to "28 Nov 2026". Unparseable dates pass through. */
private fun statementDate(iso: String): String {
    val day = iso.take(10)
    val millis = parseDate(day, "yyyy-MM-dd", machine = true) ?: return day
    return formatDate(millis, "d MMM yyyy")
}
