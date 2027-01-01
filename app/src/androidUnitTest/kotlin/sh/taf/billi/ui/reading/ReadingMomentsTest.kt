package sh.taf.billi.ui.reading

import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.ui.debts.split.SplitItemsEditor
import sh.taf.billi.ui.debts.split.SplitMode
import sh.taf.billi.ui.debts.split.SplitPlan
import sh.taf.billi.ui.debts.split.compute
import sh.taf.billi.ui.onboarding.SmsStep
import sh.taf.billi.ui.sms.SmsPermissions
import sh.taf.billi.ui.statement.StatementExtractingContent
import sh.taf.billi.ui.statement.StatementSuccessContent
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.BilliTheme
import java.io.File

/** The reading print and its pen on the screens outside the add sheet. READING_SHOTS_DIR writes pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ReadingMomentsTest {

    @get:Rule
    val compose = createComposeRule()

    private fun show(content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BilliTheme(darkTheme = false, palette = BilliPalette.fromId("billi")) {
                Surface(Modifier.fillMaxSize()) { Column(Modifier.padding(16.dp)) { content() } }
            }
        }
    }

    private fun at(millis: Long, name: String) {
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
        val dir = System.getenv("READING_SHOTS_DIR") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir).apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aStatementShowsItsPageAndProgress() {
        show { StatementExtractingContent(2, 5, 1, 2, "HDFC-Dec.pdf", null, {}) }
        at(2200, "statement")
        compose.onNodeWithText("Extracting transactions…").assertIsDisplayed()
        compose.onNodeWithText("File 1 of 2 · chunk 2 of 5").assertIsDisplayed()
    }

    @Test
    fun importedCountsRunUpToTheRealNumbers() {
        show { StatementSuccessContent(imported = 42, duplicates = 3, skipped = 1, onDone = {}, onImportAnother = {}) }
        at(600, "imported-0")
        assertEquals(0, compose.onAllNodesWithText("42").fetchSemanticsNodes().size)
        at(2000, "imported-1")
        for (number in listOf("42", "3", "1")) compose.onNodeWithText(number).assertIsDisplayed()
    }

    @Test
    fun aScannedBillIsReadInTheSplitEditor() {
        val plan = SplitPlan(mode = SplitMode.ITEMS)
        show {
            SplitItemsEditor(
                plan = plan, outcome = plan.compute(null), currency = "₹", scanning = true,
                onPlanChange = {}, onTakePhoto = {}, onChoosePhoto = {}
            )
        }
        at(2600, "split")
        compose.onNodeWithText("Reading the bill…").assertIsDisplayed()
    }

    @Test
    fun setupMarksTheAlertThenShowsThePayment() {
        val none = object : SmsPermissions {
            override val hasReadSms = false
            override val hasReceiveSms = false
            override val hasNotifications = false
            override fun request() = Unit
        }
        show { SmsStep(none) }
        at(1300, "setup-0")
        at(2000, "setup-1")
        compose.onNodeWithText("Chaayos").assertIsDisplayed()
        compose.onNodeWithText("Fill it in from bank SMS").assertIsDisplayed()
    }

    @Test
    fun withAnimationsOffEverythingIsThereAtOnce() {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            show { StatementSuccessContent(imported = 42, duplicates = 3, skipped = 1, onDone = {}, onImportAnother = {}) }
            at(32, "still")
            compose.onNodeWithText("42").assertIsDisplayed()
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }
}
