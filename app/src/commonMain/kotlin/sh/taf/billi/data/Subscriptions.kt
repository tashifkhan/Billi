package sh.taf.billi.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

/**
 * What the user decided about one merchant's repeating charge. The charges
 * themselves stay in `transactions`; [SubscriptionDetector] finds them, and
 * this row says whether that guess counts.
 */
@Entity(tableName = "subscription_overrides", indices = [Index(value = ["syncId"], unique = true)])
data class SubscriptionOverride(
    /** `currency|merchantKey`, see [SubscriptionDetector.key]. */
    @PrimaryKey val key: String,
    /** A [SubscriptionStatus] id. */
    val status: String,
    /** A [SubscriptionPeriod] id the user picked over the guessed one, if any. */
    val period: String? = null,
    /** Name shown instead of the merchant's, if the user renamed it. */
    val displayName: String? = null,
    val updatedAt: String,
    /** Stable id shared by every device that syncs this row. Set by the sync triggers. */
    val syncId: String? = null,
    /** Last-write-wins clock for sync. Set by the sync triggers; don't write it from app code. */
    @ColumnInfo(defaultValue = "0") val syncStamp: Long = 0
)

enum class SubscriptionStatus(val id: String) {
    /** Counts in the monthly total. */
    CONFIRMED("confirmed"),
    /** "Not a subscription": never suggested again. */
    DISMISSED("dismissed"),
    /** "This ended": kept for its history, out of the total. */
    ENDED("ended");

    companion object {
        fun fromId(id: String): SubscriptionStatus? = entries.firstOrNull { it.id == id }
    }
}

/** One debit with what the detector needs to know about it. */
data class SubscriptionChargeRow(
    val id: Int,
    val syncId: String?,
    val merchantName: String?,
    val note: String,
    val amount: Double,
    val currency: String,
    val transactionDate: String,
    val categoryName: String?,
    val type: String,
    /** The saved message calls this an autopay or e-mandate debit. */
    val autopay: Boolean = false
)

/** The words banks use for a recurring debit. The row is a saved charge, so the money has moved. */
private const val AUTOPAY_SQL =
    "(COALESCE(t.smsBody, '') LIKE '%e-mandate%' OR COALESCE(t.smsBody, '') LIKE '%autopay%' " +
        "OR COALESCE(t.smsBody, '') LIKE '%auto pay%' OR COALESCE(t.smsBody, '') LIKE '%upi-mandate%' " +
        "OR COALESCE(t.smsBody, '') LIKE '%upi mandate%')"

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscription_overrides")
    fun observeOverrides(): Flow<List<SubscriptionOverride>>

    @Query("SELECT * FROM subscription_overrides")
    suspend fun getOverrides(): List<SubscriptionOverride>

    @Query(
        """
        SELECT t.id, t.syncId, t.merchantName, t.note, t.amount, t.currency, t.transactionDate,
            c.name AS categoryName, t.type, $AUTOPAY_SQL AS autopay
        FROM transactions t LEFT JOIN categories c ON c.id = t.categoryId
        WHERE t.isDeleted = 0 AND t.type = 'expense' AND t.transactionDate >= :since
            AND (COALESCE(t.merchantName, '') != '' OR t.note != '')
        """
    )
    suspend fun getCharges(since: String): List<SubscriptionChargeRow>

    @Query("SELECT * FROM subscription_overrides WHERE `key` = :key")
    suspend fun getOverride(key: String): SubscriptionOverride?

    @Insert
    suspend fun insert(override: SubscriptionOverride)

    /** A plain UPDATE, so the sync triggers see an edit rather than a delete and a new row. */
    @Update
    suspend fun update(override: SubscriptionOverride)

    @Query("DELETE FROM subscription_overrides WHERE `key` = :key")
    suspend fun delete(key: String)

    /**
     * Debits from the last [since] on, with a merchant or note to group them by.
     * Two years covers an annual plan's two charges with room to spare.
     */
    @Query(
        """
        SELECT t.id, t.syncId, t.merchantName, t.note, t.amount, t.currency, t.transactionDate,
            c.name AS categoryName, t.type, $AUTOPAY_SQL AS autopay
        FROM transactions t LEFT JOIN categories c ON c.id = t.categoryId
        WHERE t.isDeleted = 0 AND t.type = 'expense' AND t.transactionDate >= :since
            AND (COALESCE(t.merchantName, '') != '' OR t.note != '')
        ORDER BY t.transactionDate
        """
    )
    fun observeCharges(since: String): Flow<List<SubscriptionChargeRow>>
}
