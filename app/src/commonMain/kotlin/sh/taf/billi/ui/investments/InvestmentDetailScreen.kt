package sh.taf.billi.ui.investments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.ui.draw.clip
import kotlinx.datetime.daysUntil
import sh.taf.billi.data.SipSchedule
import sh.taf.billi.ui.home.OverviewShapes
import sh.taf.billi.ui.theme.LocalBadgeShape
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.taf.billi.data.InvestmentEntry
import sh.taf.billi.data.InvestmentEntryType
import sh.taf.billi.data.InvestmentSip
import sh.taf.billi.data.InvestmentSummary
import sh.taf.billi.data.ValueSource
import sh.taf.billi.platform.formatFixed
import sh.taf.billi.ui.components.LocalFloatingNavInset
import sh.taf.billi.ui.components.elasticCard
import sh.taf.billi.ui.components.groupPositionOf
import sh.taf.billi.ui.components.groupShape
import sh.taf.billi.ui.components.listPlacementSpring
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.handCursor
import sh.taf.billi.ui.theme.ExpenseRed
import sh.taf.billi.ui.theme.IncomeGreen
import sh.taf.billi.ui.theme.spacing

/** One holding: its value and returns, its SIPs, and every rupee in and out. */
@Composable
internal fun InvestmentDetailScreen(
    summary: InvestmentSummary,
    entries: List<InvestmentEntry>,
    values: List<sh.taf.billi.data.InvestmentValue>,
    currency: String,
    viewModel: InvestmentsViewModel,
    onBack: () -> Unit
) {
    val inv = summary.investment
    val haptics = rememberHaptics()
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<InvestmentEntry?>(null) }
    var sipEditing by remember { mutableStateOf<InvestmentSip?>(null) }
    var sipAdding by remember { mutableStateOf(false) }
    var valuing by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(
                name = inv.name,
                closed = inv.closed,
                onBack = onBack,
                onEdit = { details = true },
                onToggleClosed = { viewModel.setClosed(inv.id, !inv.closed) },
                onDelete = { confirmDelete = true }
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
                item(key = "hero") { Hero(currency, summary) }
                item(key = "performance") {
                    val today = remember { sh.taf.billi.data.repository.InvestmentRepository.today() }
                    val first = summary.firstEntryDate?.take(10)?.let(kotlinx.datetime.LocalDate::parse)
                    Box(Modifier.padding(top = MaterialTheme.spacing.medium)) {
                        PerformanceCard(
                            currency = currency, firstEntry = first, today = today,
                            returnsKnown = summary.valueSource != ValueSource.INVESTED
                        ) { days ->
                            sh.taf.billi.data.InvestmentHistory.series(inv, entries, values, days, today)
                        }
                    }
                }
                item(key = "sips:header") {
                    Label("SIPs", Modifier.padding(top = MaterialTheme.spacing.large))
                }
                if (summary.sips.isEmpty()) {
                    item(key = "sips:none") {
                        Text(
                            "No SIP. Start one to add an installment on schedule.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                itemsIndexed(summary.sips, key = { _, s -> "sip:${s.id}" }) { index, sip ->
                    SipRow(currency, sip, inv.closed, index, summary.sips.size) {
                        haptics.click()
                        sipEditing = sip
                    }
                }
                item(key = "entries:header") {
                    Label("History", Modifier.padding(top = MaterialTheme.spacing.large))
                    if (entries.isEmpty()) {
                        Text("Nothing yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                itemsIndexed(entries, key = { _, e -> e.id }) { index, e ->
                    Box(Modifier.animateItem(placementSpec = listPlacementSpring())) {
                        EntryRow(currency, summary, e, index, entries.size, onOpenTransaction = viewModel::openTransaction) {
                            haptics.click()
                            editing = e
                        }
                    }
                }
            }
        }
        if (!inv.closed) {
            Actions(
                onAdd = { haptics.click(); adding = true },
                onSip = { haptics.click(); sipAdding = true },
                onValue = { haptics.click(); valuing = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = MaterialTheme.spacing.medium + LocalFloatingNavInset.current)
            )
        }
    }

    if (adding) {
        EntrySheet(
            kind = summary.kind,
            entry = null,
            onDismiss = { adding = false },
            onSave = { type, amount, units, date, note ->
                viewModel.addEntry(inv.id, type, amount, units, date, note)
                adding = false
            }
        )
    }
    editing?.let { e ->
        EntrySheet(
            kind = summary.kind,
            entry = e,
            onDismiss = { editing = null },
            onSave = { type, amount, units, date, note ->
                viewModel.updateEntry(e.id, type, amount, units, date, note)
                editing = null
            },
            onDelete = {
                haptics.reject()
                viewModel.deleteEntry(e.id)
                editing = null
            }
        )
    }
    if (sipAdding) {
        SipSheet(
            sip = null,
            onDismiss = { sipAdding = false },
            onSave = { amount, freq, start, end ->
                viewModel.addSip(inv.id, amount, freq, start, end)
                sipAdding = false
            }
        )
    }
    sipEditing?.let { sip ->
        SipSheet(
            sip = sip,
            onDismiss = { sipEditing = null },
            onSave = { amount, freq, start, end ->
                viewModel.updateSip(sip.id, amount, freq, start, end)
                sipEditing = null
            },
            // A closed holding takes no new money, so its SIPs stay stopped.
            onToggleActive = if (inv.closed) null else {
                {
                    viewModel.setSipActive(sip.id, !sip.active)
                    sipEditing = null
                }
            },
            onDelete = {
                haptics.reject()
                viewModel.deleteSip(sip.id)
                sipEditing = null
            }
        )
    }
    if (valuing) {
        ValueSheet(
            currency = currency,
            summary = summary,
            onDismiss = { valuing = false },
            onSave = {
                viewModel.setValue(inv.id, it)
                valuing = false
            }
        )
    }
    if (details) {
        DetailsSheet(
            investment = inv,
            onDismiss = { details = false },
            onSave = { name, kind, ref, rate, note ->
                viewModel.updateDetails(inv.id, name, kind, ref, rate, note)
                details = false
            }
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${inv.name}?") },
            text = {
                Text(
                    "Its history and SIPs go too. Bank transactions stay where they are. " +
                        "To keep the history, mark it closed instead."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(inv.id, inv.name)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun TopBar(
    name: String,
    closed: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onToggleClosed: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = MaterialTheme.spacing.smaller, vertical = MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
        Text(
            name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = "Edit $name") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More for $name") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(if (closed) "Reopen" else "Mark as closed") },
                    leadingIcon = { Icon(if (closed) Icons.Rounded.Unarchive else Icons.Rounded.Inventory2, null) },
                    onClick = { menu = false; onToggleClosed() }
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                    onClick = { menu = false; onDelete() }
                )
            }
        }
    }
}

@Composable
private fun Hero(currency: String, s: InvestmentSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            KindBadge(s, size = 40)
            Spacer(Modifier.width(MaterialTheme.spacing.small))
            Text(
                listOfNotNull(s.kind.label, s.investment.reference, if (s.investment.closed) "Closed" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(formatMoney(currency, s.value), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            ReturnPill(currency, s.gain, s.gainPercent)
            if (s.gainPercent != null) Spacer(Modifier.width(MaterialTheme.spacing.small))
            Text(
                when (s.valueSource) {
                    ValueSource.ENTERED -> {
                        val day = dayLabel(s.investment.valueAsOf.orEmpty().take(10))
                        "Value set " + if (day == "Today" || day == "Yesterday") day.lowercase() else "on $day"
                    }
                    ValueSource.RATE -> "At ${formatFixed(s.investment.ratePercent ?: 0.0, 2)}% a year"
                    ValueSource.INVESTED -> "Update the value to see returns"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val units = s.units
        val avgCost = if (units != null && units > 0 && s.invested > 0) s.invested / units else null
        Column(verticalArrangement = Arrangement.spacedBy(OverviewShapes.gap), modifier = Modifier.padding(top = MaterialTheme.spacing.small)) {
            Row(horizontalArrangement = Arrangement.spacedBy(OverviewShapes.gap)) {
                StatTile("Invested", formatMoney(currency, s.invested), Modifier.weight(1f), OverviewShapes.hero)
                StatTile(
                    "Returns", s.gainPercent?.let { signedMoney(currency, s.gain) } ?: "—", Modifier.weight(1f),
                    RoundedCornerShape(topStart = 28.dp, topEnd = 32.dp, bottomStart = 12.dp, bottomEnd = 12.dp),
                    valueColor = s.gainPercent?.let { gainColor(s.gain) }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(OverviewShapes.gap)) {
                StatTile(
                    "XIRR",
                    s.xirr?.let(::signedPercent) ?: if (s.valueSource == ValueSource.INVESTED) "—" else "After 3 months",
                    Modifier.weight(1f), OverviewShapes.leftTile,
                    valueColor = s.xirr?.let { gainColor(it) },
                    caption = "Yearly return"
                )
                if (units != null) {
                    StatTile(
                        s.kind.unitName.replaceFirstChar { it.uppercase() }, formatUnits(units), Modifier.weight(1f), OverviewShapes.rightTile,
                        caption = avgCost?.let { "Avg cost " + formatMoney(currency, it) }
                    )
                } else {
                    StatTile(
                        "Since", s.firstEntryDate?.let { dayLabel(it.take(10)) } ?: "—", Modifier.weight(1f), OverviewShapes.rightTile,
                        caption = if (s.entryCount == 1) "1 entry" else "${s.entryCount} entries"
                    )
                }
            }
        }
        if (s.investment.note.isNotBlank()) {
            Text(s.investment.note, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(bottom = MaterialTheme.spacing.smaller)
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SipRow(currency: String, sip: InvestmentSip, closed: Boolean, index: Int, count: Int, onClick: () -> Unit) {
    val today = remember { sh.taf.billi.data.repository.InvestmentRepository.today() }
    val next = if (!closed && sip.active) SipSchedule.nextDue(sip, today) else null
    val running = next != null
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().elasticCard().handCursor(),
        shape = groupShape(groupPositionOf(index, count)),
        color = if (running) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer
    ) {
        val on = if (running) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
        Column(Modifier.padding(MaterialTheme.spacing.medium), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (running) Icons.Rounded.Autorenew else Icons.Rounded.PauseCircle, null, tint = on)
                Spacer(Modifier.width(MaterialTheme.spacing.small))
                Text(sipLine(currency, sip), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = on, modifier = Modifier.weight(1f))
                if (next != null) {
                    Text(inDays(today.daysUntil(next)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = on)
                }
            }
            if (next != null) {
                val progress = periodProgress(sip, today.daysUntil(next))
                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = on,
                    trackColor = on.copy(alpha = 0.18f)
                )
            }
            Text(
                sipStatus(sip, closed) + " · since " + dayLabel(sip.startDate.take(10)),
                style = MaterialTheme.typography.bodySmall,
                color = on.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
private fun EntryRow(
    currency: String,
    s: InvestmentSummary,
    e: InvestmentEntry,
    index: Int,
    count: Int,
    onOpenTransaction: (String) -> Unit,
    onClick: () -> Unit
) {
    val type = InvestmentEntryType.fromId(e.type)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().handCursor(),
        shape = groupShape(groupPositionOf(index, count)),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val tone = if (type.inflow) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
            val onTone = if (type.inflow) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
            Box(
                Modifier.size(36.dp).clip(LocalBadgeShape.current).background(tone),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    when (type) {
                        InvestmentEntryType.SIP -> Icons.Rounded.Autorenew
                        InvestmentEntryType.LUMP_SUM -> Icons.Rounded.Add
                        InvestmentEntryType.WITHDRAWAL -> Icons.Rounded.Remove
                    },
                    null, tint = onTone, modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(MaterialTheme.spacing.medium))
            Column(Modifier.weight(1f)) {
                Text(
                    listOfNotNull(type.label, e.note.ifBlank { null }).joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOfNotNull(
                        dayLabel(e.entryDate.take(10)),
                        e.units?.let { "${formatUnits(it)} ${s.kind.unitName}" },
                        if (type == InvestmentEntryType.SIP && e.transactionSyncId == null) "No debit found yet" else null
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            e.transactionSyncId?.let { syncId ->
                IconButton(onClick = { onOpenTransaction(syncId) }) {
                    Icon(Icons.Rounded.Link, contentDescription = "Open the bank transaction", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Text(
                (if (type.inflow) "+" else "−") + formatMoney(currency, e.amount),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (type.inflow) IncomeGreen else ExpenseRed
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Actions(onAdd: () -> Unit, onSip: () -> Unit, onValue: () -> Unit, modifier: Modifier) {
    HorizontalFloatingToolbar(
        expanded = true,
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = onAdd) {
                Icon(Icons.Rounded.Add, contentDescription = "Add money")
            }
        },
        modifier = modifier
    ) {
        TextButton(onClick = onSip) {
            Icon(Icons.Rounded.Autorenew, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("SIP")
        }
        TextButton(onClick = onValue) {
            Icon(Icons.Rounded.Sell, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Update value")
        }
    }
}
