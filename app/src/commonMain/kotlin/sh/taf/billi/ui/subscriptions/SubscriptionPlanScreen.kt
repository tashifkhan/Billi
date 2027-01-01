@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package sh.taf.billi.ui.subscriptions

import sh.taf.billi.ui.moments.LocalMoments
import sh.taf.billi.ui.moments.Moment
import sh.taf.billi.ui.theme.LocalBadgeShape
import sh.taf.billi.ui.rules.RulesViewModel
import sh.taf.billi.ui.rules.IconSheet
import sh.taf.billi.ui.components.LocalMerchantIcons
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import sh.taf.billi.data.SubscriptionPeriod
import sh.taf.billi.data.repository.InvestmentRepository
import sh.taf.billi.data.repository.SubscriptionItem
import sh.taf.billi.data.repository.SubscriptionItemStatus
import sh.taf.billi.platform.formatDate
import sh.taf.billi.platform.parseDate
import sh.taf.billi.ui.components.LocalFloatingNavInset
import sh.taf.billi.ui.components.elasticCard
import sh.taf.billi.ui.components.groupPositionOf
import sh.taf.billi.ui.components.groupShape
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.handCursor
import sh.taf.billi.ui.theme.spacing

/**
 * One subscription: what it costs, when it renews, the last six months as
 * cells (a gap is a month it didn't charge), and every charge. Actions sit in
 * the same floating toolbar a person's page in Debts uses.
 */
