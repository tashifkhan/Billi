package sh.taf.billi.alerts

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.widget.BilliWidgets

/**
 * Acts on what the user does with a payment alert. Simple replies are read by
 * [PaymentEditParser] on the spot. The rest go to a cloud model when one is set
 * up, or wait for Billi to open when the only model is Gemini Nano.
 */
class PaymentReplies(
    private val context: Context,
    private val alerts: PaymentAlerts,
    private val editor: PaymentEditor,
    private val reader: PaymentEditReader,
    private val transactions: TransactionRepository,
    private val categories: CategoryRepository,
    /** Starts [readWithCloud] somewhere that may take longer than a broadcast. */
    private val startCloudRead: (id: Int, text: String) -> Unit,
) {
    /** What finishing a reply inside the app came to, for the snackbar. */
    sealed interface Finished {
        data class Changed(val line: String, val undo: String?) : Finished
        data class Problem(val line: String) : Finished
    }

    suspend fun reply(id: Int, typed: String) {
        val text = typed.trim().take(PaymentEditParser.MAX_TEXT)
        val row = transactions.getRawTransactionById(id)?.takeIf { !it.isDeleted } ?: return alerts.cancel(id)
        if (text.isEmpty()) return alerts.refresh(id.toLong())
        if (PaymentEditParser.asksToDelete(text)) return alerts.message(id, "Tap to open this payment, then delete it there.")

        val edit = editor.parserFor(row).parse(text)
        when {
            edit != null -> save(id, edit)
            reader.cloudReady() -> {
                alerts.reading(id, text)
                startCloudRead(id, text)
            }
            reader.hasOnDevice() -> askToFinish(id, text)
            else -> alerts.message(id, "Couldn't read \"${text.take(40)}\". Try $EXAMPLES.")
        }
    }

    suspend fun readWithCloud(id: Int, text: String) {
        when (val result = withTimeoutOrNull(CLOUD_TIMEOUT_MS) { ask(id, text, onScreen = false) } ?: PaymentEditReader.Result.Failed) {
            is PaymentEditReader.Result.Read -> save(id, result.edit)
            PaymentEditReader.Result.Unclear -> alerts.message(id, "Couldn't tell what to change. Try $EXAMPLES.")
            PaymentEditReader.Result.Failed ->
                if (reader.hasOnDevice()) askToFinish(id, text)
                else alerts.message(id, "Couldn't reach your AI model, so nothing changed. Try $EXAMPLES.")
        }
    }

    suspend fun undo(id: Int, encoded: String) {
        val done = editor.undo(encoded)
        if (done) BilliWidgets.refresh(context)
        alerts.message(id, if (done) "Changed back" else "This payment changed again since, so nothing was undone.")
    }

    /**
     * Runs a reply that waited for Billi to be on screen. The text comes from
     * this app's storage, never from the intent, since any app can open Billi.
     */
    suspend fun finishInApp(id: Int): Finished? {
        val text = waiting.getString(id.toString(), null) ?: return null
        waiting.edit { remove(id.toString()) }
        val line = when (val result = ask(id, text, onScreen = true)) {
            is PaymentEditReader.Result.Read -> when (val outcome = editor.apply(id, result.edit)) {
                is PaymentEditor.Outcome.Changed -> {
                    BilliWidgets.refresh(context)
                    alerts.cancel(id)
                    val after = transactions.getTransactionById(id) ?: return null
                    return Finished.Changed(PaymentAlertText.changed(outcome.before, after, alerts.symbol()), outcome.undo?.encode())
                }
                PaymentEditor.Outcome.Same -> "Nothing to change"
                PaymentEditor.Outcome.Gone -> return null
            }
            PaymentEditReader.Result.Unclear -> "Couldn't tell what to change from \"${text.take(40)}\""
            PaymentEditReader.Result.Failed -> "The on-device model couldn't read \"${text.take(40)}\""
        }
        return Finished.Problem(line)
    }

    /** Undo for the snackbar shown after [finishInApp]. */
    suspend fun undoInApp(encoded: String): Boolean = editor.undo(encoded).also { if (it) BilliWidgets.refresh(context) }

    private suspend fun askToFinish(id: Int, text: String) {
        waiting.edit { putString(id.toString(), text) }
        alerts.message(id, "\"${text.take(40)}\" needs the on-device AI, which only runs while Billi is open.", canFinish = true)
    }

    private suspend fun ask(id: Int, text: String, onScreen: Boolean): PaymentEditReader.Result {
        val payment = transactions.getTransactionById(id) ?: return PaymentEditReader.Result.Unclear
        return reader.read(
            text, payment, categories.allCategories.first(), editor.realAccounts(), System.currentTimeMillis(), onScreen
        )
    }

    private suspend fun save(id: Int, edit: PaymentEdit) {
        when (val outcome = editor.apply(id, edit)) {
            is PaymentEditor.Outcome.Changed -> {
                alerts.changed(id, outcome.before, outcome.undo)
                BilliWidgets.refresh(context)
            }
            PaymentEditor.Outcome.Same -> alerts.message(id, "It already says that.")
            PaymentEditor.Outcome.Gone -> alerts.cancel(id)
        }
    }

    private val waiting get() = context.getSharedPreferences("payment_replies", Context.MODE_PRIVATE)

    private companion object {
        const val CLOUD_TIMEOUT_MS = 90_000L
        const val EXAMPLES = "\"groceries\", \"450\" or \"at Chaayos\""
    }
}
