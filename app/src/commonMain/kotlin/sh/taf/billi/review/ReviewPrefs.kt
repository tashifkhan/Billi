package sh.taf.billi.review

import sh.taf.billi.data.repository.nowIso
import sh.taf.billi.platform.SettingsStore

/** Remembers when the review started on this device. */
class ReviewPrefs(private val store: SettingsStore) {
    /**
     * Payments from before this moment are never asked about for a missing name
     * or category, so years of old SMS don't land in the review at once.
     */
    val since: String
        get() = store.getString(SINCE) ?: nowIso().also { store.edit().putString(SINCE, it).apply() }

    companion object {
        const val PREFS_NAME = "payment_review"
        const val SINCE = "since"
    }
}
