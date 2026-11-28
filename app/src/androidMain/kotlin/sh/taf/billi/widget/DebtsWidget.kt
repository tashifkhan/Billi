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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.text.FontWeight
import androidx.glance.unit.ColorProvider
import sh.taf.billi.R
import kotlin.math.abs

/**
 * What people owe you and what you owe them; from 4x3, who, with their
 * badges in the Appearance shape.
 */
internal class DebtsWidget : BilliWidget() {
    override val sizes = setOf(SIZE_2x1, SIZE_4x1, SIZE_2x2, SIZE_4x2, SIZE_4x3)
    override val previewSize = SIZE_4x2

    @Composable
    override fun Content(data: WidgetSnapshot, hidden: Boolean) {
        WidgetRoot(onClick = open(WidgetDeepLink.DEST_DEBTS)) {
            when {
                isShort -> ShortDebts(data, hidden)
                else -> TallDebts(data, hidden)
            }
        }
    }
}

@Composable
private fun ShortDebts(data: WidgetSnapshot, hidden: Boolean) {
    FullWidthRow {
        Column(modifier = GlanceModifier.defaultWeight()) {
            Label("Owed to you", size = 11.sp)
            Money(formatShortMoney(data.currency, data.owedToMe), hidden, Income, 19.sp)
        }
        if (isWide) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                Label("You owe", size = 11.sp)
                Money(formatShortMoney(data.currency, data.iOwe), hidden, Expense, 19.sp)
            }
        }
        EyeButton(hidden, 28.dp)
    }
}

@Composable
private fun TallDebts(data: WidgetSnapshot, hidden: Boolean) {
    if (!isWide) {
        SquareDebts(data, hidden)
        return
    }
    Stack {
        WidgetHeader(R.drawable.ic_widget_people, "Debts", hidden)
        Gap(8.dp)
        val tiles = GlanceModifier.fillMaxWidth().then(if (isTall) GlanceModifier.height(72.dp) else GlanceModifier.defaultWeight())
        if (isWide) {
            Row(modifier = tiles) {
                Side("Owed to you", data.owedToMe, data, hidden, IncomeContainer, OnIncomeContainer, GlanceModifier.defaultWeight())
                HGap(6.dp)
                Side("You owe", data.iOwe, data, hidden, ExpenseContainer, OnExpenseContainer, GlanceModifier.defaultWeight())
            }
        } else {
            Column(modifier = tiles) {
                Side("Owed to you", data.owedToMe, data, hidden, GlanceTheme.colors.secondaryContainer, GlanceTheme.colors.onSecondaryContainer, GlanceModifier.defaultWeight().fillMaxWidth())
                Gap(6.dp)
                Side("You owe", data.iOwe, data, hidden, GlanceTheme.colors.tertiaryContainer, GlanceTheme.colors.onTertiaryContainer, GlanceModifier.defaultWeight().fillMaxWidth())
            }
        }
        if (isTall && isWide && data.people.isNotEmpty()) {
            Gap(8.dp)
            val rows = ((androidx.glance.LocalSize.current.height.value - 28 - 34 - 72 - 8) / 34).toInt().coerceIn(1, 4)
            data.people.take(rows).forEach { person ->
                Item(topGap = 2.dp) {
                FullWidthRow {
                    ShapeInitial(person.name, 28.dp, GlanceTheme.colors.primaryContainer, GlanceTheme.colors.onPrimaryContainer)
                    HGap(10.dp)
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Label(person.name, GlanceTheme.colors.onSurface, 13.sp, FontWeight.Bold)
                        Label(if (person.balance > 0) "owes you" else "you owe", size = 11.sp, weight = FontWeight.Normal)
                    }
                    Money(formatWidgetMoney(data.currency, abs(person.balance)), hidden, if (person.balance > 0) Income else Expense, 14.sp)
                }
                }
            }
        }
    }
}

/** 2x2: owed to you over you owe, no cards, so both amounts fit. */
@Composable
private fun SquareDebts(data: WidgetSnapshot, hidden: Boolean) {
    Stack {
        FullWidthRow {
            Label("Owed to you", modifier = GlanceModifier.defaultWeight())
            EyeButton(hidden)
        }
        Money(formatShortMoney(data.currency, data.owedToMe), hidden, Income, 24.sp)
        Column(modifier = GlanceModifier.defaultWeight()) {}
        Label("You owe")
        Money(formatShortMoney(data.currency, data.iOwe), hidden, Expense, 24.sp)
    }
}

@Composable
private fun Side(label: String, amount: Double, data: WidgetSnapshot, hidden: Boolean, container: ColorProvider, content: ColorProvider, modifier: GlanceModifier) {
    Tile(container, modifier, radius = 16.dp, padding = 10.dp) {
        Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Label(label, content)
            Money(formatShortMoney(data.currency, amount), hidden, content, if (isWide) 22.sp else 18.sp)
        }
    }
}

class DebtsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DebtsWidget()
}
