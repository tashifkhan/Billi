package sh.taf.billi.data

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Update
import sh.taf.billi.sync.SyncSchema
import kotlinx.coroutines.flow.Flow

data class TransactionWithDetails(
    val id: Int,
    val amount: Double,
    val type: String,
    val categoryId: Int,
    val accountId: Int,
    val note: String,
    val transactionDate: String,
    val createdAt: String,
    val updatedAt: String,
    val attachmentPath: String?,
    val tags: String,
    val merchantName: String?,
    val bankName: String?,
    val smsBody: String?,
    val smsSender: String?,
    val accountNumber: String?,
    val balanceAfter: Double?,
    val transactionHash: String?,
    val source: String,
    val currency: String,
    val reference: String?,
    val isDeleted: Boolean,
    val categoryName: String,
    val categoryIcon: String,
    val categoryColor: String,
    val accountName: String,
    val accountIcon: String,
    val accountColor: String,
    val rawMerchant: String? = null
)

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY orderIndex ASC, name ASC")
    fun getAllAccounts(): Flow<List<Account>>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getAccountById(id: Int): Account?

    @Query("SELECT * FROM accounts WHERE name = :name LIMIT 1")
    suspend fun getAccountByName(name: String): Account?

    @Query(
        "SELECT * FROM accounts WHERE bankName = :bankName AND accountLast4 = :accountLast4 LIMIT 1"
    )
    suspend fun getAccountByBankAndLast4(bankName: String, accountLast4: String): Account?

    @Query("SELECT * FROM accounts WHERE bankName = :bankName LIMIT 1")
    suspend fun getAccountByBankName(bankName: String): Account?

    @Query(
        """
        SELECT * FROM accounts
        WHERE bankName = :bankName AND (accountLast4 IS NULL OR accountLast4 = 'WALLET')
        LIMIT 1
        """
    )
    suspend fun getAccountByBankWithoutLast4(bankName: String): Account?

    @Query("SELECT * FROM accounts WHERE accountLast4 = :accountLast4")
    suspend fun getAccountsByLast4(accountLast4: String): List<Account>

    @Query("SELECT * FROM accounts ORDER BY orderIndex ASC, name ASC")
    suspend fun getAllAccountsList(): List<Account>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAccount(account: Account): Long

    @Update
    suspend fun updateAccount(account: Account)

    @Query("UPDATE accounts SET name = :name WHERE id = :id")
    suspend fun renameAccount(id: Int, name: String)

    /** Pins the balance to [balance] as of [at]; later transactions move it from there. */
    @Query("UPDATE accounts SET balanceAnchor = :balance, balanceAnchorAt = :at WHERE id = :accountId")
    suspend fun setBalanceAnchor(accountId: Int, balance: Double, at: String)

    @Query(SyncSchema.RECOMPUTE_BALANCES + " WHERE id = :accountId")
    suspend fun recomputeBalance(accountId: Int)

    @Query(SyncSchema.RECOMPUTE_BALANCES)
    suspend fun recomputeAllBalances()

    @Query("SELECT MAX(transactionDate) FROM transactions WHERE accountId = :accountId")
    suspend fun getNewestTransactionDate(accountId: Int): String?

    @Delete
    suspend fun deleteAccount(account: Account)

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun getAccountCount(): Int

    @Query("UPDATE transactions SET accountId = :targetId WHERE accountId IN (:sourceIds)")
    suspend fun reassignTransactions(sourceIds: List<Int>, targetId: Int)

    @Query("DELETE FROM transactions WHERE accountId = :accountId")
    suspend fun deleteTransactionsForAccount(accountId: Int)

    @Query("UPDATE accounts SET isDefault = 0")
    suspend fun clearDefaultAccount()

    @Query("UPDATE accounts SET isDefault = 1 WHERE id = :id")
    suspend fun markDefaultAccount(id: Int)

    @Query("UPDATE accounts SET orderIndex = :orderIndex WHERE id = :id")
    suspend fun setAccountOrder(id: Int, orderIndex: Int)

    @Query(
        "UPDATE recurring_transactions SET accountId = :targetId WHERE accountId IN (:sourceIds)"
    )
    suspend fun reassignRecurringTransactions(sourceIds: List<Int>, targetId: Int)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY orderIndex ASC, name ASC")
    fun getAllCategories(): Flow<List<Category>>

    @Query("SELECT * FROM categories")
    suspend fun getAllCategoriesList(): List<Category>

    @Query("SELECT * FROM categories WHERE type = :type ORDER BY orderIndex ASC, name ASC")
    fun getCategoriesByType(type: String): Flow<List<Category>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getCategoryById(id: Int): Category?

    @Query("SELECT * FROM categories WHERE name = :name AND type = :type LIMIT 1")
    suspend fun getCategoryByName(name: String, type: String): Category?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: Category): Long

    @Update
    suspend fun updateCategory(category: Category)

    @Update
    suspend fun updateCategories(categories: List<Category>)

    @Delete
    suspend fun deleteCategory(category: Category)

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun getCategoryCount(): Int
}

