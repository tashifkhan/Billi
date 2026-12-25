package sh.taf.billi.ingest

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.SubscriptionEvidence
import sh.taf.billi.data.repository.SubscriptionRepository
import sh.taf.billi.ingest.IngestResult.Outcome
import sh.taf.billi.testing.inMemoryDatabase

/** SBI Card texts twice for one autopay charge. Billi keeps one row, and it shows up as a subscription. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutopayPairTest {

    private val fixture = IngestFixture(inMemoryDatabase())
    private val db = fixture.db
    private val ingestor = fixture.ingestor
    private val sender = "JD-SBICRD-S"
    private val at = System.currentTimeMillis() - 86_400_000L

    private val debit = "Transaction Successful! Rs.1,499.00 has been debited to your SBI Credit Card XX1234 against recurring e-mandate registered by you at merchant site. Details: Merchant: EXAMPLESTREAMSUB SiHub ID: AbCdEF1GhI Trxn. Ref. No.: 123456789012345 Date: 05-Nov-2026. Time: 10:20:30 Manage E-mandate at www.sbicard.com/emandates or call us at 18000000000 for any grievances. TnC apply"
    private val noOtp = "Trxn. of Rs.1,499.00 done on your credit card ending 1234 without effecting add'nl factor of authentication mandated by RBI, at EXAMPLESTREAMSUB on 5 Nov 26 . If this Trxn. wasn't done by you, click https://sbicard.com/DisputeRaise - SBI Card"
    private val secondDebit = debit.replace("123456789012345", "123456789011499")

    @After
    fun tearDown() = db.close()

    private suspend fun rows(): List<Transaction> =
        db.transactionDao().getAllTransactions().first().map { db.transactionDao().getRawTransactionById(it.id)!! }

    private suspend fun send(vararg bodies: String) = bodies.mapIndexed { i, body ->
        ingestor.processSms(sender, body, at + i * 2_000L).outcome
    }

    @Test
    fun oneRowWhicheverTextComesFirst() = runBlocking {
        assertEquals(listOf(Outcome.SAVED, Outcome.DUPLICATE), send(debit, noOtp))
        val row = rows().single()
        assertEquals(1499.0, row.amount, 0.001)
        assertEquals("123456789012345", row.reference)
        assertEquals("1234", row.accountNumber)
        assertEquals("Credit Card", fixture.accounts.getAccountById(row.accountId)!!.type)
    }

    @Test
    fun theDebitTextFillsInTheReferenceWhenItComesSecond() = runBlocking {
        assertEquals(listOf(Outcome.SAVED, Outcome.MERGED), send(noOtp, debit))
        assertEquals("123456789012345", rows().single().reference)
        // A full rescan of the inbox adds nothing.
        assertEquals(listOf(Outcome.DUPLICATE, Outcome.DUPLICATE), send(noOtp, debit))
        assertEquals(1, rows().size)
    }

    @Test
    fun twoChargesAtOnePriceStayTwoRows() = runBlocking {
        for (order in listOf(listOf(debit, noOtp, secondDebit, noOtp + " "), listOf(noOtp, debit, noOtp + " ", secondDebit), listOf(noOtp, noOtp + " ", debit, secondDebit))) {
            val f = IngestFixture(inMemoryDatabase())
            order.forEachIndexed { i, body -> f.ingestor.processSms(sender, body, at + i * 2_000L) }
            assertEquals(2, f.db.transactionDao().getAllTransactions().first().size)
            f.db.close()
        }
    }

    /** What a phone on 2.1.2 has: the model read both texts and each became a row. */
    private suspend fun savedTwice(edit: (String, Transaction) -> Transaction = { _, t -> t }) {
        send(debit)
        val first = rows().single()
        db.transactionDao().updateTransaction(edit("debit", first))
        db.transactionDao().insertTransaction(
            edit("noOtp", first.copy(id = 0, syncId = null, reference = null, smsBody = noOtp, transactionHash = "older-row"))
        )
        assertEquals(2, rows().size)
    }

    @Test
    fun rowsAlreadySavedTwiceAreCleanedUpOnce() = runBlocking {
        savedTwice()
        assertEquals(1, fixture.writer.removeAutopayTwins())
        assertEquals("123456789012345", rows().single().reference)
        assertEquals(0, fixture.writer.removeAutopayTwins())
        val account = fixture.accounts.getAccountById(rows().single().accountId)!!
        assertEquals(-1499.0, account.currentBalance, 0.001)
    }

    @Test
    fun cleanupKeepsTheRowTheUserEdited() = runBlocking {
        savedTwice { which, t -> if (which == "noOtp") t.copy(note = "Team plan", updatedAt = "2099-01-01T00:00:00") else t }
        assertEquals(1, fixture.writer.removeAutopayTwins())
        assertEquals("Team plan", rows().single().note)
    }

    @Test
    fun cleanupLeavesAPairWithBothRowsEdited() = runBlocking {
        savedTwice { _, t -> t.copy(updatedAt = "2099-01-01T00:00:00") }
        assertEquals(0, fixture.writer.removeAutopayTwins())
        assertEquals(2, rows().size)
    }

    @Test
    fun oneAutopayChargeIsSuggestedAsASubscription() = runBlocking {
        send(debit, noOtp)
        val item = SubscriptionRepository(db).state.first().suggested.single()
        assertEquals(SubscriptionEvidence.AUTOPAY, item.detected.evidence)
        assertEquals(1499.0, item.amount, 0.001)
        assertTrue(item.detected.charges.size == 1)
    }
}
