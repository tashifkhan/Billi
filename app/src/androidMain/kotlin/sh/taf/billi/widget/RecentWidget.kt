package sh.taf.billi.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.text.FontWeight
import sh.taf.billi.R

/**
 * The latest transactions, as many as fit, each opening its own detail.
 * The add button in the header opens the add sheet.
 */
internal class RecentWidget : BilliWidget() {
    override val sizes = setOf(SIZE_2x2, SIZE_4x2, SIZE_4x3, DpSizes.TALL_5)
    override val previewSize = SIZE_4x3

    @Composable
    override fun Content(data: WidgetSnapshot, hidden: Boolean) {
        WidgetRoot(onClick = open(WidgetDeepLink.DEST_HOME)) {
            Stack {
                WidgetHeader(R.drawable.ic_widget_list, if (isWide) "Recent" else "", hidden) {
                    ShapeIcon(
                        R.drawable.ic_widget_add,
                        32.dp,
                        GlanceTheme.colors.primary,
                        GlanceTheme.colors.onPrimary,
                        description = "Add transaction",
                        onClick = open(WidgetDeepLink.DEST_ADD_TRANSACTION)
                    )
                    HGap(6.dp)
                }
                Gap(8.dp)
                if (data.recent.isEmpty()) {
                    Empty(R.drawable.ic_widget_list, "Nothing yet", "New transactions show here")
                    return@Stack
                }
                // Each row is about 46dp; fill what's there.
                val rows = ((LocalSize.current.height.value - 64) / 46).toInt().coerceIn(1, data.recent.size)
                data.recent.take(rows).forEachIndexed { i, tx ->
                    Item(topGap = if (i > 0) 4.dp else 0.dp) { TxRow(tx, data, hidden) }
                }
            }
        }
    }
}

@Composable
private fun TxRow(tx: WidgetTransaction, data: WidgetSnapshot, hidden: Boolean) {
    val modifier = GlanceModifier.fillMaxWidth().then(if (tx.id > 0) GlanceModifier.clickable(openTransaction(tx.id)) else GlanceModifier)
    Tile(LocalWidgetTones.current.high, modifier, radius = 14.dp, padding = 8.dp) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ShapeInitial(tx.title, 26.dp, hexColor(tx.colorHex), OnSwatch)
            HGap(8.dp)
            Column(modifier = GlanceModifier.defaultWeight()) {
                Label(tx.title, GlanceTheme.colors.onSurface, 13.sp, FontWeight.Bold)
                if (isWide) Label(tx.dayLabel, size = 11.sp, weight = FontWeight.Normal)
            }
            Money(
                (if (tx.isIncome) "+" else "−") + formatShortMoney(data.currency, tx.amount),
                hidden,
                if (tx.isIncome) Income else GlanceTheme.colors.onSurface,
                13.sp
            )
        }
    }
}

internal object DpSizes {
    val TALL_5 = androidx.compose.ui.unit.DpSize(200.dp, 300.dp)
}

class RecentWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RecentWidget()
}
