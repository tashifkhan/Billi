package sh.taf.billi.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sh.taf.billi.core.SnackbarManager
import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.UnrecognizedSms
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.SettingsRepository
import sh.taf.billi.review.ReviewItem
import sh.taf.billi.review.ReviewQueue
import sh.taf.billi.ui.rules.RulePrompts

/** The count on Home and the review it opens. */
class ReviewViewModel(
    private val queue: ReviewQueue,
    private val rulePrompts: RulePrompts,
    private val snackbar: SnackbarManager,
    accountRepository: AccountRepository,
    categoryRepository: CategoryRepository,
    settings: SettingsRepository
) : ViewModel() {

    /** Null until the first read, so the review doesn't flash "All done" while it loads. */
    val items: StateFlow<List<ReviewItem>?> = queue.items
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val accounts: StateFlow<List<Account>> = accountRepository.allAccounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<Category>> = categoryRepository.allCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currency: StateFlow<String> = settings.settings.map { it?.currency ?: "₹" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "₹")

    suspend fun suggestedAccount(item: ReviewItem): Int? = queue.suggestedAccount(item)

    suspend fun alreadySaved(sms: UnrecognizedSms, amount: Double, type: String): Transaction? =
        queue.alreadySaved(sms, amount, type)

    fun settle(item: ReviewItem.Payment, answer: ReviewQueue.PaymentAnswer) {
        viewModelScope.launch {
            // Payments already here only change if the user says so.
            queue.settle(item, answer)?.let { rulePrompts.askAboutPast(listOf(it)) }
        }
    }

    fun delete(item: ReviewItem.Payment) {
        viewModelScope.launch { queue.delete(item) }
    }

    fun addPayment(sms: UnrecognizedSms, amount: Double, type: String, name: String, categoryId: Int?, accountId: Int) {
        viewModelScope.launch {
            if (!queue.addPayment(sms, amount, type, name, categoryId, accountId)) {
                snackbar.show("Billi already handled that message")
            }
        }
    }

    /** Skipping a message still puts it in the list, under Other. */
    fun keepAsOther(sms: UnrecognizedSms, amount: Double?, type: String) {
        viewModelScope.launch { queue.keepAsOther(sms, amount, type) }
    }

    fun dismiss(messages: List<UnrecognizedSms>) {
        viewModelScope.launch { queue.dismiss(messages) }
    }
}
