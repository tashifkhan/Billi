package sh.taf.billi.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

/**
 * Something you put money into: a mutual fund, a stock, EPF, a bond, a coin.
 * Like debts, investments sit apart from accounts. Recording money in or out
 * here never moves an account balance; the bank debit is its own transaction,
 * and an entry can point at it.
 */
@Entity(tableName = "investments", indices = [Index(value = ["syncId"], unique = true)])
data class Investment(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    /** An [InvestmentKind] id. */
    val kind: String,
    /** Folio, ticker, scheme code or account number. Free text, only shown. */
    val reference: String? = null,
    /**
     * What it was worth at [valueAsOf], typed in by the user. Money added or
     * taken out after that moment is added on top, so a SIP keeps the figure moving.
     */
    val currentValue: Double? = null,
    /** ISO-8601 date-time of [currentValue]. */
    val valueAsOf: String? = null,
    /** Yearly interest in percent, for EPF, PPF, FDs and bonds. Used when there's no [currentValue]. */
    val ratePercent: Double? = null,
    val note: String = "",
    /** Sold off or matured. Kept for its history, left out of the totals. */
    @ColumnInfo(defaultValue = "0") val closed: Boolean = false,
    val createdAt: String,
    /** Stable id shared by every device that syncs this row. Set by the sync triggers. */
    val syncId: String? = null,
    /** Last-write-wins clock for sync. Set by the sync triggers; don't write it from app code. */
    @ColumnInfo(defaultValue = "0") val syncStamp: Long = 0
)

/**
 * Money into or out of an investment. [amount] is always positive; [type]
 * says which way it went.
 */
