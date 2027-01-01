package sh.taf.billi.di

import android.content.Context
import sh.taf.billi.alerts.EditModel
import sh.taf.billi.alerts.LadderEditModel
import sh.taf.billi.alerts.PaymentAlerts
import sh.taf.billi.alerts.PaymentEditReader
import sh.taf.billi.alerts.PaymentEditWorker
import sh.taf.billi.alerts.PaymentEditor
import sh.taf.billi.alerts.PaymentReplies
import sh.taf.billi.notifications.AndroidNotificationImportService
import sh.taf.billi.notifications.NotificationImportService
import sh.taf.billi.ingest.PendingAiProcessor
import sh.taf.billi.ingest.PendingAiQueue
import sh.taf.billi.sms.AndroidSmsScanService
import sh.taf.billi.sms.SmsScanService
import sh.taf.billi.platform.SharedPrefsSettingsStore
import sh.taf.billi.review.ReviewPrefs
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** SMS scanning for SmsViewModel, backed by the SMS reader worker, the notification switches and payment alerts. */
val smsModule = module {
    single<SmsScanService> { AndroidSmsScanService(androidContext(), get()) }
    single<NotificationImportService> { AndroidNotificationImportService(androidContext()) }
    single {
        ReviewPrefs(SharedPrefsSettingsStore(androidContext().getSharedPreferences(ReviewPrefs.PREFS_NAME, Context.MODE_PRIVATE)))
    }
    single { PendingAiProcessor(androidContext(), get(), get(), get(), get()) }
    single { PaymentAlerts(androidContext(), get(), get(), get(), get(), get()) }
    single { PaymentEditor(get(), get(), get()) }
    single<EditModel> { LadderEditModel(get(), get()) }
    single { PaymentEditReader(get()) }
    single {
        val context = androidContext()
        PaymentReplies(context, get(), get(), get(), get(), get()) { id, text -> PaymentEditWorker.start(context, id, text) }
    }
    single<PendingAiQueue> { get<PendingAiProcessor>() }
}
