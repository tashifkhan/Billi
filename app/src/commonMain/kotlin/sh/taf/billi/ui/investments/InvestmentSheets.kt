@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package sh.taf.billi.ui.investments

import sh.taf.billi.ui.moments.Moment
import sh.taf.billi.ui.moments.LocalMoments
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import sh.taf.billi.data.Investment
import sh.taf.billi.data.InvestmentEntry
import sh.taf.billi.data.InvestmentEntryType
import sh.taf.billi.data.InvestmentKind
import sh.taf.billi.data.InvestmentSip
import sh.taf.billi.data.InvestmentSummary
import sh.taf.billi.data.SipFrequency
import sh.taf.billi.data.UntrackedInvestmentPayment
import sh.taf.billi.data.repository.NewInvestment
import sh.taf.billi.ui.components.AdaptiveSheet
import sh.taf.billi.ui.components.PillTabs
import sh.taf.billi.ui.debts.DebtDateButton
import sh.taf.billi.ui.debts.nowEntryDate
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.theme.spacing

/** A sheet's scrolling column with the title on top. */
@Composable
private fun SheetBody(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.spacing.medium)
            .padding(bottom = MaterialTheme.spacing.extraLarge),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth()) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.isEmpty() || it.amountOrNull() != null || it == ".") onChange(it) },
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

