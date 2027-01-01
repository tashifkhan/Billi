package sh.taf.billi.alerts

import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import java.util.Calendar
import java.util.Locale

/** What the user wants changed on one payment. A null field stays as it is. */
data class PaymentEdit(
    val amount: Double? = null,
    /** "expense" or "income", when asked for without naming a category. */
    val type: String? = null,
    val name: String? = null,
    val note: String? = null,
    /** yyyy-MM-dd */
    val date: String? = null,
    val category: Category? = null,
    val account: Account? = null,
) {
    val isEmpty: Boolean get() = this == PaymentEdit()

    /** Both edits together, or null when they disagree about a field. */
    fun plus(other: PaymentEdit): PaymentEdit? {
        fun <T> clash(a: T?, b: T?) = a != null && b != null
        if (clash(amount, other.amount) || clash(type, other.type) || clash(name, other.name) ||
            clash(note, other.note) || clash(date, other.date) || clash(category, other.category) ||
            clash(account, other.account)
        ) return null
        return PaymentEdit(
            amount ?: other.amount, type ?: other.type, name ?: other.name, note ?: other.note,
            date ?: other.date, category ?: other.category, account ?: other.account
        )
    }
}

/**
 * Reads short replies such as "groceries", "450", "food, 450", "paid with SBI",
 * "at Chaayos", "yesterday" or "note lunch with Ali", without a model.
 *
 * It answers only when it understands the whole reply. Anything else is null,
 * so a model or the user gets to decide instead of half a change being saved.
 */
