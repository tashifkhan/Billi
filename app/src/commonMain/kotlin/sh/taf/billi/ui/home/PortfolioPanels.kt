package sh.taf.billi.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.taf.billi.data.repository.Portfolio
import sh.taf.billi.data.repository.SubscriptionsState
import sh.taf.billi.ui.components.MoneyText
import sh.taf.billi.ui.components.elasticCard
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.investments.InvestmentsIcon
import sh.taf.billi.ui.investments.inDays
import sh.taf.billi.ui.investments.upcomingSips
import sh.taf.billi.ui.theme.LocalBadgeShape
import sh.taf.billi.ui.theme.spacing
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.rotate
import sh.taf.billi.ui.components.expandArrowRotation
import sh.taf.billi.ui.components.springCollapse
import sh.taf.billi.ui.components.springExpand
import sh.taf.billi.ui.investments.KindBadge
import sh.taf.billi.ui.investments.gainColor
import sh.taf.billi.ui.investments.signedPercent
import sh.taf.billi.ui.investments.sipLine
import sh.taf.billi.ui.subscriptions.MerchantBadge
import sh.taf.billi.ui.subscriptions.renewLine

/**
 * Investments on Home: what it's worth, the return beside it, and the next SIP.
 * Tapping opens the Investments tab.
 */
