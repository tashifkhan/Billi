package sh.taf.billi.ui.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import sh.taf.billi.data.Account
import sh.taf.billi.data.IconRef
import sh.taf.billi.data.MerchantMatch
import sh.taf.billi.data.Rule
import sh.taf.billi.data.RuleSubscription
import sh.taf.billi.ui.components.DetailHeader
import sh.taf.billi.ui.components.EmptyState
import sh.taf.billi.ui.components.IconRefBadge
import sh.taf.billi.ui.components.MerchantIcon
import sh.taf.billi.ui.components.SettingsItemIcon
import sh.taf.billi.ui.components.groupPositionOf
import sh.taf.billi.ui.components.groupShape
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.PlatformBackHandler
import sh.taf.billi.ui.platform.handCursor
import sh.taf.billi.ui.theme.spacing

/** Every smart rule, first to run at the top. Tap one to edit it. */
@Composable
fun RulesScreen(onBack: () -> Unit, viewModel: RulesViewModel = koinViewModel()) {
    val rules by viewModel.rules.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val currency by viewModel.currency.collectAsState()
    var editing by remember { mutableStateOf<Rule?>(null) }

    editing?.let { rule ->
        RuleEditor(initial = rule, onBack = { editing = null }, viewModel = viewModel)
        return
    }
    PlatformBackHandler(onBack = onBack)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            DetailHeader(title = "Smart rules", onBack = onBack)
            val list = rules ?: return@Column
            if (list.isEmpty()) {
                EmptyState(
                    title = "No rules yet",
                    subtitle = "A rule renames, sorts or gives an icon to payments as they arrive. " +
                        "Add one here, or open a payment and tap Make a rule."
                )
                return@Column
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = MaterialTheme.spacing.medium,
                    end = MaterialTheme.spacing.medium,
                    top = MaterialTheme.spacing.small,
                    bottom = 112.dp
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "how") {
                    Text(
                        "When two rules disagree, the higher one wins.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = MaterialTheme.spacing.small, bottom = MaterialTheme.spacing.small)
                    )
                }
                itemsIndexed(list, key = { _, rule -> rule.id }) { index, rule ->
                    RuleRow(
                        rule = rule,
                        whenText = ruleWhen(rule, currency, accounts),
                        index = index,
                        count = list.size,
                        onOpen = { editing = rule },
                        onEnabled = { viewModel.setEnabled(rule, it) },
                        onMove = { viewModel.move(rule, it) },
                        onDelete = { viewModel.delete(rule) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { editing = blankRule() },
            // The button hides its text from screen readers and reads the icon's label.
            icon = { Icon(Icons.Rounded.Add, contentDescription = "New rule") },
            text = { Text("New rule") },
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(MaterialTheme.spacing.medium)
        )
    }
}

@Composable
private fun RuleRow(
    rule: Rule,
    whenText: String,
    index: Int,
    count: Int,
    onOpen: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberHaptics()
    var menu by remember { mutableStateOf(false) }
    Surface(
        onClick = { haptics.click(); onOpen() },
        modifier = modifier.fillMaxWidth().handCursor(),
        shape = groupShape(groupPositionOf(index, count)),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            Modifier.padding(start = MaterialTheme.spacing.medium, top = 14.dp, bottom = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.weight(1f).alpha(if (rule.enabled) 1f else 0.5f), verticalAlignment = Alignment.CenterVertically) {
                RuleIcon(rule)
                Spacer(Modifier.width(MaterialTheme.spacing.medium))
                Column(Modifier.weight(1f)) {
                    Text(ruleThen(rule), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(whenText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.width(MaterialTheme.spacing.small))
            Switch(checked = rule.enabled, onCheckedChange = { haptics.toggle(on = it); onEnabled(it) })
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More for this rule") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    fun pick(action: () -> Unit) {
                        menu = false
                        action()
                    }
                    if (index > 0) DropdownMenuItem(text = { Text("Move up") }, onClick = { pick { onMove(-1) } })
                    if (index < count - 1) DropdownMenuItem(text = { Text("Move down") }, onClick = { pick { onMove(1) } })
                    DropdownMenuItem(
                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        onClick = { pick { haptics.reject(); onDelete() } }
                    )
                }
            }
        }
    }
}

@Composable
private fun RuleIcon(rule: Rule) {
    val own = IconRef.parse(rule.setIcon)
    if (own != null && IconRefBadge(own, 40.dp)) return
    MerchantIcon(listOf(rule.setName, rule.merchantText), 40.dp) {
        SettingsItemIcon(
            icon = Icons.Rounded.AutoFixHigh,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

internal fun blankRule(): Rule = Rule(merchantMatch = MerchantMatch.IS.id, merchantText = "", createdAt = "", updatedAt = "")

/** "Rename to Swiggy, put in Food & Dining" */
internal fun ruleThen(rule: Rule): String = listOfNotNull(
    rule.setName?.let { "rename to $it" },
    rule.setCategoryName?.let { "put in $it" },
    rule.setIcon?.let { "set the icon" },
    when (RuleSubscription.fromId(rule.subscription)) {
        RuleSubscription.TRACK -> "count as a subscription"
        RuleSubscription.IGNORE -> "never a subscription"
        null -> null
    }
).joinToString(", ").replaceFirstChar { it.uppercase() }

/** "Merchant is SWIGGY LTD, ₹49.00, from HDFC ····1234" */
internal fun ruleWhen(rule: Rule, currency: String, accounts: List<Account>): String {
    val min = rule.amountMin
    val max = rule.amountMax
    return listOfNotNull(
        rule.merchantText?.takeIf { it.isNotBlank() }?.let { text ->
            "merchant ${(MerchantMatch.fromId(rule.merchantMatch) ?: MerchantMatch.IS).label.lowercase()} $text"
        },
        when {
            min != null && min == max -> formatMoney(currency, min)
            min != null && max != null -> "${formatMoney(currency, min)} to ${formatMoney(currency, max)}"
            min != null -> "${formatMoney(currency, min)} or more"
            max != null -> "up to ${formatMoney(currency, max)}"
            else -> null
        },
        rule.messageText?.takeIf { it.isNotBlank() }?.let { "message contains \"$it\"" },
        rule.accountId?.let { id -> "from ${accounts.firstOrNull { it.id == id }?.name ?: "one account"}" },
        when (rule.type) { "expense" -> "expenses only"; "income" -> "income only"; else -> null }
    ).joinToString(", ").replaceFirstChar { it.uppercase() }
}
