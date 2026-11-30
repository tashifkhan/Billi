package sh.taf.billi.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import sh.taf.billi.backup.BackupArchive
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.DebtRepository
import sh.taf.billi.data.repository.InvestmentRepository
import sh.taf.billi.data.repository.NewInvestment
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.testing.inMemoryDatabase
import sh.taf.billi.testing.long
import sh.taf.billi.testing.sql
import sh.taf.billi.testing.string

/** Investments: holdings, lump sums, SIP catch-up and debit matching, value and XIRR. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InvestmentsTest {

    private val db: AppDatabase = inMemoryDatabase()
    private val repo = InvestmentRepository(db)
    private val transactions = TransactionRepository(db, AccountRepository(db), DebtRepository(db))

    @After
    fun tearDown() = db.close()

    private fun portfolio() = runBlocking { repo.portfolio.first() }

    private fun debit(amount: Double, date: String, category: String = "Investments"): String = runBlocking {
        val cat = db.categoryDao().getCategoryByName(category, "expense")!!.id
        val id = transactions.insertTransaction(
            Transaction(
                amount = amount, type = "expense", categoryId = cat, accountId = 2, note = "",
                transactionDate = date, createdAt = "c", updatedAt = "u", merchantName = "BSE LIMITED"
            )
        ).toInt()
        db.string("SELECT syncId FROM transactions WHERE id = ?", id)!!
    }

    @Test
    fun lumpSumWithoutValueIsWorthWhatWentIn() = runBlocking {
        repo.addInvestment(NewInvestment("Reliance", InvestmentKind.STOCK, lumpSum = 25_000.0, lumpSumUnits = 10.0, lumpSumDate = "2026-01-10T10:00:00"))
        val h = portfolio().holdings.single()
        assertEquals(25_000.0, h.invested, 0.001)
        assertEquals(25_000.0, h.value, 0.001)
        assertEquals(10.0, h.units!!, 0.0001)
        assertEquals(ValueSource.INVESTED, h.valueSource)
    }

    @Test
    fun sameNameMakesASeparateHoldingWithItsOwnSyncId() = runBlocking {
        // Two folios of one fund are two holdings, and neither id comes from the name,
        // so a renamed holding can't be merged with a new one of its old name.
        repo.addInvestment(NewInvestment("Bitcoin", InvestmentKind.CRYPTO, lumpSum = 1000.0))
        repo.addInvestment(NewInvestment("Bitcoin", InvestmentKind.CRYPTO, lumpSum = 500.0))
        assertEquals(2, portfolio().holdings.size)
        val ids = db.sql { it.rows("SELECT syncId FROM investments") }.map { it.getString(0) }
        assertTrue(ids.none { it.startsWith("inv:") })
    }

    @Test
    fun enteredValueCarriesMoneyAddedLater() = runBlocking {
        val id = repo.addInvestment(NewInvestment("Nifty 50", InvestmentKind.MUTUAL_FUND, lumpSum = 10_000.0, lumpSumDate = "2025-01-01T10:00:00"))
        repo.setValue(id, 12_000.0)
        val asOf = db.string("SELECT valueAsOf FROM investments")!!
        // A later SIP installment adds on top of the value set before it.
        repo.addEntry(id, InvestmentEntryType.SIP, 1000.0, null, "${InvestmentRepository.today()}T23:59:59", "")
        val h = portfolio().holdings.single()
        assertEquals(13_000.0, h.value, 0.001)
        assertEquals(11_000.0, h.invested, 0.001)
        assertTrue(asOf.isNotEmpty())
    }

    @Test
    fun sipCatchUpWritesEachInstallmentOnceAndMatchesDebits() = runBlocking {
        val salaryDebit = debit(5000.0, "2026-03-06T09:15:00")
        // Same amount but a grocery run: not an investment payment, never matched.
        debit(5000.0, "2026-04-05T11:00:00", category = "Groceries")
        repo.addInvestment(
            NewInvestment(
                "Parag Parikh Flexi Cap", InvestmentKind.MUTUAL_FUND,
                sipAmount = 5000.0, sipFrequency = SipFrequency.MONTHLY, sipStart = "2026-01-05"
            )
        )
        // addInvestment caught up to the real today; clear that (without tombstones) and pin a date.
        db.sql {
            it.exec("DELETE FROM investment_entries")
            it.exec("DELETE FROM sync_tombstones")
        }

        assertEquals(4, repo.catchUpSips(LocalDate(2026, 4, 20)))
        assertEquals(0, repo.catchUpSips(LocalDate(2026, 4, 20)))
        val entries = db.sql { it.rows("SELECT entryDate, transactionSyncId FROM investment_entries ORDER BY entryDate") }
            .map { it.getString(0).take(10) to (if (it.isNull(1)) null else it.getString(1)) }
        assertEquals(listOf("2026-01-05", "2026-02-05", "2026-03-05", "2026-04-05"), entries.map { it.first })
        assertEquals(salaryDebit, entries[2].second)
        assertNull(entries[3].second)

        // The April debit's SMS arrives late; the next catch-up links it.
        val april = debit(5000.0, "2026-04-07T08:00:00")
        repo.catchUpSips(LocalDate(2026, 4, 20))
        assertEquals(april, db.string("SELECT transactionSyncId FROM investment_entries WHERE entryDate LIKE '2026-04-05%'"))

        // Installment ids are fixed, so another device's catch-up writes the same rows.
        val planId = db.string("SELECT syncId FROM investment_sips")!!
        assertEquals("sip:$planId:2026-01-05", db.string("SELECT syncId FROM investment_entries ORDER BY entryDate LIMIT 1"))
    }

    @Test
    fun untrackedPaymentsDisappearOnceClaimed() = runBlocking {
        val today = InvestmentRepository.today().toString()
        debit(2500.0, "${today}T10:00:00")
        val payment = repo.untrackedPayments().first().single()
        val id = repo.addInvestment(NewInvestment("Gold BeES", InvestmentKind.GOLD))
        repo.claimPayment(payment, id, InvestmentEntryType.LUMP_SUM, 3.5)
        assertTrue(repo.untrackedPayments().first().isEmpty())
        assertEquals(3.5, portfolio().holdings.single().units!!, 0.0001)
    }

    @Test
    fun manuallyFiledInstallmentIsNotWrittenAgain() = runBlocking {
        val id = repo.addInvestment(NewInvestment("Axis ELSS", InvestmentKind.MUTUAL_FUND))
        repo.addEntry(id, InvestmentEntryType.SIP, 2000.0, null, "2026-02-11T09:00:00", "")
        db.sql {
            it.exec(
                "INSERT INTO investment_sips (investmentId, amount, frequency, startDate, active, createdAt) " +
                    "VALUES ($id, 2000, 'monthly', '2026-01-10', 1, 'c')"
            )
        }
        // 10 Jan is written; 10 Feb is the one filed by hand on the 11th.
        assertEquals(1, repo.catchUpSips(LocalDate(2026, 3, 1)))
        assertEquals(0, repo.catchUpSips(LocalDate(2026, 3, 1)))
        assertEquals(2L, db.long("SELECT COUNT(*) FROM investment_entries"))
    }

    @Test
    fun rateGrowsPpfYearly() {
        val inv = Investment(name = "PPF", kind = "ppf", ratePercent = 7.1, createdAt = "c")
        val entry = InvestmentEntry(investmentId = 0, type = "lumpsum", amount = 100_000.0, entryDate = "2025-04-01T00:00:00", createdAt = "c")
        val (value, source) = InvestmentMath.value(inv, listOf(entry), LocalDate(2026, 4, 1))
        assertEquals(ValueSource.RATE, source)
        assertEquals(107_100.0, value, 1.0)
    }

    @Test
    fun xirrMatchesASimpleYear() {
        val rate = InvestmentMath.xirr(
            listOf(LocalDate(2025, 1, 1) to -10_000.0, LocalDate(2026, 1, 1) to 11_200.0)
        )
        assertNotNull(rate)
        assertEquals(12.0, rate!!, 0.05)
        assertNull(InvestmentMath.xirr(listOf(LocalDate(2025, 1, 1) to -1.0)))
    }

    @Test
    fun sipScheduleKeepsMonthEnds() {
        val sip = InvestmentSip(investmentId = 0, amount = 1.0, frequency = "monthly", startDate = "2026-01-31", createdAt = "c")
        val dates = SipSchedule.dueBetween(sip, null, LocalDate(2026, 4, 30)).map { it.toString() }
        assertEquals(listOf("2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30"), dates)
        assertEquals(LocalDate(2026, 2, 28), SipSchedule.nextDue(sip, LocalDate(2026, 2, 1)))
        assertNull(SipSchedule.nextDue(sip.copy(endDate = "2026-03-31"), LocalDate(2026, 4, 1)))
    }

    @Test
    fun pausedSipSkipsTheGapWhenResumed() = runBlocking {
        val id = repo.addInvestment(NewInvestment("HDFC Index", InvestmentKind.MUTUAL_FUND))
        repo.addSip(id, 1000.0, SipFrequency.MONTHLY, "2020-01-01")
        val before = db.long("SELECT COUNT(*) FROM investment_entries")
        val sipId = db.long("SELECT id FROM investment_sips").toInt()
        repo.setSipActive(sipId, false)
        repo.setSipActive(sipId, true)
        repo.catchUpSips()
        assertEquals(before, db.long("SELECT COUNT(*) FROM investment_entries"))
    }

    @Test
    fun deletingAHoldingTakesEntriesAndSipsAndTotalsSkipClosed() = runBlocking {
        val a = repo.addInvestment(NewInvestment("EPF", InvestmentKind.EPF, lumpSum = 50_000.0))
        val b = repo.addInvestment(NewInvestment("Old FD", InvestmentKind.FD, lumpSum = 20_000.0))
        repo.setClosed(b, true)
        assertEquals(50_000.0, portfolio().totals.invested, 0.001)
        repo.deleteInvestment(a)
        assertEquals(1L, db.long("SELECT COUNT(*) FROM investments"))
        assertEquals(1L, db.long("SELECT COUNT(*) FROM investment_entries"))
    }

    @Test
    fun backupCarriesInvestments() = runBlocking {
        repo.addInvestment(NewInvestment("Sovereign Gold Bond", InvestmentKind.BOND, lumpSum = 6000.0, ratePercent = 2.5))
        val snapshot = db.sql { BackupArchive.export(it, "test") }
        val read = BackupArchive.parse(snapshot)
        assertEquals(1, read.tables["investments"]?.size)
        assertEquals(1, read.tables["investment_entries"]?.size)
    }

    @Test
    fun catchUpNeverWritesThePlanRowSoASyncedPauseSticks() = runBlocking {
        val id = repo.addInvestment(NewInvestment("Axis Bluechip", InvestmentKind.MUTUAL_FUND))
        repo.addSip(id, 1000.0, SipFrequency.MONTHLY, "2026-01-01")
        val stamp = db.long("SELECT syncStamp FROM investment_sips")
        repo.catchUpSips(LocalDate(2026, 6, 1))
        assertEquals(stamp, db.long("SELECT syncStamp FROM investment_sips"))
    }

    @Test
    fun oneHandFiledEntryCoversOnlyTheNearestWeeklyDate() = runBlocking {
        val id = repo.addInvestment(NewInvestment("Weekly fund", InvestmentKind.MUTUAL_FUND))
        // 5 June sits in the windows of both 1 June and 8 June; it belongs to 8 June (3 days off).
        repo.addEntry(id, InvestmentEntryType.SIP, 1000.0, null, "2026-06-05T09:00:00", "")
        db.sql {
            it.exec(
                "INSERT INTO investment_sips (investmentId, amount, frequency, startDate, active, createdAt) " +
                    "VALUES ($id, 1000, 'weekly', '2026-06-01', 1, 'c')"
            )
        }
        assertEquals(1, repo.catchUpSips(LocalDate(2026, 6, 9)))
        assertEquals("2026-06-01", db.string("SELECT substr(entryDate, 1, 10) FROM investment_entries WHERE syncId LIKE 'sip:%'"))
    }

    @Test
    fun aDeletedInstallmentStaysDeleted() = runBlocking {
        val id = repo.addInvestment(NewInvestment("Index", InvestmentKind.MUTUAL_FUND))
        repo.addSip(id, 500.0, SipFrequency.MONTHLY, "2026-01-01")
        repo.catchUpSips(LocalDate(2026, 3, 1))
        val count = db.long("SELECT COUNT(*) FROM investment_entries")
        val jan = db.long("SELECT id FROM investment_entries WHERE entryDate LIKE '2026-01-01%'").toInt()
        repo.deleteEntry(jan)
        assertEquals(0, repo.catchUpSips(LocalDate(2026, 3, 1)))
        assertEquals(count - 1, db.long("SELECT COUNT(*) FROM investment_entries"))
    }

    @Test
    fun aClosedHoldingWritesNothingAndCantBeResumed() = runBlocking {
        val id = repo.addInvestment(NewInvestment("Closed fund", InvestmentKind.MUTUAL_FUND))
        repo.setClosed(id, true)
        repo.addSip(id, 500.0, SipFrequency.MONTHLY, "2026-01-01")
        assertEquals(0L, db.long("SELECT COUNT(*) FROM investment_sips"))
        // A SIP that synced in as running still writes nothing while the holding is closed.
        db.sql {
            it.exec(
                "INSERT INTO investment_sips (investmentId, amount, frequency, startDate, active, createdAt) " +
                    "VALUES ($id, 500, 'monthly', '2026-01-01', 0, 'c')"
            )
        }
        val sipId = db.long("SELECT id FROM investment_sips").toInt()
        repo.setSipActive(sipId, true)
        assertEquals(0L, db.long("SELECT active FROM investment_sips"))
        db.sql { it.exec("UPDATE investment_sips SET active = 1") }
        assertEquals(0, repo.catchUpSips(LocalDate(2026, 6, 1)))
        assertTrue(portfolio().holdings.single().runningSips.isEmpty())
    }

    @Test
    fun aPaymentCanBeClaimedOnlyOnce() = runBlocking {
        val today = InvestmentRepository.today().toString()
        debit(3000.0, "${today}T10:00:00")
        val payment = repo.untrackedPayments().first().single()
        val a = repo.addInvestment(NewInvestment("A", InvestmentKind.STOCK))
        val b = repo.addInvestment(NewInvestment("B", InvestmentKind.STOCK))
        assertTrue(repo.claimPayment(payment, a, InvestmentEntryType.LUMP_SUM, null))
        // A sheet still showing the old snapshot tries again.
        assertEquals(false, repo.claimPayment(payment, b, InvestmentEntryType.LUMP_SUM, null))
        assertEquals(1L, db.long("SELECT COUNT(*) FROM investment_entries"))
    }

    @Test
    fun futureEntriesWaitForTheirDay() = runBlocking {
        val id = repo.addInvestment(NewInvestment("Nifty", InvestmentKind.MUTUAL_FUND, lumpSum = 10_000.0, lumpSumDate = "2025-01-01T10:00:00"))
        repo.addEntry(id, InvestmentEntryType.LUMP_SUM, 5_000.0, null, "2999-01-01T00:00:00", "")
        val h = portfolio().holdings.single()
        assertEquals(10_000.0, h.invested, 0.001)
        assertEquals(2, h.entryCount)
    }

    @Test
    fun anEndedSipIsntCountedAsRunning() = runBlocking {
        val id = repo.addInvestment(NewInvestment("Old SIP", InvestmentKind.MUTUAL_FUND))
        repo.addSip(id, 1000.0, SipFrequency.MONTHLY, "2024-01-01", "2024-06-01")
        val totals = portfolio().totals
        assertEquals(0, totals.activeSipCount)
        assertEquals(0.0, totals.sipMonthly, 0.001)
        assertEquals(6L, db.long("SELECT COUNT(*) FROM investment_entries"))
    }

    @Test
    fun anInstallmentWhoseDebitWasDeletedRelinksToTheOneKept() = runBlocking {
        val first = debit(2000.0, "2026-05-10T09:00:00")
        val id = repo.addInvestment(NewInvestment("Dup", InvestmentKind.MUTUAL_FUND))
        db.sql {
            it.exec(
                "INSERT INTO investment_sips (investmentId, amount, frequency, startDate, active, createdAt) " +
                    "VALUES ($id, 2000, 'monthly', '2026-05-10', 1, 'c')"
            )
        }
        repo.catchUpSips(LocalDate(2026, 5, 20))
        assertEquals(first, db.string("SELECT transactionSyncId FROM investment_entries"))
        val kept = debit(2000.0, "2026-05-11T09:00:00")
        db.sql { it.exec("UPDATE transactions SET isDeleted = 1 WHERE syncId = ?", first) }
        repo.catchUpSips(LocalDate(2026, 5, 20))
        assertEquals(kept, db.string("SELECT transactionSyncId FROM investment_entries"))
    }

    @Test
    fun amountsMatchWithinOnePercentOnly() = runBlocking {
        debit(51.0, "2026-05-10T09:00:00")
        val id = repo.addInvestment(NewInvestment("Tiny", InvestmentKind.MUTUAL_FUND))
        db.sql {
            it.exec(
                "INSERT INTO investment_sips (investmentId, amount, frequency, startDate, active, createdAt) " +
                    "VALUES ($id, 50, 'monthly', '2026-05-10', 1, 'c')"
            )
        }
        repo.catchUpSips(LocalDate(2026, 5, 20))
        assertNull(db.string("SELECT transactionSyncId FROM investment_entries"))
    }

    @Test
    fun movingASipsDatesDropsUnlinkedInstallmentsOffTheSchedule() = runBlocking {
        val today = InvestmentRepository.today()
        val start = kotlinx.datetime.LocalDate(today.year - 1, 1, 1)
        val id = repo.addInvestment(NewInvestment("Moved", InvestmentKind.MUTUAL_FUND))
        repo.addSip(id, 1000.0, SipFrequency.MONTHLY, start.toString())
        val linkedDebit = debit(1000.0, "${start.year}-02-01T09:00:00")
        // Link the February installment to its debit by hand, as relink would.
        db.sql {
            it.exec("UPDATE investment_entries SET transactionSyncId = ? WHERE entryDate LIKE ?", linkedDebit, "${start.year}-02-01%")
        }
        val sipId = db.long("SELECT id FROM investment_sips").toInt()
        repo.updateSip(sipId, 1000.0, SipFrequency.MONTHLY, "${start.year}-01-08", null)
        val days = db.sql { it.rows("SELECT substr(entryDate, 9, 2) FROM investment_entries") }.map { it.getString(0) }.toSet()
        // Every unlinked "01" is gone; the linked one stays; the new dates are the 8th.
        assertEquals(setOf("01", "08"), days)
        assertEquals(1L, db.long("SELECT COUNT(*) FROM investment_entries WHERE substr(entryDate, 9, 2) = '01'"))
    }
}
