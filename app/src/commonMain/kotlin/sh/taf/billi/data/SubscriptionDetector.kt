package sh.taf.billi.data

import kotlin.math.abs
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.atTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import sh.taf.billi.sms.CategoryMapping

/*
 * Detection rules ported from PennyWise's RecurringSuggestions and RecurringCharge
 * (https://github.com/sarim2000/pennywiseai-tracker, app/.../domain/spending/),
 * AGPL-3.0 like Billi. The cadence table, 5% and 25% amount rules, anchor choice,
 * frequent-purchase check and stale windows follow their numbers. Billi-specific
 * changes are marked "Billi:".
 */

/** How often a subscription charges. [perYear] turns one charge into a yearly cost. */
enum class SubscriptionPeriod(val id: String, val label: String, val perYear: Double) {
    WEEKLY("weekly", "Weekly", 52.0),
    MONTHLY("monthly", "Monthly", 12.0),
    QUARTERLY("quarterly", "Quarterly", 4.0),
    SEMI_ANNUAL("semi_annual", "Every 6 months", 2.0),
    ANNUAL("annual", "Yearly", 1.0);

    /** [date] moved [times] periods on, back when negative. Months clamp to the month's last day. */
    internal fun advance(date: LocalDate, times: Int = 1): LocalDate = when (this) {
        WEEKLY -> date.plus(7 * times, DateTimeUnit.DAY)
        MONTHLY -> date.plus(times, DateTimeUnit.MONTH)
        QUARTERLY -> date.plus(3 * times, DateTimeUnit.MONTH)
        SEMI_ANNUAL -> date.plus(6 * times, DateTimeUnit.MONTH)
        ANNUAL -> date.plus(times, DateTimeUnit.YEAR)
    }

    companion object {
        fun fromId(id: String?): SubscriptionPeriod? = entries.firstOrNull { it.id == id }
    }
}

/** One stored transaction, as the detector sees it. */
data class DetectorCharge(
    val transactionId: Int,
    val syncId: String?,
    val merchant: String,
    val amount: Double,
    val currency: String,
    /** ISO-8601, yyyy-MM-ddTHH:mm:ss. A bare yyyy-MM-dd also parses. */
    val date: String,
    val categoryName: String?,
    /** "expense", "income", ... Only "expense" counts. */
    val type: String,
    /** The bank's message says the charge was an autopay or e-mandate debit. */
    val autopay: Boolean = false,
)

/** Why a merchant counts as a subscription. */
enum class SubscriptionEvidence {
    /** Charges a cycle apart at a steady amount. */
    PATTERN,

    /** The bank called the newest charge an autopay debit. One is enough. */
    AUTOPAY,

    /** A service that only bills as a subscription ([SubscriptionService]). One is enough. */
    KNOWN_SERVICE,
}

data class DetectedSubscription(
    /** "CURRENCY|merchantKey", what a dismissal or a confirmed plan stores. */
    val key: String,
    /** Lowercase, letters and digits only. */
    val merchantKey: String,
    /** The newest matched charge's merchant. */
    val name: String,
    /** Median of the matched charges. */
    val amount: Double,
    val currency: String,
    val period: SubscriptionPeriod,
    /** amount * perYear / 12. */
    val monthlyCost: Double,
    val lastChargedOn: LocalDate,
    val nextDueOn: LocalDate,
    /** The matched charges, newest first. */
    val charges: List<DetectorCharge>,
    /** The newest matched charge's category. */
    val categoryName: String?,
    val evidence: SubscriptionEvidence = SubscriptionEvidence.PATTERN,
)

/**
 * Finds merchants paid on a schedule. Pure: no database, no clock.
 *
 * A pattern needs, per merchant key and currency:
 *  - the newest charge's category isn't everyday spending ([EXCLUDED_CATEGORIES]);
 *  - charges a cycle apart (see [CADENCES], monthly tried first), with nothing at
 *    the same amount within half a cycle: that is a frequent purchase, not a bill;
 *  - amounts within 5% of the larger one, or within 25% of the median for a
 *    variable bill (utilities, phone), monthly only;
 *  - a newest charge recent enough that the next one isn't overdue by more than
 *    the cadence's stale window.
 *
 * Billi: a merchant with no pattern yet still counts when its newest charge was
 * an autopay debit or it is a known subscription service. A new plan has one
 * charge, and a dollar price moves more than 5% with the exchange rate, so
 * waiting for three equal charges hid exactly the plans people ask about.
 */
object SubscriptionDetector {