@Dao
interface TransactionDao {
    @Query(
        """
        SELECT t.*, c.name as categoryName, c.icon as categoryIcon, c.color as categoryColor,
               CASE WHEN a.type = 'Unassigned' THEN 'Account not set' ELSE a.name END as accountName, a.icon as accountIcon, a.color as accountColor
        FROM transactions t
        INNER JOIN categories c ON t.categoryId = c.id
        INNER JOIN accounts a ON t.accountId = a.id
        WHERE t.isDeleted = 0
        ORDER BY t.transactionDate DESC
        """
    )
    fun getAllTransactions(): Flow<List<TransactionWithDetails>>

    @Query(
        """
        SELECT t.*, c.name as categoryName, c.icon as categoryIcon, c.color as categoryColor,
               CASE WHEN a.type = 'Unassigned' THEN 'Account not set' ELSE a.name END as accountName, a.icon as accountIcon, a.color as accountColor
        FROM transactions t
        INNER JOIN categories c ON t.categoryId = c.id
        INNER JOIN accounts a ON t.accountId = a.id
        WHERE t.accountId = :accountId AND t.isDeleted = 0
        ORDER BY t.transactionDate DESC
        """
    )
    fun getTransactionsForAccount(accountId: Int): Flow<List<TransactionWithDetails>>

    @Query(
        """
        SELECT t.*, c.name as categoryName, c.icon as categoryIcon, c.color as categoryColor,
               CASE WHEN a.type = 'Unassigned' THEN 'Account not set' ELSE a.name END as accountName, a.icon as accountIcon, a.color as accountColor
        FROM transactions t
        INNER JOIN categories c ON t.categoryId = c.id
        INNER JOIN accounts a ON t.accountId = a.id
        WHERE t.id = :id
        """
    )
    suspend fun getTransactionById(id: Int): TransactionWithDetails?

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getRawTransactionById(id: Int): Transaction?

    @Query(
        """
        SELECT * FROM transactions
        WHERE accountId = :accountId AND balanceAfter IS NOT NULL AND isDeleted = 0
        ORDER BY transactionDate DESC LIMIT 1
        """
    )
    suspend fun getLatestWithBalance(accountId: Int): Transaction?

    @Query("SELECT id FROM transactions WHERE syncId = :syncId AND isDeleted = 0 LIMIT 1")
    suspend fun getIdBySyncId(syncId: String): Int?

    @Query("SELECT * FROM transactions WHERE transactionHash = :hash LIMIT 1")
    suspend fun getTransactionByHash(hash: String): Transaction?

