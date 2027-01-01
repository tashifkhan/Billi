package sh.taf.billi.ui.quickadd

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import sh.taf.billi.platform.formatDate
import sh.taf.billi.platform.nowMillis
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.BilliTheme
import java.io.File

/** The AI draft as an editable receipt. DRAFT_SHOTS_DIR writes pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class DraftReceiptTest {

    @get:Rule
    val compose = createComposeRule()

    private val categories = listOf(
        Category(id = 1, name = "Food & Dining", type = "expense", color = "#F2A65A", icon = "restaurant"),
        Category(id = 2, name = "Salary", type = "income", color = "#7CC8A4", icon = "payments")
    )
    private val accounts = listOf(Account(id = 1, name = "Bank Account", type = "Bank Account", openingBalance = 0.0, currentBalance = 0.0, icon = "account_balance", color = "#9DC1F8"))
    private val draft = AiDraftRow(
        key = 1, selected = true, type = "expense", amountText = "240", title = "Corner Cafe", note = "Two chais and a bun",
        date = formatDate(nowMillis(), "yyyy-MM-dd", machine = true), time = "19:18", categoryId = 1, accountId = 1, origin = "receipt.jpg"
    )
    private var state by mutableStateOf(AiAddUiState())

    private fun show(vararg rows: AiDraftRow, dark: Boolean = false) {
        state = AiAddUiState(note = "Tea and a bun at the corner cafe, 240", reviewing = true, rows = rows.toList())
        compose.setContent {
            BilliTheme(darkTheme = dark, palette = BilliPalette.fromId("billi")) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                        AiAddFlow(
                            state = state, onCancel = {}, form = {},
                            heading = { AiReviewHeading(it, onBack = {}, onSelectAll = {}) },
                            review = {
                                AiReviewStep(
                                    state = it, categories = categories, accounts = accounts, currency = "₹",
                                    onUpdate = { new -> state = state.copy(rows = state.rows.map { old -> if (old.key == new.key) new else old }) },
                                    onRemove = { key -> state = state.copy(rows = state.rows.filter { old -> old.key != key }) },
                                    onRefine = {}, onSave = {}
                                )
                            }
                        )
                    }
                }
            }
        }
        // The card waits for the heading before it rises in.
        compose.mainClock.advanceTimeBy(1500)
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val dir = System.getenv("DRAFT_SHOTS_DIR")?.takeIf { it.isNotBlank() } ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir).apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun everythingOnTheReceiptCanBeChanged() {
        show(draft)
        shot("single")
        compose.onNodeWithContentDescription("Title").performTextReplacement("Chai Point")
        compose.onNodeWithContentDescription("Amount").performTextReplacement("1250.50")
        compose.onNodeWithContentDescription("Amount").performTextReplacement("12x")
        assertEquals("Chai Point", state.rows[0].title)
        assertEquals("1250.50", state.rows[0].amountText)
        compose.onNodeWithText("Expense").performClick()
        shot("income")
        compose.onNodeWithText("Received from").assertIsDisplayed()
        assertEquals("income", state.rows[0].type)
        assertEquals(2, state.rows[0].categoryId)
    }

    @Test
    fun aLikelyDuplicateIsLeftOutUntilAsked() {
        show(draft.copy(selected = false, duplicateNote = "Corner Cafe · Today"), dark = true)
        shot("duplicate-dark")
        compose.onNodeWithText("Nothing picked").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Add anyway").performScrollTo().performClick()
        compose.onNodeWithText("Save transaction").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Leave out").performScrollTo().performClick()
        assertFalse(state.rows[0].selected)
    }

    @Test
    fun severalDraftsFoldToSlips() {
        show(
            draft, draft.copy(key = 2, title = "A very long shop name that will not fit", amountText = "123456.75", selected = false, duplicateNote = "Shop · Today"),
            draft.copy(key = 3, title = "Salary", type = "income", categoryId = 2, amountText = "85000"), draft.copy(key = 4, title = "", amountText = "")
        )
        shot("several")
        compose.onNodeWithText("Corner Cafe").performClick()
        shot("several-open")
        compose.onNodeWithText("Done").performScrollTo().performClick()
        compose.onNodeWithText("Done").assertDoesNotExist()
        compose.onNodeWithContentDescription("Include Corner Cafe").performScrollTo().performClick()
        assertFalse(state.rows[0].selected)
    }

    @Test
    fun theDescriptionOpensInPlace() {
        show(draft)
        compose.onNodeWithText("Two chais and a bun").performScrollTo().performClick()
        shot("note")
        compose.onNodeWithContentDescription("Bold").assertIsDisplayed()
    }

    @Test
    fun aDraftWithGapsSaysWhatIsMissing() {
        show(draft.copy(title = "", amountText = "", categoryId = null, note = "", type = "expense"))
        shot("gaps")
        compose.onNodeWithText("Billi couldn't find an amount. Type it in.").assertIsDisplayed()
        compose.onNodeWithText("Pick one").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.5f)
    fun aSmallPhoneWithLargeTextKeepsItAllInView() {
        show(draft.copy(amountText = "12345678.90", title = "A very long shop name that will not fit"))
        shot("small-large-text")
        compose.onNodeWithText("7:18 PM").performScrollTo().assertIsDisplayed()
    }
}
