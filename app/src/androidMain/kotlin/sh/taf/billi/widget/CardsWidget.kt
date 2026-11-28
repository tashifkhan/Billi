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
import androidx.glance.text.FontWeight
import sh.taf.billi.R
import kotlin.math.roundToInt

/**
 * What's owed on credit cards, how much of the limit that uses, and from
 * 4x2 one bar per card.
 */
internal class CardsWidget : BilliWidget() {
    override val sizes = setOf(SIZE_2x1, SIZE_4x1, SIZE_2x2, SIZE_4x2, SIZE_4x3)
    override val previewSize = SIZE_4x2

    @Composable
    override fun Content(data: WidgetSnapshot, hidden: Boolean) {
        WidgetRoot(onClick = open(WidgetDeepLink.DEST_ACCOUNTS)) {
            when {
                data.cards.isEmpty() -> Empty(R.drawable.ic_widget_card, "Credit cards", "Add a card to track its dues")
                isShort -> ShortCards(data, hidden)
                else -> TallCards(data, hidden)
            }
        }
    }
}

@Composable
private fun ShortCards(data: WidgetSnapshot, hidden: Boolean) {
    FullWidthRow {
        if (isWide) {
            ShapeIcon(R.drawable.ic_widget_card, 40.dp, GlanceTheme.colors.tertiaryContainer, GlanceTheme.colors.onTertiaryContainer)
            HGap(10.dp)
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            Label("Cards due", size = 11.sp)
            Money(formatShortMoney(data.currency, data.cardsOwed), hidden, GlanceTheme.colors.onSurface, 19.sp)
        }
        if (isWide && data.cardsLimit > 0) {
            Chip("${(data.cardsOwed / data.cardsLimit * 100).roundToInt()}% used", LocalWidgetTones.current.highest, GlanceTheme.colors.onSurfaceVariant)
            HGap(8.dp)
        }
        EyeButton(hidden, 28.dp)
    }
}

@Composable
private fun TallCards(data: WidgetSnapshot, hidden: Boolean) {
    Stack {
        WidgetHeader(R.drawable.ic_widget_card, if (isWide) "Credit cards" else "Cards", hidden)
        Gap(8.dp)
        Money(
            if (isWide) formatWidgetMoney(data.currency, data.cardsOwed) else formatShortMoney(data.currency, data.cardsOwed),
            hidden,
            GlanceTheme.colors.onSurface,
            if (isWide) 30.sp else 26.sp
        )
        val width = contentWidth()
        if (data.cardsLimit > 0) {
            Label(
                if (hidden) "of your limit" else "${(data.cardsOwed / data.cardsLimit * 100).roundToInt()}% of ${formatShortMoney(data.currency, data.cardsLimit)}",
                size = 11.sp
            )
        }
        Column(modifier = GlanceModifier.defaultWeight()) {}
        if (!isWide || !isTall) {
            if (data.cardsLimit > 0) Bar((data.cardsOwed / data.cardsLimit).toFloat(), width, GlanceTheme.colors.tertiary, height = 10.dp)
        } else {
            data.cards.take(3).forEachIndexed { i, card ->
                Item(topGap = if (i > 0) 8.dp else 0.dp) {
                FullWidthRow {
                    Label(card.name, GlanceTheme.colors.onSurface, 12.sp, FontWeight.Bold)
                    Column(modifier = GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) {
                        Money(formatShortMoney(data.currency, card.owed), hidden, GlanceTheme.colors.onSurfaceVariant, 12.sp, FontWeight.Medium)
                    }
                }
                Gap(4.dp)
                val limit = card.limit
                Bar(if (limit != null) (card.owed / limit).toFloat() else 0f, width, GlanceTheme.colors.tertiary, height = 8.dp)
                }
            }
        }
    }
}

class CardsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CardsWidget()
}
