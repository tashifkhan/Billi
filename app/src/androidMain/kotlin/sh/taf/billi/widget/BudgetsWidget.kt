package sh.taf.billi.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.text.FontWeight
import sh.taf.billi.R
import kotlin.math.roundToInt

/**
 * This month's budgets: one ring at 1x1 and 2x2, a list of bars from 4x2,
 * fullest first so the one about to run out is on top.
 */
internal class BudgetsWidget : BilliWidget() {
    override val sizes = setOf(SIZE_1x1, SIZE_2x1, SIZE_2x2, SIZE_4x2, SIZE_4x3)
    override val previewSize = SIZE_4x2

    @Composable
    override fun Content(data: WidgetSnapshot, hidden: Boolean) {
        val budgets = data.budgets
        WidgetRoot(onClick = open(WidgetDeepLink.DEST_BUDGETS), padding = if (isNarrow) 6.dp else 14.dp) {
            when {
                budgets.isEmpty() -> Empty(R.drawable.ic_widget_pie, "Budgets", "Set a budget to see it here")
                isNarrow -> TinyRing(budgets.first())
                isShort -> ShortBudget(budgets.first(), data, hidden)
                !isWide -> SquareRing(budgets.first(), data, hidden)
                else -> BudgetList(budgets, data, hidden)
            }
        }
    }
}

@Composable
private fun TinyRing(budget: WidgetBudget) {
    Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Ring(budget.fraction, 46.dp, 5.dp, GlanceTheme.colors.primary) {
            Label("${(budget.fraction * 100).roundToInt()}%", GlanceTheme.colors.onSurface, 12.sp, FontWeight.Bold)
        }
    }
}

@Composable
private fun ShortBudget(budget: WidgetBudget, data: WidgetSnapshot, hidden: Boolean) {
    FullWidthRow {
        Ring(budget.fraction, 40.dp, 5.dp, GlanceTheme.colors.primary) {
            Label("${(budget.fraction * 100).roundToInt()}", GlanceTheme.colors.onSurface, 11.sp, FontWeight.Bold)
        }
        HGap(10.dp)
        Column(modifier = GlanceModifier.defaultWeight()) {
            Label(budget.name, GlanceTheme.colors.onSurface, 14.sp, FontWeight.Bold)
            Money(leftText(budget, data), hidden, GlanceTheme.colors.onSurfaceVariant, 12.sp, FontWeight.Medium)
        }
    }
}

@Composable
private fun SquareRing(budget: WidgetBudget, data: WidgetSnapshot, hidden: Boolean) {
    Column(modifier = GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Ring(budget.fraction, 76.dp, 9.dp, GlanceTheme.colors.primary) {
            Label("${(budget.fraction * 100).roundToInt()}%", GlanceTheme.colors.onSurface, 18.sp, FontWeight.Bold)
        }
        Gap(6.dp)
        Label(budget.name, GlanceTheme.colors.onSurface, 13.sp, FontWeight.Bold)
        Money(leftText(budget, data), hidden, GlanceTheme.colors.onSurfaceVariant, 11.sp, FontWeight.Medium)
    }
}

@Composable
private fun BudgetList(budgets: List<WidgetBudget>, data: WidgetSnapshot, hidden: Boolean) {
    Stack {
        WidgetHeader(R.drawable.ic_widget_pie, "Budgets · ${data.monthName}", hidden)
        Gap(8.dp)
        // Each budget is about 38dp under a 40dp header.
        val rows = ((androidx.glance.LocalSize.current.height.value - 28 - 40) / 38).toInt().coerceIn(1, 6)
        val width = contentWidth()
        budgets.take(rows).forEachIndexed { i, budget ->
            Item(topGap = if (i > 0) 8.dp else 0.dp) {
                FullWidthRow {
                    Label(budget.name, GlanceTheme.colors.onSurface, 13.sp, FontWeight.Bold)
                    Column(modifier = GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) {
                        Money(leftText(budget, data), hidden, if (budget.left < 0) GlanceTheme.colors.error else GlanceTheme.colors.onSurfaceVariant, 12.sp, FontWeight.Medium)
                    }
                }
                Gap(4.dp)
                Bar(budget.fraction, width, hexColor(budget.colorHex, GlanceTheme.colors.primary), height = 8.dp)
            }
        }
    }
}

private fun leftText(budget: WidgetBudget, data: WidgetSnapshot): String =
    if (budget.left >= 0) "${formatShortMoney(data.currency, budget.left)} left"
    else "${formatShortMoney(data.currency, -budget.left)} over"

/** What a widget says before there's anything to show. */
@Composable
internal fun Empty(icon: Int, title: String, hint: String) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!isShort) {
            ShapeIcon(icon, 40.dp, GlanceTheme.colors.primaryContainer, GlanceTheme.colors.onPrimaryContainer)
            Gap(6.dp)
        }
        Label(title, GlanceTheme.colors.onSurface, 13.sp, FontWeight.Bold)
        if (!isNarrow) Label(hint, size = 11.sp, weight = FontWeight.Normal)
    }
}

class BudgetsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BudgetsWidget()
}
