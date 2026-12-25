package sh.taf.billi.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.inspector.WindowInspector
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import sh.taf.billi.core.AppNavigator
import sh.taf.billi.data.AppDatabase
import sh.taf.billi.data.IconRef
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.repository.RuleRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.testing.exec
import sh.taf.billi.ui.components.LocalMerchantIcons
import sh.taf.billi.ui.components.MerchantIcons
import sh.taf.billi.ui.rules.RulePromptDialog
import sh.taf.billi.ui.rules.RulesScreen
import sh.taf.billi.ui.rules.squareIcon
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.BilliTheme
import sh.taf.billi.ui.transaction.TransactionDetailScreen
import java.io.File

/**
 * Smart rules through the real screens, on the app's own Koin graph and
 * database. Set RULE_SHOTS_DIR to also write a picture of each step.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class RulesFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private val koin get() = KoinPlatform.getKoin()
    private val db: AppDatabase get() = koin.get()
    private val rules: RuleRepository get() = koin.get()

    @Before
    fun seed() = runBlocking {
        // The app's database outlives one test.
        db.exec("DELETE FROM rules")
        db.exec("DELETE FROM transactions")
        val transactions: TransactionRepository = koin.get()
        val category = db.categoryDao().getCategoryByName("Other", "expense")!!.id
        for ((i, amount) in listOf(49.0, 49.0, 160.0).withIndex()) {
            transactions.insertTransaction(
                Transaction(
                    amount = amount, type = "expense", categoryId = category, accountId = 1, note = "Google Play",
                    transactionDate = "2026-1${i % 2 + 1}-0${i + 1}T10:00:00", createdAt = "c", updatedAt = "c",
                    merchantName = "Google Play", source = "sms", smsBody = "Paid"
                )
            )
        }
    }

    private fun show(dark: Boolean = false, content: @Composable () -> Unit) = compose.setContent {
        val all by rules.rules.collectAsState(emptyList())
        val images by rules.images.collectAsState(emptyList())
        BilliTheme(darkTheme = dark, palette = BilliPalette.fromId("billi")) {
            CompositionLocalProvider(LocalMerchantIcons provides MerchantIcons(all, images)) {
                Surface { content() }
                RulePromptDialog()
            }
        }
    }

    private fun shot(name: String) {
        val dir = System.getenv("RULE_SHOTS_DIR") ?: return
        compose.waitForIdle()
        // Dialogs and sheets are windows of their own, which captureToImage doesn't see.
        compose.runOnUiThread {
            WindowInspector.getGlobalWindowViews().filter { it.width > 0 }.forEachIndexed { i, view ->
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                File(dir).apply { mkdirs() }.resolve(if (i == 0) "$name.png" else "$name-over$i.png")
                    .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    /** Room answers on its own threads and view models on the main looper, which only waitForIdle runs. */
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
    private fun type(field: String, text: String) = compose.onNode(hasSetTextAction() and hasText(field)).performScrollTo().performTextInput(text)
    private fun names() = runBlocking { db.transactionDao().getAllTransactions().first().map { it.merchantName to it.amount }.sortedBy { it.second } }

    @Test
    fun aNewRuleAsksBeforeTouchingPastPayments() {
        show { RulesScreen(onBack = {}) }
        waitFor("No rules yet")
        shot("1-empty")
        compose.onNodeWithContentDescription("New rule").performClick()
        type("Merchant", "Google Play")
        compose.onNodeWithText("Exactly").performScrollTo().performClick()
        type("Amount", "49")
        type("Rename to", "Snapchat+")
        waitFor("Fits 2 payments you already have")
        shot("2-editor")
        compose.onNodeWithText("Fits 2 payments you already have").performScrollTo()
        shot("3-editor-preview")
        compose.onNodeWithText("Save rule").performClick()

        waitFor("Change past payments too?")
        shot("4-ask")
        assertTrue("saving alone must not change anything", names().all { it.first == "Google Play" })

        compose.onNodeWithText("Change 2 payments").performClick()
        until("rename") { names().any { it.first == "Snapchat+" } }
        assertEquals(listOf("Snapchat+" to 49.0, "Snapchat+" to 49.0, "Google Play" to 160.0), names())
        waitFor("Rename to Snapchat+")
        shot("5-list")
    }

    @Test
    fun onlyNewOnesLeavesThePastAlone() {
        show(dark = true) { RulesScreen(onBack = {}) }
        waitFor("No rules yet")
        compose.onNodeWithContentDescription("New rule").performClick()
        type("Merchant", "Google Play")
        type("Rename to", "Play Store")
        waitFor("Fits 3 payments you already have")
        shot("6-editor-dark")
        compose.onNodeWithText("Save rule").performClick()
        waitFor("Only new ones")
        compose.onNodeWithText("Only new ones").performClick()
        waitFor("Rename to Play Store")
        assertTrue(names().all { it.first == "Google Play" })
    }

    @Test
    fun anIconPickedOnAPaymentShowsThere() {
        val id = runBlocking { db.transactionDao().getAllTransactions().first().first().id }
        koin.get<AppNavigator>().openTransaction(id)
        show { TransactionDetailScreen(onBack = {}) }
        waitFor("Make a rule")
        shot("7-payment")
        compose.onNode(SemanticsMatcher("click label is Change icon") {
            it.config.getOrNull(SemanticsActions.OnClick)?.label == "Change icon"
        }).performClick()
        waitFor("Choose an icon")
        shot("8-icons")
        compose.onNode(hasSetTextAction() and hasText("Search logos and symbols")).performTextInput("snapchat")
        compose.onNodeWithContentDescription("snapchat").performClick()
        until("icon rule") { runBlocking { rules.rules.first() }.isNotEmpty() }
        val rule = runBlocking { rules.rules.first() }.single()
        assertEquals("Google Play", rule.merchantText)
        assertEquals(IconRef.Brand("snapchat").encode(), rule.setIcon)
        shot("9-payment-icon")
    }

    @Test
    fun anImportedPictureIsCroppedToASmallSquare() {
        // A wide picture: green in the middle, red at both ends, which the crop drops.
        val wide = Bitmap.createBitmap(900, 300, Bitmap.Config.ARGB_8888)
        wide.eraseColor(Color.RED)
        Canvas(wide).drawRect(300f, 0f, 600f, 300f, Paint().apply { color = Color.GREEN })
        val bytes = squareIcon(wide)
        assertTrue("${bytes.size} bytes", bytes.size < 64 * 1024)
        val icon = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertEquals(192 to 192, icon.width to icon.height)
        for (x in listOf(8, 96, 183)) {
            val pixel = icon.getPixel(x, 96)
            assertTrue(Color.green(pixel) > 200 && Color.red(pixel) < 60)
        }
    }
}
