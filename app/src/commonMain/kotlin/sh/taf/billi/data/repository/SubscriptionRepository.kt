package sh.taf.billi.data.repository

import androidx.room3.withWriteTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import sh.taf.billi.data.AppDatabase
import sh.taf.billi.data.DetectedSubscription
import sh.taf.billi.data.DetectorCharge
import sh.taf.billi.data.SubscriptionChargeRow
import sh.taf.billi.data.SubscriptionDetector
import sh.taf.billi.data.SubscriptionOverride
import sh.taf.billi.data.SubscriptionPeriod
import sh.taf.billi.data.SubscriptionService
import sh.taf.billi.data.SubscriptionStatus
import kotlinx.datetime.minus

/** One row on the Subscriptions screen. */
data class SubscriptionItem(
    val detected: DetectedSubscription,
    val status: SubscriptionItemStatus,
    /** The user's name for it, else the merchant's. */
    val name: String,
    /** The period the user picked, else the guessed one. */
    val period: SubscriptionPeriod,
    val amount: Double,
    val monthlyCost: Double,
    /** Days until [DetectedSubscription.nextDueOn]; negative when overdue. */
    val daysUntilDue: Int
) {
    val key: String get() = detected.key
    val dueSoon: Boolean get() = status == SubscriptionItemStatus.ACTIVE && daysUntilDue in 0..DUE_SOON_DAYS

    companion object {
        const val DUE_SOON_DAYS = 3
    }
}

enum class SubscriptionItemStatus { ACTIVE, SUGGESTED, ENDED }

/** Everything the screen and the Home card show, from one pass of the detector. */
data class SubscriptionsState(
    val active: List<SubscriptionItem> = emptyList(),
    val suggested: List<SubscriptionItem> = emptyList(),
    val ended: List<SubscriptionItem> = emptyList(),
    val loaded: Boolean = false
) {
    val monthlyTotal: Double get() = active.sumOf { it.monthlyCost }
    val dueSoon: List<SubscriptionItem> get() = active.filter { it.dueSoon }.sortedBy { it.daysUntilDue }
    val nextDue: SubscriptionItem? get() = active.filter { it.daysUntilDue >= 0 }.minByOrNull { it.daysUntilDue }
    fun find(key: String): SubscriptionItem? = (active + suggested + ended).firstOrNull { it.key == key }
}

/**
 * Subscriptions are found, not entered: [SubscriptionDetector] reads the debits
 * already stored, and the overrides table remembers what the user said about
 * each guess. A guess never counts toward the total until it's confirmed.
 */
class SubscriptionRepository(private val db: AppDatabase) {

    private val dao = db.subscriptionDao()

    val state: Flow<SubscriptionsState> = combine(
        dao.observeCharges(LocalDate.parse(nowIso().take(10)).minus(LOOKBACK_DAYS, DateTimeUnit.DAY).toString()),
        dao.observeOverrides()
    ) { rows, overrides -> build(rows.map(::toCharge), overrides, InvestmentRepository.today()) }

    /**
     * Notes for statement rows that look like a repeating charge, by row index.
     * The detector runs over the stored debits plus these rows. A row gets a
     * note when the detector finds its merchant, or when the model flagged it
     * and the statement itself holds two or more similar charges from it.
     * Merchants the user dismissed get nothing.
     */
    suspend fun recurringHints(rows: List<StatementRow>): Map<Int, String> {
        val today = InvestmentRepository.today()
        val since = today.minus(LOOKBACK_DAYS, DateTimeUnit.DAY).toString()
        val overrides = dao.getOverrides()
        val dismissed = overrides.filter { it.status == SubscriptionStatus.DISMISSED.id }.mapTo(HashSet()) { it.key }
        val stored = dao.getCharges(since).map(::toCharge)
        val fromStatement = rows.withIndex()
            .filter { it.value.type == "expense" && it.value.merchant.isNotBlank() }
            .map { (i, r) ->
                DetectorCharge(-(i + 1), null, r.merchant, r.amount, r.currency, r.date.take(10), r.categoryName, "expense")
            }
        val found = SubscriptionDetector.detect(stored + fromStatement, today, dismissed).associateBy { it.key }
        val confirmed = overrides.filter { it.status == SubscriptionStatus.CONFIRMED.id }.mapTo(HashSet()) { it.key }
        val byKey = fromStatement.groupBy { SubscriptionDetector.key(it.currency, it.merchant) }
        val out = HashMap<Int, String>()
        for ((key, charges) in byKey) {
            if (key in dismissed) continue
            val d = found[key]
            val count = charges.size
            val note = when {
                key in confirmed -> "One of your subscriptions"
                d != null -> "Looks like a ${d.period.label.lowercase()} charge. " +
                    if (count == 1) "1 in this statement." else "$count in this statement."
                count >= 2 && charges.any { rows[-it.transactionId - 1].recurring } && similar(charges) ->
                    "Repeats in this statement. $count charges."
                else -> null
            } ?: continue
            charges.forEach { out[-it.transactionId - 1] = note }
        }
        return out
    }

