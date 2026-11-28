package sh.taf.billi.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import sh.taf.billi.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * This month's spending, how it compares with last month by the same day,
 * and the month so far as a line over last month's.
 */
internal class SpendingWidget : BilliWidget() {
    override val sizes = setOf(SIZE_2x1, SIZE_4x1, SIZE_2x2, SIZE_4x2, SIZE_4x3)
    override val previewSize = SIZE_4x2

    @Composable
    override fun Content(data: WidgetSnapshot, hidden: Boolean) {
        WidgetRoot(onClick = open(WidgetDeepLink.DEST_ANALYTICS)) {
            if (isShort) ShortSpending(data, hidden) else TallSpending(data, hidden)
        }
    }
}

@Composable
private fun ShortSpending(data: WidgetSnapshot, hidden: Boolean) {
    FullWidthRow {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Label(if (isWide) "Spent in ${data.monthName}" else "Spent", size = 11.sp)
            Money(formatShortMoney(data.currency, data.monthExpense), hidden, GlanceTheme.colors.onSurface, 19.sp)
        }
        if (isWide) {
            Sparkline(data.spendByDay, data.lastMonthByDay, 84.dp, 36.dp)
            HGap(10.dp)
        }
        Delta(data, compact = true)
    }
}

@Composable
private fun TallSpending(data: WidgetSnapshot, hidden: Boolean) {
    Stack {
        if (isWide) {
            WidgetHeader(R.drawable.ic_widget_chart, "Spent in ${data.monthName}", hidden)
        } else {
            FullWidthRow {
                Label("Spent · ${data.monthName.take(3)}", modifier = GlanceModifier.defaultWeight())
                EyeButton(hidden)
            }
        }
        Gap(6.dp)
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Money(
                    if (isWide) formatWidgetMoney(data.currency, data.monthExpense) else formatShortMoney(data.currency, data.monthExpense),
                    hidden,
                    GlanceTheme.colors.onSurface,
                    if (isWide) 30.sp else 26.sp
                )
            }
            if (isWide) Delta(data, compact = false)
        }
        if (!isWide) {
            Gap(2.dp)
            Delta(data, compact = true)
        }
        Column(modifier = GlanceModifier.defaultWeight()) {}
        val chartHeight = if (isTall) 72.dp else 32.dp
        Sparkline(data.spendByDay, data.lastMonthByDay, contentWidth(), chartHeight)
        if (isTall) {
            Gap(6.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Legend("This month", GlanceTheme.colors.primary)
                HGap(12.dp)
                Legend("Last month", GlanceTheme.colors.outline)
            }
        }
    }
}

/** "12% less than last month" in green, or more in red. */
@Composable
private fun Delta(data: WidgetSnapshot, compact: Boolean) {
    val last = data.lastMonthToDate
    if (last <= 0.0) {
        Chip(if (compact) "New" else "Nothing last month", LocalWidgetTones.current.highest, GlanceTheme.colors.onSurfaceVariant)
        return
    }
    val change = (data.monthExpense - last) / last
    val percent = abs(change * 100).roundToInt()
    val less = change <= 0
    val text = when {
        compact -> "${if (less) "↓" else "↑"} $percent%"
        percent == 0 -> "Same as last month"
        else -> "$percent% ${if (less) "less" else "more"} than last month"
    }
    Chip(
        text,
        if (less) GlanceTheme.colors.secondaryContainer else GlanceTheme.colors.errorContainer,
        if (less) GlanceTheme.colors.onSecondaryContainer else GlanceTheme.colors.onErrorContainer
    )
}

@Composable
private fun Legend(label: String, color: androidx.glance.unit.ColorProvider) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Bar(1f, 12.dp, color, height = 4.dp)
        HGap(6.dp)
        Label(label, size = 11.sp)
    }
}

class SpendingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SpendingWidget()
}
