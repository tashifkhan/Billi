package sh.taf.billi.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.mp.KoinPlatform
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.data.Account
import sh.taf.billi.data.AppDatabase
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.nowIso
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.testing.exec
import sh.taf.billi.ingest.TransactionIngestor
import sh.taf.billi.notifications.NotificationImportService
import sh.taf.billi.ui.app.FullScreenHost
import sh.taf.billi.ui.app.LocalShellState
import sh.taf.billi.ui.app.rememberShellState
import sh.taf.billi.ui.home.RecordsScreen
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.BilliTheme
import java.io.File

/** From Home's count to every payment having an account. REVIEW_SHOTS_DIR=<dir> writes a picture per step. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class PaymentReviewFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val koin get() = KoinPlatform.getKoin()
    private val gpay = "com.google.android.apps.nbu.paisa.user"

    @Before
    fun seed() = runBlocking {
        koin.get<AppDatabase>().exec("DELETE FROM transactions")
        koin.get<AppDatabase>().exec("DELETE FROM unrecognized_sms")
        koin.get<NotificationImportService>().setLink(gpay, null, null)
        val accounts: AccountRepository = koin.get()
        if (accounts.getAccountByName("SBI Savings") == null) {
            accounts.insertAccount(
                Account(name = "SBI Savings", type = "Bank Account", openingBalance = 0.0, currentBalance = 0.0, icon = "account_balance", color = "#A0C4FF", bankName = "SBI", accountLast4 = "9999")
            )
        }
        val now = System.currentTimeMillis()
        listOf("₹250 paid to Swiggy", "₹120 paid to Chaayos", "₹90 paid to Uber").forEachIndexed { i, text ->
            assertTrue(koin.get<TransactionIngestor>().processNotification(gpay, text, now - i * 3_600_000L).needsAccount)
        }
    }

    private fun shot(name: String) {
        val dir = System.getenv("REVIEW_SHOTS_DIR") ?: return
        compose.runOnUiThread {
            val view = WindowInspector.getGlobalWindowViews().last { it.width > 0 }
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(dir).apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun until(what: String, done: () -> Boolean) {
        repeat(200) {
            compose.mainClock.advanceTimeBy(50)
            compose.waitForIdle()
            if (done()) return
            Thread.sleep(20)
        }
        throw AssertionError("Never happened: $what")
    }

    private fun waitFor(text: String) = until(text) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun waitForBadge(label: String) =
        until(label) { compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isNotEmpty() }
    private fun settle() = repeat(12) { compose.mainClock.advanceTimeBy(100); compose.waitForIdle() }
    private fun accountsUsed() = runBlocking {
        koin.get<TransactionRepository>().allTransactions.first().associate { it.merchantName to it.accountName }
    }

    private fun flow(dark: Boolean) = compose.setContent {
        BilliTheme(darkTheme = dark, palette = BilliPalette.fromId("billi")) {
            Surface {
                val shell = rememberShellState()
                CompositionLocalProvider(LocalShellState provides shell) {
                    if (shell.topScreen == null) RecordsScreen() else FullScreenHost(shell.topScreen!!, shell) {}
                }
            }
        }
    }

    @Test
    fun eachPaymentIsAskedAboutAndASkippedOneStays() {
        flow(dark = false)
        waitForBadge("3 to review")
        settle(); shot("1-home")
        compose.onNodeWithContentDescription("3 to review").performClick()

        waitFor("Swiggy")
        compose.onNodeWithText("Pick an account").assertIsNotEnabled()
        settle(); shot("2-first")
        compose.onNodeWithText("SBI Savings").performScrollTo().performClick()
        waitFor("Save")
        compose.onNodeWithText("Save").performClick()

        // The last pick is offered, but nothing moves until it's confirmed.
        waitFor("Chaayos")
        waitFor("Save")
        settle(); shot("3-suggested")
        assertEquals("Account not set", accountsUsed()["Chaayos"])
        compose.onNodeWithText("Skip").performClick()

        waitFor("Uber"); settle()
        waitFor("Save")
        compose.onNodeWithText("Save").performClick()
        waitFor("1 left for later")
        compose.onNodeWithText("Payments sorted").assertExists()
        settle(); shot("4-later")
        assertEquals(mapOf("Swiggy" to "SBI Savings", "Chaayos" to "Account not set", "Uber" to "SBI Savings"), accountsUsed())

        compose.onNodeWithText("Done").performClick()
        waitForBadge("1 to review")
    }

    @Test
    fun alwaysClearsTheRest() {
        flow(dark = true)
        waitForBadge("3 to review")
        settle(); shot("5-home-dark")
        compose.onNodeWithContentDescription("3 to review").performClick()
        waitFor("Swiggy")
        compose.onNodeWithText("SBI Savings").performScrollTo().performClick()
        compose.onNodeWithText("Always use for Google Pay").performScrollTo().performClick()
        settle(); shot("6-always-dark")
        compose.onNodeWithText("Save").performClick()
        waitFor("All done")
        settle(); shot("7-done")
        assertEquals(setOf("SBI Savings"), accountsUsed().values.toSet())
    }

    /** An SMS payment filed under Other, then a message from a sender Billi doesn't know. */
    @Test
    fun smsPaymentsAndUnreadMessagesAreReviewedToo() {
        runBlocking {
            koin.get<AppDatabase>().exec("DELETE FROM transactions")
            val transactions = koin.get<TransactionRepository>()
            val account = koin.get<AccountRepository>().getAccountByName("SBI Savings")!!.id
            // After the review's start, which is when this test first asks for it.
            val soon = nowIso().take(10) + "T23:59:59"
            transactions.insertTransaction(
                Transaction(
                    amount = 340.0, type = "expense", categoryId = koin.get<CategoryRepository>().findOrCreateCategory("Other", "expense"),
                    accountId = account, note = "", transactionDate = soon, createdAt = soon, updatedAt = soon, merchantName = "Ramesh Kumar",
                    smsBody = "Rs.340.00 debited from a/c XX9999 to RAMESH KUMAR via UPI", smsSender = "AD-SBIUPI-S", source = "sms"
                )
            )
            koin.get<TransactionIngestor>().processSms("JK-SHOPCO-S", "Rs.1,250.50 paid at SHOPCO Indiranagar. Thank you.", System.currentTimeMillis())
        }
        flow(dark = false)
        waitForBadge("2 to review")
        settle(); shot("8-home-two")
        compose.onNodeWithContentDescription("2 to review").performClick()

        waitFor("Ramesh Kumar")
        waitFor("Keep as is")
        settle(); shot("9-category")
        compose.onNodeWithText("Other").performScrollTo().performClick()
        waitFor("Groceries")
        compose.onNodeWithText("Groceries").performScrollTo().performClick()
        waitFor("Save")
        waitFor("Always put “Ramesh Kumar” in Groceries")
        settle(); shot("10-category-picked")
        compose.onNodeWithText("Save").performClick()

        waitFor("JK-SHOPCO-S")
        settle(); shot("11-message")
        compose.onNodeWithText("Add").performClick()
        waitFor("1250.50")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Name").performScrollTo().performTextInput("Shopco")
        compose.onNodeWithText("SBI Savings").performScrollTo().performClick()
        settle(); shot("12-message-form")
        compose.onNodeWithText("Save").performClick()
        waitFor("All done")
        assertEquals(mapOf("Ramesh Kumar" to "SBI Savings", "Shopco" to "SBI Savings"), accountsUsed())
    }

    @Test
    fun messagesCanBeDismissedTogether() {
        runBlocking {
            koin.get<AppDatabase>().exec("DELETE FROM transactions")
            repeat(3) { koin.get<TransactionIngestor>().processSms("JK-SHOPCO-S", "Rs.${it + 1}0 paid at SHOPCO", System.currentTimeMillis()) }
        }
        flow(dark = true)
        waitForBadge("3 to review")
        compose.onNodeWithContentDescription("3 to review").performClick()
        waitFor("Dismiss all 3 messages")
        settle(); shot("13-messages-dark")
        compose.onNodeWithText("Dismiss all 3 messages").performScrollTo().performClick()
        waitFor("Dismiss 3 messages?")
        compose.onAllNodesWithText("Dismiss").onLast().performClick()
        waitFor("All done")
        compose.onNodeWithText("Messages dismissed").assertExists()
        settle(); shot("16-dismissed")
        assertTrue(accountsUsed().isEmpty())
    }

    /** Skipping everything: nothing is lost from the list, and the review doesn't ask twice in one visit. */
    @Test
    fun skippedMessagesShowInTheListUnderOther() {
        runBlocking {
            koin.get<AppDatabase>().exec("DELETE FROM transactions")
            listOf("Rs.1,250.50 paid at SHOPCO", "Rs.99 paid at CORNER").forEach {
                koin.get<TransactionIngestor>().processSms("JK-SHOPCO-S", it, System.currentTimeMillis())
            }
        }
        flow(dark = false)
        waitForBadge("2 to review")
        compose.onNodeWithContentDescription("2 to review").performClick()
        waitFor("1 of 2")
        waitFor("Skip keeps it in your list under Other.")
        settle(); shot("17-skip-hint")
        compose.onNodeWithText("Skip").performClick()
        waitFor("2 of 2"); settle()
        compose.onNodeWithText("Skip").performClick()
        waitFor("2 left for later")
        settle()
        compose.onNodeWithText("Done").performClick()
        waitForBadge("2 to review")
        settle(); shot("18-skipped-in-list")
        val listed = runBlocking { koin.get<TransactionRepository>().allTransactions.first() }
        assertEquals(setOf(1250.5, 99.0), listed.map { it.amount }.toSet())
        assertEquals(setOf("Other"), listed.map { it.categoryName }.toSet())

        // Next time it's a payment with everything to fill in.
        compose.onNodeWithContentDescription("2 to review").performClick()
        waitFor("Fill in the gaps")
        settle(); shot("19-skipped-later")
    }
}
