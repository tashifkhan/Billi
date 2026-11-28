package sh.taf.billi.widget

import android.content.Context
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import sh.taf.billi.BuildConfig
import java.util.concurrent.TimeUnit

/**
 * Publishes the widget picker previews (see [BilliWidgets.publishPreviews])
 * once per app version. The system rate-limits this, so whatever it refuses
 * is retried an hour later until every widget has its preview.
 */
class PreviewWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = if (publish(applicationContext)) Result.success() else Result.retry()

    companion object {
        private const val PREFS = "widget_previews"
        private const val KEY_VERSION = "version"
        private const val KEY_DONE = "done"
        private const val WORK = "widget-previews"

        /** Called at app start. Does nothing once this version's previews are all out. */
        fun schedule(context: Context) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getInt(KEY_VERSION, 0) == BuildConfig.VERSION_CODE &&
                prefs.getStringSet(KEY_DONE, emptySet())!!.size >= BilliWidgets.all.size
            ) return
            val request = OneTimeWorkRequestBuilder<PreviewWorker>()
                .setBackoffCriteria(androidx.work.BackoffPolicy.LINEAR, 1, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, request)
        }

        private suspend fun publish(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val sameVersion = prefs.getInt(KEY_VERSION, 0) == BuildConfig.VERSION_CODE
            val done = if (sameVersion) prefs.getStringSet(KEY_DONE, emptySet())!!.toMutableSet() else mutableSetOf()
            val finished = BilliWidgets.publishPreviews(context, done)
            prefs.edit {
                putInt(KEY_VERSION, BuildConfig.VERSION_CODE)
                putStringSet(KEY_DONE, done)
            }
            return finished
        }
    }
}
