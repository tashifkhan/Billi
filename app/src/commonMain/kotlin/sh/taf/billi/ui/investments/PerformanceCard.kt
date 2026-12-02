package sh.taf.billi.ui.investments

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import sh.taf.billi.data.HistoryPoint
import sh.taf.billi.data.HistoryRange
import sh.taf.billi.data.InvestmentHistory
import sh.taf.billi.platform.formatDate
import sh.taf.billi.platform.parseDate
import sh.taf.billi.ui.components.PillTabs
import sh.taf.billi.ui.components.charts.LineChart
import sh.taf.billi.ui.components.elasticCard
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.theme.spacing

/**
 * Value against money in over a chosen range, the way Groww's portfolio
 * analysis draws it: the filled line is what it was worth, the dashed one is
 * what had gone in by then, and the gap between them is the return. Tap a
 * day to read both. [points] builds the lines for the days asked for.
 */
@Composable
internal fun PerformanceCard(
    currency: String,
    firstEntry: LocalDate?,
    today: LocalDate,
    title: String = "Performance",
    /** False while nothing has a value or a rate, so the return would only ever read zero. */
    returnsKnown: Boolean = true,
    points: (List<LocalDate>) -> List<HistoryPoint>
) {
    val start0 = firstEntry ?: return
    // Nothing to draw until money has been in for a day.
    if (start0 >= today) return
    var range by rememberSaveable { mutableStateOf(HistoryRange.YEAR) }
    val ranges = remember(start0, today) {
        val span = start0.daysUntil(today)
        HistoryRange.entries.filter { r -> r.months == null || r.months * 30 <= span + 30 }
    }
    if (range !in ranges) range = HistoryRange.ALL
    val start = InvestmentHistory.start(range, start0, today) ?: return
    val days = remember(start, today) { InvestmentHistory.days(start, today) }
    val line = remember(days, points) { points(days) }
    if (line.size < 2) return

    val first = line.first()
    val last = line.last()
    // The return made inside the range: value growth less the new money that caused it.
    val change = (last.value - first.value) - (last.invested - first.invested)
    val base = first.value + (last.invested - first.invested).coerceAtLeast(0.0)
    val changePct = if (base > 0.005) change / base * 100 else null
    val longRange = start.daysUntil(today) > 120
    val labels = remember(days) { days.map { dateLabel(it, longRange) } }

    Surface(
        modifier = Modifier.fillMaxWidth().elasticCard(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(MaterialTheme.spacing.medium), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (range == HistoryRange.ALL) "Since " + fullDate(start) else "Last " + rangeWords(range),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (returnsKnown) ReturnPill(currency, change, changePct ?: 0.0)
            }
            val valueColor = MaterialTheme.colorScheme.primary
            val investedColor = MaterialTheme.colorScheme.tertiary
            LineChart(
                labels = labels,
                seriesA = line.map { it.value },
                seriesB = line.map { it.invested },
                colorA = valueColor,
                colorB = investedColor,
                nameA = "Value",
                nameB = "Invested",
                formatValue = { formatMoney(currency, it) },
                tooltipLabel = { i -> labels.getOrElse(i) { "" } },
                // Start the axis a little under the lowest point, so a 5% gap reads as a gap.
                floor = line.minOf { minOf(it.value, it.invested) }.let { low ->
                    val high = line.maxOf { maxOf(it.value, it.invested) }
                    // A flat line has no spread to pad by; drop the floor a fifth instead.
                    val pad = if (high - low < 1.0) low * 0.2 else (high - low) * 0.15
                    (low - pad).coerceAtLeast(0.0)
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium)) {
                Legend(valueColor, "Value")
                Legend(investedColor, "Invested")
            }
            if (ranges.size > 1) {
                PillTabs(
                    options = ranges.map { it.label to it },
                    selected = range,
                    onSelect = { range = it },
                    height = 40.dp
                )
            }
        }
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun rangeWords(range: HistoryRange): String = when (range) {
    HistoryRange.MONTH -> "month"
    HistoryRange.SIX_MONTHS -> "6 months"
    HistoryRange.YEAR -> "year"
    HistoryRange.THREE_YEARS -> "3 years"
    HistoryRange.ALL -> "all time"
}

/** "5 Dec" for short ranges, "Dec '26" for long ones. */
private fun dateLabel(date: LocalDate, long: Boolean): String =
    parseDate(date.toString(), "yyyy-MM-dd")?.let { formatDate(it, if (long) "MMM ''yy" else "d MMM") } ?: date.toString()

/** "8 Sep 2026". */
private fun fullDate(date: LocalDate): String =
    parseDate(date.toString(), "yyyy-MM-dd")?.let { formatDate(it, "d MMM yyyy") } ?: date.toString()
