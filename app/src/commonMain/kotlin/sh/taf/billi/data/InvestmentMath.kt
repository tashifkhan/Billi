package sh.taf.billi.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlin.math.abs
import kotlin.math.pow

/**
 * The kinds of investment Billi knows, with Indian ones first in mind.
 * [hasUnits] kinds are priced per unit (NAV, share price, coin price, per gram),
 * so their value can be updated from a price. [defaultRate] is the yearly rate
 * a new one starts with, for kinds that pay a declared rate.
 */
enum class InvestmentKind(
    val id: String,
    val label: String,
    val hasUnits: Boolean = false,
    val defaultRate: Double? = null,
    val usesRate: Boolean = false
) {
    MUTUAL_FUND("mutual_fund", "Mutual fund", hasUnits = true),
    STOCK("stock", "Stocks", hasUnits = true),
    EPF("epf", "EPF", defaultRate = 8.25, usesRate = true),
    PPF("ppf", "PPF", defaultRate = 7.1, usesRate = true),
    NPS("nps", "NPS", hasUnits = true),
    BOND("bond", "Bonds", usesRate = true),
    FD("fd", "Fixed deposit", usesRate = true),
    GOLD("gold", "Gold", hasUnits = true),
    CRYPTO("crypto", "Crypto", hasUnits = true),
    OTHER("other", "Other");

    /** What one unit is called, for "12.5 units" and the price field. */
    val unitName: String
        get() = when (this) {
            STOCK -> "shares"
            GOLD -> "grams"
            CRYPTO -> "coins"
            else -> "units"
        }

    /** What the per-unit price is called. */
    val priceName: String
        get() = when (this) {
            MUTUAL_FUND, NPS -> "NAV"
            GOLD -> "Price per gram"
            else -> "Price"
        }

    companion object {
        fun fromId(id: String): InvestmentKind = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

enum class InvestmentEntryType(val id: String, val label: String, val inflow: Boolean) {
    LUMP_SUM("lumpsum", "Lump sum", inflow = true),
    SIP("sip", "SIP", inflow = true),
    WITHDRAWAL("withdrawal", "Withdrawal", inflow = false);

    companion object {
        fun fromId(id: String): InvestmentEntryType = entries.firstOrNull { it.id == id } ?: LUMP_SUM
    }
}

/** How often a SIP takes money. [perYear] turns an installment into a monthly figure. */
enum class SipFrequency(val id: String, val label: String, val perYear: Int) {
    WEEKLY("weekly", "Weekly", 52),
    MONTHLY("monthly", "Monthly", 12),
    QUARTERLY("quarterly", "Quarterly", 4),
    YEARLY("yearly", "Yearly", 1);

    /** The installment's share of one month. */
    fun monthly(amount: Double): Double = amount * perYear / 12.0

    /** Installment [n] (0 is the first), always counted from [start] so a 31st stays the 31st where it can. */
    fun nth(start: LocalDate, n: Int): LocalDate = when (this) {
        WEEKLY -> start.plus(n * 7, DateTimeUnit.DAY)
        MONTHLY -> start.plus(n, DateTimeUnit.MONTH)
        QUARTERLY -> start.plus(n * 3, DateTimeUnit.MONTH)
        YEARLY -> start.plus(n, DateTimeUnit.YEAR)
    }

    companion object {
        fun fromId(id: String): SipFrequency = entries.firstOrNull { it.id == id } ?: MONTHLY
    }
}

/** Dates in a SIP's schedule. Pure, so the catch-up and the screen agree. */
object SipSchedule {

    /** Every installment after [after] (exclusive) up to [until] (inclusive), oldest first. */
    fun dueBetween(sip: InvestmentSip, after: LocalDate?, until: LocalDate): List<LocalDate> {
        val start = LocalDate.parse(sip.startDate.take(10))
        val end = sip.endDate?.take(10)?.let(LocalDate::parse)
        val frequency = SipFrequency.fromId(sip.frequency)
        val out = ArrayList<LocalDate>()
        var n = 0
        while (true) {
            val date = frequency.nth(start, n++)
            if (date > until || (end != null && date > end)) break
            if (after == null || date > after) out += date
            // A SIP from 1990 on a weekly schedule is about 1,900 rows; stop well past that.
            if (n > 5_000) break
        }
        return out
    }

    /** The first installment after [today] (and after any skip), or null once the SIP has ended. */
    fun nextDue(sip: InvestmentSip, today: LocalDate): LocalDate? {
        val start = LocalDate.parse(sip.startDate.take(10))
        val end = sip.endDate?.take(10)?.let(LocalDate::parse)
        val skip = sip.skipUntil?.take(10)?.let(LocalDate::parse)
        val after = if (skip != null && skip > today) skip else today
        val frequency = SipFrequency.fromId(sip.frequency)
        var n = 0
        while (n <= 5_000) {
            val date = frequency.nth(start, n++)
            if (end != null && date > end) return null
            if (date > after) return date
        }
        return null
    }
}

/** Where one investment stands today. */
data class InvestmentSummary(
    val investment: Investment,
    val kind: InvestmentKind,
    /** Money put in minus money taken out. */
    val invested: Double,
    val value: Double,
    val units: Double?,
    /** Yearly return over the money's actual time in, or null when too young or it can't settle. */
    val xirr: Double?,
    /** How [value] was worked out. */
    val valueSource: ValueSource,
    val entryCount: Int,
    val lastEntryDate: String?,
    val sips: List<InvestmentSip>,
    val firstEntryDate: String? = null,
    /** SIPs that are on and still have installments to come. */
    val runningSips: List<InvestmentSip> = emptyList()
) {
    val gain: Double get() = value - invested
    val gainPercent: Double? get() =
        if (valueSource != ValueSource.INVESTED && invested > 0.005) gain / invested * 100.0 else null
}

enum class ValueSource { ENTERED, RATE, INVESTED }

/** Portfolio-wide figures. */
data class PortfolioTotals(
    val invested: Double,
    val value: Double,
    val xirr: Double?,
    /** Active SIPs as one monthly amount. */
    val sipMonthly: Double,
    val activeSipCount: Int,
    /** False when no holding has a value or rate, so the gain is just zero by construction. */
    val returnsKnown: Boolean = true
) {
    val gain: Double get() = value - invested
    val gainPercent: Double? get() = if (returnsKnown && invested > 0.005) gain / invested * 100.0 else null
}

object InvestmentMath {

    /**
     * XIRR needs money in for a while, or a month's 5% reads as 75% a year.
     * Measured as the amount-weighted average age of the money put in.
     */
    private const val MIN_XIRR_DAYS = 90

    private fun date(iso: String): LocalDate = LocalDate.parse(iso.take(10))

    private fun signed(entry: InvestmentEntry): Double =
        if (InvestmentEntryType.fromId(entry.type).inflow) entry.amount else -entry.amount

    fun summarize(
        investment: Investment,
        entries: List<InvestmentEntry>,
        sips: List<InvestmentSip>,
        today: LocalDate
    ): InvestmentSummary {
        val kind = InvestmentKind.fromId(investment.kind)
        // Money dated after today hasn't gone in yet; it shows in the history but not in today's figures.
        val todayEnd = "${today}T23:59:59"
        val all = entries
        @Suppress("NAME_SHADOWING")
        val entries = entries.filter { it.entryDate <= todayEnd }
        val invested = entries.sumOf(::signed)
        val units = if (kind.hasUnits && entries.any { it.units != null }) {
            entries.sumOf { e ->
                val u = e.units ?: 0.0
                if (InvestmentEntryType.fromId(e.type).inflow) u else -u
            }
        } else {
            null
        }
        val (value, source) = value(investment, entries, today)
        val flows = entries.map { date(it.entryDate) to -signed(it) }
        // With no value of its own, the value is what went in and the return is always zero.
        val known = source != ValueSource.INVESTED
        return InvestmentSummary(
            investment = investment,
            kind = kind,
            invested = invested,
            value = value,
            units = units,
            xirr = if (known) xirrWithValue(flows, value, today) else null,
            valueSource = source,
            entryCount = all.size,
            lastEntryDate = all.maxOfOrNull { it.entryDate },
            firstEntryDate = all.minOfOrNull { it.entryDate },
            sips = sips,
            runningSips = if (investment.closed) emptyList() else
                sips.filter { it.active && SipSchedule.nextDue(it, today) != null }
        )
    }

    /**
     * An entered value plus whatever moved after it; else the money compounded
     * yearly at the investment's rate; else what went in.
     */
    fun value(investment: Investment, entries: List<InvestmentEntry>, today: LocalDate): Pair<Double, ValueSource> {
        val entered = investment.currentValue
        val asOf = investment.valueAsOf
        if (entered != null && asOf != null) {
            val after = entries.filter { it.entryDate > asOf }.sumOf(::signed)
            return (entered + after).coerceAtLeast(0.0) to ValueSource.ENTERED
        }
        val rate = investment.ratePercent
        if (rate != null && rate != 0.0) {
            val grown = entries.sumOf { e ->
                val years = date(e.entryDate).daysUntil(today).coerceAtLeast(0) / 365.0
                signed(e) * (1 + rate / 100.0).pow(years)
            }
            return grown.coerceAtLeast(0.0) to ValueSource.RATE
        }
        return entries.sumOf(::signed).coerceAtLeast(0.0) to ValueSource.INVESTED
    }

    fun totals(summaries: List<InvestmentSummary>, entries: List<InvestmentEntry>, today: LocalDate): PortfolioTotals {
        val open = summaries.filter { !it.investment.closed }
        val openIds = open.mapTo(HashSet()) { it.investment.id }
        val value = open.sumOf { it.value }
        val todayEnd = "${today}T23:59:59"
        val flows = entries.filter { it.investmentId in openIds && it.entryDate <= todayEnd }
            .map { date(it.entryDate) to -signed(it) }
        val active = open.flatMap { it.runningSips }
        val known = open.any { it.valueSource != ValueSource.INVESTED }
        return PortfolioTotals(
            invested = open.sumOf { it.invested },
            value = value,
            xirr = if (known) xirrWithValue(flows, value, today) else null,
            returnsKnown = known,
            sipMonthly = active.sumOf { SipFrequency.fromId(it.frequency).monthly(it.amount) },
            activeSipCount = active.size
        )
    }

    /** [flows] are money from your pocket's view: negative going in. [value] comes back [today]. */
    private fun xirrWithValue(flows: List<Pair<LocalDate, Double>>, value: Double, today: LocalDate): Double? {
        val ins = flows.filter { it.second < 0 }
        val paid = -ins.sumOf { it.second }
        if (paid <= 0.0) return null
        val averageDays = ins.sumOf { (d, a) -> -a * d.daysUntil(today) } / paid
        if (averageDays < MIN_XIRR_DAYS) return null
        return xirr(flows + (today to value))
    }

    /**
     * The yearly rate that brings every cash flow's present value to zero,
     * searched between -99.99% and +10,000%. Flows that change sign more than
     * once can have several such rates or none in that range; then the one
     * bisection lands on is returned, or null when the ends don't bracket a root.
     * the way Excel's XIRR and every Indian broker app count it. Returns a
     * percentage, or null when the flows don't have both signs or it won't settle.
     */
    fun xirr(flows: List<Pair<LocalDate, Double>>): Double? {
        if (flows.none { it.second < 0 } || flows.none { it.second > 0 }) return null
        val start = flows.minOf { it.first }
        val points = flows.map { (d, amount) -> start.daysUntil(d) / 365.0 to amount }
        fun npv(rate: Double) = points.sumOf { (t, a) -> a / (1 + rate).pow(t) }

        // Bisection over a range wide enough for any real portfolio: -99.99% to +10,000%.
        var lo = -0.9999
        var hi = 100.0
        var fLo = npv(lo)
        val fHi = npv(hi)
        if (fLo.isNaN() || fHi.isNaN() || fLo * fHi > 0) return null
        repeat(200) {
            val mid = (lo + hi) / 2
            val fMid = npv(mid)
            if (abs(fMid) < 1e-7 || (hi - lo) < 1e-10) return mid * 100.0
            if (fLo * fMid < 0) {
                hi = mid
            } else {
                lo = mid
                fLo = fMid
            }
        }
        return (lo + hi) / 2 * 100.0
    }
}
