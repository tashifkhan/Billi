package sh.taf.billi.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.ui.debts.split.computeBill
import sh.taf.billi.ui.theme.BilliPalette
import java.io.File

/**
 * Renders every widget at every size it allows, light and dark, from demo
 * data, to build/widget-shots. Also writes the picker preview PNGs older
 * launchers show. Off by default; run with:
 *
 * WIDGET_SHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*WidgetShotsTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class WidgetShotsTest {
    private val out = File(System.getenv("WIDGET_SHOTS_DIR") ?: "build/widget-shots")

    private val widgets = mapOf(
        "balance" to BalanceWidget(),
        "spending" to SpendingWidget(),
        "budgets" to BudgetsWidget(),
        "categories" to CategoriesWidget(),
        "debts" to DebtsWidget(),
        "recent" to RecentWidget(),
        "cards" to CardsWidget(),
        "quick_actions" to QuickActionsWidget()
    )

    private val sizes = listOf(
        "1x1" to DpSize(72.dp, 72.dp),
        "2x1" to DpSize(150.dp, 72.dp),
        "4x1" to DpSize(320.dp, 72.dp),
        "2x2" to DpSize(150.dp, 150.dp),
        "4x2" to DpSize(320.dp, 150.dp),
        "4x3" to DpSize(320.dp, 236.dp),
        "4x4" to DpSize(320.dp, 320.dp)
    )

    @Test
    fun renderAll() {
        assumeTrue(System.getenv("WIDGET_SHOTS") != null)
        out.mkdirs()
        for (dark in listOf(false, true)) {
            RuntimeEnvironment.setQualifiers(if (dark) "+night" else "+notnight")
            val context = ApplicationProvider.getApplicationContext<Context>()
            val data = demoSnapshot(BilliPalette.Billi)
            for ((name, widget) in widgets) {
                val min = widget.sizes.minOf { it.width.value } to widget.sizes.minOf { it.height.value }
                for ((label, size) in sizes) {
                    if (size.width.value < min.first || size.height.value < min.second) continue
                    val bitmap = render(context, widget, data, size, dark)
                    File(out, "$name-$label-${if (dark) "dark" else "light"}.png").outputStream().use {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                if (!dark) {
                    // The picker preview for launchers before Android 15, at the default size, no wallpaper.
                    val preview = render(context, widget, data, widget.previewSize.scaledUp(), dark = false, wallpaper = false)
                    File(out, "widget_preview_$name.png").outputStream().use { preview.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        }
    }

    @Test
    fun renderPdfs() {
        assumeTrue(System.getenv("WIDGET_SHOTS") != null)
        out.mkdirs()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val omar = sh.taf.billi.ui.debts.split.SplitPerson(1, "Omar")
        val radhika = sh.taf.billi.ui.debts.split.SplitPerson(2, "Radhika")
        val plan = sh.taf.billi.ui.debts.split.SplitPlan(
            people = listOf(omar, radhika),
            mode = sh.taf.billi.ui.debts.split.SplitMode.ITEMS,
            items = listOf(
                sh.taf.billi.ui.debts.split.BillItem("Margherita pizza", "650", setOf(omar.key, sh.taf.billi.ui.debts.split.SplitPlan.ME_KEY)),
                sh.taf.billi.ui.debts.split.BillItem("Paneer tikka", "420", setOf(radhika.key, sh.taf.billi.ui.debts.split.SplitPlan.ME_KEY)),
                sh.taf.billi.ui.debts.split.BillItem("Cold coffee x3", "540", setOf(omar.key, radhika.key, sh.taf.billi.ui.debts.split.SplitPlan.ME_KEY))
            )
        )
        val outcome = plan.computeBill(1800.0, null)
        val receipt = sh.taf.billi.export.splitReceipt("Dinner at Toit", "2026-11-28T21:00:00", "₹", 1800.0, plan, outcome)
        save(sh.taf.billi.export.AndroidReceiptRenderer.bitmap(context, receipt, sh.taf.billi.ui.theme.BadgeShape.Cookie9, 2.5f), "pdf-receipt-items.png")

        fun e(id: Int, amount: Double, date: String, note: String) =
            sh.taf.billi.data.DebtEntry(id = id, personId = 1, amount = amount, note = note, entryDate = date, createdAt = date)
        val statement = sh.taf.billi.export.debtStatement(
            "Omar", "₹",
            listOf(
                e(1, 2000.0, "2026-10-25T10:00:00", "Concert tickets"),
                e(2, 800.0, "2026-11-02T10:00:00", "Dinner at Toit, his share"),
                e(3, -1500.0, "2026-11-10T10:00:00", "UPI"),
                e(4, 450.0, "2026-11-18T10:00:00", "Cab to airport"),
                e(5, 4840.0, "2026-11-25T10:00:00", "Goa flights")
            )
        )
        save(sh.taf.billi.export.AndroidDebtStatementRenderer.bitmap(context, statement, sh.taf.billi.ui.theme.BadgeShape.Cookie9, 2.5f), "pdf-statement.png")
    }

    private fun save(bitmap: Bitmap, name: String) {
        File(out, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** The breakpoint sizes are minimums; previews look better at a typical cell size. */
    private fun DpSize.scaledUp() = DpSize((width.value * 1.5f).dp, (height.value * 1.3f).dp)

    private fun render(context: Context, widget: BilliWidget, data: WidgetSnapshot, size: DpSize, dark: Boolean, wallpaper: Boolean = true): Bitmap = runBlocking {
        val result = GlanceRemoteViews().compose(context, size) { widget.Render(context, data, hidden = false) }
        val density = context.resources.displayMetrics.density
        val w = (size.width.value * density).toInt()
        val h = (size.height.value * density).toInt()
        val pad = if (wallpaper) (12 * density).toInt() else 0
        val parent = FrameLayout(context)
        val view = result.remoteViews.apply(context, parent)
        parent.addView(view, FrameLayout.LayoutParams(w, h))
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w + pad * 2, h + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (wallpaper) {
            val colors = if (dark) intArrayOf(0xFF1B2330.toInt(), 0xFF3A2430.toInt()) else intArrayOf(0xFFB9D3E8.toInt(), 0xFFE9C9B5.toInt())
            canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), colors[0], colors[1], Shader.TileMode.CLAMP) })
        }
        canvas.translate(pad.toFloat(), pad.toFloat())
        parent.draw(canvas)
        bitmap
    }
}
