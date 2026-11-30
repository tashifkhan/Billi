package sh.taf.billi.data.repository

import androidx.room3.withWriteTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import sh.taf.billi.data.AppDatabase
import sh.taf.billi.data.Investment
import sh.taf.billi.data.InvestmentEntry
import sh.taf.billi.data.InvestmentEntryType
import sh.taf.billi.data.InvestmentKind
import sh.taf.billi.data.InvestmentMath
import sh.taf.billi.data.InvestmentSip
import sh.taf.billi.data.InvestmentSummary
import sh.taf.billi.data.InvestmentValue
import sh.taf.billi.data.PortfolioTotals
import sh.taf.billi.data.SipFrequency
import sh.taf.billi.data.SipSchedule
import sh.taf.billi.data.UntrackedInvestmentPayment
import sh.taf.billi.data.sql.sqlRead
import sh.taf.billi.sync.SyncSchema
import kotlin.math.abs

/** Everything on the Investments screen, worked out together so the totals match the rows. */
data class Portfolio(
    val holdings: List<InvestmentSummary>,
    val totals: PortfolioTotals,
    val entries: List<InvestmentEntry>,
    /** Every value the user entered, oldest first, for the performance chart. */
    val values: List<InvestmentValue> = emptyList()
) {
    fun entriesOf(investmentId: Int): List<InvestmentEntry> = entries.filter { it.investmentId == investmentId }
}

/** What the add sheet collects. Amounts of zero or less are left out. */
data class NewInvestment(
    val name: String,
    val kind: InvestmentKind,
    val reference: String? = null,
    val ratePercent: Double? = null,
    val lumpSum: Double = 0.0,
    val lumpSumUnits: Double? = null,
    val lumpSumDate: String = nowIso(),
    val sipAmount: Double = 0.0,
    val sipFrequency: SipFrequency = SipFrequency.MONTHLY,
    /** yyyy-MM-dd of the first installment. */
    val sipStart: String = nowIso().take(10),
    /** What it's worth today, when known. */
    val currentValue: Double? = null
)

/**
 * Holdings, the money that went into them, and SIPs. SIP installments are
 * written by [catchUpSips], which runs when the app opens and whenever a SIP
 * changes, and each one is matched to its bank debit when one is there.
 */
class InvestmentRepository(private val db: AppDatabase) {

    private val dao = db.investmentDao()
    private val transactionDao = db.transactionDao()
    private val catchUpLock = Mutex()

    val portfolio: Flow<Portfolio> = combine(
        dao.observeInvestments(),
        dao.observeEntries(),
        dao.observeSips(),
        dao.observeValues()
    ) { investments, entries, sips, values ->
        val today = today()
        val byInvestment = entries.groupBy { it.investmentId }
        val sipsBy = sips.groupBy { it.investmentId }
        val holdings = investments.map { inv ->
            InvestmentMath.summarize(inv, byInvestment[inv.id].orEmpty(), sipsBy[inv.id].orEmpty(), today)
        }
        Portfolio(holdings, InvestmentMath.totals(holdings, entries, today), entries, values)
    }

    /** Investment payments from the last [days] days that no holding claims yet. */
    fun untrackedPayments(days: Int = UNTRACKED_DAYS): Flow<List<UntrackedInvestmentPayment>> =
        dao.observeUntrackedPayments(today().minus(days, DateTimeUnit.DAY).toString())

    suspend fun transactionIdForSyncId(syncId: String): Int? = transactionDao.getIdBySyncId(syncId)

