package sh.taf.billi.ui.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import sh.taf.billi.core.SnackbarManager
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.PastChange
import sh.taf.billi.data.repository.PastEffect
import sh.taf.billi.data.repository.RuleRepository
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.theme.spacing

/**
 * The question asked after a rule is saved: change the payments already here
 * too? Saved payments only ever change through [changePast]. App-wide, because
 * rules are saved from the editor, a transaction and Home's selection.
 */
class RulePrompts(
    private val rules: RuleRepository,
    private val categories: CategoryRepository,
    private val snackbar: SnackbarManager
) {
    data class Ask(val ruleIds: List<Int>, val effect: PastEffect)

    private val _ask = MutableStateFlow<Ask?>(null)
    val ask: StateFlow<Ask?> = _ask.asStateFlow()

    /** Asks when the rules would change something. Says nothing otherwise. */
    suspend fun askAboutPast(ruleIds: List<Int>) {
        if (ruleIds.isEmpty()) return
        val effect = rules.pastEffectOf(ruleIds)
        if (effect.changes.isNotEmpty()) _ask.value = Ask(ruleIds, effect)
    }

    fun keepPast() {
        _ask.value = null
    }

    suspend fun changePast() {
        val ask = _ask.value ?: return
        _ask.value = null
        val changed = rules.applyToPast(ask.ruleIds, categories::findOrCreateCategory)
        // A renamed payment may now belong to a plan the rule tracks.
        ask.ruleIds.forEach { rules.decideSubscriptions(it) }
        snackbar.show("Changed ${payments(changed)}")
    }
}

internal fun payments(n: Int): String = if (n == 1) "1 payment" else "$n payments"

/** "Swiggy Ltd → Swiggy, Food & Dining" */
internal fun PastChange.summary(): String {
    val old = payment.merchantName?.takeIf { it.isNotBlank() } ?: "No name"
    return listOfNotNull(name?.let { "$old → $it" } ?: old, categoryName).joinToString(if (name == null) " → " else ", ")
}

@Composable
fun RulePromptDialog(prompts: RulePrompts = koinInject()) {
    val ask by prompts.ask.collectAsState()
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val current = ask ?: return
    val count = current.effect.changes.size
    AlertDialog(
        onDismissRequest = prompts::keepPast,
        title = { Text("Change past payments too?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
                Text("The rule is saved for new payments. It also fits ${payments(count)} you already have.")
                current.effect.changes.take(SHOWN).forEach { change ->
                    Text(
                        dayLabel(change.payment.transactionDate.take(10)) + " · " + change.summary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (count > SHOWN) {
                    Text("and ${count - SHOWN} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (current.effect.keptByHand > 0) {
                    Text(
                        "${payments(current.effect.keptByHand)} you edited yourself keep what you set.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { haptics.confirm(); scope.launch { prompts.changePast() } }) { Text("Change ${payments(count)}") }
        },
        dismissButton = { TextButton(onClick = prompts::keepPast) { Text("Only new ones") } }
    )
}

private const val SHOWN = 4