@Composable
internal fun InvestmentsPanel(portfolio: Portfolio, currency: String, balancesHidden: Boolean, today: kotlinx.datetime.LocalDate, onOpen: () -> Unit) {
    val totals = portfolio.totals
    val next = upcomingSips(portfolio.holdings, today).firstOrNull()
    PanelCard(
        icon = InvestmentsIcon,
        label = "Investments",
        tone = MaterialTheme.colorScheme.secondaryContainer,
        onTone = MaterialTheme.colorScheme.onSecondaryContainer,
        onOpen = onOpen,
        breakdown = { on ->
            val open = portfolio.holdings.filter { !it.investment.closed }.sortedByDescending { it.value }
            open.forEach { h ->
                BreakdownRow(
                    badge = { KindBadge(h, size = 32) },
                    title = h.investment.name,
                    detail = h.runningSips.firstOrNull()?.let { "SIP " + sipLine(currency, it) } ?: h.kind.label,
                    amount = if (balancesHidden) "••••" else formatMoney(currency, h.value),
                    note = h.gainPercent?.let { signedPercent(it) },
                    noteColor = h.gainPercent?.let { gainColor(h.gain) },
                    on = on
                )
            }
        }
    ) { on ->
        Row(verticalAlignment = Alignment.Bottom) {
            MoneyText(
                currency = currency,
                amount = totals.value,
                hidden = balancesHidden,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = on,
                animated = true
            )
            val pct = totals.gainPercent
            if (pct != null && !balancesHidden) {
                Spacer(Modifier.width(MaterialTheme.spacing.small))
                val color = if (totals.gain >= 0) sh.taf.billi.ui.theme.IncomeGreen else sh.taf.billi.ui.theme.ExpenseRed
                Text(
                    (if (pct >= 0) "+" else "−") + sh.taf.billi.platform.formatFixed(kotlin.math.abs(pct), 1) + "%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    modifier = Modifier
                        .padding(bottom = 3.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Text(
            when {
                next != null -> "Next SIP " + (if (balancesHidden) "" else formatMoney(currency, next.sip.amount) + " ") +
                    inDays(next.days).replaceFirstChar { it.lowercase() } + " · " + next.holding.investment.name
                else -> "Invested " + if (balancesHidden) "••••" else formatMoney(currency, totals.invested)
            },
            style = MaterialTheme.typography.labelMedium,
            color = on.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Subscriptions on Home: the monthly total and what renews next, or how many
 * guesses are waiting for a yes or no.
 */
@Composable
internal fun SubscriptionsPanel(state: SubscriptionsState, currency: String, balancesHidden: Boolean, onOpen: () -> Unit) {
    val next = state.nextDue
    PanelCard(
        icon = Icons.Rounded.Subscriptions,
        label = "Subscriptions",
        tone = MaterialTheme.colorScheme.tertiaryContainer,
        onTone = MaterialTheme.colorScheme.onTertiaryContainer,
        onOpen = onOpen,
        breakdown = { on ->
            state.active.sortedBy { it.daysUntilDue }.forEach { item ->
                BreakdownRow(
                    badge = { MerchantBadge(item.name, size = 32, merchant = item.detected.name) },
                    title = item.name,
                    detail = renewLine(item),
                    amount = if (balancesHidden) "••••" else formatMoney(currency, item.amount),
                    note = item.period.label,
                    noteColor = null,
                    on = on
                )
            }
            if (state.suggested.isNotEmpty()) {
                Text(
                    if (state.suggested.size == 1) "1 more to review in Subscriptions" else "${state.suggested.size} more to review in Subscriptions",
                    style = MaterialTheme.typography.labelMedium,
                    color = on.copy(alpha = 0.75f)
                )
            }
        }
    ) { on ->
        Row(verticalAlignment = Alignment.Bottom) {
            MoneyText(
                currency = currency,
                amount = state.monthlyTotal,
                hidden = balancesHidden,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = on,
                animated = true
            )
            Spacer(Modifier.width(6.dp))
            Text("a month", style = MaterialTheme.typography.labelMedium, color = on.copy(alpha = 0.7f), modifier = Modifier.padding(bottom = 3.dp))
        }
        Text(
            listOfNotNull(
                next?.let {
                    it.name + " " + when (it.daysUntilDue) {
                        0 -> "today"
                        1 -> "tomorrow"
                        else -> "in ${it.daysUntilDue} days"
                    }
                },
                state.suggested.size.takeIf { it > 0 }?.let { if (it == 1) "1 to review" else "$it to review" }
            ).joinToString(" · ").ifEmpty { "${state.active.size} active" },
            style = MaterialTheme.typography.labelMedium,
            color = on.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * A tonal card with an icon badge in the picked shape, a label and the
 * summary. The arrow button opens [breakdown] inside the card, the way the
 * balance card shows its accounts; a tap anywhere else opens the tab.
 */
@Composable
private fun PanelCard(
    icon: ImageVector,
    label: String,
    tone: Color,
    onTone: Color,
    onOpen: () -> Unit,
    breakdown: (@Composable (on: Color) -> Unit)? = null,
    content: @Composable (on: Color) -> Unit
) {
    var expanded by rememberSaveable(label) { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().elasticCard().clickable(onClick = onOpen),
        shape = OverviewShapes.heroAlone,
        color = tone
    ) {
        Column(Modifier.padding(MaterialTheme.spacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(LocalBadgeShape.current).background(onTone.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) { Icon(icon, null, tint = onTone) }
                Spacer(Modifier.width(MaterialTheme.spacing.medium))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = onTone.copy(alpha = 0.8f))
                    content(onTone)
                }
                if (breakdown != null) {
                    Surface(
                        onClick = { expanded = !expanded },
                        shape = RoundedCornerShape(12.dp),
                        color = onTone.copy(alpha = 0.1f),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.ExpandMore,
                                contentDescription = if (expanded) "Hide $label breakdown" else "Show $label breakdown",
                                tint = onTone.copy(alpha = 0.9f),
                                modifier = Modifier.size(20.dp).rotate(expandArrowRotation(expanded))
                            )
                        }
                    }
                }
            }
            if (breakdown != null) {
                AnimatedVisibility(visible = expanded, enter = springExpand(), exit = springCollapse()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = MaterialTheme.spacing.medium),
                        shape = OverviewShapes.breakdown,
                        color = onTone.copy(alpha = 0.07f)
                    ) {
                        Column(
                            Modifier.padding(MaterialTheme.spacing.small),
                            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
                        ) { breakdown(onTone) }
                    }
                }
            }
        }
    }
}

/** One line in a breakdown: a badge, a name with a detail under it, and an amount with a note. */
@Composable
private fun BreakdownRow(
    badge: @Composable () -> Unit,
    title: String,
    detail: String?,
    amount: String,
    note: String?,
    noteColor: Color?,
    on: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        badge()
        Spacer(Modifier.width(MaterialTheme.spacing.small))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = on, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.labelSmall, color = on.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(MaterialTheme.spacing.small))
        Column(horizontalAlignment = Alignment.End) {
            Text(amount, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = on)
            if (note != null) {
                Text(note, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = noteColor ?: on.copy(alpha = 0.7f))
            }
        }
    }
}
