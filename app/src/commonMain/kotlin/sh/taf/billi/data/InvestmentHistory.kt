package sh.taf.billi.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlin.math.max
import kotlin.math.pow

/** One day on the performance chart. */
data class HistoryPoint(val date: LocalDate, val invested: Double, val value: Double) {
    val gain: Double get() = value - invested
}

/** How far back the performance chart reaches. */
enum class HistoryRange(val label: String, val months: Int?) {
    MONTH("1M", 1),
    SIX_MONTHS("6M", 6),
    YEAR("1Y", 12),
    THREE_YEARS("3Y", 36),
    ALL("All", null)
}

/**
 * Value and money-in over time, for the performance chart.
 *
 * Money in on a day is every entry up to that day. Value needs more care,
 * because Billi only knows it on the days the user entered one:
 *
 * - A holding with a rate (EPF, PPF, an FD) is compounded to each day.
 * - Otherwise the gain (value minus money in) is drawn straight between the
 *   known points: zero on the first entry, then each entered value. After the
 *   newest entered value the gain holds, so money added later lifts the value
 *   by exactly that much. That matches the figure the rest of the app shows today.
 * - With no entered value the gain is zero and the two lines are one.
 */
object InvestmentHistory {

    /** About this many points per line, so a long history stays cheap to draw. */
    private const val POINTS = 90

    private fun day(iso: String): LocalDate = LocalDate.parse(iso.take(10))

    private fun signed(e: InvestmentEntry): Double =
        if (InvestmentEntryType.fromId(e.type).inflow) e.amount else -e.amount

    /** The days to sample between [from] and [to], both included. */
    fun days(from: LocalDate, to: LocalDate): List<LocalDate> {
        val span = from.daysUntil(to)
        if (span <= 0) return listOf(to)
        val step = max(1, span / (POINTS - 1))
        val out = ArrayList<LocalDate>()
        var d = from
        while (d < to) {
            out += d
            d = d.plus(step, DateTimeUnit.DAY)
        }
        out += to
        return out
    }

    /** Where [range] starts, never before the first money went in. */
    fun start(range: HistoryRange, firstEntry: LocalDate?, today: LocalDate): LocalDate? {
        firstEntry ?: return null
        val wanted = range.months?.let { today.minus(it, DateTimeUnit.MONTH) } ?: firstEntry
        return if (wanted < firstEntry) firstEntry else wanted
    }

    /** One holding's line over [days]. */
    fun series(
        investment: Investment,
        entries: List<InvestmentEntry>,
        values: List<InvestmentValue>,
        days: List<LocalDate>,
        today: LocalDate
    ): List<HistoryPoint> {
        val todayEnd = "${today}T23:59:59"
        val flows = entries.filter { it.entryDate <= todayEnd }
            .map { day(it.entryDate) to signed(it) }
            .sortedBy { it.first }
        if (flows.isEmpty()) return days.map { HistoryPoint(it, 0.0, 0.0) }

        fun investedOn(d: LocalDate): Double = flows.filter { it.first <= d }.sumOf { it.second }

        val rate = investment.ratePercent?.takeIf { it != 0.0 }
        // Entered values count only while the holding still has one; cleared, it
        // falls back to its rate or to money in, the same as today's figure does.
        val known = if (investment.currentValue == null || investment.valueAsOf == null) {
            emptyList()
        } else {
            val own = values.filter { it.investmentId == investment.id }
            val current = InvestmentValue(
                investmentId = investment.id,
                value = investment.currentValue,
                asOf = investment.valueAsOf,
                createdAt = investment.valueAsOf
            )
            (own.filter { it.asOf < investment.valueAsOf } + current).sortedBy { it.asOf }
        }
        // A value entered before history (the "current value" field) still anchors the line.
        val anchors = buildList {
            add(flows.first().first to 0.0)
            known.forEach { v ->
                val d = day(v.asOf)
                add(d to v.value - investedOn(d))
            }
        }.groupBy { it.first }.map { (d, list) -> d to list.last().second }.sortedBy { it.first }

        fun gainOn(d: LocalDate): Double {
            val after = anchors.indexOfFirst { it.first > d }
            if (after == -1) return anchors.last().second
            if (after == 0) return 0.0
            val (d0, g0) = anchors[after - 1]
            val (d1, g1) = anchors[after]
            val span = d0.daysUntil(d1).coerceAtLeast(1)
            return g0 + (g1 - g0) * d0.daysUntil(d) / span
        }

        return days.map { d ->
            val invested = investedOn(d)
            val value = when {
                known.isNotEmpty() -> invested + gainOn(d)
                rate != null -> flows.filter { it.first <= d }
                    .sumOf { (fd, amt) -> amt * (1 + rate / 100.0).pow(fd.daysUntil(d) / 365.0) }
                else -> invested
            }
            HistoryPoint(d, invested, value.coerceAtLeast(0.0))
        }
    }

    /** The whole portfolio over [days]: every open holding added up. */
    fun portfolio(
        investments: List<Investment>,
        entries: List<InvestmentEntry>,
        values: List<InvestmentValue>,
        days: List<LocalDate>,
        today: LocalDate
    ): List<HistoryPoint> {
        val byInvestment = entries.groupBy { it.investmentId }
        val lines = investments.filter { !it.closed }.map { inv ->
            series(inv, byInvestment[inv.id].orEmpty(), values, days, today)
        }
        return days.mapIndexed { i, d ->
            HistoryPoint(d, lines.sumOf { it[i].invested }, lines.sumOf { it[i].value })
        }
    }
}
