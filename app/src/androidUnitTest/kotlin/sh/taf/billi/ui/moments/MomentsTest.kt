package sh.taf.billi.ui.moments

import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.data.Budget
import sh.taf.billi.data.DebtEntry
import sh.taf.billi.data.DebtPerson
import sh.taf.billi.data.DebtPersonBalance
import sh.taf.billi.ui.budgets.BudgetCard
import sh.taf.billi.ui.components.EmptyState
import sh.taf.billi.ui.components.charts.BarChart
import sh.taf.billi.ui.components.charts.CalendarHeatmap
import sh.taf.billi.ui.components.charts.ChartEntry
import sh.taf.billi.ui.components.charts.DonutChart
import sh.taf.billi.ui.components.charts.GroupedBarChart
import sh.taf.billi.ui.components.charts.LineChart
import sh.taf.billi.ui.debts.DebtPersonScreen
import sh.taf.billi.ui.home.BalanceCard
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.BilliTheme
import java.io.File

/** The small scenes and pen marks around the app. MOMENT_SHOTS_DIR writes pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class MomentsTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var moments: Moments

    private fun show(dark: Boolean = false, hideMoney: Boolean = false, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BilliTheme(darkTheme = dark, palette = BilliPalette.fromId("billi")) {
                Surface(Modifier.fillMaxSize()) {
                    MomentHost(hideMoney) {
                        moments = LocalMoments.current
                        content()
                    }
                }
            }
        }
    }

    private fun at(millis: Long, name: String) {
        // Let a state change from outside reach the composition before the clock moves.
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
        val dir = System.getenv("MOMENT_SHOTS_DIR") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir).apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun play(moment: Moment, name: String, dark: Boolean = false) {
        var taps = 0
        show(dark) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(14) { Button(onClick = { taps++ }) { Text("Row $it of the list behind") } }
            }
        }
        compose.runOnIdle { moments.show(moment) }
        listOf(450L, 250, 130, 60, 50, 400, 200).forEachIndexed { i, step -> at(step, "$name-$i") }
        // The list under the scene still takes taps.
        assertNotNull(moments.playing)
        compose.onNodeWithText("Row 7 of the list behind").performClick()
        assertEquals(1, taps)
        at(2500, "$name-end")
        assertNull(moments.playing)
    }

    @Test
    fun aSavedPaymentGoesIntoTheWallet() = play(Moment.Tucked("Chaayos", "₹250.00"), "tucked")

    @Test
    fun incomeBringsCoins() = play(Moment.Tucked("Salary", "₹85,000.00", coins = true), "coins", dark = true)

    @Test
    fun hiddenBalancesStayHiddenOnTheSlip() {
        fun amounts() = compose.onAllNodesWithText("₹250.00", useUnmergedTree = true).fetchSemanticsNodes().size
        show(hideMoney = true) { }
        compose.runOnIdle { moments.show(Moment.Tucked("Chaayos", "₹250.00")) }
        at(450, "masked")
        assertNotNull(moments.playing)
        assertEquals(0, amounts())
    }

    @Test
    fun aDeletedPaymentIsTornUp() {
        show { }
        compose.runOnIdle { moments.show(Moment.Torn("Chaayos", "₹250.00")) }
        listOf(450L, 400, 160, 160).forEachIndexed { i, step -> at(step, "torn-$i") }
        at(1500, "torn-end")
        assertNull(moments.playing)
    }

    @Test
    fun withAnimationsOffNothingPlays() {
        val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            show { }
            compose.runOnIdle { moments.show(Moment.Tucked("Chaayos", "₹250.00")) }
            at(100, "still")
            assertNull(moments.playing)
        } finally {
            Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test
    fun billiCoversItsEyesWhenBalancesHide() {
        var hidden by mutableStateOf(false)
        show {
            Column(Modifier.padding(16.dp)) {
                BalanceCard(
                    currency = "₹", totalBalance = 42_350.0, income = 85_000.0, expense = 31_200.0,
                    balancesHidden = hidden, onToggleBalancesHidden = { hidden = !hidden }
                )
            }
        }
        at(600, "peek-0")
        compose.runOnIdle { hidden = true }
        at(700, "peek-1")
        at(1800, "peek-2")
        compose.runOnIdle { hidden = false }
        at(700, "peek-3")
    }

    @Test
    fun settlingUpStampsThePage() {
        val person = DebtPerson(id = 1, name = "Radhika", createdAt = "")
        var balance by mutableStateOf(640.0)
        show {
            DebtPersonScreen(
                entry = DebtPersonBalance(person, balance, 2, "2026-12-20T10:00:00"),
                entries = listOf(DebtEntry(id = 1, personId = 1, amount = 640.0, note = "Dinner", entryDate = "2026-12-20T10:00:00", createdAt = "")),
                currency = "₹", onBack = {}, onAddEntry = { _, _ -> }, onUpdateEntry = { _, _, _, _ -> }, onDeleteEntry = {},
                onOpenTransaction = {}, onSettle = {}, onRename = {}, onDelete = {}
            )
        }
        at(600, "stamp-0")
        compose.onNodeWithText("Radhika owes you").assertIsDisplayed()
        compose.runOnIdle { balance = 0.0 }
        at(340, "stamp-1")
        at(900, "stamp-2")
        compose.onNodeWithText("You're even").assertIsDisplayed()
    }

    @Test
    fun chartsDrawThemselves() {
        val days = (1..30).map { "$it" }
        show {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LineChart(
                    days, days.mapIndexed { i, _ -> if (i < 20) i * i * 3.0 else null }, days.mapIndexed { i, _ -> i * 50.0 },
                    Color(0xFFDC781B), Color(0xFF7CC8A4)
                )
                DonutChart(
                    listOf(ChartEntry("Food", 50.0, Color(0xFFDC781B)), ChartEntry("Travel", 30.0, Color(0xFF7CC8A4)), ChartEntry("Bills", 20.0, Color(0xFF8EC3E6))),
                    "₹100", "spent"
                )
                BarChart(days.mapIndexed { i, d -> ChartEntry(d, (i * 7 % 11).toDouble(), Color.Unspecified) })
                GroupedBarChart(listOf("Oct", "Nov", "Dec"), listOf(4.0, 6.0, 5.0), listOf(3.0, 2.0, 6.0), Color(0xFF7CC8A4), Color(0xFFDC781B))
            }
        }
        at(350, "charts-0")
        at(300, "charts-1")
        at(900, "charts-2")
    }

    @Test
    fun penMarksAndTheHeatmap() {
        show {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BudgetCard(Budget(id = 1, categoryId = null, budgetAmount = 5000.0, month = 12, year = 2026), "Food", 6240.0, "₹")
                CalendarHeatmap(List(31) { (it * 13 % 17).toDouble() }, firstDayOffset = 2)
                EmptyState("Nobody owes anything", "Add someone with +")
            }
        }
        at(420, "marks-0")
        at(2200, "marks-1")
        compose.onNodeWithText("Nobody owes anything").assertIsDisplayed()
    }
}
