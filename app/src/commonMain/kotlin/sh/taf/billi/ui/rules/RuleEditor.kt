package sh.taf.billi.ui.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.koin.compose.viewmodel.koinViewModel
import sh.taf.billi.data.IconRef
import sh.taf.billi.data.MerchantMatch
import sh.taf.billi.data.Rule
import sh.taf.billi.data.RuleSubscription
import sh.taf.billi.data.repository.PastEffect
import sh.taf.billi.notifications.UNASSIGNED_ACCOUNT_TYPE
import sh.taf.billi.platform.formatFixed
import sh.taf.billi.ui.components.AccountPicker
import sh.taf.billi.ui.components.CategoryPicker
import sh.taf.billi.ui.components.DetailHeader
import sh.taf.billi.ui.components.IconRefBadge
import sh.taf.billi.ui.components.MerchantIcon
import sh.taf.billi.ui.components.PictureBadge
import sh.taf.billi.ui.components.SettingsItemIcon
import sh.taf.billi.ui.components.SettingsSectionLabel
import sh.taf.billi.ui.components.SheetFieldCard
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.InPlaceBackHandler
import sh.taf.billi.ui.theme.spacing

/** Stands for a picked picture until the rule is saved and the picture gets its id. */
private val PENDING_IMAGE = IconRef.Image("pending")

/** Adds a rule when [initial] has no id, else edits it. Shows what it fits before anything is saved. */
@Composable
fun RuleEditor(initial: Rule, onBack: () -> Unit, viewModel: RulesViewModel = koinViewModel()) {
    val categories by viewModel.categories.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val currency by viewModel.currency.collectAsState()
    val haptics = rememberHaptics()

    var draft by remember { mutableStateOf(initial) }
    var amountMode by remember { mutableStateOf(AmountMode.of(initial)) }
    var low by remember { mutableStateOf(amountText(initial.amountMin)) }
    var high by remember { mutableStateOf(amountText(initial.amountMax)) }
    var image by remember { mutableStateOf<ByteArray?>(null) }
    var pickingIcon by remember { mutableStateOf(false) }

    val amountProblem = amountMode.problem(low, high)
    val rule = amountMode.apply(draft, low, high)
    val problem = when {
        amountProblem != null -> amountProblem
        !rule.hasCondition -> "Say which payments: a merchant, an amount or words in the message."
        !rule.hasAction -> "Pick at least one thing the rule does."
        rule.needsNewName -> "This rule fits only some of a merchant's payments. Give them a new name to set their icon or subscription."
        else -> null
    }
    val effect by produceState<PastEffect?>(null, rule, problem) {
        value = null
        delay(250)
        if (problem == null) value = viewModel.preview(rule)
    }

    InPlaceBackHandler(enabled = true, onBack = onBack)

    Column(Modifier.fillMaxSize()) {
        DetailHeader(title = if (initial.id == 0) "New rule" else "Edit rule", onBack = onBack)
        Column(Modifier.weight(1f).imePadding().navigationBarsPadding()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MaterialTheme.spacing.medium)
                    .padding(bottom = MaterialTheme.spacing.large),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
            ) {
                SettingsSectionLabel("When a payment matches all of these")
                Field("Merchant", draft.merchantText.orEmpty(), "Any merchant") { draft = draft.copy(merchantText = it) }
                if (!draft.merchantText.isNullOrBlank()) {
                    Chips(MerchantMatch.entries.map { it.id to it.label }, draft.merchantMatch ?: MerchantMatch.IS.id) {
                        draft = draft.copy(merchantMatch = it)
                    }
                }

                Label("Amount")
                Chips(AmountMode.entries.map { it.name to it.label }, amountMode.name) { amountMode = AmountMode.valueOf(it) }
                if (amountMode != AmountMode.ANY) {
                    Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
                        AmountField(if (amountMode == AmountMode.EXACT) "Amount" else "From", low, currency, Modifier.weight(1f)) { low = it }
                        if (amountMode == AmountMode.BETWEEN) AmountField("To", high, currency, Modifier.weight(1f)) { high = it }
                    }
                }

                Field("Message contains", draft.messageText.orEmpty(), "Any message") { draft = draft.copy(messageText = it) }
                AccountPicker(
                    accounts = accounts.filter { it.type != UNASSIGNED_ACCOUNT_TYPE },
                    selectedId = draft.accountId,
                    onSelect = { draft = draft.copy(accountId = it) },
                    placeholder = "Any account"
                )
                if (draft.accountId != null) Clear("Any account") { draft = draft.copy(accountId = null) }
                Chips(listOf("" to "Expenses and income", "expense" to "Expenses", "income" to "Income"), draft.type.orEmpty()) { picked ->
                    val type = picked.ifEmpty { null }
                    // A category of the other type could never apply.
                    val keep = type == null || draft.setCategoryType == null || draft.setCategoryType == type
                    draft = if (keep) draft.copy(type = type) else draft.copy(type = type, setCategoryName = null, setCategoryType = null)
                }

                SettingsSectionLabel("Do this")
                Field("Rename to", draft.setName.orEmpty(), "Keep the name") { draft = draft.copy(setName = it.ifBlank { null }) }
                val usable = categories.filter { draft.type == null || it.type == draft.type }
                CategoryPicker(
                    categories = usable,
                    selectedId = usable.firstOrNull { it.name == draft.setCategoryName && it.type == draft.setCategoryType }?.id,
                    onSelect = { id ->
                        categories.firstOrNull { it.id == id }?.let { draft = draft.copy(setCategoryName = it.name, setCategoryType = it.type) }
                    },
                    placeholder = "Keep the category"
                )
                if (draft.setCategoryName != null) {
                    Clear("Don't change the category") { draft = draft.copy(setCategoryName = null, setCategoryType = null) }
                }
                IconField(draft, image) { pickingIcon = true }
                Label("Subscriptions")
                Chips(
                    listOf("" to "Leave as is", RuleSubscription.TRACK.id to "Count as one", RuleSubscription.IGNORE.id to "Never suggest"),
                    draft.subscription.orEmpty()
                ) { draft = draft.copy(subscription = it.ifEmpty { null }) }

                PreviewCard(problem, effect)
            }

            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
                ) {
                    OutlinedButton(onClick = { haptics.click(); onBack() }) { Text("Cancel") }
                    Button(
                        onClick = {
                            haptics.confirm()
                            viewModel.save(rule, image)
                            onBack()
                        },
                        enabled = problem == null,
                        modifier = Modifier.weight(1f)
                    ) { Text("Save rule") }
                }
            }
        }
    }

    if (pickingIcon) {
        IconSheet(
            hasIcon = draft.setIcon != null,
            onPick = { ref, picked ->
                image = picked
                draft = draft.copy(setIcon = (if (picked != null) PENDING_IMAGE else ref)?.encode())
                pickingIcon = false
            },
            onDismiss = { pickingIcon = false },
            viewModel = viewModel
        )
    }
}

