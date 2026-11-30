package sh.taf.billi.ui.subscriptions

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
import sh.taf.billi.data.Settings
import sh.taf.billi.data.SubscriptionPeriod
import sh.taf.billi.data.repository.SettingsRepository
import sh.taf.billi.data.repository.SubscriptionRepository
import sh.taf.billi.data.repository.SubscriptionsState

/** State for the Subscriptions tab. The open plan survives switching tabs. */
class SubscriptionsViewModel(
    private val repository: SubscriptionRepository,
    settingsRepository: SettingsRepository,
    private val navigator: AppNavigator,
    private val snackbarManager: SnackbarManager
) : ViewModel() {

    val state: StateFlow<SubscriptionsState> = repository.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubscriptionsState())

    val settings: StateFlow<Settings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _openKey = MutableStateFlow<String?>(null)
    val openKey: StateFlow<String?> = _openKey.asStateFlow()

    fun open(key: String?) {
        _openKey.value = key
    }

    fun confirm(key: String, name: String) = act("Added $name") { repository.confirm(key) }

    /** Dismissing closes the plan, since it leaves every list. */
    fun dismiss(key: String, name: String) {
        if (_openKey.value == key) _openKey.value = null
        viewModelScope.launch {
            repository.dismiss(key)
            snackbarManager.show(
                message = "$name won't be suggested again",
                actionLabel = "Undo",
                onAction = { viewModelScope.launch { repository.reset(key) } }
            )
        }
    }

    fun end(key: String, name: String) = act("Moved $name to ended") { repository.end(key) }

    fun rename(key: String, name: String?) = act(null) { repository.rename(key, name) }

    fun setPeriod(key: String, period: SubscriptionPeriod?) = act(null) { repository.setPeriod(key, period) }

    /** Opens a charge's transaction. Back returns here, since the open plan stays set. */
    fun openTransaction(id: Int) = navigator.openTransaction(id)

    private fun act(message: String?, block: suspend () -> Unit) {
        viewModelScope.launch {
            block()
            message?.let { snackbarManager.show(it) }
        }
    }
}
