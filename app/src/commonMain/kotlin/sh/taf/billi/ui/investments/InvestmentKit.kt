@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package sh.taf.billi.ui.investments

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import sh.taf.billi.data.InvestmentKind
import sh.taf.billi.data.InvestmentSip
import sh.taf.billi.data.InvestmentSummary
import sh.taf.billi.data.SipFrequency
import sh.taf.billi.data.SipSchedule
import sh.taf.billi.platform.formatFixed
import sh.taf.billi.ui.components.elasticCard
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.handCursor
import sh.taf.billi.ui.theme.spacing
import kotlin.math.abs

/** "+₹1,800 · +5.0%" on a soft wash of green or red, the way broker apps badge a return. */
@Composable
internal fun ReturnPill(currency: String, gain: Double, percent: Double?, modifier: Modifier = Modifier, compact: Boolean = false) {
    if (percent == null) return
    val color = gainColor(gain)
    Text(
        text = if (compact) signedPercent(percent) else signedMoney(currency, gain) + "  " + signedPercent(percent),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = color,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.13f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** The colour each kind takes in the allocation bar, from the theme so it follows the palette. */
@Composable
internal fun kindColor(kind: InvestmentKind): Color {
    val s = MaterialTheme.colorScheme
    val palette = listOf(s.primary, s.tertiary, s.secondary, s.primaryContainer, s.tertiaryContainer, s.inversePrimary, s.secondaryContainer, s.outline, s.error, s.surfaceTint)
    return palette[kind.ordinal % palette.size]
}

/** Each kind's share of what the open holdings are worth, biggest first. */
internal fun allocation(holdings: List<InvestmentSummary>): List<Pair<InvestmentKind, Double>> =
    holdings.filter { !it.investment.closed && it.value > 0.0 }
        .groupBy { it.kind }
        .map { (kind, hs) -> kind to hs.sumOf { it.value } }
        .sortedByDescending { it.second }

/**
 * Where the money sits: one segmented bar, then a legend row per kind with
 * its share and amount. A single kind still shows, so the card never jumps.
 */
@Composable
internal fun AllocationCard(currency: String, holdings: List<InvestmentSummary>) {
    val parts = allocation(holdings)
    val total = parts.sumOf { it.second }
    if (parts.isEmpty() || total <= 0.0) return
    Surface(
        modifier = Modifier.fillMaxWidth().elasticCard(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(MaterialTheme.spacing.medium), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
            Text("Allocation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth().height(14.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                parts.forEach { (kind, value) ->
                    Box(
                        Modifier
                            .weight((value / total).toFloat().coerceAtLeast(0.02f))
                            .height(14.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(kindColor(kind))
                    )
                }
            }
            parts.forEach { (kind, value) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(kindColor(kind)))
                    Spacer(Modifier.width(MaterialTheme.spacing.small))
                    Text(kind.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(
                        formatFixed(value / total * 100, 1) + "%",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(MaterialTheme.spacing.small))
                    Text(
                        formatMoney(currency, value),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(112.dp),
                        maxLines = 1,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End
                    )
                }
            }
        }
    }
}

/** A running SIP with the holding it pays into and when it next takes money. */
internal data class UpcomingSip(val sip: InvestmentSip, val holding: InvestmentSummary, val next: LocalDate, val days: Int) {
    val progress: Float get() = periodProgress(sip, days)
}

/** How far through the current period today is, given [days] left until the next installment. */
internal fun periodProgress(sip: InvestmentSip, days: Int): Float {
    val periodDays = (365.0 / SipFrequency.fromId(sip.frequency).perYear).coerceAtLeast(1.0)
    return (1f - (days / periodDays).toFloat()).coerceIn(0.02f, 1f)
}

internal fun upcomingSips(holdings: List<InvestmentSummary>, today: LocalDate): List<UpcomingSip> =
    holdings.flatMap { h ->
        h.runningSips.mapNotNull { sip ->
            SipSchedule.nextDue(sip, today)?.let { UpcomingSip(sip, h, it, today.daysUntil(it)) }
        }
    }.sortedBy { it.days }

internal fun inDays(days: Int): String = when (days) {
    0 -> "Today"
    1 -> "Tomorrow"
    else -> "In $days days"
}

/** A card in the upcoming SIPs row: the fund, the amount, and a wavy line filling up to the debit. */
@Composable
internal fun UpcomingSipCard(currency: String, up: UpcomingSip, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    Surface(
        onClick = {
            haptics.click()
            onClick()
        },
        modifier = Modifier.width(212.dp).elasticCard().handCursor(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        val on = MaterialTheme.colorScheme.onSecondaryContainer
        Column(Modifier.padding(MaterialTheme.spacing.medium), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(up.holding.kind.icon, null, tint = on, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    up.holding.investment.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = on,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(formatMoney(currency, up.sip.amount), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = on)
            LinearWavyProgressIndicator(
                progress = { up.progress },
                modifier = Modifier.fillMaxWidth(),
                color = on,
                trackColor = on.copy(alpha = 0.18f)
            )
            Text(
                inDays(up.days) + " · " + SipFrequency.fromId(up.sip.frequency).label,
                style = MaterialTheme.typography.labelMedium,
                color = on.copy(alpha = 0.8f)
            )
        }
    }
}

/** One labelled figure in a 2×2 grid of tonal tiles. */
@Composable
internal fun StatTile(label: String, value: String, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape, valueColor: Color? = null, caption: String? = null) {
    Surface(modifier = modifier.elasticCard(), shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(MaterialTheme.spacing.medium)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor ?: MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (caption != null) {
                Text(caption, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

internal fun absPercent(v: Double): String = formatFixed(abs(v), 1) + "%"