private enum class AmountMode(val label: String) {
    ANY("Any"), EXACT("Exactly"), BETWEEN("Between");

    fun problem(low: String, high: String): String? {
        val from = low.toDoubleOrNull()
        val to = high.toDoubleOrNull()
        return when (this) {
            ANY -> null
            EXACT -> if (from == null || from <= 0) "Enter the amount." else null
            BETWEEN -> if (from == null || to == null || from > to) "Enter a smaller and a larger amount." else null
        }
    }

    fun apply(rule: Rule, low: String, high: String): Rule = when (this) {
        ANY -> rule.copy(amountMin = null, amountMax = null)
        EXACT -> rule.copy(amountMin = low.toDoubleOrNull(), amountMax = low.toDoubleOrNull())
        BETWEEN -> rule.copy(amountMin = low.toDoubleOrNull(), amountMax = high.toDoubleOrNull())
    }

    companion object {
        fun of(rule: Rule): AmountMode = when {
            rule.amountMin == null && rule.amountMax == null -> ANY
            rule.amountMin == rule.amountMax -> EXACT
            else -> BETWEEN
        }
    }
}

private fun amountText(amount: Double?): String = when {
    amount == null -> ""
    amount % 1.0 == 0.0 -> amount.toLong().toString()
    else -> formatFixed(amount, 2, machine = true)
}

@Composable
private fun Field(label: String, value: String, empty: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(empty) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun AmountField(label: String, value: String, currency: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { typed -> onChange(typed.filter { it.isDigit() || it == '.' }) },
        label = { Text(label) },
        prefix = { Text(currency) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier
    )
}

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = MaterialTheme.spacing.small, top = MaterialTheme.spacing.small)
    )
}

@Composable
private fun Clear(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(text) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val haptics = rememberHaptics()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller)) {
        options.forEach { (id, label) ->
            FilterChip(selected = id == selected, onClick = { haptics.tick(); onSelect(id) }, label = { Text(label) })
        }
    }
}

@Composable
private fun IconField(rule: Rule, image: ByteArray?, onClick: () -> Unit) {
    SheetFieldCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val picture = remember(image) { image?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
            val own = IconRef.parse(rule.setIcon)
            when {
                picture != null -> PictureBadge(picture, 40.dp)
                own != null && IconRefBadge(own, 40.dp) -> Unit
                else -> MerchantIcon(listOf(rule.setName, rule.merchantText), 40.dp) {
                    SettingsItemIcon(
                        icon = Icons.Rounded.Image,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Spacer(Modifier.width(MaterialTheme.spacing.medium))
            Column {
                Text("Icon", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (rule.setIcon == null) "Picked by Billi" else "Your icon",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun PreviewCard(problem: String?, effect: PastEffect?) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = MaterialTheme.spacing.small),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Column(Modifier.padding(MaterialTheme.spacing.medium), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall)) {
            val on = MaterialTheme.colorScheme.onSecondaryContainer
            Text(
                when {
                    problem != null -> problem
                    effect == null -> "Checking your payments…"
                    effect.matches == 0 -> "Fits none of your payments yet"
                    else -> "Fits ${payments(effect.matches)} you already have"
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = on
            )
            if (problem == null && effect != null && effect.changes.isNotEmpty()) {
                effect.changes.take(3).forEach { Text(it.summary(), style = MaterialTheme.typography.bodySmall, color = on) }
                Text(
                    "They stay as they are unless you say so after saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = on.copy(alpha = 0.8f)
                )
            }
        }
    }
}