    /** SMS and notification payments dated [since] or later that have no name or sit in Other. */
    @Query(
        """
        SELECT t.* FROM transactions t JOIN categories c ON c.id = t.categoryId
        WHERE t.isDeleted = 0 AND t.source IN ('sms', 'notification') AND t.transactionDate >= :since
          AND (c.name = 'Other' COLLATE NOCASE OR TRIM(COALESCE(t.merchantName, '')) IN ('', 'Unknown Merchant'))
        ORDER BY t.transactionDate DESC
        """
    )
    fun getUnclearSince(since: String): Flow<List<Transaction>>

    /** Imported payments waiting on an app's holding account for the user to pick the real one. */
    @Query(
        """
        SELECT t.* FROM transactions t JOIN accounts a ON a.id = t.accountId
        WHERE a.type = 'Unassigned' AND t.isDeleted = 0
        ORDER BY t.transactionDate DESC
        """
    )
    fun getAwaitingAccount(): Flow<List<Transaction>>

    @Query(
        """
        SELECT t.* FROM transactions t JOIN accounts a ON a.id = t.accountId
        WHERE a.type = 'Unassigned' AND t.isDeleted = 0
        ORDER BY t.transactionDate DESC
        """
    )
    suspend fun getAwaitingAccountList(): List<Transaction>

    @Query(
        """
        SELECT * FROM transactions
        WHERE isDeleted = 0 AND source = 'sms' AND smsBody LIKE '%against recurring e-mandate%'
        ORDER BY transactionDate
        """
    )
    suspend fun getAutopayDebits(): List<Transaction>

    /**
     * Rows that could be the same charge as an incoming SMS or notification:
     * same type and amount, dated between [fromIso] and [toIso]. Deleted rows
     * are included so a charge the user deleted doesn't come back by another channel.
     */
    @Query(
        """
        SELECT * FROM transactions
        WHERE type = :type
          AND amount BETWEEN :amountLow AND :amountHigh
          AND transactionDate BETWEEN :fromIso AND :toIso
        ORDER BY transactionDate DESC
        """
    )
    suspend fun findChargeCandidates(
        type: String,
        amountLow: Double,
        amountHigh: Double,
        fromIso: String,
        toIso: String
    ): List<Transaction>

    @Query(
        """
        SELECT * FROM transactions
        WHERE isDeleted = 0
          AND type = :type
          AND amount BETWEEN :amountLow AND :amountHigh
          AND substr(transactionDate, 1, 10) BETWEEN :fromDate AND :toDate
        ORDER BY transactionDate DESC
        """
    )
    suspend fun findSimilarTransactions(
        type: String,
        amountLow: Double,
        amountHigh: Double,
        fromDate: String,
        toDate: String
    ): List<Transaction>

    @Query("SELECT COUNT(*) FROM transactions WHERE categoryId = :categoryId AND isDeleted = 0")
    suspend fun getTransactionCountForCategory(categoryId: Int): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :accountId AND isDeleted = 0")
    suspend fun getTransactionCountForAccount(accountId: Int): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransaction(transaction: Transaction): Long

    @Update
    suspend fun updateTransaction(transaction: Transaction)

    @Delete
    suspend fun deleteTransaction(transaction: Transaction)

    @Query("UPDATE transactions SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDeleteTransaction(id: Int, updatedAt: String)

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets")
    fun getAllBudgets(): Flow<List<Budget>>

    @Query("SELECT * FROM budgets WHERE month = :month AND year = :year")
    fun getBudgetsForPeriod(month: Int, year: Int): Flow<List<Budget>>

    @Query(
        "SELECT * FROM budgets WHERE categoryId = :categoryId AND month = :month AND year = :year LIMIT 1"
    )
    suspend fun getBudgetForCategory(categoryId: Int?, month: Int, year: Int): Budget?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudget(budget: Budget): Long

    @Delete
    suspend fun deleteBudget(budget: Budget)

    @Query("DELETE FROM budgets")
    suspend fun deleteAllBudgets()
}

@Dao
interface SavingsGoalDao {
    @Query("SELECT * FROM savings_goals ORDER BY targetDate ASC")
    fun getAllSavingsGoals(): Flow<List<SavingsGoal>>