    /** Adds a holding with its first money and SIP. To add more to one, use its own page. */
    suspend fun addInvestment(new: NewInvestment): Int {
        val id = db.withWriteTransaction {
            val name = new.name.trim()
            require(name.isNotEmpty()) { "Name required" }
            val now = nowIso()
            val id = dao.insertInvestment(
                Investment(
                    name = name,
                    kind = new.kind.id,
                    reference = new.reference?.trim()?.ifEmpty { null },
                    ratePercent = new.ratePercent,
                    createdAt = now
                )
            ).toInt()
            if (new.lumpSum > 0.0) {
                dao.insertEntry(
                    InvestmentEntry(
                        investmentId = id,
                        type = InvestmentEntryType.LUMP_SUM.id,
                        amount = new.lumpSum,
                        units = new.lumpSumUnits?.takeIf { it > 0.0 },
                        entryDate = new.lumpSumDate,
                        createdAt = now
                    )
                )
            }
            if (new.sipAmount > 0.0) {
                dao.insertSip(
                    InvestmentSip(
                        investmentId = id,
                        amount = new.sipAmount,
                        frequency = new.sipFrequency.id,
                        startDate = new.sipStart.take(10),
                        createdAt = now
                    )
                )
            }
            new.currentValue?.takeIf { it >= 0.0 }?.let { value ->
                dao.getInvestment(id)?.let { dao.updateInvestment(it.copy(currentValue = value, valueAsOf = now)) }
                dao.insertValue(InvestmentValue(investmentId = id, value = value, asOf = now, createdAt = now))
            }
            id
        }
        if (new.sipAmount > 0.0) catchUpSips()
        return id
    }

    suspend fun updateDetails(id: Int, name: String, kind: InvestmentKind, reference: String?, ratePercent: Double?, note: String) {
        val inv = dao.getInvestment(id) ?: return
        val clean = name.trim().ifEmpty { inv.name }
        dao.updateInvestment(
            inv.copy(
                name = clean,
                kind = kind.id,
                reference = reference?.trim()?.ifEmpty { null },
                ratePercent = ratePercent,
                note = note.trim()
            )
        )
    }

    /**
     * Sets what the holding is worth right now, and keeps it as a point on the
     * performance chart. Null goes back to the rate or the amount put in.
     */
    suspend fun setValue(id: Int, value: Double?): Unit = db.withWriteTransaction {
        val inv = dao.getInvestment(id) ?: return@withWriteTransaction
        val now = nowIso()
        val clean = value?.coerceAtLeast(0.0)
        dao.updateInvestment(inv.copy(currentValue = clean, valueAsOf = clean?.let { now }))
        if (clean != null) dao.insertValue(InvestmentValue(investmentId = id, value = clean, asOf = now, createdAt = now))
    }

    /**
     * Closing stops its SIPs too; reopening leaves them stopped. Catch-up also
     * skips closed holdings, so a SIP synced in as running still writes nothing.
     */
    suspend fun setClosed(id: Int, closed: Boolean) = db.withWriteTransaction {
        val inv = dao.getInvestment(id) ?: return@withWriteTransaction
        dao.updateInvestment(inv.copy(closed = closed))
        if (closed) {
            dao.getSipsFor(id).filter { it.active }.forEach { dao.updateSip(it.copy(active = false)) }
        }
    }

    /** Removes the holding, its entries and its SIPs. Linked transactions stay. */
    suspend fun deleteInvestment(id: Int) {
        dao.getInvestment(id)?.let { dao.deleteInvestment(it) }
    }

    suspend fun addEntry(
        investmentId: Int,
        type: InvestmentEntryType,
        amount: Double,
        units: Double?,
        entryDate: String,
        note: String,
        transactionSyncId: String? = null
    ): Long = dao.insertEntry(
        InvestmentEntry(
            investmentId = investmentId,
            type = type.id,
            amount = abs(amount),
            units = units?.takeIf { it > 0.0 },
            entryDate = entryDate,
            note = note.trim(),
            transactionSyncId = transactionSyncId,
            createdAt = nowIso()
        )
    )

    suspend fun updateEntry(id: Int, type: InvestmentEntryType, amount: Double, units: Double?, entryDate: String, note: String) {
        val entry = dao.getEntry(id) ?: return
        dao.updateEntry(
            entry.copy(
                type = type.id,
                amount = abs(amount),
                units = units?.takeIf { it > 0.0 },
                entryDate = entryDate,
                note = note.trim()
            )
        )
    }

    suspend fun deleteEntry(id: Int) = dao.deleteEntry(id)

    /**
     * Files an untracked investment payment under a holding. Returns false,
     * writing nothing, when catch-up or another claim got to it first or the
     * transaction is gone, so one debit never funds two entries on this device.
     */
    suspend fun claimPayment(
        payment: UntrackedInvestmentPayment,
        investmentId: Int,
        type: InvestmentEntryType,
        units: Double?
    ): Boolean = catchUpLock.withLock {
        db.withWriteTransaction {
            if (dao.countClaims(payment.syncId) > 0) return@withWriteTransaction false
            if (dao.countLiveTransactions(payment.syncId) == 0) return@withWriteTransaction false
            if (dao.getInvestment(investmentId) == null) return@withWriteTransaction false
            addEntry(
                investmentId = investmentId,
                type = type,
                amount = payment.amount,
                units = units,
                entryDate = payment.transactionDate,
                note = "",
                transactionSyncId = payment.syncId
            )
            true
        }
    }