@Composable
internal fun SubscriptionPlanScreen(item: SubscriptionItem, currency: String, viewModel: SubscriptionsViewModel, onBack: () -> Unit) {
    val haptics = rememberHaptics()
    val moments = LocalMoments.current
    var renaming by remember { mutableStateOf(false) }
    var periodPicking by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            PlanTopBar(
                name = item.name,
                onBack = onBack,
                onRename = { renaming = true },
                onPeriod = { periodPicking = true },
                onDismiss = { viewModel.dismiss(item.key, item.name) }
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = MaterialTheme.spacing.medium,
                    end = MaterialTheme.spacing.medium,
                    bottom = 120.dp + LocalFloatingNavInset.current
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "hero") { Hero(currency, item) }
                item(key = "strip") {
                    Column(Modifier.padding(top = MaterialTheme.spacing.large)) {
                        SectionLabel("Last six months")
                        MonthStrip(item)
                    }
                }
                item(key = "charges") { SectionLabel("Charges", Modifier.padding(top = MaterialTheme.spacing.large)) }
                val charges = item.detected.charges
                itemsIndexed(charges, key = { _, c -> c.transactionId }) { index, c ->
                    Surface(
                        onClick = {
                            haptics.click()
                            viewModel.openTransaction(c.transactionId)
                        },
                        modifier = Modifier.fillMaxWidth().handCursor(),
                        shape = groupShape(groupPositionOf(index, charges.size)),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Row(Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(shortDay(c.date.take(10)), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(c.merchant, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(formatMoney(currency, c.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        PlanActions(
            status = item.status,
            onConfirm = {
                haptics.confirm()
                viewModel.confirm(item.key, item.name)
                moments.show(Moment.Tucked(item.name, formatMoney(currency, item.amount)))
            },
            onEnd = { haptics.click(); viewModel.end(item.key, item.name) },
            onDismiss = { haptics.reject(); viewModel.dismiss(item.key, item.name) },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = MaterialTheme.spacing.medium + LocalFloatingNavInset.current)
        )
    }

    if (renaming) {
        var text by remember { mutableStateOf(item.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, shape = MaterialTheme.shapes.extraLarge)
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.rename(item.key, text.takeIf { it.trim() != item.detected.name })
                    renaming = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } }
        )
    }
    if (periodPicking) {
        AlertDialog(
            onDismissRequest = { periodPicking = false },
            title = { Text("How often it charges") },
            text = {
                PeriodChips(item.period) {
                    viewModel.setPeriod(item.key, it.takeIf { p -> p != item.detected.period })
                    periodPicking = false
                }
            },
            confirmButton = { TextButton(onClick = { periodPicking = false }) { Text("Close") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodChips(selected: SubscriptionPeriod, onPick: (SubscriptionPeriod) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller)) {
        SubscriptionPeriod.entries.forEach { p ->
            FilterChip(selected = p == selected, onClick = { onPick(p) }, label = { Text(p.label) })
        }
    }
}

@Composable
private fun Hero(currency: String, item: SubscriptionItem, rules: RulesViewModel = koinViewModel()) {
    var pickingIcon by remember { mutableStateOf(false) }
    if (pickingIcon) {
        val merchant = item.detected.name
        IconSheet(
            hasIcon = LocalMerchantIcons.current.find(merchant) != null,
            onPick = { icon, picture -> rules.setIcon(merchant, icon, picture); pickingIcon = false },
            onDismiss = { pickingIcon = false },
            viewModel = rules
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(LocalBadgeShape.current).clickable(onClickLabel = "Change icon") { pickingIcon = true }) {
                MerchantBadge(item.name, size = 56, merchant = item.detected.name)
            }
            Spacer(Modifier.width(MaterialTheme.spacing.medium))
            Column {
                Text(
                    when (item.status) {
                        SubscriptionItemStatus.ACTIVE -> "Active"
                        SubscriptionItemStatus.SUGGESTED -> "Suggested, not counted yet"
                        SubscriptionItemStatus.ENDED -> "Ended"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    item.period.label + (item.detected.categoryName?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(formatMoney(currency, item.amount), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        // Equal heights, so a longer value doesn't make one tile taller than the rest.
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            modifier = Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)
        ) {
            InfoTile(Modifier.weight(1f), if (item.status == SubscriptionItemStatus.ENDED) "Last charged" else "Next", renewLine(item).removePrefix("Renews ").replaceFirstChar { it.uppercase() })
            InfoTile(Modifier.weight(1f), "Per month", formatMoney(currency, item.monthlyCost))
            InfoTile(Modifier.weight(1f), "Per year", formatMoney(currency, item.monthlyCost * 12))
        }
    }
}

@Composable
private fun InfoTile(modifier: Modifier, label: String, value: String) {
    Surface(modifier = modifier.fillMaxHeight().elasticCard(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(MaterialTheme.spacing.small + 4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(bottom = MaterialTheme.spacing.small)
    )
}

/**
 * Six cells, oldest on the left, one per calendar month. A filled cell had a
 * charge; an empty one is a month it skipped, which a list of dates hides.
 */
@Composable
private fun MonthStrip(item: SubscriptionItem) {
    val today = remember { InvestmentRepository.today() }
    val months = remember(today) {
        (5 downTo 0).map { back -> LocalDate(today.year, today.month, 1).minus(back, DateTimeUnit.MONTH) }
    }
    val charged = remember(item) {
        item.detected.charges.mapTo(HashSet()) { it.date.take(7) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        months.forEach { m ->
            val key = m.toString().take(7)
            val hit = key in charged
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (hit) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (hit) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    monthLabel(key),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun monthLabel(yearMonth: String): String =
    parseDate("$yearMonth-01", "yyyy-MM-dd")?.let { formatDate(it, "MMM") } ?: yearMonth

@Composable
private fun PlanTopBar(name: String, onBack: () -> Unit, onRename: () -> Unit, onPeriod: () -> Unit, onDismiss: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = MaterialTheme.spacing.smaller, vertical = MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More for $name") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                    onClick = { menu = false; onRename() }
                )
                DropdownMenuItem(
                    text = { Text("Change how often") },
                    leadingIcon = { Icon(Icons.Rounded.Schedule, null) },
                    onClick = { menu = false; onPeriod() }
                )
                DropdownMenuItem(
                    text = { Text("Not a subscription") },
                    leadingIcon = { Icon(Icons.Rounded.Block, null) },
                    onClick = { menu = false; onDismiss() }
                )
            }
        }
    }
}

/**
 * Suggested: "Not a subscription" beside an Add FAB. Active: "This ended" and
 * "Not a subscription". Ended: "Still paying" puts it back in the total.
 */
@Composable
private fun PlanActions(status: SubscriptionItemStatus, onConfirm: () -> Unit, onEnd: () -> Unit, onDismiss: () -> Unit, modifier: Modifier) {
    when (status) {
        SubscriptionItemStatus.SUGGESTED -> HorizontalFloatingToolbar(
            expanded = true,
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = onConfirm) {
                    Icon(Icons.Rounded.Check, contentDescription = "Add as a subscription")
                }
            },
            modifier = modifier
        ) {
            TextButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Block, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Not a subscription")
            }
        }
        SubscriptionItemStatus.ACTIVE -> HorizontalFloatingToolbar(expanded = true, modifier = modifier) {
            TextButton(onClick = onEnd) {
                Icon(Icons.Rounded.EventBusy, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("This ended")
            }
            TextButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Block, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Not a subscription")
            }
        }
        SubscriptionItemStatus.ENDED -> HorizontalFloatingToolbar(expanded = true, modifier = modifier) {
            TextButton(onClick = onConfirm) {
                Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Still paying")
            }
        }
    }
}
