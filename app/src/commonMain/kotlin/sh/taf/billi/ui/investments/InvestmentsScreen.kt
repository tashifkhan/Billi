package sh.taf.billi.ui.investments

import sh.taf.billi.ui.components.BilliMascot
import sh.taf.billi.ui.components.BilliMood
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import sh.taf.billi.data.InvestmentKind
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import sh.taf.billi.data.InvestmentSummary
import sh.taf.billi.data.PortfolioTotals
import sh.taf.billi.data.UntrackedInvestmentPayment
import sh.taf.billi.ui.app.CenteredContent
import sh.taf.billi.ui.app.ListPaneWidth
import sh.taf.billi.ui.app.LocalWindowWidth
import sh.taf.billi.ui.app.PanePlaceholder
import sh.taf.billi.ui.app.WindowWidth
import sh.taf.billi.ui.components.BilliTopBar
import sh.taf.billi.ui.components.EmptyState
import sh.taf.billi.ui.components.LocalFloatingNavInset
import sh.taf.billi.ui.components.MoneyText
import sh.taf.billi.ui.components.elasticCard
import sh.taf.billi.ui.components.groupPositionOf
import sh.taf.billi.ui.components.groupShape
import sh.taf.billi.ui.components.listPlacementSpring
import sh.taf.billi.ui.components.rowTone
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.home.OverviewShapes
import sh.taf.billi.ui.platform.PlatformBackHandler
import sh.taf.billi.ui.platform.handCursor
import sh.taf.billi.ui.theme.LocalBadgeShape
import sh.taf.billi.ui.theme.spacing

/**
 * Investments: what you put in, what it's worth, and SIPs. Lives apart from
 * accounts like Debts, so nothing here moves a balance.
 */