@Entity(
    tableName = "investment_entries",
    foreignKeys = [
        ForeignKey(
            entity = Investment::class,
            parentColumns = ["id"],
            childColumns = ["investmentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("investmentId"),
        Index("transactionSyncId"),
        Index(value = ["syncId"], unique = true)
    ]
)
data class InvestmentEntry(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val investmentId: Int,
    /** An [InvestmentEntryType] id. */
    val type: String,
    val amount: Double,
    /** Units bought or sold, when the investment has them (MF units, shares, coins, grams). */
    val units: Double? = null,
    /** ISO-8601, same format as [Transaction.transactionDate]. */
    val entryDate: String,
    val note: String = "",
    /** syncId of the bank transaction this money went out in, if any. */
    val transactionSyncId: String? = null,
    val createdAt: String,
    /** Stable id shared by every device that syncs this row. Set by the sync triggers. */
    val syncId: String? = null,
    /** Last-write-wins clock for sync. Set by the sync triggers; don't write it from app code. */
    @ColumnInfo(defaultValue = "0") val syncStamp: Long = 0
)

/**
 * A SIP: the same amount into one investment on a schedule. Installments are
 * written as [InvestmentEntry] rows once their day comes, and each gets the
 * id `sip:<plan syncId>:<yyyy-MM-dd>` so two devices catching up write the same row.
 *
 * Only the user writes this row. Catch-up works out what's missing from the
 * entries themselves, so it never races a pause or an edit made on another device.
 */
@Entity(
    tableName = "investment_sips",
    foreignKeys = [
        ForeignKey(
            entity = Investment::class,
            parentColumns = ["id"],
            childColumns = ["investmentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("investmentId"), Index(value = ["syncId"], unique = true)]
)
data class InvestmentSip(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val investmentId: Int,
    val amount: Double,
    /** A [SipFrequency] id. */
    val frequency: String,
    /** yyyy-MM-dd of the first installment. Later ones fall on the same day each period. */
    val startDate: String,
    /** yyyy-MM-dd of the last installment to record, or null to run until stopped. */
    val endDate: String? = null,
    /**
     * yyyy-MM-dd on or before which installments are never written. Set on
     * resume, so the paused stretch stays empty.
     */
    val skipUntil: String? = null,
    @ColumnInfo(defaultValue = "1") val active: Boolean = true,
    val createdAt: String,
    /** Stable id shared by every device that syncs this row. Set by the sync triggers. */
    val syncId: String? = null,
    /** Last-write-wins clock for sync. Set by the sync triggers; don't write it from app code. */
    @ColumnInfo(defaultValue = "0") val syncStamp: Long = 0
)

/**
 * What a holding was worth on a day, as the user entered it. Every "Update
 * value" adds one, so the performance chart has real points to draw through.
 */
@Entity(
    tableName = "investment_values",
    foreignKeys = [
        ForeignKey(
            entity = Investment::class,
            parentColumns = ["id"],
            childColumns = ["investmentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("investmentId"), Index(value = ["syncId"], unique = true)]
)
data class InvestmentValue(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val investmentId: Int,
    val value: Double,
    /** ISO-8601 date-time the value applies to. */
    val asOf: String,
    val createdAt: String,
    /** Stable id shared by every device that syncs this row. Set by the sync triggers. */
    val syncId: String? = null,
    /** Last-write-wins clock for sync. Set by the sync triggers; don't write it from app code. */
    @ColumnInfo(defaultValue = "0") val syncStamp: Long = 0
)

/** An expense in the Investments category that no investment entry points at yet. */
data class UntrackedInvestmentPayment(
    val id: Int,
    val syncId: String,
    val amount: Double,
    val transactionDate: String,
    val merchantName: String?,
    val note: String
)

/** A transaction an installment could be matched to. */
data class InvestmentPaymentCandidate(
    val syncId: String,
    val amount: Double,
    val transactionDate: String
)

/** Expenses filed under the seeded Investments category, by name so a renamed copy still counts. */
private const val INVESTMENT_PAYMENT = """
    t.isDeleted = 0 AND t.type = 'expense' AND t.syncId IS NOT NULL
    AND t.categoryId IN (SELECT c.id FROM categories c WHERE c.name = 'Investments' AND c.type = 'expense')
    AND NOT EXISTS (SELECT 1 FROM investment_entries e WHERE e.transactionSyncId = t.syncId)
"""

@Dao
interface InvestmentDao {
    @Query("SELECT * FROM investments ORDER BY closed, name COLLATE NOCASE")
    fun observeInvestments(): Flow<List<Investment>>

    @Query("SELECT * FROM investment_entries ORDER BY entryDate DESC, id DESC")
    fun observeEntries(): Flow<List<InvestmentEntry>>

    @Query("SELECT * FROM investment_sips ORDER BY id")
    fun observeSips(): Flow<List<InvestmentSip>>

    @Query("SELECT * FROM investment_values ORDER BY asOf")
    fun observeValues(): Flow<List<InvestmentValue>>

    @Insert
    suspend fun insertValue(value: InvestmentValue): Long

    @Query("DELETE FROM investment_values WHERE id = :id")
    suspend fun deleteValue(id: Int)

    @Query("SELECT * FROM investments WHERE id = :id")
    suspend fun getInvestment(id: Int): Investment?

    @Insert
    suspend fun insertInvestment(investment: Investment): Long

    @Update
    suspend fun updateInvestment(investment: Investment)

    @Delete
    suspend fun deleteInvestment(investment: Investment)

    @Query("SELECT * FROM investment_entries WHERE id = :id")
    suspend fun getEntry(id: Int): InvestmentEntry?

    @Query("SELECT * FROM investment_entries WHERE syncId = :syncId")
    suspend fun getEntryBySyncId(syncId: String): InvestmentEntry?

    @Query("SELECT * FROM investment_entries WHERE investmentId = :investmentId")
    suspend fun getEntries(investmentId: Int): List<InvestmentEntry>

    @Query(
        "SELECT * FROM investment_entries e WHERE e.type = 'sip' AND e.entryDate >= :since AND (" +
            "e.transactionSyncId IS NULL OR NOT EXISTS (" +
            "SELECT 1 FROM transactions t WHERE t.syncId = e.transactionSyncId AND t.isDeleted = 0))"
    )
    suspend fun getUnlinkedSipEntries(since: String): List<InvestmentEntry>

    /** SIP-type entries of one holding between two ISO dates, to spot an installment filed by hand. */
    @Query(
        "SELECT * FROM investment_entries WHERE investmentId = :investmentId AND type = 'sip' " +
            "AND entryDate >= :from AND entryDate < :to"
    )
    suspend fun getSipEntriesBetween(investmentId: Int, from: String, to: String): List<InvestmentEntry>

    @Insert
    suspend fun insertEntry(entry: InvestmentEntry): Long

    @Update
    suspend fun updateEntry(entry: InvestmentEntry)

    @Query("DELETE FROM investment_entries WHERE id = :id")
    suspend fun deleteEntry(id: Int)

    @Query("SELECT * FROM investment_sips WHERE id = :id")
    suspend fun getSip(id: Int): InvestmentSip?

    @Query("SELECT * FROM investment_sips WHERE investmentId = :investmentId")
    suspend fun getSipsFor(investmentId: Int): List<InvestmentSip>

    /** Running SIPs of holdings that are still open. */
    @Query(
        "SELECT s.* FROM investment_sips s INNER JOIN investments i ON i.id = s.investmentId " +
            "WHERE s.active = 1 AND i.closed = 0"
    )
    suspend fun getRunnableSips(): List<InvestmentSip>

    /** The installments written for one plan, by syncId prefix `sip:<plan>:`. */
    @Query("SELECT * FROM investment_entries WHERE syncId LIKE :prefix || '%'")
    suspend fun getInstallments(prefix: String): List<InvestmentEntry>

    /** syncIds of the installments already written for one plan. */
    @Query("SELECT syncId FROM investment_entries WHERE syncId LIKE :prefix || '%'")
    suspend fun getInstallmentIds(prefix: String): List<String>

    @Query("SELECT COUNT(*) FROM investment_entries WHERE transactionSyncId = :transactionSyncId")
    suspend fun countClaims(transactionSyncId: String): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE syncId = :syncId AND isDeleted = 0")
    suspend fun countLiveTransactions(syncId: String): Int

    @Insert
    suspend fun insertSip(sip: InvestmentSip): Long

    @Update
    suspend fun updateSip(sip: InvestmentSip)

    @Query("DELETE FROM investment_sips WHERE id = :id")
    suspend fun deleteSip(id: Int)

    /** Investment payments from SMS, notifications or by hand that no entry claims, newest first. */
    @Query(
        """
        SELECT t.id, t.syncId, t.amount, t.transactionDate, t.merchantName, t.note
        FROM transactions t
        WHERE $INVESTMENT_PAYMENT AND t.transactionDate >= :since
        ORDER BY t.transactionDate DESC
        """
    )
    fun observeUntrackedPayments(since: String): Flow<List<UntrackedInvestmentPayment>>

    /** Unclaimed investment payments dated from [from] (inclusive) to [to] (exclusive), ISO. */
    @Query(
        """
        SELECT t.syncId, t.amount, t.transactionDate
        FROM transactions t
        WHERE $INVESTMENT_PAYMENT AND t.transactionDate >= :from AND t.transactionDate < :to
        """
    )
    suspend fun paymentCandidates(from: String, to: String): List<InvestmentPaymentCandidate>
}
