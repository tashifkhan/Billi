package sh.taf.billi.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.junit.After
import org.junit.Assert.assertEquals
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
import sh.taf.billi.data.repository.SubscriptionItemStatus
import sh.taf.billi.data.repository.SubscriptionRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.testing.inMemoryDatabase
import sh.taf.billi.testing.sql
import sh.taf.billi.testing.string

/** Subscriptions: guesses from stored debits, the user's decisions, and statement hints. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubscriptionsTest {

    private val db: AppDatabase = inMemoryDatabase()
    private val repo = SubscriptionRepository(db)
    private val transactions = TransactionRepository(db, AccountRepository(db), DebtRepository(db))
    private val today = InvestmentRepository.today()

    @After
    fun tearDown() = db.close()

    private fun state() = runBlocking { repo.state.first() }

    /** [months] monthly debits ending this month, on today's day of the month. */
    private fun monthly(merchant: String, amount: Double, months: Int = 4, category: String = "Entertainment") = runBlocking {
        val cat = db.categoryDao().getCategoryByName(category, "expense")!!.id
        repeat(months) { back ->
            val day = today.minus(back, DateTimeUnit.MONTH)
            transactions.insertTransaction(
                Transaction(
                    amount = amount, type = "expense", categoryId = cat, accountId = 2, note = "",
                    transactionDate = "${day}T09:00:00", createdAt = "c", updatedAt = "u", merchantName = merchant
                )
            )
        }
    }

    @Test
    fun aRepeatingDebitIsSuggestedAndCountsOnlyOnceConfirmed() = runBlocking {
        monthly("Netflix", 649.0)
        val s = state()
        assertEquals(1, s.suggested.size)
        assertEquals(0.0, s.monthlyTotal, 0.001)
        val key = s.suggested.single().key
        repo.confirm(key)
        val after = state()
        assertTrue(after.suggested.isEmpty())
        assertEquals(649.0, after.monthlyTotal, 0.001)
        assertEquals(SubscriptionItemStatus.ACTIVE, after.active.single().status)
    }

    @Test
    fun dismissedMerchantsLeaveEveryList() = runBlocking {
        monthly("Gym Co", 1500.0, category = "Health & Fitness")
        val key = state().suggested.single().key
        repo.dismiss(key)
        val s = state()
        assertTrue(s.suggested.isEmpty() && s.active.isEmpty() && s.ended.isEmpty())
        repo.reset(key)
        assertEquals(1, state().suggested.size)
    }

    @Test
    fun endedKeepsHistoryOutOfTheTotalAndRenameAndPeriodStick() = runBlocking {
        monthly("Hotstar", 299.0)
        val key = state().suggested.single().key
        repo.confirm(key)
        repo.rename(key, "JioHotstar")
        repo.setPeriod(key, SubscriptionPeriod.QUARTERLY)
        val item = state().active.single()
        assertEquals("JioHotstar", item.name)
        assertEquals(299.0 * 4 / 12, item.monthlyCost, 0.01)
        repo.end(key)
        val s = state()
        assertEquals(0.0, s.monthlyTotal, 0.001)
        assertEquals(1, s.ended.size)
    }

    @Test
    fun groceriesNeverShowUp() {
        monthly("BigBasket", 2400.0, category = "Groceries")
        assertTrue(state().suggested.isEmpty())
    }

    @Test
    fun statementRowsGetANoteWhenTheyRepeat() = runBlocking {
        monthly("Spotify", 119.0, months = 2)
        val rows = listOf(
            SubscriptionRepository.StatementRow(today.toString(), 119.0, "expense", "Spotify", "INR", "Entertainment", false),
            SubscriptionRepository.StatementRow(today.minus(2, DateTimeUnit.MONTH).toString(), 119.0, "expense", "Spotify", "INR", "Entertainment", false),
            SubscriptionRepository.StatementRow(today.toString(), 450.0, "expense", "Cafe", "INR", "Food & Dining", true),
            // Flagged by the model, twice in the file, steady amount: kept as a hint.
            SubscriptionRepository.StatementRow(today.minus(1, DateTimeUnit.DAY).toString(), 99.0, "expense", "Some App", "INR", null, true),
            SubscriptionRepository.StatementRow(today.minus(1, DateTimeUnit.MONTH).toString(), 99.0, "expense", "Some App", "INR", null, true)
        )
        val hints = repo.recurringHints(rows)
        assertTrue(hints[0]!!.startsWith("Looks like a monthly charge"))
        assertNull(hints[2])
        assertTrue(hints[3]!!.startsWith("Repeats in this statement"))
    }

    @Test
    fun overridesSyncByKeyAndGoInBackups() = runBlocking {
        monthly("YouTube Premium", 189.0)
        val key = state().suggested.single().key
        repo.confirm(key)
        assertEquals("sub:$key", db.string("SELECT syncId FROM subscription_overrides"))
        val snapshot = BackupArchive.parse(db.sql { BackupArchive.export(it, "test") })
        assertEquals(1, snapshot.tables["subscription_overrides"]?.size)
    }

    @Test
    fun aConfirmedPlanThatStopsChargingMovesToEnded() {
        val old = SubscriptionRepository.build(
            charges = (0 until 4).map { i ->
                DetectorCharge(i, null, "Old Plan", 200.0, "INR", LocalDate(2025, 1 + i, 5).toString(), "Entertainment", "expense")
            },
            overrides = listOf(SubscriptionOverride("INR|oldplan", SubscriptionStatus.CONFIRMED.id, updatedAt = "u")),
            today = LocalDate(2026, 1, 1)
        )
        assertEquals(1, old.ended.size)
        assertTrue(old.active.isEmpty())
    }
}
