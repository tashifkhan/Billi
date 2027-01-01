package sh.taf.billi

import android.content.Intent
import org.koin.compose.viewmodel.koinViewModel
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import androidx.fragment.app.FragmentActivity
import sh.taf.billi.data.BilliDatabase
import sh.taf.billi.data.demo.DemoData
import sh.taf.billi.ai.local.DebugLocalAi
import sh.taf.billi.ingest.PendingAiQueue
import sh.taf.billi.ingest.TransactionAlerts
import sh.taf.billi.sync.SyncScheduling
import kotlinx.coroutines.runBlocking
import sh.taf.billi.alerts.PaymentReplies
import sh.taf.billi.core.AppNavigator
import sh.taf.billi.core.SnackbarManager
import sh.taf.billi.ui.app.AppViewModel
import sh.taf.billi.ui.app.BilliApp
import sh.taf.billi.ui.sms.SmsViewModel
import sh.taf.billi.widget.WidgetDeepLink
import sh.taf.billi.core.SharedInput
import sh.taf.billi.share.SharedFiles

class MainActivity : FragmentActivity(), KoinComponent {

    // Same instances BilliApp gets from koinViewModel(), since both use this activity's store.
    private val appViewModel: AppViewModel by viewModel()
    private val smsViewModel: SmsViewModel by viewModel()
    private val pendingAi: PendingAiQueue by inject()
    private val appNavigator: AppNavigator by inject()
    private val replies: PaymentReplies by inject()
    private val snackbar: SnackbarManager by inject()
    private var editToFinish: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DebugLocalAi.handle(this, intent)
        seedDemoDataIfAsked()
        handleWidgetIntent(intent)
        handleTransactionIntent(intent)
        handleFinishEditIntent(intent)
        // A recreated activity still holds the share intent it already handed over.
        if (savedInstanceState == null) handleShareIntent(intent)
        setContent { BilliApp() }
    }

    /**
     * Debug builds only: `adb shell am start -n sh.taf.billi/.MainActivity --ez seed_demo true`
     * fills an empty database with DemoData, for screenshots.
     */
    private fun seedDemoDataIfAsked() {
        val asked = intent.getBooleanExtra(EXTRA_SEED_DEMO, false) ||
            intent.data?.toString() == SEED_DEMO_LINK
        if (!BuildConfig.DEBUG || !asked) return
        runBlocking {
            val db = BilliDatabase.get(this@MainActivity)
            if (DemoData.isEmpty(db)) DemoData.seed(db)
        }
    }

    // launchMode is singleTop, so a widget tap on an already-running app arrives
    // here rather than through onCreate.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DebugLocalAi.handle(this, intent)
        handleWidgetIntent(intent)
        handleTransactionIntent(intent)
        handleFinishEditIntent(intent)
        handleShareIntent(intent)
    }

    /** A transaction alert tapped while the app was open. */
    private fun handleTransactionIntent(intent: Intent?) {
        val extras = intent?.extras ?: return
        // Alerts put a Long; an Int from older alerts or adb still works.
        val id = when (val raw = extras.get(TransactionAlerts.EXTRA_TRANSACTION_ID)) {
            is Long -> raw
            is Int -> raw.toLong()
            else -> return
        }
        // Consumed once, so rotating the screen doesn't reopen it.
        intent.removeExtra(TransactionAlerts.EXTRA_TRANSACTION_ID)
        if (id in 1..Int.MAX_VALUE) appNavigator.openTransaction(id.toInt())
    }

    /** "Finish in Billi" on a payment alert. Waits for onResume, since Gemini Nano only runs on screen. */
    private fun handleFinishEditIntent(intent: Intent?) {
        val id = intent?.getIntExtra(TransactionAlerts.EXTRA_FINISH_EDIT, 0) ?: return
        intent.removeExtra(TransactionAlerts.EXTRA_FINISH_EDIT)
        if (id > 0) editToFinish = id
    }

    private fun finishEdit(id: Int) {
        lifecycleScope.launch {
            // A toast, since Billi may have opened on a full-screen page, which hides snackbars.
            Toast.makeText(this@MainActivity, "Reading your change on this phone", Toast.LENGTH_SHORT).show()
            val result = withContext(Dispatchers.IO) { replies.finishInApp(id) } ?: return@launch
            when (result) {
                is PaymentReplies.Finished.Changed -> snackbar.show(result.line, if (result.undo != null) "Undo" else null) {
                    lifecycleScope.launch(Dispatchers.IO) { result.undo?.let { replies.undoInApp(it) } }
                }
                is PaymentReplies.Finished.Problem ->
                    Toast.makeText(this@MainActivity, result.line, Toast.LENGTH_LONG).show()
            }
            // Only now: the payment's screen keeps the name and note it opened with.
            appNavigator.openTransaction(id)
        }
    }

    /** Files and text from [sh.taf.billi.share.ShareActivity], for "Add with AI". */
    private fun handleShareIntent(intent: Intent?) {
        val (files, text) = SharedFiles.read(this, intent) ?: return
        appViewModel.requestShare(SharedInput(files, text))
    }

    private fun handleWidgetIntent(intent: Intent?) {
        appViewModel.requestWidgetDestination(
            intent?.getStringExtra(WidgetDeepLink.EXTRA_DESTINATION)
        )
    }

    override fun onStart() {
        super.onStart()
        // Applies a lock deferred for a picker/export detour that ran too long.
        appViewModel.onReturnToForeground()
        // Catch messages delivered while the app was closed (or if the live SMS
        // broadcast was delayed by the device). The worker deduplicates rows.
        smsViewModel.scanSmsOnAppForeground()
        // Pick up what other devices changed while this one was closed.
        SyncScheduling.requestSoon(this, delaySeconds = 1)
    }

    override fun onResume() {
        super.onResume()
        editToFinish?.let {
            editToFinish = null
            finishEdit(it)
        }
        // Gemini Nano may refuse to run from the notification service. Retry the
        // messages kept for it now that Billi is in front, then alert the user.
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { pendingAi.process() }
        }
    }

    override fun onStop() {
        super.onStop()
        // Lock when leaving the app so the next resume requires biometrics.
        // No-op while an in-app picker or export sheet is on screen.
        appViewModel.lockApp()
    }

    private companion object {
        const val EXTRA_SEED_DEMO = "seed_demo"
        /** The same as [EXTRA_SEED_DEMO], as a link a device tool can open. Debug manifest only. */
        const val SEED_DEMO_LINK = "billi://debug/seed-demo"
    }
}