    @Query("SELECT * FROM savings_goals WHERE id = :id")
    suspend fun getSavingsGoalById(id: Int): SavingsGoal?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavingsGoal(savingsGoal: SavingsGoal): Long

    @Update
    suspend fun updateSavingsGoal(savingsGoal: SavingsGoal)

    @Delete
    suspend fun deleteSavingsGoal(savingsGoal: SavingsGoal)

    @Query("DELETE FROM savings_goals")
    suspend fun deleteAllSavingsGoals()
}

@Dao
interface RecurringTransactionDao {
    @Query("SELECT * FROM recurring_transactions")
    fun getAllRecurringTransactions(): Flow<List<RecurringTransaction>>

    @Query("SELECT * FROM recurring_transactions WHERE enabled = 1")
    suspend fun getEnabledRecurringTransactions(): List<RecurringTransaction>

    @Query("SELECT * FROM recurring_transactions WHERE id = :id")
    suspend fun getRecurringTransactionById(id: Int): RecurringTransaction?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecurringTransaction(recurringTransaction: RecurringTransaction): Long

    @Update
    suspend fun updateRecurringTransaction(recurringTransaction: RecurringTransaction)

    @Delete
    suspend fun deleteRecurringTransaction(recurringTransaction: RecurringTransaction)

    @Query("DELETE FROM recurring_transactions")
    suspend fun deleteAllRecurringTransactions()
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 1 LIMIT 1")
    fun getSettings(): Flow<Settings?>

    @Query("SELECT * FROM settings WHERE id = 1 LIMIT 1")
    suspend fun getSettingsDirect(): Settings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSettings(settings: Settings): Long

    @Update
    suspend fun updateSettings(settings: Settings)
}

@Dao
interface UnrecognizedSmsDao {
    @Query("SELECT * FROM unrecognized_sms WHERE reviewed = 0 ORDER BY timestamp DESC")
    fun getPending(): Flow<List<UnrecognizedSms>>

    /** Rows waiting for the on-device model, oldest first, one attempt each. */
    @Query("SELECT * FROM unrecognized_sms WHERE reviewed = 0 AND aiAttempted = 0 ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getPendingAi(limit: Int): List<UnrecognizedSms>

    @Query("SELECT COUNT(*) FROM unrecognized_sms WHERE reviewed = 0 AND aiAttempted = 0")
    suspend fun countPendingAi(): Int

    @Query("UPDATE unrecognized_sms SET aiAttempted = 1 WHERE id = :id")
    suspend fun markAiAttempted(id: Int)

    @Query("SELECT COUNT(*) FROM unrecognized_sms WHERE reviewed = 0")
    fun getPendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(sms: UnrecognizedSms): Long

    @Query("UPDATE unrecognized_sms SET reviewed = 1 WHERE id = :id")
    suspend fun markReviewed(id: Int)

    /** Marks every pending message reviewed. Returns how many changed. */
    @Query("UPDATE unrecognized_sms SET reviewed = 1 WHERE reviewed = 0")
    suspend fun markAllReviewed(): Int

    @Query("DELETE FROM unrecognized_sms WHERE id = :id")
    suspend fun delete(id: Int)

    @Query("DELETE FROM unrecognized_sms")
    suspend fun deleteAll()
}

/** The tables smart rules replaced. Only a deleted rule still writes here. */
@Dao
interface MerchantMappingDao {
    @Query("DELETE FROM merchant_mappings WHERE syncId = :syncId")
    suspend fun deleteBySyncId(syncId: String)
}

@Dao
interface MerchantRenameDao {
    @Query("DELETE FROM merchant_renames WHERE syncId = :syncId")
    suspend fun deleteBySyncId(syncId: String)
}
