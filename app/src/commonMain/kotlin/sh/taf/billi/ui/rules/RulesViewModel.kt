package sh.taf.billi.ui.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sh.taf.billi.core.AppLockGuard
import sh.taf.billi.core.SnackbarManager
import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import sh.taf.billi.data.IconRef
import sh.taf.billi.data.Rule
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.PastEffect
import sh.taf.billi.data.repository.RuleRepository
import sh.taf.billi.data.repository.SettingsRepository

/** The Smart rules screen, the rule editor and the icon sheet. */
class RulesViewModel(
    private val repository: RuleRepository,
    categoryRepository: CategoryRepository,
    accountRepository: AccountRepository,
    settingsRepository: SettingsRepository,
    private val prompts: RulePrompts,
    private val lockGuard: AppLockGuard,
    private val snackbar: SnackbarManager
) : ViewModel() {

    /** Null until the first read, so the empty state doesn't flash. */
    val rules: StateFlow<List<Rule>?> = repository.rules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val categories: StateFlow<List<Category>> = categoryRepository.allCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val accounts: StateFlow<List<Account>> = accountRepository.allAccounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currency: StateFlow<String> = settingsRepository.settings
        .map { it?.currency ?: "₹" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "₹")

    suspend fun preview(rule: Rule): PastEffect = repository.pastEffect(listOf(rule))

    fun save(rule: Rule, image: ByteArray?) {
        viewModelScope.launch {
            val before = rules.value?.firstOrNull { it.id == rule.id }
            val id = repository.save(rule, image)
            // Only when the choice changed, so a new icon doesn't bring back a plan marked ended.
            if (rule.subscription != before?.subscription) repository.decideSubscriptions(id)
            snackbar.show("Rule saved")
            if (rule.enabled) prompts.askAboutPast(listOf(id))
        }
    }

    fun delete(rule: Rule) {
        viewModelScope.launch {
            repository.delete(rule.id)
            snackbar.show("Rule deleted. Payments it changed stay as they are.")
        }
    }

    fun setEnabled(rule: Rule, enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(rule.id, enabled) }
    }

    /** Swaps [rule] with its neighbour, [by] -1 for up and 1 for down. */
    fun move(rule: Rule, by: Int) {
        val ids = rules.value.orEmpty().map { it.id }.toMutableList()
        val from = ids.indexOf(rule.id)
        val to = from + by
        if (from < 0 || to !in ids.indices) return
        ids.add(to, ids.removeAt(from))
        viewModelScope.launch { repository.reorder(ids) }
    }

    fun setIcon(merchant: String, icon: IconRef?, image: ByteArray?) {
        viewModelScope.launch {
            repository.saveIcon(merchant, icon, image)
            snackbar.show(if (icon == null && image == null) "Icon reset for $merchant" else "Icon set for $merchant")
        }
    }

    /** The photo picker stops the activity, which would otherwise lock the app. */
    fun onPickerOpening() = lockGuard.onExternalActivityLaunched()

    fun notAPicture() = snackbar.show("That file isn't a picture Billi can read")
}
