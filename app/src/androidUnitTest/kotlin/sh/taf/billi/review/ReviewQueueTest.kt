package sh.taf.billi.review

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import sh.taf.billi.data.Account
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.UnrecognizedSms
import sh.taf.billi.ingest.IngestFixture
import sh.taf.billi.platform.SharedPrefsSettingsStore
import sh.taf.billi.testing.inMemoryDatabase

/** What lands in the review, and what answering does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewQueueTest {
    private val fixture = IngestFixture(inMemoryDatabase())
    private val store = SharedPrefsSettingsStore(
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("review_test", Context.MODE_PRIVATE)
    ).also { it.edit().putString(ReviewPrefs.SINCE, "2026-12-01T00:00:00").commit() }
    private val queue = ReviewQueue(fixture.approval, fixture.transactions, fixture.accounts, fixture.categories, fixture.inbox, ReviewPrefs(store))
    private val bank: Int = runBlocking {
        fixture.accounts.insertAccount(
            Account(name = "Canara", type = "Bank Account", openingBalance = 0.0, currentBalance = 0.0, icon = "account_balance", color = "#A0C4FF")
        ).toInt()
    }

    @After
    fun tearDown() = fixture.db.close()

    private fun items() = runBlocking { queue.items.first() }
    private fun payment() = items().single() as ReviewItem.Payment
    private fun row(id: Int) = runBlocking { fixture.transactions.getRawTransactionById(id)!! }
    private fun category(name: String) = runBlocking { fixture.categories.findOrCreateCategory(name, "expense") }

    private fun save(
        name: String?,
        category: String = "Other",
        date: String = "2026-12-20T10:00:00",
        source: String = "sms",
        edited: String = ""
    ): Int = runBlocking {
        fixture.transactions.insertTransaction(
            Transaction(
                amount = 250.0, type = "expense", categoryId = category(category), accountId = bank, note = "",
                transactionDate = date, createdAt = date, updatedAt = date, merchantName = name,
                smsSender = "JK-CANBNK-S", source = source, manualFields = edited
            )
        ).toInt()
    }

    private fun message(body: String): UnrecognizedSms = runBlocking {
        val sms = UnrecognizedSms(sender = "JK-SHOPCO-S", body = body, bodyHash = body, timestamp = 1_798_000_000_000, createdAt = "2026-12-20T10:00:00")
        sms.copy(id = fixture.inbox.insertUnrecognizedSms(sms).toInt())
    }

    @Test
    fun onlyUnclearNewImportsAreAskedAbout() {
        save("Ramesh")
        save("Unknown Merchant", category = "Groceries")
        save("Swiggy", category = "Food & Dining")
        save("Old shop", date = "2026-11-30T23:59:59")
        save("Typed in", source = "manual")
        save("Chose Other", edited = Transaction.CATEGORY)
        val asked = items().map { it as ReviewItem.Payment }
        assertEquals(setOf("Ramesh" to (false to true), "Unknown Merchant" to (true to false)),
            asked.map { it.transaction.merchantName to (it.needsName to it.needsCategory) }.toSet())
    }

    @Test
    fun aRuleThatSaysOtherIsNotAskedAbout() {
        runBlocking { fixture.categories.rules.saveCategory("Ramesh", "Other", "expense") }
        save("Ramesh")
        assertTrue(items().isEmpty())
    }

    @Test
    fun keepingOtherIsNotAskedAgain() = runBlocking {
        val id = save("Ramesh")
        assertNull(queue.settle(payment(), ReviewQueue.PaymentAnswer()))
        assertTrue(items().isEmpty())
        assertEquals(category("Other"), row(id).categoryId)
    }

    @Test
    fun theAnswerIsSavedAndARuleOnlyWhenAsked() = runBlocking {
        val id = save("Unknown Merchant")
        assertNull(queue.settle(payment(), ReviewQueue.PaymentAnswer(name = " Ramesh ", categoryId = category("Groceries"))))
        assertEquals("Ramesh", row(id).merchantName)
        assertEquals(category("Groceries"), row(id).categoryId)
        assertTrue(items().isEmpty())
        assertTrue(fixture.categories.rules.rules.first().isEmpty())

        save("Ramesh")
        assertNotNull(queue.settle(payment(), ReviewQueue.PaymentAnswer(categoryId = category("Groceries"), alwaysCategory = true)))
        assertEquals("Groceries", fixture.categories.rules.rules.first().single().setCategoryName)
    }

    @Test
    fun aPaymentAppPaymentAsksForEverythingOnOneCard() = runBlocking {
        fixture.ingestor.processNotification("com.google.android.apps.nbu.paisa.user", "₹250 paid to Ramesh Kumar", 1_798_000_000_000)
        val item = payment()
        assertNotNull(item.awaiting)
        assertTrue(item.needsCategory)
        queue.settle(item, ReviewQueue.PaymentAnswer(categoryId = category("Groceries"), accountId = bank))
        assertTrue(items().isEmpty())
        assertEquals(bank, row(item.transaction.id).accountId)
        assertEquals(category("Groceries"), row(item.transaction.id).categoryId)
    }

    @Test
    fun anUnreadMessageBecomesAPaymentOnce() = runBlocking {
        val sms = message("Rs.1,250.50 paid at SHOPCO. Avl Bal Rs 9,000")
        assertEquals(sms.id, (items().single() as ReviewItem.Message).sms.id)
        assertTrue(queue.addPayment(sms, 1250.5, "expense", "Shopco", null, bank))
        // Saved under Other, but the user has seen it, so it doesn't come back.
        assertTrue(items().isEmpty())
        val saved = fixture.transactions.allTransactions.first().single()
        assertEquals(1250.5, saved.amount, 0.001)
        assertEquals("sms", saved.source)
        assertFalse(queue.addPayment(sms, 1250.5, "expense", "Shopco", null, bank))
        assertEquals(1, fixture.transactions.allTransactions.first().size)
        // The next message from that sender starts on the same account, and knows about this payment.
        val again = message("Rs 1250.50 spent, SHOPCO")
        assertEquals(bank, queue.suggestedAccount(ReviewItem.Message(again)))
        assertEquals(saved.id, queue.alreadySaved(again, 1250.5, "expense")?.id)
    }

    @Test
    fun aSkippedMessageIsListedUnderOtherAndStillAskedAbout() = runBlocking {
        val sms = message("Rs.1,250.50 paid at SHOPCO. Avl Bal Rs 9,000")
        val before = items().single().key
        assertTrue(queue.keepAsOther(sms, 1250.5, "expense"))

        val listed = fixture.transactions.allTransactions.first().single()
        assertEquals("Other" to "Account not set", listed.categoryName to listed.accountName)
        assertEquals("JK-SHOPCO-S", listed.note)
        // Same item to the review, now with everything to fill in, though it's older than the review.
        store.edit().putString(ReviewPrefs.SINCE, "2030-01-01T00:00:00").commit()
        val item = payment()
        assertEquals(before, item.key)
        assertTrue(item.awaiting != null && item.needsName && item.needsCategory)
        assertEquals(listOf("Canara"), fixture.accounts.allAccounts.first().map { it.name }.filter { it == "Canara" || it == "JK-SHOPCO-S" })

        queue.settle(item, ReviewQueue.PaymentAnswer(name = "Shopco", categoryId = category("Groceries"), accountId = bank))
        assertTrue(items().isEmpty())
        val sorted = fixture.transactions.allTransactions.first().single()
        assertEquals(listOf("Shopco", "Groceries", "Canara", ""), listOf(sorted.merchantName, sorted.categoryName, sorted.accountName, sorted.note))
    }

    @Test
    fun aSkippedMessageIsNotSavedTwiceOrWithoutAnAmount() = runBlocking {
        val noAmount = message("Payment received, thank you")
        assertFalse(queue.keepAsOther(noAmount, null, "income"))
        queue.dismiss(listOf(noAmount))

        val first = message("Rs 250 paid at SHOPCO")
        assertTrue(queue.addPayment(first, 250.0, "expense", "Shopco", null, bank))
        // The shop's own text about the payment that's already here.
        val again = message("Thanks for paying Rs 250")
        assertFalse(queue.keepAsOther(again, 250.0, "expense"))
        assertEquals(1, fixture.transactions.allTransactions.first().size)
        assertEquals(again.id, (items().single() as ReviewItem.Message).sms.id)
    }

    @Test
    fun aSkippedPaymentStaysInTheListUnderOther() = runBlocking {
        save("Ramesh")
        assertEquals("Other", fixture.transactions.allTransactions.first().single().categoryName)
        assertTrue(payment().needsCategory)
    }

    @Test
    fun dismissingSavesNothing() = runBlocking {
        val sms = listOf(message("Rs 10 paid one"), message("Rs 20 paid two"))
        assertEquals(2, items().size)
        queue.dismiss(sms)
        assertTrue(items().isEmpty())
        assertTrue(fixture.transactions.allTransactions.first().isEmpty())
    }

    @Test
    fun startsFromTheFirstTimeItRuns() {
        store.edit().remove(ReviewPrefs.SINCE).commit()
        val since = ReviewPrefs(store).since
        assertEquals(since, ReviewPrefs(store).since)
        assertTrue(since > "2026-12-20T10:00:00")
    }

    @Test
    fun guessesSkipBalancesAndReadTheFirstDirection() {
        assertEquals("1250.50", MessageGuess.amount("Avl Bal Rs 9,000. Rs.1,250.50 paid at SHOPCO"))
        assertEquals("500", MessageGuess.amount("INR 500 debited, available balance: INR 20,000"))
        assertNull(MessageGuess.amount("Available limit is Rs 20,000"))
        assertEquals("expense", MessageGuess.type("Rs 500 debited from a/c 12 and credited to RAMESH"))
        assertEquals("income", MessageGuess.type("Rs 500 credited to your a/c by NEFT"))
    }
}