@Composable
private fun TextField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SaveButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    Button(
        onClick = {
            haptics.confirm()
            onClick()
        },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = MaterialTheme.shapes.extraLarge
    ) { Text(label, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = MaterialTheme.spacing.smaller)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KindPicker(selected: InvestmentKind, onSelect: (InvestmentKind) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        InvestmentKind.entries.forEach { kind ->
            FilterChip(
                selected = kind == selected,
                onClick = { onSelect(kind) },
                label = { Text(kind.label) },
                leadingIcon = { Icon(kind.icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FrequencyPicker(selected: SipFrequency, onSelect: (SipFrequency) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller)) {
        SipFrequency.entries.forEach { f ->
            FilterChip(selected = f == selected, onClick = { onSelect(f) }, label = { Text(f.label) })
        }
    }
}

private enum class AddMode { LUMP_SUM, SIP }

/**
 * A new holding: what it is, then either a one-time amount or a SIP. A SIP
 * that started in the past fills in every installment up to today.
 */
@Composable
internal fun AddInvestmentSheet(
    currency: String,
    onDismiss: () -> Unit,
    onSave: (NewInvestment) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(InvestmentKind.MUTUAL_FUND) }
    var reference by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(AddMode.LUMP_SUM) }
    var amount by remember { mutableStateOf("") }
    var units by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(nowEntryDate()) }
    var frequency by remember { mutableStateOf(SipFrequency.MONTHLY) }
    var rate by remember { mutableStateOf("") }
    var rateTouched by remember { mutableStateOf(false) }
    var value by remember { mutableStateOf("") }

    val shownRate = if (rateTouched) rate else kind.defaultRate?.let(::plainNumber).orEmpty()
    val parsedAmount = amount.amountOrNull()?.takeIf { it > 0 }

    AdaptiveSheet(onDismissRequest = onDismiss) {
        SheetBody("Add investment") {
            KindPicker(kind) { kind = it }
            TextField(name, { name = it }, when (kind) {
                InvestmentKind.MUTUAL_FUND -> "Fund name"
                InvestmentKind.STOCK -> "Company or ticker"
                InvestmentKind.CRYPTO -> "Coin"
                InvestmentKind.EPF, InvestmentKind.PPF, InvestmentKind.NPS -> "Name, like \"${kind.label}\""
                else -> "Name"
            })
            TextField(reference, { reference = it }, when (kind) {
                InvestmentKind.MUTUAL_FUND -> "Folio number (optional)"
                InvestmentKind.STOCK -> "Exchange or demat (optional)"
                InvestmentKind.EPF -> "UAN (optional)"
                else -> "Account or reference (optional)"
            })
            PillTabs(
                options = listOf("Lump sum" to AddMode.LUMP_SUM, "SIP" to AddMode.SIP),
                selected = mode,
                onSelect = { mode = it }
            )
            when (mode) {
                AddMode.LUMP_SUM -> {
                    NumberField(amount, { amount = it }, when (kind) {
                        InvestmentKind.EPF, InvestmentKind.PPF, InvestmentKind.NPS -> "Amount put in so far"
                        else -> "Amount invested"
                    })
                    if (kind.hasUnits) NumberField(units, { units = it }, "${kind.unitName.replaceFirstChar { it.uppercase() }} bought (optional)")
                    DebtDateButton(iso = date, onChange = { date = it })
                }
                AddMode.SIP -> {
                    NumberField(amount, { amount = it }, "Installment amount")
                    FrequencyPicker(frequency) { frequency = it }
                    SectionLabel("First installment")
                    DebtDateButton(iso = date, onChange = { date = it })
                    Text(
                        "Installments from that day up to today are added now. Later ones are added as they come due, " +
                            "and each is matched to its bank debit when Billi has one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (kind.usesRate) {
                NumberField(shownRate, { rate = it; rateTouched = true }, "Interest rate, % a year")
            }
            NumberField(value, { value = it }, "What it's worth now (optional)")
            SaveButton("Add", enabled = name.isNotBlank() && parsedAmount != null) {
                val amt = parsedAmount ?: return@SaveButton
                onSave(
                    NewInvestment(
                        name = name,
                        kind = kind,
                        reference = reference,
                        ratePercent = if (kind.usesRate) shownRate.amountOrNull() else null,
                        lumpSum = if (mode == AddMode.LUMP_SUM) amt else 0.0,
                        lumpSumUnits = if (mode == AddMode.LUMP_SUM && kind.hasUnits) units.amountOrNull() else null,
                        lumpSumDate = date,
                        sipAmount = if (mode == AddMode.SIP) amt else 0.0,
                        sipFrequency = frequency,
                        sipStart = date.take(10),
                        currentValue = value.amountOrNull()
                    )
                )
            }
        }
    }
}

/** Adds money in or out, or edits an entry. SIP installments can be edited but not created here. */
@Composable
internal fun EntrySheet(
    kind: InvestmentKind,
    entry: InvestmentEntry?,
    onDismiss: () -> Unit,
    onSave: (InvestmentEntryType, Double, Double?, String, String) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val initialType = entry?.let { InvestmentEntryType.fromId(it.type) } ?: InvestmentEntryType.LUMP_SUM
    var type by remember { mutableStateOf(initialType) }
    var amount by remember { mutableStateOf(entry?.amount?.let(::plainNumber).orEmpty()) }
    var units by remember { mutableStateOf(entry?.units?.let(::plainNumber).orEmpty()) }
    var date by remember { mutableStateOf(entry?.entryDate ?: nowEntryDate()) }
    var note by remember { mutableStateOf(entry?.note.orEmpty()) }
    val parsed = amount.amountOrNull()?.takeIf { it > 0 }
    val types = if (initialType == InvestmentEntryType.SIP) {
        listOf("SIP" to InvestmentEntryType.SIP, "Withdrawal" to InvestmentEntryType.WITHDRAWAL)
    } else {
        listOf("Invest" to InvestmentEntryType.LUMP_SUM, "Withdraw" to InvestmentEntryType.WITHDRAWAL)
    }

    AdaptiveSheet(onDismissRequest = onDismiss) {
        SheetBody(if (entry == null) "Add money" else "Edit entry") {
            PillTabs(options = types, selected = type, onSelect = { type = it })
            NumberField(amount, { amount = it }, "Amount")
            if (kind.hasUnits) {
                NumberField(units, { units = it }, "${kind.unitName.replaceFirstChar { it.uppercase() }} (optional)")
            }
            DebtDateButton(iso = date, onChange = { date = it })
            TextField(note, { note = it }, "Note (optional)")
            SaveButton("Save", enabled = parsed != null) {
                onSave(type, parsed ?: return@SaveButton, units.amountOrNull(), date, note)
            }
            if (onDelete != null) {
                TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete entry", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** A new SIP or changes to one, with pause and delete for an existing SIP. */
@Composable
internal fun SipSheet(
    sip: InvestmentSip?,
    onDismiss: () -> Unit,
    onSave: (Double, SipFrequency, String, String?) -> Unit,
    onToggleActive: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    var amount by remember { mutableStateOf(sip?.amount?.let(::plainNumber).orEmpty()) }
    var frequency by remember { mutableStateOf(sip?.let { SipFrequency.fromId(it.frequency) } ?: SipFrequency.MONTHLY) }
    var start by remember { mutableStateOf(sip?.startDate?.let { "${it}T00:00:00" } ?: nowEntryDate()) }
    var end by remember { mutableStateOf(sip?.endDate?.let { "${it}T00:00:00" }) }
    val parsed = amount.amountOrNull()?.takeIf { it > 0 }

    AdaptiveSheet(onDismissRequest = onDismiss) {
        SheetBody(
            if (sip == null) "Start a SIP" else "Edit SIP",
            if (sip == null) "Installments up to today are added now, the rest as they come due." else
                "Changes apply to installments from now on. Ones already added keep their amount."
        ) {
            NumberField(amount, { amount = it }, "Installment amount")
            FrequencyPicker(frequency) { frequency = it }
            SectionLabel("First installment")
            DebtDateButton(iso = start, onChange = { start = it })
            SectionLabel("Last installment")
            val currentEnd = end
            if (currentEnd == null) {
                TextButton(onClick = { end = start }) { Text("Set an end date") }
            } else {
                DebtDateButton(iso = currentEnd, onChange = { end = it })
                TextButton(onClick = { end = null }) { Text("No end date") }
            }
            val endBeforeStart = end?.let { it.take(10) < start.take(10) } == true
            if (endBeforeStart) {
                Text(
                    "The last installment can't be before the first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            SaveButton("Save", enabled = parsed != null && !endBeforeStart) {
                onSave(parsed ?: return@SaveButton, frequency, start.take(10), end?.take(10))
            }
            if (sip != null && onToggleActive != null) {
                TextButton(onClick = onToggleActive, modifier = Modifier.fillMaxWidth()) {
                    Text(if (sip.active) "Pause SIP" else "Resume SIP")
                }
            }
            if (onDelete != null) {
                TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete SIP", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/**
 * Sets what a holding is worth today. Unit-priced kinds with units on record
 * can take the NAV or price instead, and Billi multiplies.
 */
@Composable
internal fun ValueSheet(
    currency: String,
    summary: InvestmentSummary,
    onDismiss: () -> Unit,
    onSave: (Double?) -> Unit
) {
    val kind = summary.kind
    val units = summary.units?.takeIf { it > 0 }
    var byPrice by remember { mutableStateOf(units != null) }
    var text by remember { mutableStateOf("") }
    val parsed = text.amountOrNull()?.takeIf { it >= 0 }
    val total = if (byPrice && units != null) parsed?.let { it * units } else parsed

    AdaptiveSheet(onDismissRequest = onDismiss) {
        SheetBody("Update value", "Money you add later goes on top of this, so you only need to update it now and then.") {
            if (units != null) {
                PillTabs(
                    options = listOf(kind.priceName to true, "Total value" to false),
                    selected = byPrice,
                    onSelect = { byPrice = it; text = "" }
                )
            }
            NumberField(text, { text = it }, if (byPrice && units != null) "${kind.priceName} today" else "Worth today")
            if (byPrice && units != null && total != null) {
                Text(
                    "${formatUnits(units)} ${kind.unitName} × ${formatMoney(currency, parsed ?: 0.0)} = ${formatMoney(currency, total)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SaveButton("Save", enabled = total != null) { onSave(total) }
            if (summary.investment.currentValue != null) {
                TextButton(onClick = { onSave(null) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (summary.investment.ratePercent != null) "Go back to the interest rate" else "Clear the value")
                }
            }
        }
    }
}

/** Name, kind, reference, rate and note. */
@Composable
internal fun DetailsSheet(
    investment: Investment,
    onDismiss: () -> Unit,
    onSave: (String, InvestmentKind, String?, Double?, String) -> Unit
) {
    var name by remember { mutableStateOf(investment.name) }
    var kind by remember { mutableStateOf(InvestmentKind.fromId(investment.kind)) }
    var reference by remember { mutableStateOf(investment.reference.orEmpty()) }
    var rate by remember { mutableStateOf(investment.ratePercent?.let(::plainNumber).orEmpty()) }
    var note by remember { mutableStateOf(investment.note) }

    AdaptiveSheet(onDismissRequest = onDismiss) {
        SheetBody("Edit details") {
            KindPicker(kind) { kind = it }
            TextField(name, { name = it }, "Name")
            TextField(reference, { reference = it }, "Folio, ticker or account (optional)")
            NumberField(rate, { rate = it }, "Interest rate, % a year (optional)")
            TextField(note, { note = it }, "Note (optional)")
            SaveButton("Save", enabled = name.isNotBlank()) {
                onSave(name, kind, reference, rate.amountOrNull(), note)
            }
        }
    }
}

/**
 * Files a payment the bank SMS called an investment: into an existing
 * holding, or as the first money in a new one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClaimPaymentSheet(
    currency: String,
    payment: UntrackedInvestmentPayment,
    holdings: List<InvestmentSummary>,
    onDismiss: () -> Unit,
    onClaim: (investmentId: Int, type: InvestmentEntryType, units: Double?) -> Unit,
    onClaimNew: (NewInvestment, InvestmentEntryType, Double?) -> Unit
) {
    val open = holdings.filter { !it.investment.closed }
    var target by remember { mutableStateOf(open.firstOrNull()?.investment?.id) }
    var name by remember { mutableStateOf(payment.merchantName.orEmpty()) }
    var kind by remember { mutableStateOf(InvestmentKind.MUTUAL_FUND) }
    var sip by remember { mutableStateOf(false) }
    var units by remember { mutableStateOf("") }
    val chosen = open.firstOrNull { it.investment.id == target }
    val unitKind = chosen?.kind ?: kind

    AdaptiveSheet(onDismissRequest = onDismiss) {
        SheetBody(
            "Add to an investment",
            formatMoney(currency, payment.amount) + " · " + dayLabel(payment.transactionDate.take(10)) +
                (payment.merchantName?.let { " · $it" } ?: "")
        ) {
            SectionLabel("Which one")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller)) {
                open.forEach { h ->
                    FilterChip(
                        selected = target == h.investment.id,
                        onClick = { target = h.investment.id },
                        label = { Text(h.investment.name) },
                        leadingIcon = { Icon(h.kind.icon, null, modifier = Modifier.size(18.dp)) }
                    )
                }
                FilterChip(selected = target == null, onClick = { target = null }, label = { Text("New") })
            }
            if (target == null) {
                KindPicker(kind) { kind = it }
                TextField(name, { name = it }, "Name")
            }
            PillTabs(
                options = listOf("Lump sum" to false, "SIP installment" to true),
                selected = sip,
                onSelect = { sip = it }
            )
            if (unitKind.hasUnits) {
                NumberField(units, { units = it }, "${unitKind.unitName.replaceFirstChar { it.uppercase() }} (optional)")
            }
            val type = if (sip) InvestmentEntryType.SIP else InvestmentEntryType.LUMP_SUM
            SaveButton("Add", enabled = target != null || name.isNotBlank()) {
                val id = target
                if (id != null) {
                    onClaim(id, type, units.amountOrNull())
                } else {
                    onClaimNew(NewInvestment(name = name, kind = kind, ratePercent = kind.defaultRate), type, units.amountOrNull())
                }
            }
        }
    }
}

/** The add sheet the + button opens on the Investments tab. */
@Composable
fun AddInvestmentSheetHost(
    viewModel: InvestmentsViewModel = org.koin.compose.viewmodel.koinViewModel(),
    onDismiss: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val moments = LocalMoments.current
    AddInvestmentSheet(
        currency = settings?.currency ?: "₹",
        onDismiss = onDismiss,
        onSave = {
            viewModel.add(it)
            onDismiss()
            moments.show(Moment.Tucked(it.name.trim(), amount = null))
        }
    )
}

/** The investment debits no holding claims yet. Picking one opens the claim sheet. */
@Composable
internal fun UntrackedSheet(
    currency: String,
    payments: List<UntrackedInvestmentPayment>,
    onDismiss: () -> Unit,
    onPick: (UntrackedInvestmentPayment) -> Unit
) {
    AdaptiveSheet(onDismissRequest = onDismiss) {
        SheetBody(
            "Payments to file",
            "Debits from the last ${sh.taf.billi.data.repository.InvestmentRepository.UNTRACKED_DAYS} days filed under " +
                "Investments that no holding has yet. Pick one to add it to a holding."
        ) {
            payments.forEachIndexed { index, p ->
                androidx.compose.material3.Surface(
                    onClick = { onPick(p) },
                    shape = sh.taf.billi.ui.components.groupShape(sh.taf.billi.ui.components.groupPositionOf(index, payments.size)),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    androidx.compose.foundation.layout.Row(
                        Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = 14.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                p.merchantName?.takeIf { it.isNotBlank() } ?: p.note.ifBlank { "Investment payment" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Text(
                                dayLabel(p.transactionDate.take(10)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(formatMoney(currency, p.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