    /** Starts a SIP. Does nothing on a closed holding, which takes no new money. */
    suspend fun addSip(investmentId: Int, amount: Double, frequency: SipFrequency, startDate: String, endDate: String? = null) {
        val inv = dao.getInvestment(investmentId) ?: return
        if (inv.closed) return
        dao.insertSip(
            InvestmentSip(
                investmentId = investmentId,
                amount = amount,
                frequency = frequency.id,
                startDate = startDate.take(10),
                endDate = cleanEnd(startDate, endDate),
                createdAt = nowIso()
            )
        )
        catchUpSips()
    }

    /**
     * Changes the amount and schedule. Installments already written keep their
     * old amount. When the dates move (say the start goes from the 1st to the
     * 8th, where the debits really land), auto-written installments that are no
     * longer on the schedule are removed, unless a debit is linked to them:
     * that money did go in.
     */
    suspend fun updateSip(id: Int, amount: Double, frequency: SipFrequency, startDate: String, endDate: String?) {
        db.withWriteTransaction {
            val sip = dao.getSip(id) ?: return@withWriteTransaction
            val updated = sip.copy(
                amount = amount,
                frequency = frequency.id,
                startDate = startDate.take(10),
                endDate = cleanEnd(startDate, endDate)
            )
            dao.updateSip(updated)
            val planId = sip.syncId ?: return@withWriteTransaction
            val onSchedule = SipSchedule.dueBetween(updated, null, today()).mapTo(HashSet()) { it.toString() }
            dao.getInstallments("sip:$planId:")
                .filter { it.transactionSyncId == null && it.entryDate.take(10) !in onSchedule }
                .forEach { dao.deleteEntry(it.id) }
        }
        catchUpSips()
    }

    /** An end date before the start would end the SIP before it began; drop it. */
    private fun cleanEnd(start: String, end: String?): String? = end?.take(10)?.takeIf { it >= start.take(10) }

    /**
     * Pausing stops new installments. Resuming starts again from the next date
     * after today, so the stretch it was paused stays empty. A SIP on a closed
     * holding can't be resumed.
     */
    suspend fun setSipActive(id: Int, active: Boolean) = db.withWriteTransaction {
        val sip = dao.getSip(id) ?: return@withWriteTransaction
        if (active == sip.active) return@withWriteTransaction
        if (active) {
            if (dao.getInvestment(sip.investmentId)?.closed != false) return@withWriteTransaction
            dao.updateSip(sip.copy(active = true, skipUntil = maxOf(sip.skipUntil ?: "", today().toString())))
        } else {
            dao.updateSip(sip.copy(active = false))
        }
    }

    /** Stops and removes a SIP. The installments it already wrote stay, since that money went in. */
    suspend fun deleteSip(id: Int) = dao.deleteSip(id)

    /**
     * Writes every SIP installment that has come due, and ties each one (and
     * recent ones whose payment is missing or deleted) to the matching bank
     * debit. Safe to call any time. Installments have fixed ids, and what's due
     * is worked out from the entries already there, so catch-up never writes
     * the SIP row itself and can't undo a pause or an edit synced from another device.
     *
     * An installment is left out when it was written before, when it was
     * deleted here (its tombstone stays), or when the user filed it by hand
     * from its debit. A hand-filed entry counts for the one due date closest to it.
     * Returns how many installments it wrote.
     */
    suspend fun catchUpSips(today: LocalDate = today()): Int = catchUpLock.withLock {
        val deleted = db.sqlRead { sql ->
            sql.rows(
                "SELECT syncId FROM ${SyncSchema.TOMBSTONES} WHERE tableName = 'investment_entries' AND syncId LIKE 'sip:%'"
            ).mapTo(HashSet()) { it.getString(0) }
        }
        db.withWriteTransaction {
            var written = 0
            for (sip in dao.getRunnableSips()) {
                val planId = sip.syncId ?: continue
                val skip = sip.skipUntil?.take(10)?.let(LocalDate::parse)
                val due = SipSchedule.dueBetween(sip, skip, today)
                if (due.isEmpty()) continue
                val existing = dao.getInstallmentIds("sip:$planId:").toHashSet()
                val filedByHand = handFiledDates(sip, due)
                for (date in due) {
                    val entryId = sipEntrySyncId(planId, date)
                    if (entryId in existing || entryId in deleted || date in filedByHand) continue
                    dao.insertEntry(
                        InvestmentEntry(
                            investmentId = sip.investmentId,
                            type = InvestmentEntryType.SIP.id,
                            amount = sip.amount,
                            entryDate = "${date}T00:00:00",
                            transactionSyncId = matchPayment(sip.amount, date),
                            createdAt = nowIso(),
                            syncId = entryId
                        )
                    )
                    written++
                }
            }
            relinkRecent(today)
            written
        }
    }

