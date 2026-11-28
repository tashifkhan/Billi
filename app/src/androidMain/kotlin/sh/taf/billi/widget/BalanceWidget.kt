package sh.taf.billi.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.layout.size
import androidx.glance.layout.height
import androidx.glance.background
import androidx.glance.appwidget.cornerRadius
import androidx.glance.LocalSize
import androidx.glance.ImageProvider
import androidx.glance.Image
import androidx.glance.ColorFilter
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.unit.ColorProvider
import sh.taf.billi.R

/**
 * Total balance, from a single row at 2x1 up to the month's income and
 * spending and the top accounts at 4x3.
 */
internal class BalanceWidget : BilliWidget() {
    override val sizes = setOf(SIZE_2x1, SIZE_4x1, SIZE_2x2, SIZE_4x2, SIZE_4x3)
    override val previewSize = SIZE_4x2

    @Composable
    override fun Content(data: WidgetSnapshot, hidden: Boolean) {
        WidgetRoot(onClick = open(WidgetDeepLink.DEST_HOME)) {
            when {
                isShort -> ShortBalance(data, hidden)
                !isWide -> SquareBalance(data, hidden)
                else -> WideBalance(data, hidden)
            }
        }
    }
}

/** 2x1 and 4x1: the total, and income and spending beside it when there's room. */
@Composable
private fun ShortBalance(data: WidgetSnapshot, hidden: Boolean) {
    FullWidthRow {
        if (isWide) {
            ShapeIcon(R.drawable.ic_widget_wallet, 40.dp, GlanceTheme.colors.primaryContainer, GlanceTheme.colors.onPrimaryContainer)
            HGap(10.dp)
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            Label("Balance", size = 11.sp)
            Money(formatShortMoney(data.currency, data.totalBalance), hidden, GlanceTheme.colors.onSurface, 19.sp)
        }
        if (isWide) {
            Column(horizontalAlignment = Alignment.End) {
                Money("+" + formatShortMoney(data.currency, data.monthIncome), hidden, Income, 12.sp, FontWeight.Medium)
                Money("−" + formatShortMoney(data.currency, data.monthExpense), hidden, Expense, 12.sp, FontWeight.Medium)
            }
            HGap(10.dp)
        }
        EyeButton(hidden, 28.dp)
    }
}

/** 2x2: the total, then this month in and out as two pills. */
@Composable
private fun SquareBalance(data: WidgetSnapshot, hidden: Boolean) {
    Stack {
        FullWidthRow {
            Label("Balance", modifier = GlanceModifier.defaultWeight())
            EyeButton(hidden)
        }
        Gap(4.dp)
        Money(formatShortMoney(data.currency, data.totalBalance), hidden, GlanceTheme.colors.onSurface, 28.sp)
        Column(modifier = GlanceModifier.defaultWeight()) {}
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            FlowPill(null, "+" + formatShortMoney(data.currency, data.monthIncome), hidden, IncomeContainer, OnIncomeContainer, GlanceModifier.defaultWeight())
            HGap(6.dp)
            FlowPill(null, "−" + formatShortMoney(data.currency, data.monthExpense), hidden, ExpenseContainer, OnExpenseContainer, GlanceModifier.defaultWeight())
        }
    }
}

/** An arrow and an amount on a tonal pill: this month in, or out. */
@Composable
private fun FlowPill(icon: Int?, amount: String, hidden: Boolean, container: ColorProvider, content: ColorProvider, modifier: GlanceModifier) {
    Row(
        modifier = modifier.height(34.dp).background(container).cornerRadius(17.dp).padding(horizontal = if (icon == null) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = if (icon == null) Alignment.CenterHorizontally else Alignment.Start
    ) {
        if (icon != null) {
            Image(ImageProvider(icon), null, colorFilter = ColorFilter.tint(content), modifier = GlanceModifier.size(14.dp))
            HGap(4.dp)
        }
        Money(amount, hidden, content, if (icon == null) 12.sp else 13.sp)
    }
}

/** 4x2 and up: a hero card with the total beside in and out; accounts under it when tall. */
@Composable
private fun WideBalance(data: WidgetSnapshot, hidden: Boolean) {
    Stack {
        WidgetHeader(R.drawable.ic_widget_wallet, "Total balance", hidden)
        Gap(6.dp)
        val hero = if (isTall) GlanceModifier.fillMaxWidth().height(92.dp) else GlanceModifier.fillMaxWidth().defaultWeight()
        Row(modifier = hero) {
            val tones = LocalWidgetTones.current
            Tile(tones.hero, GlanceModifier.defaultWeight().fillMaxHeight(), radius = 18.dp, padding = 12.dp) {
                Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
                    Label(data.monthName, tones.onHero, 11.sp)
                    Money(formatShortMoney(data.currency, data.totalBalance), hidden, tones.onHero, 26.sp)
                }
            }
            HGap(6.dp)
            Column(modifier = GlanceModifier.defaultWeight().fillMaxHeight()) {
                FlowPill(R.drawable.ic_widget_trending_up, formatShortMoney(data.currency, data.monthIncome), hidden, IncomeContainer, OnIncomeContainer, GlanceModifier.fillMaxWidth().defaultWeight())
                Gap(6.dp)
                FlowPill(R.drawable.ic_widget_trending_down, formatShortMoney(data.currency, data.monthExpense), hidden, ExpenseContainer, OnExpenseContainer, GlanceModifier.fillMaxWidth().defaultWeight())
            }
        }
        if (isTall && data.accounts.isNotEmpty()) {
            Gap(6.dp)
            // Each account row is about 32dp; show as many as fit.
            val rows = ((LocalSize.current.height.value - 28 - 32 - 98 - 6) / 32).toInt().coerceIn(1, 4)
            data.accounts.take(rows).forEach { account ->
                Row(modifier = GlanceModifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShapeInitial(account.name, 22.dp, hexColor(account.colorHex), OnSwatch)
                    HGap(8.dp)
                    Label(account.name, GlanceTheme.colors.onSurface, 13.sp, FontWeight.Normal, GlanceModifier.defaultWeight())
                    Money(formatWidgetMoney(data.currency, account.balance), hidden, GlanceTheme.colors.onSurface, 13.sp)
                }
            }
        }
    }
}

class BalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BalanceWidget()
}