    /**
     * Billi's names for PennyWise's excluded built-ins (Food & Dining, Groceries,
     * Transportation -> Transport, Shopping, Travel, Personal Care, Bank Charges,
     * Credit Card Payment, Tax).
     * Billi: also Investments (SIPs are tracked on their own screen), UPI Transfer
     * (person-to-person money) and Fuel (repeats without being a bill).
     */
    val EXCLUDED_CATEGORIES: Set<String> = setOf(
        "Food & Dining", "Groceries", "Transport", "Shopping", "Travel",
        "Personal Care", "Bank Charges", "Credit Card Payment", "Tax",
        "Investments", "UPI Transfer", "Fuel",
    )

    /**
     * Bills whose amount moves every cycle. PennyWise has "Bills & Utilities" and
     * "Mobile". Billi: has no Mobile category, so any category whose name mentions
     * phone or mobile counts too (see [isVariable]).
     */
    val VARIABLE_CATEGORIES: Set<String> = setOf("Bills & Utilities")

    /** Categories that autopay doesn't turn into a subscription: tracked elsewhere, or not a plan. */
    private val NEVER = setOf("Investments", "Credit Card Payment", "Tax", "Bank Charges", "UPI Transfer")

    /** What an import saves when the message names nobody. Its charges are unrelated. */
    private const val UNKNOWN_MERCHANT_KEY = "unknownmerchant"

    /** Two charges are thin evidence, so they have to match almost to the rupee. */
    private const val PAIR_TOLERANCE = 0.01

    private const val SAME_AMOUNT_TOLERANCE = 0.05
    private const val VARIABLE_TOLERANCE = 0.25
    private const val MAX_ANCHORS = 3
    private const val MAX_PAYMENTS = 12
    private const val EPSILON = 1e-9

    private class Cadence(
        val period: SubscriptionPeriod,
        val minPayments: Int,
        val toleranceDays: Int,
        val graceDays: Int,
    )

    // Monthly first: it's by far the most common, and a monthly series can't
    // also pass as weekly (the gaps differ).
    private val CADENCES = listOf(
        Cadence(SubscriptionPeriod.MONTHLY, minPayments = 3, toleranceDays = 3, graceDays = 10),
        Cadence(SubscriptionPeriod.WEEKLY, minPayments = 4, toleranceDays = 1, graceDays = 3),
        Cadence(SubscriptionPeriod.QUARTERLY, minPayments = 3, toleranceDays = 5, graceDays = 15),
        Cadence(SubscriptionPeriod.SEMI_ANNUAL, minPayments = 2, toleranceDays = 7, graceDays = 20),
        Cadence(SubscriptionPeriod.ANNUAL, minPayments = 2, toleranceDays = 10, graceDays = 30),
    )

    /** "NETFLIX COM" and "Netflix" share a key. No prefix match: "swiggy" must not swallow "swiggyone". */
    fun merchantKey(name: String): String = name.lowercase().filter { it.isLetterOrDigit() }

    fun key(currency: String, merchant: String): String = "${currency.trim().uppercase()}|${merchantKey(merchant)}"

    fun detect(
        charges: List<DetectorCharge>,
        today: LocalDate,
        ignoredKeys: Set<String> = emptySet(),
    ): List<DetectedSubscription> = groups(charges)
        .filterKeys { it !in ignoredKeys }
        .filterKeys { !it.endsWith("|$UNKNOWN_MERCHANT_KEY") }
        .mapNotNull { (key, rows) -> patternOf(key, rows, today) ?: evidenceOf(key, rows, today) }
        .sortedWith(compareBy({ it.nextDueOn }, { it.key }))

    private fun patternOf(key: String, rows: List<Row>, today: LocalDate): DetectedSubscription? {
        val category = rows.first().charge.categoryName
        if (isExcluded(category)) return null
        val (cadence, payments) = findSeries(rows, today, variable = isVariable(category), strict = true) ?: return null
        // "Zomatolimited" lands in Other, but two food orders months apart are still food.
        if (payments.size == 2 && isUnsorted(category) && isExcluded(CategoryMapping.getCategory(rows.first().charge.merchant))) return null
        return build(key, cadence.period, payments, today)
    }

    /** One charge that says what it is: an autopay debit or a known service, recent enough to be live. */
    private fun evidenceOf(key: String, rows: List<Row>, today: LocalDate): DetectedSubscription? {
        val newest = rows.first().charge
        if (NEVER.any { it.equals(newest.categoryName?.trim(), ignoreCase = true) }) return null
        val evidence = when {
            newest.autopay -> SubscriptionEvidence.AUTOPAY
            SubscriptionService.find(newest.merchant) != null -> SubscriptionEvidence.KNOWN_SERVICE
            else -> return null
        }
        val guess = describe(key, rows, today)
        val grace = CADENCES.first { it.period == guess.period }.graceDays
        if (today > guess.period.advance(guess.lastChargedOn).plus(grace, DateTimeUnit.DAY)) return null
        return guess.copy(evidence = evidence)
    }

