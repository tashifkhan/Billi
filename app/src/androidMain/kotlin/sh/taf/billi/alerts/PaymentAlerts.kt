package sh.taf.billi.alerts

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import sh.taf.billi.R
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.TransactionWithDetails
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.BudgetRepository
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.SettingsRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.ingest.TransactionAlerts
import sh.taf.billi.notifications.UNASSIGNED_ACCOUNT_TYPE
import sh.taf.billi.platform.formatDate
import sh.taf.billi.platform.parseDate
import sh.taf.billi.ui.components.MerchantIcons
import sh.taf.billi.ui.theme.BadgeShape

/**
 * The alert for one saved payment. It's built from the database every time, so
 * a change made from the alert, or by the bank's SMS a minute later, redraws it
 * in place. [PaymentReplyReceiver] gets its buttons.
 */
class PaymentAlerts(
    private val context: Context,
    private val transactions: TransactionRepository,
    private val accounts: AccountRepository,
    private val categories: CategoryRepository,
    private val budgets: BudgetRepository,
    private val settings: SettingsRepository,
) {
    /** What the alert says above the payment's details. */
    private class Status(
        val line: String? = null,
        val undo: String? = null,
        val canFinish: Boolean = false,
        val busy: Boolean = false,
        /** Only a payment the user hasn't seen yet may make a sound. */
        val silent: Boolean = true,
    )

    /** A new payment. [line] says more about how it got here, such as "Read with AI". */
    suspend fun saved(id: Long, line: String? = null) = show(id.toInt(), Status(line, silent = false))

    /** Redraws the alert when it's still in the shade, after something else filled in the payment. */
    suspend fun refresh(id: Long) {
        if (isShowing(id.toInt())) show(id.toInt(), Status())
    }

    suspend fun reading(id: Int, text: String) = show(id, Status("Reading \"${text.take(ECHO)}\"…", busy = true))

    suspend fun changed(id: Int, before: Transaction, undo: EditUndo?) {
        val after = transactions.getTransactionById(id) ?: return cancel(id)
        show(id, Status(PaymentAlertText.changed(before, after, symbol()), undo = undo?.encode()))
    }

    /** [canFinish] adds a button that opens Billi, where Gemini Nano may run. */
    suspend fun message(id: Int, line: String, canFinish: Boolean = false) = show(id, Status(line, canFinish = canFinish))

    fun cancel(id: Int) = NotificationManagerCompat.from(context).cancel(TAG, id)

    internal suspend fun symbol() = settings.getSettings()?.currency ?: "₹"

    private fun isShowing(id: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching { manager.activeNotifications.any { it.tag == TAG && it.id == id } }.getOrDefault(false)
    }

    private suspend fun show(id: Int, status: Status) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val payment = transactions.getTransactionById(id)?.takeIf { !it.isDeleted } ?: return cancel(id)
        val builder = try {
            build(payment, status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A payment must never go unannounced because a logo or a total failed.
            Log.e("PaymentAlerts", "Couldn't draw the full alert", e)
            base(payment.id, PaymentAlertText.title(payment, "₹"), status.line ?: PaymentAlertText.place(payment), status)
        }
        TransactionAlerts.notify(context, TAG, id, builder)
    }

    private suspend fun build(payment: TransactionWithDetails, status: Status): NotificationCompat.Builder {
        val config = settings.getSettings()
        val symbol = config?.currency ?: "₹"
        val all = transactions.allTransactions.first()
        val waiting = accounts.getAccountById(payment.accountId)?.type == UNASSIGNED_ACCOUNT_TYPE
        val today = formatDate(System.currentTimeMillis(), "yyyy-MM-dd", machine = true)

        val place = if (waiting) "${payment.categoryName} · ${PaymentAlertText.accountQuestion(payment)}" else PaymentAlertText.place(payment)
        val monthly = PaymentAlertText.month(
            payment, all, budgets.getBudgetsForPeriod(today.substring(5, 7).toInt(), today.take(4).toInt()).first(), symbol, today
        )
        // The same switch that hides balances on Home and the widgets.
        val balance = payment.balanceAfter?.takeIf { config?.hideBalancesByDefault == false }
            ?.let { "Balance ${PaymentAlertText.money(it, payment.currency, symbol)}" }
        val chips = if (waiting) {
            PaymentAlertText.accountChips(accounts.getAllAccountsList())
        } else {
            PaymentAlertText.categoryChips(payment, all, categories.allCategories.first())
        }

        val title = PaymentAlertText.title(payment, symbol)
        return base(payment.id, title, status.line ?: place, status, chips, if (waiting) "An account, or a change" else HINT)
            .setStyle(
                NotificationCompat.BigTextStyle().setBigContentTitle(title)
                    .bigText(listOfNotNull(status.line, place, monthly, balance).joinToString("\n"))
            )
            .setLargeIcon(
                PaymentIcon.draw(
                    payment,
                    MerchantIcons(categories.rules.rules.first(), categories.rules.images.first()),
                    BadgeShape.fromId(config?.badgeShape)
                )
            )
            .apply {
                // Keeps its place in the shade when it's redrawn.
                parseDate(payment.createdAt.take(19), "yyyy-MM-dd'T'HH:mm:ss", machine = true)?.let { setWhen(it).setShowWhen(true) }
            }
    }

    private fun base(
        id: Int,
        title: String,
        text: String,
        status: Status,
        chips: List<String> = emptyList(),
        hint: String = HINT,
    ): NotificationCompat.Builder {
        val open = TransactionAlerts.openApp(context).putExtra(TransactionAlerts.EXTRA_TRANSACTION_ID, id.toLong())
        val builder = NotificationCompat.Builder(context, TransactionAlerts.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_billi)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(activity(id, "open", open))
            .setAutoCancel(true)
            .setOnlyAlertOnce(status.silent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            // Amounts stay off a locked screen that hides sensitive content.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, TransactionAlerts.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_billi)
                    .setContentTitle("New transaction")
                    .build()
            )
        if (status.busy) return builder.setProgress(0, 0, true)
        if (status.canFinish) {
            val finish = TransactionAlerts.openApp(context).putExtra(TransactionAlerts.EXTRA_FINISH_EDIT, id)
            builder.addAction(0, "Finish in Billi", activity(id, "finish", finish))
        }
        builder.addAction(changeAction(id, chips, hint))
        status.undo?.let { undo ->
            val intent = reply(id, PaymentReplyReceiver.ACTION_UNDO).putExtra(PaymentReplyReceiver.EXTRA_UNDO, undo)
            // No setAuthenticationRequired here: on a plain button it also closes the shade.
            builder.addAction(0, "Undo", PendingIntent.getBroadcast(context, id, intent, UPDATE or PendingIntent.FLAG_IMMUTABLE))
        }
        return builder
    }

    /** The reply box. Android shows [chips] as one-tap answers under the alert. */
    private fun changeAction(id: Int, chips: List<String>, hint: String): NotificationCompat.Action {
        // Android writes the typed text into this intent, so it can't be immutable. It names its receiver instead.
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val input = RemoteInput.Builder(PaymentReplyReceiver.KEY_TEXT)
            .setLabel(hint)
            .setAllowFreeFormInput(true)
            .apply { if (chips.isNotEmpty()) setChoices(chips.toTypedArray()) }
            .build()
        val intent = PendingIntent.getBroadcast(context, id, reply(id, PaymentReplyReceiver.ACTION_CHANGE), UPDATE or mutable)
        return NotificationCompat.Action.Builder(0, "Change", intent)
            .addRemoteInput(input)
            // Android's own guesses ("Thanks!") make no sense for a payment.
            .setAllowGeneratedReplies(false)
            .setAuthenticationRequired(true)
            .build()
    }

    /** Each payment and button needs its own data: PendingIntents that differ only in extras are the same one. */
    private fun reply(id: Int, action: String) = Intent(context, PaymentReplyReceiver::class.java)
        .setAction(action)
        .setData(Uri.parse("billi://alert/payment/$id"))
        .putExtra(PaymentReplyReceiver.EXTRA_ID, id)

    private fun activity(id: Int, what: String, intent: Intent): PendingIntent = PendingIntent.getActivity(
        context, id, intent.setData(Uri.parse("billi://alert/$what/$id")), UPDATE or PendingIntent.FLAG_IMMUTABLE
    )

    companion object {
        /** Keeps payment ids apart from the fixed ids other alerts use. */
        const val TAG = "payment"
        private const val HINT = "groceries, 450, at Chaayos…"
        private const val ECHO = 60
        private const val UPDATE = PendingIntent.FLAG_UPDATE_CURRENT
    }
}
