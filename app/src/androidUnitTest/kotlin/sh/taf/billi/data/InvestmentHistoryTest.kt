package sh.taf.billi.data

import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The performance chart's lines: money in by day, and value between the points the user entered. */
class InvestmentHistoryTest {

    private val today = LocalDate(2026, 12, 1)

    private fun entry(date: String, amount: Double, type: String = "sip") =
        InvestmentEntry(investmentId = 1, type = type, amount = amount, entryDate = "${date}T00:00:00", createdAt = "c")

    private val sip = listOf(
        entry("2026-01-01", 1000.0), entry("2026-02-01", 1000.0), entry("2026-03-01", 1000.0),
        entry("2026-04-01", 1000.0)
    )

    @Test
    fun withNoValueTheLinesAreOne() {
        val inv = Investment(id = 1, name = "Fund", kind = "mutual_fund", createdAt = "c")
        val line = InvestmentHistory.series(inv, sip, emptyList(), listOf(LocalDate(2026, 2, 15), today), today)
        assertEquals(2000.0, line[0].invested, 0.001)
        assertEquals(line[0].invested, line[0].value, 0.001)
        assertEquals(4000.0, line[1].value, 0.001)
    }

    @Test
    fun gainRisesBetweenEnteredValuesAndTodayMatchesTheHeadline() {
        val inv = Investment(id = 1, name = "Fund", kind = "mutual_fund", currentValue = 4400.0, valueAsOf = "2026-04-01T12:00:00", createdAt = "c")
        val snapshots = listOf(InvestmentValue(investmentId = 1, value = 2200.0, asOf = "2026-02-01T12:00:00", createdAt = "c"))
        val days = listOf(LocalDate(2026, 1, 1), LocalDate(2026, 1, 16), LocalDate(2026, 2, 1), LocalDate(2026, 4, 1), today)
        val line = InvestmentHistory.series(inv, sip, snapshots, days, today)
        assertEquals(0.0, line[0].gain, 0.001) // first money in: no gain yet
        assertTrue(line[1].gain > 0 && line[1].gain < 200) // halfway to the first entered value
        assertEquals(200.0, line[2].gain, 0.001)
        assertEquals(400.0, line[3].gain, 0.001)
        val headline = InvestmentMath.value(inv, sip, today).first
        assertEquals(headline, line.last().value, 0.001)
    }

    @Test
    fun aRateHoldingCompoundsDayByDay() {
        val inv = Investment(id = 1, name = "PPF", kind = "ppf", ratePercent = 7.1, createdAt = "c")
        val oneYear = InvestmentHistory.series(
            inv, listOf(entry("2025-12-01", 100_000.0, "lumpsum")), emptyList(), listOf(LocalDate(2025, 12, 1), today), today
        )
        assertEquals(100_000.0, oneYear[0].value, 0.01)
        assertEquals(107_100.0, oneYear[1].value, 1.0)
    }

    @Test
    fun portfolioAddsOpenHoldingsOnly() {
        val a = Investment(id = 1, name = "A", kind = "stock", createdAt = "c")
        val b = Investment(id = 2, name = "B", kind = "stock", closed = true, createdAt = "c")
        val entries = listOf(entry("2026-01-01", 500.0, "lumpsum"), entry("2026-01-01", 900.0, "lumpsum").copy(investmentId = 2))
        val line = InvestmentHistory.portfolio(listOf(a, b), entries, emptyList(), listOf(today), today)
        assertEquals(500.0, line.single().invested, 0.001)
    }

    @Test
    fun daysAreCappedAndEndToday() {
        val days = InvestmentHistory.days(LocalDate(2016, 1, 1), today)
        assertTrue(days.size <= 92)
        assertEquals(today, days.last())
        assertEquals(LocalDate(2026, 6, 1), InvestmentHistory.start(HistoryRange.SIX_MONTHS, LocalDate(2020, 1, 1), today))
        assertEquals(LocalDate(2026, 10, 1), InvestmentHistory.start(HistoryRange.YEAR, LocalDate(2026, 10, 1), today))
    }
}
