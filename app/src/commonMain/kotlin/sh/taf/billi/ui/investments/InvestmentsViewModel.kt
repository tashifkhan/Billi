package sh.taf.billi.ui.investments

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import sh.taf.billi.core.AppNavigator
import sh.taf.billi.core.SnackbarManager
import sh.taf.billi.data.InvestmentEntryType
import sh.taf.billi.data.InvestmentKind
import sh.taf.billi.data.PortfolioTotals
import sh.taf.billi.data.Settings
import sh.taf.billi.data.SipFrequency
import sh.taf.billi.data.UntrackedInvestmentPayment
import sh.taf.billi.data.repository.InvestmentRepository
import sh.taf.billi.data.repository.NewInvestment
import sh.taf.billi.data.repository.Portfolio
import sh.taf.billi.data.repository.SettingsRepository

/** State for the Investments tab. Scoped to MainActivity, so the open holding survives switching tabs. */
class InvestmentsViewModel(
    private val repository: InvestmentRepository,
    settingsRepository: SettingsRepository,
    private val navigator: AppNavigator,
    private val snackbarManager: SnackbarManager
) : ViewModel() {

    val portfolio: StateFlow<Portfolio> = repository.portfolio
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EMPTY)

    val untracked: StateFlow<List<UntrackedInvestmentPayment>> = repository.untrackedPayments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<Settings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _openId = MutableStateFlow<Int?>(null)
    /** The holding open on its own page, or null for the list. */
    val openId: StateFlow<Int?> = _openId.asStateFlow()

    init {
        // Opening the screen is a good moment to pick up debits that arrived since the last catch-up.
        viewModelScope.launch { runCatching { repository.catchUpSips() } }
    }

    fun open(id: Int?) {
        _openId.value = id
    }

    fun add(new: NewInvestment, openAfter: Boolean = false) {
        viewModelScope.launch {
            val id = repository.addInvestment(new)
            snackbarManager.show("Added ${new.name.trim()}")
            if (openAfter) _openId.value = id
        }
    }

    fun updateDetails(id: Int, name: String, kind: InvestmentKind, reference: String?, rate: Double?, note: String) {
        viewModelScope.launch { repository.updateDetails(id, name, kind, reference, rate, note) }
    }

    fun setValue(id: Int, value: Double?) {
        viewModelScope.launch { repository.setValue(id, value) }
    }

    fun setClosed(id: Int, closed: Boolean) {
        viewModelScope.launch {
            repository.setClosed(id, closed)
            snackbarManager.show(if (closed) "Marked as closed" else "Reopened")
        }
    }

    fun delete(id: Int, name: String) {
        viewModelScope.launch {
            if (_openId.value == id) _openId.value = null
            repository.deleteInvestment(id)
            snackbarManager.show("Removed $name")
        }
    }

    fun addEntry(id: Int, type: InvestmentEntryType, amount: Double, units: Double?, date: String, note: String) {
        viewModelScope.launch { repository.addEntry(id, type, amount, units, date, note) }
    }

    fun updateEntry(entryId: Int, type: InvestmentEntryType, amount: Double, units: Double?, date: String, note: String) {
        viewModelScope.launch { repository.updateEntry(entryId, type, amount, units, date, note) }
    }

    fun deleteEntry(entryId: Int) {
        viewModelScope.launch { repository.deleteEntry(entryId) }
    }

    fun addSip(id: Int, amount: Double, frequency: SipFrequency, start: String, end: String?) {
        viewModelScope.launch {
            repository.addSip(id, amount, frequency, start, end)
            snackbarManager.show("SIP added")
        }
    }

    fun updateSip(sipId: Int, amount: Double, frequency: SipFrequency, start: String, end: String?) {
        viewModelScope.launch { repository.updateSip(sipId, amount, frequency, start, end) }
    }

    fun setSipActive(sipId: Int, active: Boolean) {
        viewModelScope.launch {
            repository.setSipActive(sipId, active)
            snackbarManager.show(if (active) "SIP resumed" else "SIP paused")
        }
    }

    fun deleteSip(sipId: Int) {
        viewModelScope.launch { repository.deleteSip(sipId) }
    }

    /** Files a payment under an existing holding. */
    fun claim(payment: UntrackedInvestmentPayment, investmentId: Int, type: InvestmentEntryType, units: Double?) {
        viewModelScope.launch {
            val claimed = repository.claimPayment(payment, investmentId, type, units)
            snackbarManager.show(if (claimed) "Added to investment" else "That payment is already filed")
        }
    }

    /** Starts a new holding from a payment, linked to it. */
    fun claimAsNew(payment: UntrackedInvestmentPayment, new: NewInvestment, type: InvestmentEntryType, units: Double?) {
        viewModelScope.launch {
            val id = repository.addInvestment(new.copy(lumpSum = 0.0, sipAmount = 0.0))
            if (repository.claimPayment(payment, id, type, units)) {
                snackbarManager.show("Added ${new.name.trim()}")
            } else {
                // Filed elsewhere in the meantime: don't leave an empty holding behind.
                repository.deleteInvestment(id)
                snackbarManager.show("That payment is already filed")
            }
        }
    }

    fun openTransaction(syncId: String) {
        viewModelScope.launch {
            val id = repository.transactionIdForSyncId(syncId)
            if (id != null) navigator.openTransaction(id) else snackbarManager.show("That transaction is gone")
        }
    }

    fun openTransactionById(id: Int) = navigator.openTransaction(id)

    companion object {
        val EMPTY = Portfolio(emptyList(), PortfolioTotals(0.0, 0.0, null, 0.0, 0, returnsKnown = false), emptyList())
    }
}