    /**
     * Best effort for a merchant the user confirmed: no category, stale or count
     * rule. Uses the group holding the newest expense charge. With one charge, or
     * no fitting cadence, the period comes from the typical gap, else monthly.
     */
    fun describe(charges: List<DetectorCharge>, today: LocalDate): DetectedSubscription? {
        val groups = groups(charges)
        val (key, rows) = groups.entries.maxWithOrNull(
            compareBy<Map.Entry<String, List<Row>>> { it.value.first().dateTime }
                .thenBy { it.value.first().charge.transactionId },
        ) ?: return null
        return describe(key, rows, today)
    }

    private fun describe(key: String, rows: List<Row>, today: LocalDate): DetectedSubscription {
        val newest = rows.first()
        findSeries(rows, today, variable = isVariable(newest.charge.categoryName), strict = false)
            ?.let { (cadence, payments) -> return build(key, cadence.period, payments, today) }
        // No cadence fits: the charges at the newest amount, one per day.
        val chain = rows.filter { sameAmount(it.charge.amount, newest.charge.amount) }.distinctBy { it.day }
        val period = gapPeriod(chain) ?: gapPeriod(rows.distinctBy { it.day }) ?: SubscriptionPeriod.MONTHLY
        return build(key, period, chain, today)
    }

    // --- internals ---

    /** A charge with its parsed time. Compared by identity, as PennyWise compares entities. */
    private class Row(val charge: DetectorCharge, val dateTime: LocalDateTime) {
        val day: LocalDate get() = dateTime.date
    }

    /** Live spends grouped by key, each group newest first. */
    private fun groups(charges: List<DetectorCharge>): Map<String, List<Row>> = charges
        .asSequence()
        .filter { it.type.equals("expense", ignoreCase = true) && it.amount > 0.0 }
        .filter { merchantKey(it.merchant).isNotEmpty() }
        .mapNotNull { c -> parseDateTime(c.date)?.let { Row(c, it) } }
        .groupBy { key(it.charge.currency, it.charge.merchant) }
        .mapValues { (_, rows) ->
            rows.sortedWith(compareByDescending<Row> { it.dateTime }.thenByDescending { it.charge.transactionId })
        }

    private fun parseDateTime(text: String): LocalDateTime? {
        val trimmed = text.trim()
        runCatching { return LocalDateTime.parse(trimmed) }
        return runCatching { LocalDate.parse(trimmed.take(10)) }.getOrNull()?.atTime(0, 0)
    }

    private fun normalized(category: String?): String = category?.trim()?.lowercase().orEmpty()

    private fun isExcluded(category: String?): Boolean =
        normalized(category).let { name -> name.isNotEmpty() && EXCLUDED_CATEGORIES.any { it.lowercase() == name } }

    private fun isUnsorted(category: String?): Boolean = normalized(category).let { it.isEmpty() || it == "other" }

    private fun isVariable(category: String?): Boolean {
        val name = normalized(category)
        if (name.isEmpty()) return false
        return VARIABLE_CATEGORIES.any { it.lowercase() == name } || "phone" in name || "mobile" in name
    }

    /** Within 5% of the larger amount, so sameAmount(a, b) == sameAmount(b, a). */
    private fun sameAmount(a: Double, b: Double): Boolean =
        abs(a - b) <= maxOf(a, b) * SAME_AMOUNT_TOLERANCE + EPSILON

    private fun nearlyEqual(a: Double, b: Double): Boolean =
        abs(a - b) <= maxOf(a, b) * PAIR_TOLERANCE + EPSILON

    /**
     * PennyWise's detectSeries. [strict] false (describe) drops the stale check
     * and lowers every cadence's minimum to 2 charges, so one gap is enough.
     */
    private fun findSeries(
        newestFirst: List<Row>,
        today: LocalDate,
        variable: Boolean,
        strict: Boolean,
    ): Pair<Cadence, List<Row>>? {
        // Anchor on one of the recent amounts (the newest charge may be a one-off
        // at the same merchant), but only on the newest charge at that amount:
        // anchoring further back would skip a newer same-amount buy that shows
        // it's a frequent purchase.
        val anchors = newestFirst.take(MAX_ANCHORS).filter { anchor ->
            newestFirst.takeWhile { it !== anchor }.none { sameAmount(it.charge.amount, anchor.charge.amount) }
        }
        for (anchor in anchors) {
            // One payment per day, after the amount filter: a duplicate SMS
            // shouldn't fake a cadence, and a same-day one-off shouldn't hide the bill.
            val chain = newestFirst
                .dropWhile { it !== anchor }
                .filter { sameAmount(it.charge.amount, anchor.charge.amount) }
                .distinctBy { it.day }
            series(chain, today, strict)?.let { return it }
        }
        if (variable) {
            val found = series(newestFirst.distinctBy { it.day }, today, strict) ?: return null
            val (cadence, payments) = found
            if (cadence.period != SubscriptionPeriod.MONTHLY) return null
            val median = median(payments.map { it.charge.amount })
            val band = median * VARIABLE_TOLERANCE + EPSILON
            if (payments.all { abs(it.charge.amount - median) <= band }) return found
        }
        return null
    }