@Composable
fun InvestmentsScreen(viewModel: InvestmentsViewModel = koinViewModel()) {
    val portfolio by viewModel.portfolio.collectAsState()
    val untracked by viewModel.untracked.collectAsState()
    val openId by viewModel.openId.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val currency = settings?.currency ?: "₹"
    var claiming by remember { mutableStateOf<UntrackedInvestmentPayment?>(null) }

    val holdings = portfolio.holdings
    val open = holdings.firstOrNull { it.investment.id == openId }
    val wide = LocalWindowWidth.current >= WindowWidth.EXPANDED

    val detail: @Composable (InvestmentSummary) -> Unit = { h ->
        PlatformBackHandler { viewModel.open(null) }
        // Keyed by holding, so a sheet left open doesn't carry over to the next one picked in the side pane.
        key(h.investment.id) {
        InvestmentDetailScreen(
            summary = h,
            entries = portfolio.entriesOf(h.investment.id),
            values = portfolio.values,
            currency = currency,
            viewModel = viewModel,
            onBack = { viewModel.open(null) }
        )
        }
    }

    var autoOpened by remember { mutableStateOf(false) }
    LaunchedEffect(wide, holdings.isEmpty()) {
        if (wide && !autoOpened && openId == null && holdings.isNotEmpty()) {
            autoOpened = true
            viewModel.open(holdings.first().investment.id)
        }
    }
    if (open != null && !wide) {
        detail(open)
        return
    }

    claiming?.let { payment ->
        ClaimPaymentSheet(
            currency = currency,
            payment = payment,
            holdings = holdings,
            onDismiss = { claiming = null },
            onClaim = { id, type, units ->
                viewModel.claim(payment, id, type, units)
                claiming = null
            },
            onClaimNew = { new, type, units ->
                viewModel.claimAsNew(payment, new, type, units)
                claiming = null
            }
        )
    }

    var reviewing by remember { mutableStateOf(false) }
    if (reviewing) {
        UntrackedSheet(
            currency = currency,
            payments = untracked,
            onDismiss = { reviewing = false },
            onPick = {
                reviewing = false
                claiming = it
            }
        )
    }

    val showList = holdings.isNotEmpty() || untracked.isNotEmpty()
    Row(Modifier.fillMaxSize()) {
        Column(
            modifier = if (wide && showList) Modifier.width(ListPaneWidth).fillMaxHeight() else Modifier.fillMaxSize()
        ) {
            BilliTopBar(title = "Investments")
            if (!showList) {
                EmptyState(
                    title = "No investments yet",
                    mood = BilliMood.Saving,
                    subtitle = "Add a mutual fund, stocks, EPF, PPF, bonds or crypto with +. " +
                        "SIPs fill themselves in each month."
                )
                return@Column
            }
            val today = remember { sh.taf.billi.data.repository.InvestmentRepository.today() }
            val upcoming = remember(holdings) { upcomingSips(holdings, today) }
            val kinds = remember(holdings) { holdings.filter { !it.investment.closed }.map { it.kind }.distinct() }
            var filter by remember { mutableStateOf<InvestmentKind?>(null) }
            val shown = holdings.filter { filter == null || it.kind == filter }
            val active = shown.filter { !it.investment.closed }
            val closed = shown.filter { it.investment.closed }
            var showClosed by remember { mutableStateOf(false) }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    bottom = MaterialTheme.spacing.extraLarge * 3 + LocalFloatingNavInset.current
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "totals") {
                    Column(
                        Modifier.padding(horizontal = MaterialTheme.spacing.medium),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
                    ) {
                        PortfolioCard(currency, portfolio.totals)
                        if (untracked.isNotEmpty()) {
                            UntrackedBanner(currency, untracked) { reviewing = true }
                        }
                    }
                }
                item(key = "performance") {
                    val open = holdings.filter { !it.investment.closed }
                    val openIds = open.mapTo(HashSet()) { it.investment.id }
                    val first = portfolio.entries.filter { it.investmentId in openIds }
                        .minOfOrNull { it.entryDate }?.take(10)?.let(kotlinx.datetime.LocalDate::parse)
                    val investments = open.map { it.investment }
                    Box(Modifier.padding(start = MaterialTheme.spacing.medium, end = MaterialTheme.spacing.medium, top = MaterialTheme.spacing.small)) {
                        PerformanceCard(currency = currency, firstEntry = first, today = today, returnsKnown = portfolio.totals.returnsKnown) { days ->
                            sh.taf.billi.data.InvestmentHistory.portfolio(investments, portfolio.entries, portfolio.values, days, today)
                        }
                    }
                }
                if (upcoming.isNotEmpty()) {
                    item(key = "upcoming") {
                        Column {
                            Header("Upcoming SIPs", upcoming.size, formatMoney(currency, portfolio.totals.sipMonthly) + " a month")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = MaterialTheme.spacing.medium),
                                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
                            ) {
                                items(upcoming, key = { it.sip.id }) { up ->
                                    UpcomingSipCard(currency, up) { viewModel.open(up.holding.investment.id) }
                                }
                            }
                        }
                    }
                }
                if (holdings.any { !it.investment.closed }) {
                    item(key = "allocation") {
                        Box(Modifier.padding(start = MaterialTheme.spacing.medium, end = MaterialTheme.spacing.medium, top = MaterialTheme.spacing.medium)) {
                            AllocationCard(currency, holdings)
                        }
                    }
                }
                if (active.isNotEmpty() || filter != null) {
                    item(key = "header:active") {
                        Column(Modifier.animateItem(placementSpec = listPlacementSpring())) {
                            Header("Holdings", active.size, formatMoney(currency, active.sumOf { it.value }))
                            if (kinds.size > 1) {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = MaterialTheme.spacing.medium),
                                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
                                    modifier = Modifier.padding(bottom = MaterialTheme.spacing.small)
                                ) {
                                    item {
                                        FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All") })
                                    }
                                    items(kinds) { kind ->
                                        FilterChip(
                                            selected = filter == kind,
                                            onClick = { filter = if (filter == kind) null else kind },
                                            label = { Text(kind.label) },
                                            leadingIcon = { Icon(kind.icon, null, modifier = Modifier.size(18.dp)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(active, key = { _, h -> h.investment.id }) { index, h ->
                        Box(Modifier.padding(horizontal = MaterialTheme.spacing.medium).animateItem(placementSpec = listPlacementSpring())) {
                            HoldingRow(currency, h, index, active.size, selected = wide && h.investment.id == openId) {
                                viewModel.open(h.investment.id)
                            }
                        }
                    }
                }
                if (closed.isNotEmpty()) {
                    item(key = "header:closed") {
                        TextButton(
                            onClick = { showClosed = !showClosed },
                            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.small, vertical = MaterialTheme.spacing.small)
                                .animateItem(placementSpec = listPlacementSpring())
                        ) {
                            Text(if (showClosed) "Hide closed (${closed.size})" else "Show closed (${closed.size})")
                        }
                    }
                    if (showClosed) {
                        itemsIndexed(closed, key = { _, h -> h.investment.id }) { index, h ->
                            Box(Modifier.padding(horizontal = MaterialTheme.spacing.medium).animateItem(placementSpec = listPlacementSpring())) {
                                HoldingRow(currency, h, index, closed.size, selected = wide && h.investment.id == openId) {
                                    viewModel.open(h.investment.id)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (wide && showList) {
            VerticalDivider()
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (open != null) {
                    CenteredContent { detail(open) }
                } else {
                    PanePlaceholder(title = "Investments", subtitle = "Pick a holding to see its money and SIPs")
                }
            }
        }
    }
}

/**
 * The Groww-style header: what it's worth now as the hero, then invested,
 * returns and XIRR side by side under a hairline, all on the primary colour.
 */
@Composable
private fun PortfolioCard(currency: String, totals: PortfolioTotals) {
    val on = MaterialTheme.colorScheme.onPrimary
    Surface(
        modifier = Modifier.fillMaxWidth().elasticCard(),
        shape = OverviewShapes.heroAlone,
        color = MaterialTheme.colorScheme.primary
    ) {
        Column(Modifier.padding(MaterialTheme.spacing.large)) {
            Text("Current value", style = MaterialTheme.typography.labelLarge, color = on.copy(alpha = 0.85f))
            Spacer(Modifier.height(4.dp))
            MoneyText(
                currency = currency,
                amount = totals.value,
                hidden = false,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = on,
                animated = true
            )
            Spacer(Modifier.height(MaterialTheme.spacing.medium))
            HorizontalDivider(color = on.copy(alpha = 0.2f))
            Spacer(Modifier.height(MaterialTheme.spacing.medium))
            Row {
                HeroFigure(Modifier.weight(1f), "Invested", formatMoney(currency, totals.invested), on)
                HeroFigure(
                    Modifier.weight(1f), "Returns",
                    totals.gainPercent?.let { signedPercent(it) } ?: "—", on,
                    caption = totals.gainPercent?.let { signedMoney(currency, totals.gain) }
                )
                HeroFigure(Modifier.weight(0.8f), "XIRR", totals.xirr?.let(::signedPercent) ?: "—", on)
            }
            if (totals.activeSipCount > 0) {
                Spacer(Modifier.height(MaterialTheme.spacing.medium))
                Text(
                    "${formatMoney(currency, totals.sipMonthly)} a month in " +
                        if (totals.activeSipCount == 1) "1 SIP" else "${totals.activeSipCount} SIPs",
                    style = MaterialTheme.typography.labelLarge,
                    color = on,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(on.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun HeroFigure(modifier: Modifier, label: String, value: String, on: androidx.compose.ui.graphics.Color, caption: String? = null) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = on.copy(alpha = 0.75f))
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = on, maxLines = 1)
        if (caption != null) {
            Text(caption, style = MaterialTheme.typography.labelSmall, color = on.copy(alpha = 0.75f), maxLines = 1)
        }
    }
}

/** Debits filed as Investments that no holding claims yet, as one tonal prompt instead of a list. */
@Composable
private fun UntrackedBanner(currency: String, payments: List<UntrackedInvestmentPayment>, onReview: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().elasticCard(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.tertiaryContainer
    ) {
        val on = MaterialTheme.colorScheme.onTertiaryContainer
        Row(Modifier.padding(MaterialTheme.spacing.medium), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Inbox, null, tint = on)
            Spacer(Modifier.width(MaterialTheme.spacing.medium))
            Column(Modifier.weight(1f)) {
                Text(
                    if (payments.size == 1) "1 investment payment to file" else "${payments.size} investment payments to file",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = on
                )
                Text(
                    formatMoney(currency, payments.sumOf { it.amount }) + " from your bank messages",
                    style = MaterialTheme.typography.bodySmall,
                    color = on.copy(alpha = 0.8f)
                )
            }
            FilledTonalButton(onClick = onReview) { Text("Review") }
        }
    }
}

@Composable
private fun Header(title: String, count: Int, total: String?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.padding(
            start = MaterialTheme.spacing.medium + MaterialTheme.spacing.small,
            end = MaterialTheme.spacing.medium + MaterialTheme.spacing.small,
            top = MaterialTheme.spacing.large,
            bottom = MaterialTheme.spacing.small
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Text(
            "  $count",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (total != null) {
            Text(total, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The kind's icon in the app's badge shape, toned by kind so a list doesn't look uniform. */
@Composable
internal fun KindBadge(summary: InvestmentSummary, size: Int = 48) {
    val tone = rowTone(summary.kind.ordinal)
    Box(
        modifier = Modifier.size(size.dp).clip(LocalBadgeShape.current).background(tone.container),
        contentAlignment = Alignment.Center
    ) {
        Icon(summary.kind.icon, contentDescription = summary.kind.label, tint = tone.content)
    }
}

@Composable
private fun HoldingRow(
    currency: String,
    h: InvestmentSummary,
    index: Int,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val haptics = rememberHaptics()
    Surface(
        onClick = {
            haptics.click()
            onClick()
        },
        modifier = Modifier.fillMaxWidth().elasticCard().handCursor(),
        shape = groupShape(groupPositionOf(index, count)),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KindBadge(h)
            Spacer(Modifier.width(MaterialTheme.spacing.medium))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    h.investment.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sip = h.runningSips.firstOrNull()
                Text(
                    listOfNotNull(
                        sip?.let { "SIP " + sipLine(currency, it) } ?: h.kind.label,
                        "Invested " + formatMoney(currency, h.invested)
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(MaterialTheme.spacing.small))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(formatMoney(currency, h.value), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                ReturnPill(currency, h.gain, h.gainPercent, compact = true)
            }
        }
    }
}
