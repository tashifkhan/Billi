package sh.taf.billi.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** The buttons on a payment alert. Not exported, so only Billi's own alerts reach it. */
class PaymentReplyReceiver : BroadcastReceiver(), KoinComponent {
    private val replies: PaymentReplies by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, 0)
        if (id <= 0) return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_TEXT)?.toString().orEmpty()
        val undo = intent.getStringExtra(EXTRA_UNDO)
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_CHANGE -> replies.reply(id, text)
                    ACTION_UNDO -> if (undo != null) replies.undo(id, undo)
                }
            } catch (e: Exception) {
                Log.e("PaymentReplyReceiver", "Couldn't act on a payment alert", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_CHANGE = "sh.taf.billi.alert.CHANGE"
        const val ACTION_UNDO = "sh.taf.billi.alert.UNDO"
        const val EXTRA_ID = "payment_id"
        const val EXTRA_UNDO = "undo"
        const val KEY_TEXT = "change_text"
    }
}

/** Asks a cloud model about one reply. A model can take longer than a broadcast is allowed to. */
class PaymentEditWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val replies: PaymentReplies by inject()

    override suspend fun doWork(): Result {
        val id = inputData.getInt(KEY_ID, 0)
        val text = inputData.getString(KEY_TEXT)
        // The alert says how it went. A retry later would change a payment the user has moved on from.
        if (id > 0 && text != null) replies.readWithCloud(id, text)
        return Result.success()
    }

    companion object {
        private const val KEY_ID = "id"
        private const val KEY_TEXT = "text"

        fun start(context: Context, id: Int, text: String) {
            val request = OneTimeWorkRequestBuilder<PaymentEditWorker>().setInputData(workDataOf(KEY_ID to id, KEY_TEXT to text)).build()
            // Two quick replies about one payment run in order.
            WorkManager.getInstance(context).enqueueUniqueWork("payment-edit-$id", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
