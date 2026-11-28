package sh.taf.billi.widget

import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import org.koin.mp.KoinPlatform
import sh.taf.billi.MainActivity
import sh.taf.billi.data.repository.SettingsRepository
import sh.taf.billi.ingest.TransactionAlerts
import sh.taf.billi.sms.SmsReaderWorker

/**
 * Deep links from widgets into [MainActivity].
 *
 * The app navigates with local composable state rather than a NavHost, so a
 * widget can't address a route directly. Instead it passes an intent extra that
 * MainActivity hands to the ViewModel as a pending destination, which survives
 * the biometric lock screen and is consumed once shown. The strings match
 * [sh.taf.billi.ui.app.AppDestinations].
 */
object WidgetDeepLink {
    const val EXTRA_DESTINATION = "sh.taf.billi.widget.DESTINATION"

    const val DEST_HOME = "home"
    const val DEST_ADD_TRANSACTION = "add_transaction"
    const val DEST_ADD_WITH_AI = "add_with_ai"
    const val DEST_STATEMENT_IMPORT = "statement_import"
    const val DEST_SMS_SETUP = "sms_setup"
    const val DEST_ACCOUNTS = "accounts"
    const val DEST_BUDGETS = "budgets"
    const val DEST_ANALYTICS = "analytics"
    const val DEST_DEBTS = "debts"

    fun intent(context: Context, destination: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            // Distinct data per destination so PendingIntents aren't deduplicated
            // into each other by the launcher (extras alone don't differentiate).
            data = "billi://widget/$destination".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_DESTINATION, destination)
        }

    /** Opens one transaction, the way a transaction alert does. */
    fun transactionIntent(context: Context, id: Int): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "billi://widget/transaction/$id".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(TransactionAlerts.EXTRA_TRANSACTION_ID, id.toLong())
        }

    private fun String.toUri() = android.net.Uri.parse(this)
}

/** Per-widget key for the privacy toggle. The name predates the other widgets. */
internal val HiddenKey = booleanPreferencesKey("balance_hidden")

/**
 * Flips one widget between showing and masking its amounts, so money isn't
 * left readable on the home screen by default.
 */
class ToggleHiddenAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val fallback = KoinPlatform.getKoin().get<SettingsRepository>().getSettings()?.hideBalancesByDefault ?: true
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply {
                this[HiddenKey] = !(prefs[HiddenKey] ?: fallback)
            }
        }
        BilliWidgets.update(context, glanceId)
    }
}

/**
 * Starts an incremental SMS rescan straight from the home screen, no activity
 * needed. Without the permission the button opens SMS setup instead (see
 * [QuickActionsWidget]), so this only runs when it can work.
 */
class RescanSmsAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        SmsReaderWorker.enqueue(context, forceFull = false)
    }
}

internal fun smsGranted(context: Context): Boolean =
    androidx.core.content.ContextCompat.checkSelfPermission(
        context,
        android.Manifest.permission.READ_SMS
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

/** Finds which widget [glanceId] belongs to. */
internal suspend fun GlanceAppWidgetManager.owner(glanceId: GlanceId): BilliWidgets.Entry? =
    BilliWidgets.all.firstOrNull { glanceId in getGlanceIds(it.create().javaClass) }
