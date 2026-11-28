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
import androidx.glance.layout.fillMaxSize
import androidx.glance.text.FontWeight
import sh.taf.billi.R
import kotlin.math.roundToInt

/**
 * Where this month's money went: the top category on a big shape at 2x2,
 * a ranked list with share bars from 4x2.
 */
internal class CategoriesWidget : BilliWidget() {
    override val sizes = setOf(SIZE_2x1, SIZE_4x1, SIZE_2x2, SIZE_4x2, SIZE_4x3)
    override val previewSize = SIZE_4x2

    @Composable
    override fun Content(data: WidgetSnapshot, hidden: Boolean) {
        WidgetRoot(onClick = open(WidgetDeepLink.DEST_ANALYTICS)) {
            val top = data.categories.firstOrNull()
            when {
                top == null -> Empty(R.drawable.ic_widget_pie, "Where it went", "Spending this month shows here")
                isShort -> ShortTop(top, data, hidden)
                !isWide -> BigTop(top, data, hidden)
                else -> CategoryList(data, hidden)
            }
        }
    }
}

@Composable
private fun ShortTop(top: WidgetCategory, data: WidgetSnapshot, hidden: Boolean) {
    FullWidthRow {
        ShapeInitial(top.name, 40.dp, hexColor(top.colorHex), OnSwatch)
        HGap(10.dp)
        Column(modifier = GlanceModifier.defaultWeight()) {
            if (isWide) Label("Most on", size = 11.sp)
            Label(top.name, GlanceTheme.colors.onSurface, 14.sp, FontWeight.Bold)
            if (!isWide) Money(formatShortMoney(data.currency, top.amount), hidden, GlanceTheme.colors.onSurfaceVariant, 12.sp, FontWeight.Medium)
        }
        if (isWide) Money(formatShortMoney(data.currency, top.amount), hidden, GlanceTheme.colors.onSurface, 15.sp)
    }
}

@Composable
private fun BigTop(top: WidgetCategory, data: WidgetSnapshot, hidden: Boolean) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        ShapeInitial(top.name, 56.dp, hexColor(top.colorHex), OnSwatch)
        Column(modifier = GlanceModifier.defaultWeight()) {}
        Label("Most on", size = 11.sp)
        Label(top.name, GlanceTheme.colors.onSurface, 15.sp, FontWeight.Bold)
        Money(formatShortMoney(data.currency, top.amount), hidden, GlanceTheme.colors.onSurface, 22.sp)
    }
}

@Composable
private fun CategoryList(data: WidgetSnapshot, hidden: Boolean) {
    Stack {
        WidgetHeader(R.drawable.ic_widget_pie, "Where it went", hidden)
        Gap(10.dp)
        val total = data.monthExpense.takeIf { it > 0 } ?: 1.0
        // Each row is about 31dp under a 40dp header.
        val rows = ((androidx.glance.LocalSize.current.height.value - 28 - 40) / 31).toInt().coerceIn(1, 6)
        val barWidth = contentWidth() - 34.dp
        data.categories.take(rows).forEachIndexed { i, category ->
            Item(topGap = if (i > 0) 6.dp else 0.dp) {
            FullWidthRow {
                ShapeInitial(category.name, 26.dp, hexColor(category.colorHex), OnSwatch)
                HGap(8.dp)
                Column(modifier = GlanceModifier.defaultWeight()) {
                    FullWidthRow {
                        Label(category.name, GlanceTheme.colors.onSurface, 12.sp, FontWeight.Bold)
                        Column(modifier = GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) {
                            Money(
                                if (hidden) "" else "${formatShortMoney(data.currency, category.amount)} · ${(category.amount / total * 100).roundToInt()}%",
                                hidden,
                                GlanceTheme.colors.onSurfaceVariant,
                                11.sp,
                                FontWeight.Medium
                            )
                        }
                    }
                    Gap(3.dp)
                    Bar((category.amount / total).toFloat(), barWidth, hexColor(category.colorHex, GlanceTheme.colors.primary), height = 6.dp)
                }
            }
            }
        }
    }
}

class CategoriesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CategoriesWidget()
}