class PaymentEditParser(
    private val categories: List<Category>,
    private val accounts: List<Account>,
    /** The payment's type now. Its categories win over ones of the other type. */
    private val type: String,
    private val now: Long = System.currentTimeMillis(),
    /** Turns a loose name ("grocery") into one of Billi's ("Groceries"). */
    private val alias: (String) -> String = { it },
) {

    fun parse(text: String): PaymentEdit? {
        val clean = text.trim().take(MAX_TEXT).replace(Regex("""\s*\n\s*"""), "; ").replace(Regex("""[ \t]+"""), " ")
            .trimEnd('.', '!', ' ')
        if (clean.isEmpty()) return null
        return read(clean)?.takeIf { !it.isEmpty }
    }

    private fun read(text: String): PaymentEdit? {
        // A note runs to the end of the reply, commas and all.
        noteText.matchEntire(text)?.let { return PaymentEdit(note = it.groupValues[1].trim()) }
        // "Dec 30, 2026" is one date, not a date and an amount.
        date(text)?.let { return PaymentEdit(date = it) }
        for (gap in separator.findAll(text)) {
            val left = one(text.substring(0, gap.range.first).trim()) ?: continue
            val right = read(text.substring(gap.range.last + 1).trim()) ?: continue
            left.plus(right)?.let { return it }
        }
        return one(text)
    }

    private fun one(raw: String): PaymentEdit? {
        var text = raw.trim()
        while (true) {
            val next = filler.replaceFirst(text, "").trim()
            if (next == text) break
            text = next
        }
        if (text.isEmpty()) return null

        categoryText.matchEntire(text)?.let { m -> return category(m.groupValues[1])?.let { PaymentEdit(category = it) } }
        accountText.matchEntire(text)?.let { m -> return account(m.groupValues[1])?.let { PaymentEdit(account = it) } }
        amountText.matchEntire(text)?.let { m -> return amount(m.groupValues[1])?.let { PaymentEdit(amount = it) } }
        nameText.matchEntire(text)?.let { m -> return name(m.groupValues[1])?.let { PaymentEdit(name = it) } }
        atText.matchEntire(text)?.let { m ->
            // "at Chaayos 450" could be a name or a name and an amount, and "at 5pm" is a time.
            return name(m.groupValues[1])?.takeIf { !it.first().isDigit() && !it.last().isDigit() }?.let { PaymentEdit(name = it) }
        }
        val bare = leadingWord.replaceFirst(text, "")
        date(bare)?.let { return PaymentEdit(date = it) }
        typeOf(bare)?.let { return PaymentEdit(type = it) }
        amount(bare)?.let { value ->
            // "1234" may be an account's last digits just as well as an amount.
            return if (accounts.any { it.accountLast4 == bare }) null else PaymentEdit(amount = value)
        }

        val category = category(bare)
        val account = account(bare)
        if (category != null && account != null) return null
        if (category != null) return PaymentEdit(category = category)
        if (account != null) return PaymentEdit(account = account)

        // "450 groceries", "450 at Chaayos", "groceries 450".
        amountFirst.matchEntire(bare)?.let { m ->
            val value = amount(m.groupValues[1]) ?: return null
            return one(m.groupValues[2])?.plus(PaymentEdit(amount = value))
        }
        amountLast.matchEntire(bare)?.let { m ->
            val value = amount(m.groupValues[2]) ?: return null
            return category(m.groupValues[1])?.let { PaymentEdit(amount = value, category = it) }
        }
        return null
    }

    private fun amount(text: String): Double? {
        val m = money.matchEntire(text.trim()) ?: return null
        return m.groupValues[1].replace(",", "").toDoubleOrNull()?.takeIf { it > 0.0 && it <= MAX_AMOUNT }
    }

    private fun name(text: String): String? = text.trim().trim('"', '\'')
        .takeIf { it.isNotBlank() && it.length <= MAX_NAME && it.any(Char::isLetter) && it.none { c -> c in ",;" } }

    private fun typeOf(text: String): String? = when (text.lowercase()) {
        "income", "received", "credited", "money in" -> "income"
        "expense", "spent", "debited", "money out" -> "expense"
        else -> null
    }

    private fun category(text: String): Category? {
        val wanted = text.trim()
        val (same, other) = categories.partition { it.type == type }
        return match(wanted, same) ?: match(wanted, other)
    }

    private fun match(wanted: String, among: List<Category>): Category? {
        among.firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.let { return it }
        val known = alias(wanted)
        among.firstOrNull { it.name.equals(known, ignoreCase = true) }?.let { return it }
        val words = words(wanted) - categoryNoise
        if (words.isEmpty()) return null
        return among.filter { words(it.name).containsAll(words) }.singleOrNull()
    }

    private fun account(text: String): Account? {
        val wanted = text.trim()
        accounts.singleOrNull { it.name.equals(wanted, ignoreCase = true) }?.let { return it }
        val words = words(wanted) - accountNoise
        if (words.isEmpty()) return null
        return accounts.filter { account ->
            words(listOfNotNull(account.name, account.bankName, account.accountLast4, account.type).joinToString(" "))
                .containsAll(words)
        }.singleOrNull()
    }

    /** Lower-case words, with plurals cut so "bill" finds "Bills & Utilities". */
    private fun words(text: String): Set<String> = text.lowercase().split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() }
        .map { if (it.length > 3 && it.endsWith("ies")) it.dropLast(3) + "y" else if (it.length > 3) it.removeSuffix("s") else it }
        .toSet()

    private fun date(text: String): String? {
        val day = text.trim().lowercase()
        val calendar = Calendar.getInstance().apply { timeInMillis = now }
        when (day) {
            "today" -> return iso(calendar)
            "yesterday" -> return iso(calendar.apply { add(Calendar.DAY_OF_MONTH, -1) })
            "day before yesterday" -> return iso(calendar.apply { add(Calendar.DAY_OF_MONTH, -2) })
        }
        val (d, m, y) = numericDate.matchEntire(day)?.let { Triple(it.groupValues[1], it.groupValues[2].toInt(), it.groupValues[3]) }
            ?: dayMonth.matchEntire(day)?.let { Triple(it.groupValues[1], month(it.groupValues[2]) ?: return null, it.groupValues[3]) }
            ?: monthDay.matchEntire(day)?.let { Triple(it.groupValues[2], month(it.groupValues[1]) ?: return null, it.groupValues[3]) }
            ?: return null
        val year = y.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
        val picked = Calendar.getInstance().apply {
            timeInMillis = now
            isLenient = false
            set(year ?: get(Calendar.YEAR), m - 1, d.toInt())
        }
        return runCatching {
            picked.timeInMillis
            // "30 Dec" typed in January is last year's. A payment can't be in the future.
            if (picked.timeInMillis > now && year == null) picked.add(Calendar.YEAR, -1)
            if (picked.timeInMillis > now) null else iso(picked)
        }.getOrNull()
    }

    private fun month(name: String): Int? = MONTHS.indexOfFirst { it.startsWith(name) }.takeIf { it >= 0 }?.plus(1)

    private fun iso(c: Calendar): String = String.format(
        Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)
    )

    companion object {
        const val MAX_TEXT = 300
        const val MAX_AMOUNT = 1_000_000_000.0
        const val MAX_NAME = 80

        /** "delete", "remove this": the alert can't undo a delete, so the app does it. */
        fun asksToDelete(text: String): Boolean = deleteText.matches(text.trim())

        private val MONTHS = listOf(
            "january", "february", "march", "april", "may", "june",
            "july", "august", "september", "october", "november", "december"
        )

        private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

        private const val MONEY = """(?:₹|rs\.?|inr|[$€£])?\s?(?:\d{1,3}(?:,\d{2,3})+|\d+)(?:\.\d{1,2})?"""

        private val deleteText = words("""(?:please )?(?:delete|remove)(?: (?:it|this|this one|the payment))?[.!]?""")
        private val filler = words(
            """^(?:please|actually|sorry|(?:change|set|make|move|put|mark|switch|update|correct)(?: (?:it|this|that))?""" +
                """|it'?s|it is|it was|this is|this was|that was|was|is|should be)\s+"""
        )
        /** A comma between digits belongs to the amount. */
        private val separator = words("""\s*(?:;|(?<!\d),|,(?!\d))\s*(?:and\s+)?|\s+and\s+""")
        private val leadingWord = words("""^(?:in|on|for|under|as|to|into)\s+""")
        private val noteText = words("""(?:add (?:a )?)?note\b\s*[:=]?\s*(?:that\s+)?(.+)""")
        private val categoryText = words("""(?:category|cat)\b\s*(?:[:=]|to\b|is\b|as\b)?\s*(.+)""")
        private val accountText =
            words("""(?:account\b|a/c|paid (?:with|from|by|using|via)\b|from\b|with\b|using\b|via\b)\s*(?:[:=]|to\b|is\b)?\s*(.+)""")
        private val amountText = words("""(?:amount|price|total|cost|paid|spent)\b\s*(?:[:=]|to\b|is\b|was\b)?\s*($MONEY)""")
        private val nameText =
            words("""(?:rename(?: (?:it|this))?|call(?: (?:it|this))?|name|merchant|payee|title)\b\s*(?:[:=]|to\b|is\b|as\b)?\s*(.+)""")
        private val atText = words("""(?:at\s+|@\s*)(.+)""")
        private val money = words("""(?:₹|rs\.?|inr|[$€£])?\s?((?:\d{1,3}(?:,\d{2,3})+|\d+)(?:\.\d{1,2})?)\s?(?:₹|rs\.?|rupees?|inr|bucks|/-)?""")
        private val amountFirst = words("""($MONEY)\s+(.+)""")
        private val amountLast = words("""(.+?)\s+($MONEY)""")
        private val numericDate = Regex("""(\d{1,2})[/-](\d{1,2})(?:[/-](\d{4}|\d{2}))?""")
        private val dayMonth = Regex("""(\d{1,2})(?:st|nd|rd|th)? ([a-z]{3,9})(?:,? (\d{4}))?""")
        private val monthDay = Regex("""([a-z]{3,9}) (\d{1,2})(?:st|nd|rd|th)?(?:,? (\d{4}))?""")

        private val categoryNoise = setOf("category", "and")
        private val accountNoise = setOf("account", "acct", "a", "c", "bank", "card", "my", "the")
    }
}
