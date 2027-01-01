package sh.taf.billi.ui.subscriptions

import sh.taf.billi.ui.moments.Moment
import sh.taf.billi.ui.moments.LocalMoments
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import sh.taf.billi.data.SubscriptionEvidence
import sh.taf.billi.data.SubscriptionPeriod
import sh.taf.billi.data.repository.SubscriptionItem
import sh.taf.billi.data.repository.SubscriptionsState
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
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.home.OverviewShapes
import sh.taf.billi.ui.platform.PlatformBackHandler
import sh.taf.billi.ui.platform.handCursor
import sh.taf.billi.ui.theme.spacing

/**
 * Charges that come back: found in the debits already stored, never typed in.
 * Guesses wait under Suggested until confirmed; only confirmed ones count.
 */
@Composable
fun SubscriptionsScreen(viewModel: SubscriptionsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    val openKey by viewModel.openKey.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val currency = settings?.currency ?: "₹"
    val wide = LocalWindowWidth.current >= WindowWidth.EXPANDED
    val open = openKey?.let(state::find)

    val detail: @Composable (SubscriptionItem) -> Unit = { item ->
        PlatformBackHandler { viewModel.open(null) }
        key(item.key) {
            SubscriptionPlanScreen(item = item, currency = currency, viewModel = viewModel, onBack = { viewModel.open(null) })
        }
    }
    val any = state.active.isNotEmpty() || state.suggested.isNotEmpty() || state.ended.isNotEmpty()
    var autoOpened by remember { mutableStateOf(false) }
    LaunchedEffect(wide, any) {
        if (wide && !autoOpened && openKey == null && any) {
            autoOpened = true
            (state.active + state.suggested).firstOrNull()?.let { viewModel.open(it.key) }
        }
    }
    if (open != null && !wide) {
        detail(open)
        return
    }

    Row(Modifier.fillMaxSize()) {
        Column(if (wide && any) Modifier.width(ListPaneWidth).fillMaxHeight() else Modifier.fillMaxSize()) {
            BilliTopBar(title = "Subscriptions")
            if (!any) {
                if (state.loaded) {
                    EmptyState(
                        title = "No repeating charges yet",
                        mood = BilliMood.Renewing,
                        subtitle = "Billi looks for a merchant that charges about the same amount on a steady schedule, " +
                            "or a charge your bank marks as autopay."
                    )
                }
                return@Column
            }
            SubscriptionList(state, currency, selectedKey = if (wide) openKey else null, viewModel = viewModel)
        }
        if (wide && any) {
            VerticalDivider()
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (open != null) {
                    CenteredContent { detail(open) }
                } else {
                    PanePlaceholder(title = "Subscriptions", subtitle = "Pick one to see its charges")
                }
            }
        }
    }
}

@Composable
private fun SubscriptionList(state: SubscriptionsState, currency: String, selectedKey: String?, viewModel: SubscriptionsViewModel) {
    val moments = LocalMoments.current
    var showEnded by remember { mutableStateOf(false) }
    val groups = state.active.groupBy { it.period }.entries.sortedBy { it.key.ordinal }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = MaterialTheme.spacing.extraLarge * 3 + LocalFloatingNavInset.current),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item(key = "hero") {
            Box(Modifier.padding(horizontal = MaterialTheme.spacing.medium)) { TotalCard(currency, state) }
        }
        val due = state.dueSoon
        if (due.isNotEmpty()) {
            item(key = "due") {
                Column {
                    Header("Renewing soon", due.size, null)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = MaterialTheme.spacing.medium),
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
                    ) {
                        items(due, key = { it.key }) { item -> DueCard(currency, item) { viewModel.open(item.key) } }
                    }
                }
            }
        }
        if (state.suggested.isNotEmpty()) {
            item(key = "h:suggested") {
                Header("Suggested", state.suggested.size, null, Modifier.animateItem(placementSpec = listPlacementSpring()))
            }
            items(state.suggested, key = { "s:" + it.key }) { item ->
                Box(Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = 2.dp).animateItem(placementSpec = listPlacementSpring())) {
                    SuggestionCard(
                        currency = currency,
                        item = item,
                        onOpen = { viewModel.open(item.key) },
                        onConfirm = {
                            viewModel.confirm(item.key, item.name)
                            moments.show(Moment.Tucked(item.name, formatMoney(currency, item.amount)))
                        },
                        onDismiss = { viewModel.dismiss(item.key, item.name) }
                    )
                }
            }
        }
        groups.forEach { (period, items) ->
            item(key = "h:${period.id}") {
                Header(
                    period.label, items.size,
                    formatMoney(currency, items.sumOf { it.amount }) + if (period == SubscriptionPeriod.MONTHLY) "" else " each",
                    Modifier.animateItem(placementSpec = listPlacementSpring())
                )
            }
            itemsIndexed(items, key = { _, it -> "a:" + it.key }) { index, item ->
                Box(Modifier.padding(horizontal = MaterialTheme.spacing.medium).animateItem(placementSpec = listPlacementSpring())) {
                    SubscriptionRow(currency, item, index, items.size, selected = item.key == selectedKey) { viewModel.open(item.key) }
                }
            }
        }
        if (state.ended.isNotEmpty()) {
            item(key = "h:ended") {
                TextButton(
                    onClick = { showEnded = !showEnded },
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.small, vertical = MaterialTheme.spacing.small)
                ) { Text(if (showEnded) "Hide ended (${state.ended.size})" else "Show ended (${state.ended.size})") }
            }
            if (showEnded) {
                itemsIndexed(state.ended, key = { _, it -> "e:" + it.key }) { index, item ->
                    Box(Modifier.padding(horizontal = MaterialTheme.spacing.medium).animateItem(placementSpec = listPlacementSpring())) {
                        SubscriptionRow(currency, item, index, state.ended.size, selected = item.key == selectedKey) { viewModel.open(item.key) }
                    }
                }
            }
        }
    }
}