    /** What [recurringHints] needs from a statement row. */
    data class StatementRow(
        val date: String,
        val amount: Double,
        val type: String,
        val merchant: String,
        val currency: String,
        val categoryName: String?,
        val recurring: Boolean
    )

    private fun similar(charges: List<DetectorCharge>): Boolean {
        val max = charges.maxOf { it.amount }
        val min = charges.minOf { it.amount }
        return max > 0 && (max - min) / max <= 0.05
    }

    /** Counts it in the monthly total. */
    suspend fun confirm(key: String) = setStatus(key, SubscriptionStatus.CONFIRMED)

    /** Never suggests this merchant again. */
    suspend fun dismiss(key: String) = setStatus(key, SubscriptionStatus.DISMISSED)

    /** Keeps its history but drops it from the total. */
    suspend fun end(key: String) = setStatus(key, SubscriptionStatus.ENDED)

    /** Forgets the decision, so the detector's guess shows again. */
    suspend fun reset(key: String) = dao.delete(key)

    suspend fun rename(key: String, name: String?) = edit(key) { it.copy(displayName = name?.trim()?.ifEmpty { null }) }

    suspend fun setPeriod(key: String, period: SubscriptionPeriod?) = edit(key) { it.copy(period = period?.id) }

    private suspend fun setStatus(key: String, status: SubscriptionStatus) = edit(key) { it.copy(status = status.id) }

    /** Changes the row for [key], creating it as confirmed when there isn't one yet. */
    private suspend fun edit(key: String, change: (SubscriptionOverride) -> SubscriptionOverride) =
        db.withWriteTransaction {
            val now = nowIso()
            val existing = dao.getOverride(key)
            if (existing == null) {
                dao.insert(change(SubscriptionOverride(key = key, status = SubscriptionStatus.CONFIRMED.id, updatedAt = now)))
            } else {
                dao.update(change(existing).copy(updatedAt = now))
            }
        }

    companion object {
        /** Two years: an annual plan needs two charges, plus slack for a late one. */
        const val LOOKBACK_DAYS = 800

        fun toCharge(row: SubscriptionChargeRow) = DetectorCharge(
            transactionId = row.id,
            syncId = row.syncId,
            merchant = row.merchantName?.takeIf { it.isNotBlank() } ?: row.note,
            amount = row.amount,
            currency = row.currency,
            date = row.transactionDate,
            categoryName = row.categoryName,
            type = row.type,
            autopay = row.autopay
        )

        /**
         * Sorts what the detector finds into the screen's groups. Confirmed
         * merchants are described from all their charges, so a confirmed plan
         * that misses a month or changes price stays on the list. A confirmed
         * plan with nothing for three periods since its last charge shows as
         * ended until another charge arrives.
         */
        fun build(charges: List<DetectorCharge>, overrides: List<SubscriptionOverride>, today: LocalDate): SubscriptionsState {
            val byKey = overrides.associateBy { it.key }
            val ignored = overrides.mapTo(HashSet()) { it.key }
            val grouped = charges.groupBy { SubscriptionDetector.key(it.currency, it.merchant) }

            fun item(d: DetectedSubscription, status: SubscriptionItemStatus, o: SubscriptionOverride?): SubscriptionItem {
                val period = o?.period?.let(SubscriptionPeriod::fromId) ?: d.period
                return SubscriptionItem(
                    detected = d,
                    status = status,
                    name = o?.displayName ?: SubscriptionService.tidyName(d.name),
                    period = period,
                    amount = d.amount,
                    monthlyCost = d.amount * period.perYear / 12.0,
                    daysUntilDue = today.daysUntil(d.nextDueOn)
                )
            }

            val active = ArrayList<SubscriptionItem>()
            val ended = ArrayList<SubscriptionItem>()
            for (o in overrides) {
                val status = SubscriptionStatus.fromId(o.status) ?: continue
                if (status == SubscriptionStatus.DISMISSED) continue
                val d = SubscriptionDetector.describe(grouped[o.key].orEmpty(), today) ?: continue
                // describe() rolls an overdue date forward, so measure from the last charge:
                // one period to the due date, then two more with nothing.
                val period = o.period?.let(SubscriptionPeriod::fromId) ?: d.period
                val lapsed = status == SubscriptionStatus.CONFIRMED &&
                    d.lastChargedOn.daysUntil(today) > 3 * periodDays(period)
                if (status == SubscriptionStatus.ENDED || lapsed) {
                    ended += item(d, SubscriptionItemStatus.ENDED, o)
                } else {
                    active += item(d, SubscriptionItemStatus.ACTIVE, o)
                }
            }
            val suggested = SubscriptionDetector.detect(charges, today, ignored)
                .filter { it.key !in byKey }
                .map { item(it, SubscriptionItemStatus.SUGGESTED, null) }

            return SubscriptionsState(
                active = active.sortedWith(compareBy<SubscriptionItem> { it.period.ordinal }.thenByDescending { it.monthlyCost }),
                suggested = suggested.sortedByDescending { it.monthlyCost },
                ended = ended.sortedByDescending { it.detected.lastChargedOn },
                loaded = true
            )
        }

        private fun periodDays(period: SubscriptionPeriod): Int = (365.0 / period.perYear).toInt()
    }
}
