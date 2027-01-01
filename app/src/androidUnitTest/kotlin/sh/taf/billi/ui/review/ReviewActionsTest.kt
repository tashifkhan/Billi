package sh.taf.billi.ui.review

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.data.UnrecognizedSms
import sh.taf.billi.ui.format.formatMoneyAmount
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.BilliTheme
import java.io.File

/** M3's rules for the review's buttons: 56dp high, labels never cut short, and a press widens the button. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class ReviewActionsTest {
    @get:Rule
    val compose = createComposeRule()

    private val message = listOf(
        ReviewAction("Skip") {}, ReviewAction("Dismiss") {}, ReviewAction("Add", primary = true, icon = Icons.Rounded.Add) {}
    )
    private val payment = listOf(ReviewAction("Skip") {}, ReviewAction("Pick an account", primary = true, icon = Icons.Rounded.Check) {})
    private var actions by mutableStateOf(message)
    private var fontScale by mutableStateOf(1f)

    private fun show() = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
            BilliTheme(darkTheme = false, palette = BilliPalette.fromId("billi")) { Surface { ReviewActions(actions) } }
        }
    }

    private fun width(label: String) = compose.onNodeWithText(label).getUnclippedBoundsInRoot().width

    /** Buttons don't overlap and each label sits inside its own. Returns where the row ends. */
    private fun assertLabelsFit(row: List<ReviewAction>, whenText: String): Dp {
        var end = 0.dp
        row.forEach { action ->
            val button = compose.onNodeWithText(action.label).assertHeightIsAtLeast(56.dp).getUnclippedBoundsInRoot()
            val label = compose.onNodeWithText(action.label, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("${action.label} overlaps $whenText", button.left >= end)
            assertTrue("${action.label} is cut $whenText", label.left >= button.left + 6.dp && label.right <= button.right - 6.dp)
            end = button.right
        }
        return end
    }

    @Test
    fun everyLabelFitsOnASmallPhone() {
        show()
        for (scale in listOf(1f, 1.15f, 1.3f, 1.5f)) for (row in listOf(message, payment)) {
            fontScale = scale
            actions = row
            compose.waitForIdle()
            val end = assertLabelsFit(row, "at $scale")
            assertTrue("the row is too wide at $scale: $end", end <= 360.dp - 15.dp)
        }
    }

    @Test
    fun aPressWidensTheButtonAndItsNeighboursGiveWay() {
        show()
        val dismiss = width("Dismiss")
        val add = width("Add")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Dismiss").performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(400)
        assertTrue(width("Dismiss") > dismiss)
        assertTrue(width("Add") < add)
        assertLabelsFit(message, "while Dismiss is pressed")
        shot("14-pressed")
        compose.onNodeWithText("Dismiss").performTouchInput { up() }
    }

    /** A long SMS with large text on a small phone: every part is still there, and nothing overlaps. */
    @Test
    fun aLongMessageStillFitsItsPage() {
        val body = "Dear Customer, Rs.12,34,567.00 has been debited from your a/c XX9999 towards NEFT to SHOPCO RETAIL INDIA " +
            "PRIVATE LIMITED, ref 000123456789. Avl Bal Rs 9,000. Not you? Call 1800 000 000 now."
        for (scale in listOf(1f, 1.5f)) {
            fontScale = scale
            if (scale == 1f) compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(2f, fontScale)) {
                    BilliTheme(darkTheme = false, palette = BilliPalette.fromId("billi")) {
                        Surface {
                            MessageCard(
                                UnrecognizedSms(1, "JK-SHOPCO-S", body, "h", 1_798_000_000_000, createdAt = ""),
                                accounts = emptyList(), categories = emptyList(), currency = "₹", behind = 2, messagesLeft = 2,
                                suggestAccount = { null }, alreadySaved = { _, _ -> null }, onAdd = { _, _, _, _, _ -> },
                                onSkip = { _, _ -> }, onDismiss = {}, onDismissAll = {}
                            )
                        }
                    }
                }
            }
            compose.waitForIdle()
            var end = (-1).dp
            for (text in listOf("JK-SHOPCO-S", body, formatMoneyAmount("₹", 1_234_567.0), "Is this a payment?", "Dismiss all 2 messages")) {
                val bounds = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
                assertTrue("$text is squashed at $scale", bounds.height >= 16.dp)
                assertTrue("$text overlaps at $scale", bounds.top >= end - 1.dp)
                end = bounds.bottom
            }
            shot("15-long-${(scale * 10).toInt()}", tall = true)
        }
    }

    private fun shot(name: String, tall: Boolean = false) {
        val dir = System.getenv("REVIEW_SHOTS_DIR") ?: return
        compose.runOnUiThread {
            val view = WindowInspector.getGlobalWindowViews().last { it.width > 0 }
            val bitmap = Bitmap.createBitmap(view.width, if (tall) view.height else 200, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(dir).resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