    /** The cadence [newestFirst] ends on, with the payments in it, newest first. */
    private fun series(newestFirst: List<Row>, today: LocalDate, strict: Boolean): Pair<Cadence, List<Row>>? {
        val latest = newestFirst.firstOrNull() ?: return null
        val latestDate = latest.day
        for (cadence in CADENCES) {
            // Stale: the next payment is long overdue, so it was probably cancelled.
            if (strict && today > cadence.period.advance(latestDate).plus(cadence.graceDays, DateTimeUnit.DAY)) continue
            val payments = mutableListOf(latest)
            var frequent = false
            for (row in newestFirst.drop(1)) {
                // The recent run is the evidence; an old price shouldn't sink a variable bill.
                if (payments.size == MAX_PAYMENTS) break
                val date = row.day
                val previous = payments.last().day
                // A cycle before the previous payment, or n cycles before the latest:
                // the second keeps a bill on the 31st (Feb 28, then Jan 31) on its day,
                // the first lets a 28-day plan drift a little every month.
                val fromPrevious = cadence.period.advance(previous, -1)
                val fromLatest = cadence.period.advance(latestDate, -payments.size)
                val cycleDays = fromPrevious.daysUntil(previous)
                when {
                    abs(fromPrevious.daysUntil(date)) <= cadence.toleranceDays ||
                        abs(fromLatest.daysUntil(date)) <= cadence.toleranceDays -> payments += row
                    // Within half a cycle of the next payment: paid more often than this cadence.
                    date.daysUntil(previous) < cycleDays / 2 -> { frequent = true; break }
                    // A missed or irregular cycle ends the run.
                    else -> break
                }
            }
            if (frequent) continue
            val needed = if (strict) cadence.minPayments else 2
            if (payments.size < needed) continue
            if (strict && payments.size == 2 && !nearlyEqual(payments[0].charge.amount, payments[1].charge.amount)) continue
            return cadence to payments
        }
        return null
    }

    /** The period whose PennyWise gap range (cycleForGap) holds the median gap in [newestFirst]. */
    private fun gapPeriod(newestFirst: List<Row>): SubscriptionPeriod? {
        if (newestFirst.size < 2) return null
        val gaps = newestFirst.zipWithNext { newer, older -> older.day.daysUntil(newer.day).toDouble() }
        return when (median(gaps).toInt()) {
            in 6..8 -> SubscriptionPeriod.WEEKLY
            in 26..35 -> SubscriptionPeriod.MONTHLY
            in 85..97 -> SubscriptionPeriod.QUARTERLY
            in 175..190 -> SubscriptionPeriod.SEMI_ANNUAL
            in 350..380 -> SubscriptionPeriod.ANNUAL
            else -> null
        }
    }

    /** Upper median, as PennyWise takes it (sorted[size / 2]), so the result is an amount actually charged. */
    private fun median(values: List<Double>): Double = values.sorted()[values.size / 2]

    private fun build(key: String, period: SubscriptionPeriod, newestFirst: List<Row>, today: LocalDate): DetectedSubscription {
        val newest = newestFirst.first()
        val amount = median(newestFirst.map { it.charge.amount })
        val last = newest.day
        val due = period.advance(last)
        val grace = CADENCES.first { it.period == period }.graceDays
        // A payment a few days late is still expected: due today, not overdue.
        // Past the stale window (describe only), roll on to the next cycle still ahead.
        val nextDue = when {
            today <= due -> due
            today <= due.plus(grace, DateTimeUnit.DAY) -> today
            else -> {
                var times = 1
                var next = due
                while (next < today) next = period.advance(last, ++times)
                next
            }
        }
        return DetectedSubscription(
            key = key,
            merchantKey = key.substringAfter('|'),
            name = newest.charge.merchant.trim(),
            amount = amount,
            currency = newest.charge.currency.trim().uppercase(),
            period = period,
            monthlyCost = amount * period.perYear / 12.0,
            lastChargedOn = last,
            nextDueOn = nextDue,
            charges = newestFirst.map { it.charge },
            categoryName = newest.charge.categoryName,
        )
    }
}