    /**
     * Due dates the user already covered by filing a SIP entry by hand (from
     * its debit, usually). Each such entry covers only the due date nearest it,
     * so one entry between two weekly dates can't hide both.
     */
    private suspend fun handFiledDates(sip: InvestmentSip, due: List<LocalDate>): Set<LocalDate> {
        val from = due.first().minus(MATCH_DAYS_BEFORE, DateTimeUnit.DAY).toString()
        val to = due.last().plus(MATCH_DAYS_AFTER + 1, DateTimeUnit.DAY).toString()
        val manual = dao.getSipEntriesBetween(sip.investmentId, from, to)
            .filter { !it.syncId.orEmpty().startsWith("sip:") && amountMatches(it.amount, sip.amount) }
            .sortedBy { it.entryDate }
        val covered = HashSet<LocalDate>()
        for (entry in manual) {
            val day = LocalDate.parse(entry.entryDate.take(10))
            val nearest = due
                .filter { it !in covered }
                .filter { d -> day.daysUntil(d).let { it in -MATCH_DAYS_AFTER..MATCH_DAYS_BEFORE } }
                .minByOrNull { abs(day.daysUntil(it)) }
                ?: continue
            covered += nearest
        }
        return covered
    }

    /**
     * A bank SMS often lands after the installment was written, and a duplicate
     * import may be deleted after it was linked. Recent SIP entries with no live
     * payment get another look on every catch-up.
     */
    private suspend fun relinkRecent(today: LocalDate) {
        val since = today.minus(RELINK_DAYS, DateTimeUnit.DAY).toString()
        val entries = dao.getUnlinkedSipEntries(since)
        for (entry in entries) {
            val date = LocalDate.parse(entry.entryDate.take(10))
            val match = matchPayment(entry.amount, date)
            if (match != entry.transactionSyncId) dao.updateEntry(entry.copy(transactionSyncId = match))
        }
    }

    /**
     * The unclaimed investment payment closest to [date] whose amount matches,
     * from a few days before (a mandate debits early on holidays) to a few after.
     */
    private suspend fun matchPayment(amount: Double, date: LocalDate): String? {
        val from = date.minus(MATCH_DAYS_BEFORE, DateTimeUnit.DAY).toString()
        val to = date.plus(MATCH_DAYS_AFTER + 1, DateTimeUnit.DAY).toString()
        return dao.paymentCandidates(from, to)
            .filter { amountMatches(it.amount, amount) }
            .minByOrNull { abs(date.daysUntil(LocalDate.parse(it.transactionDate.take(10)))) }
            ?.syncId
    }

    /** Within 1% of the installment; the half paisa covers rounding in stored amounts. */
    private fun amountMatches(paid: Double, installment: Double): Boolean =
        abs(paid - installment) <= installment * 0.01 + 0.005

    companion object {
        /** How far back the Investments screen looks for payments to claim. */
        const val UNTRACKED_DAYS = 90
        private const val MATCH_DAYS_BEFORE = 3
        private const val MATCH_DAYS_AFTER = 5
        private const val RELINK_DAYS = 45

        fun sipEntrySyncId(planSyncId: String, date: LocalDate): String = "sip:$planSyncId:$date"

        fun today(): LocalDate = LocalDate.parse(nowIso().take(10))
    }
}