/** The monthly total as the hero; the yearly figure and counts under it. */
@Composable
private fun TotalCard(currency: String, state: SubscriptionsState) {
    val on = MaterialTheme.colorScheme.onPrimary
    Surface(
        modifier = Modifier.fillMaxWidth().elasticCard(),
        shape = OverviewShapes.heroAlone,
        color = MaterialTheme.colorScheme.primary
    ) {
        Column(Modifier.padding(MaterialTheme.spacing.large)) {
            Text("Every month", style = MaterialTheme.typography.labelLarge, color = on.copy(alpha = 0.85f))
            Spacer(Modifier.height(4.dp))
            MoneyText(
                currency = currency,
                amount = state.monthlyTotal,
                hidden = false,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = on,
                animated = true
            )
            Text(
                formatMoney(currency, state.monthlyTotal * 12) + " a year",
                style = MaterialTheme.typography.bodyMedium,
                color = on.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(MaterialTheme.spacing.medium))
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
                HeroChip(if (state.active.size == 1) "1 active" else "${state.active.size} active", on)
                if (state.suggested.isNotEmpty()) HeroChip("${state.suggested.size} to review", on)
            }
        }
    }
}

@Composable
private fun HeroChip(text: String, on: androidx.compose.ui.graphics.Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = on,
        modifier = Modifier.clip(CircleShape).background(on.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun Header(title: String, count: Int, trailing: String?, modifier: Modifier = Modifier) {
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
        Text("  $count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Why it's suggested: "4 charges, monthly", or what one charge gave away. */
internal fun evidenceLine(item: SubscriptionItem): String {
    val last = shortDay(item.detected.lastChargedOn.toString())
    return when (item.detected.evidence) {
        SubscriptionEvidence.PATTERN -> "${item.detected.charges.size} charges, ${item.period.label.lowercase()}"
        SubscriptionEvidence.AUTOPAY -> "On autopay, last charged $last"
        SubscriptionEvidence.KNOWN_SERVICE -> "Subscription service, last charged $last"
    }
}

/** "Renews today", "Renews tomorrow", "Renews Fri, 5 Dec", or "Was due …" when late. */
internal fun renewLine(item: SubscriptionItem): String = when {
    item.status == sh.taf.billi.data.repository.SubscriptionItemStatus.ENDED ->
        "Last charged " + shortDay(item.detected.lastChargedOn.toString())
    item.daysUntilDue < 0 -> "Was due " + shortDay(item.detected.nextDueOn.toString())
    item.daysUntilDue == 0 -> "Renews today"
    item.daysUntilDue == 1 -> "Renews tomorrow"
    else -> "Renews " + shortDay(item.detected.nextDueOn.toString())
}

/** [dayLabel] without the year when it's this year: "Fri, 5 Dec". */
internal fun shortDay(isoDay: String): String {
    val year = sh.taf.billi.platform.formatDate(sh.taf.billi.platform.nowMillis(), "yyyy")
    return dayLabel(isoDay).removeSuffix(" $year")
}

@Composable
private fun DueCard(currency: String, item: SubscriptionItem, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(200.dp).elasticCard().handCursor(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.tertiaryContainer
    ) {
        val on = MaterialTheme.colorScheme.onTertiaryContainer
        Column(Modifier.padding(MaterialTheme.spacing.medium), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MerchantBadge(item.name, size = 32, merchant = item.detected.name)
                Spacer(Modifier.width(MaterialTheme.spacing.small))
                Text(item.name, style = MaterialTheme.typography.labelLarge, color = on, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(formatMoney(currency, item.amount), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = on)
            Text(renewLine(item), style = MaterialTheme.typography.labelMedium, color = on.copy(alpha = 0.8f))
        }
    }
}

/** A guess with its evidence and the two answers, so a whole review takes one tap per row. */
@Composable
private fun SuggestionCard(
    currency: String,
    item: SubscriptionItem,
    onOpen: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val haptics = rememberHaptics()
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().elasticCard().handCursor(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.padding(MaterialTheme.spacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MerchantBadge(item.name, merchant = item.detected.name)
                Spacer(Modifier.width(MaterialTheme.spacing.medium))
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        evidenceLine(item),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(formatMoney(currency, item.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(MaterialTheme.spacing.small))
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = { haptics.reject(); onDismiss() }, modifier = Modifier.weight(1f)) { Text("Not a subscription") }
                FilledTonalButton(onClick = { haptics.confirm(); onConfirm() }, modifier = Modifier.weight(1f)) { Text("Add") }
            }
        }
    }
}

@Composable
internal fun SubscriptionRow(currency: String, item: SubscriptionItem, index: Int, count: Int, selected: Boolean, onClick: () -> Unit) {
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
        Row(Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            MerchantBadge(item.name, merchant = item.detected.name)
            Spacer(Modifier.width(MaterialTheme.spacing.medium))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    renewLine(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.dueSoon) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (item.dueSoon) FontWeight.SemiBold else null
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatMoney(currency, item.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (item.period != SubscriptionPeriod.MONTHLY) {
                    Text(
                        formatMoney(currency, item.monthlyCost) + "/mo",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
