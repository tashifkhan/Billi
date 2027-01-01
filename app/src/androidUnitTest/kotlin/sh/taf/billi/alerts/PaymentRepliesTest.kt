package sh.taf.billi.alerts

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.ai.provider.LlmRequest
import sh.taf.billi.data.Account
import sh.taf.billi.data.Budget
import sh.taf.billi.data.Transaction
import sh.taf.billi.ingest.IngestFixture
import sh.taf.billi.testing.inMemoryDatabase
import java.io.File

/** A payment alert from arrival to change to undo, on a real database and real notifications. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class PaymentRepliesTest {
    private class FakeModel(var cloud: Boolean = false, var onDevice: Boolean = false, var reply: String? = null) : EditModel {
        val asked = mutableListOf<LlmRequest>()
        override suspend fun cloudReady() = cloud
        override suspend fun hasOnDevice() = onDevice
        override suspend fun complete(request: LlmRequest, onScreen: Boolean): String {
            asked += request
            return reply ?: error("No network")
        }
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val fixture = IngestFixture(inMemoryDatabase())
    private val model = FakeModel()
    private val alerts = fixture.alerts(context)
    private val started = mutableListOf<Pair<Int, String>>()
    private val replies = PaymentReplies(
        context, alerts, PaymentEditor(fixture.transactions, fixture.accounts, fixture.categories), PaymentEditReader(model),
        fixture.transactions, fixture.categories
    ) { id, text -> started += id to text }
    private val gpay = "com.google.android.apps.nbu.paisa.user"

    /** Google Pay always pays from the seeded bank account, unless a test says otherwise. */
    @Before
    fun link() = runBlocking {
        fixture.links.setLink(gpay, null, fixture.accounts.getAccountByName("Bank Account")!!.id)
    }

    @After
    fun tearDown() = fixture.db.close()

    /** ₹250 to Chaayos just now, saved and announced. */
    private suspend fun arrive(text: String = "₹250 paid to Chaayos"): Int {
        val result = fixture.ingestor.processNotification(gpay, text, System.currentTimeMillis())
        alerts.saved(result.transactionId!!)
        return result.transactionId!!.toInt()
    }

    private suspend fun row(id: Int): Transaction = fixture.transactions.getRawTransactionById(id)!!
    private suspend fun categoryOf(id: Int) = fixture.transactions.getTransactionById(id)!!.categoryName
    private fun posted(id: Int): Notification? =
        shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(PaymentAlerts.TAG, id)
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()
    private fun Notification.big() = extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
    private fun Notification.buttons() = actions.orEmpty().map { it.title.toString() }
    private fun Notification.chips() = actions.first { it.title == "Change" }.remoteInputs.single().choices.orEmpty().map { it.toString() }

    @Test
    fun theAlertSaysWhatWasPaidAndHidesItOnALockedScreen() = runBlocking {
        val id = arrive()
        val alert = posted(id)!!
        assertEquals("₹250 at Chaayos", alert.title())
        assertEquals("${categoryOf(id)} · Bank Account", alert.text())
        assertTrue(alert.big(), "₹250 on ${categoryOf(id)} this month" in alert.big())
        assertEquals(listOf("Change"), alert.buttons())
        assertEquals(3, alert.chips().size)
        assertFalse(categoryOf(id) in alert.chips())
        assertNotNull(alert.getLargeIcon())
        assertEquals(Notification.VISIBILITY_PRIVATE, alert.visibility)
        assertEquals("New transaction", alert.publicVersion.title())
    }

    @Test
    fun aBudgetShowsWhatIsLeft() = runBlocking {
        val category = fixture.db.categoryDao().getCategoryByName("Groceries", "expense")!!
        val today = java.util.Calendar.getInstance()
        fixture.db.budgetDao().insertBudget(
            Budget(categoryId = category.id, budgetAmount = 1000.0, month = today.get(java.util.Calendar.MONTH) + 1, year = today.get(java.util.Calendar.YEAR))
        )
        val id = arrive()
        replies.reply(id, "groceries")
        assertTrue(posted(id)!!.big(), "₹750 left of your ₹1,000 Groceries budget" in posted(id)!!.big())
    }

    @Test
    fun aSimpleReplyChangesThePaymentWithoutAModelAndCanBeUndone() = runBlocking {
        model.cloud = true
        val id = arrive()
        val before = row(id)

        replies.reply(id, "groceries, 450")

        assertEquals("Groceries", categoryOf(id))
        assertEquals(450.0, row(id).amount, 0.0)
        assertTrue("rules must leave it alone", row(id).setByHand(Transaction.CATEGORY))
        assertEquals("₹450 at Chaayos", posted(id)!!.title())
        assertEquals("Changed to Groceries, ₹450", posted(id)!!.text())
        assertEquals(listOf("Change", "Undo"), posted(id)!!.buttons())
        assertTrue(model.asked.isEmpty() && started.isEmpty())

        val undo = shadowOf(posted(id)!!.actions.last().actionIntent).savedIntent.getStringExtra(PaymentReplyReceiver.EXTRA_UNDO)!!
        replies.undo(id, undo)
        assertEquals(before, row(id).copy(syncStamp = before.syncStamp))
        assertEquals("Changed back", posted(id)!!.text())
    }

    @Test
    fun undoLeavesANewerChangeAlone() = runBlocking {
        val id = arrive()
        replies.reply(id, "450")
        val undo = shadowOf(posted(id)!!.actions.last().actionIntent).savedIntent.getStringExtra(PaymentReplyReceiver.EXTRA_UNDO)!!
        fixture.transactions.updateTransaction(row(id).copy(amount = 99.0, updatedAt = "2099-01-01T00:00:00"))
        replies.undo(id, undo)
        assertEquals(99.0, row(id).amount, 0.0)
    }

    @Test
    fun pickingTheAccountFromTheAlertClearsTheHoldingAccount() = runBlocking {
        fixture.accounts.insertAccount(
            Account(name = "SBI Savings", type = "Bank Account", openingBalance = 0.0, currentBalance = 0.0, icon = "x", color = "#A0C4FF", bankName = "SBI", accountLast4 = "9999")
        )
        fixture.links.setLink(gpay, null, null)
        val id = arrive()
        assertTrue(posted(id)!!.text(), "Which account paid?" in posted(id)!!.text())
        assertTrue("SBI Savings" in posted(id)!!.chips())

        replies.reply(id, "SBI Savings")

        assertEquals("SBI Savings", fixture.transactions.getTransactionById(id)!!.accountName)
        assertTrue(fixture.accounts.holdingAccounts.first().isEmpty())
        assertEquals(listOf("Change"), posted(id)!!.buttons())
    }

    @Test
    fun aHarderReplyGoesToTheCloudWithoutTheBanksMessage() = runBlocking {
        model.cloud = true
        model.reply = """{"note":"Lunch with Ali","category":"Food & Dining","amount":125,"title":"Chaayos"}"""
        val id = arrive("₹250 paid to Chaayos UPI Ref 998877665544")
        replies.reply(id, "half of it, was lunch with Ali")
        assertEquals(listOf(id to "half of it, was lunch with Ali"), started)
        assertTrue(posted(id)!!.text().startsWith("Reading"))

        replies.readWithCloud(id, started.single().second)

        assertEquals(125.0, row(id).amount, 0.0)
        assertEquals("Lunch with Ali", row(id).note)
        assertFalse("998877665544" in model.asked.single().prompt)
    }

    @Test
    fun aModelsBadAnswerChangesNothing() = runBlocking {
        model.cloud = true
        val id = arrive()
        val before = row(id)
        for (bad in listOf("""{"category":"Snacks","amount":10}""", """{"amount":-5}""", """{"date":"2999-01-01"}""", "{}", "sorry", null)) {
            model.reply = bad
            replies.readWithCloud(id, "do something")
            assertEquals(bad, before, row(id))
            assertTrue("Change" in posted(id)!!.buttons())
        }
    }

    @Test
    fun withOnlyGeminiNanoTheReplyWaitsForBilli() = runBlocking {
        model.onDevice = true
        model.reply = """{"note":"Lunch with Ali"}"""
        val id = arrive()
        replies.reply(id, "lunch with Ali")
        assertEquals(listOf("Finish in Billi", "Change"), posted(id)!!.buttons())
        assertTrue(model.asked.isEmpty())
        val open: Intent = shadowOf(posted(id)!!.actions.first().actionIntent).savedIntent
        assertFalse("the text stays out of the intent", open.extras!!.keySet().any { open.extras!!.get(it) == "lunch with Ali" })

        val done = replies.finishInApp(id) as PaymentReplies.Finished.Changed
        assertEquals("Note saved", done.line)
        assertEquals("Lunch with Ali", row(id).note)
        assertNull(posted(id))
        assertNull("runs once", replies.finishInApp(id))
    }

    @Test
    fun withNoModelTheAlertSaysWhatItCanRead() = runBlocking {
        val id = arrive()
        replies.reply(id, "lunch with Ali")
        assertTrue(posted(id)!!.text(), posted(id)!!.text().startsWith("Couldn't read \"lunch with Ali\""))
        replies.reply(id, "delete")
        assertTrue(posted(id)!!.text(), "delete it there" in posted(id)!!.text())
        assertFalse(row(id).isDeleted)
    }

    @Test
    fun theBanksSmsRedrawsAnAlertThatIsStillThere() = runBlocking {
        val id = arrive()
        fixture.transactions.updateTransaction(row(id).copy(merchantName = "Third Wave"))
        alerts.refresh(id.toLong())
        assertEquals("₹250 at Third Wave", posted(id)!!.title())
        alerts.cancel(id)
        alerts.refresh(id.toLong())
        assertNull(posted(id))
    }

    @Test
    fun aForeignChargeKeepsItsCurrency() {
        assertEquals("AED 24.50", PaymentAlertText.money(24.5, "AED", "₹"))
        assertEquals("₹1,200", PaymentAlertText.money(1200.0, "INR", "₹"))
    }

    /** ALERT_SHOTS_DIR=<dir> writes the icons, to look at. */
    @Test
    fun iconsAreDrawnForLogosAndCategories() = runBlocking {
        for (name in listOf("Swiggy", "Adobe", "GitHub", "Corner Shop")) {
            val id = arrive("₹250 paid to $name")
            val bitmap = (posted(id)!!.getLargeIcon()!!.loadDrawable(context) as BitmapDrawable).bitmap
            val colors = (0 until bitmap.width step 4).flatMap { x -> (0 until bitmap.height step 4).map { bitmap.getPixel(x, it) } }.toSet()
            assertTrue("$name is blank", colors.size > 2)
            System.getenv("ALERT_SHOTS_DIR")?.let { dir ->
                File(dir).apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            // Same amount, so the next one must not count as a repeat.
            fixture.transactions.updateTransaction(row(id).copy(amount = 1.0))
        }
    }
}
