package sh.taf.billi.alerts

import kotlinx.coroutines.flow.first
import sh.taf.billi.ai.json.JSONObject
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.data.repository.nowIso
import sh.taf.billi.notifications.UNASSIGNED_ACCOUNT_TYPE

/** What a payment was before an edit, small enough to ride on the alert's Undo button. */
data class EditUndo(
    val id: Int,
    /** The row's updatedAt after the edit. A different one means something newer changed it. */
    val stamp: String,
    val before: Transaction,
) {
    fun encode(): String = JSONObject()
        .put("id", id)
        .put("stamp", stamp)
        .put("amount", before.amount)
        .put("type", before.type)
        .put("category", before.categoryId)
        .put("account", before.accountId)
        .put("note", before.note)
        .put("date", before.transactionDate)
        .put("updated", before.updatedAt)
        .put("manual", before.manualFields)
        .apply {
            before.merchantName?.let { put("name", it) }
            before.rawMerchant?.let { put("raw", it) }
        }
        .toString()

    companion object {
        /** Puts the encoded fields back on [row]. Null when [row] changed after the edit. */
        fun restore(encoded: String, row: Transaction): Transaction? {
            val json = runCatching { JSONObject(encoded) }.getOrNull() ?: return null
            if (row.isDeleted || row.updatedAt != json.optString("stamp")) return null
            fun text(key: String) = if (json.has(key)) json.optString(key) else null
            return row.copy(
                amount = json.optDouble("amount"),
                type = json.optString("type"),
                categoryId = json.optInt("category"),
                accountId = json.optInt("account"),
                note = json.optString("note"),
                transactionDate = json.optString("date"),
                updatedAt = json.optString("updated"),
                manualFields = json.optString("manual"),
                merchantName = text("name"),
                rawMerchant = text("raw"),
            )
        }

        fun idOf(encoded: String): Int? = runCatching { JSONObject(encoded).optInt("id") }.getOrNull()?.takeIf { it > 0 }
    }
}

/** Saves a [PaymentEdit] the way the transaction screen does, for changes made outside it. */
class PaymentEditor(
    private val transactions: TransactionRepository,
    private val accounts: AccountRepository,
    private val categories: CategoryRepository,
) {
    sealed interface Outcome {
        /** [undo] is null when the old account is gone, so there's nothing to go back to. */
        data class Changed(val before: Transaction, val undo: EditUndo?) : Outcome
        data object Same : Outcome
        data object Gone : Outcome
    }

    suspend fun parserFor(row: Transaction): PaymentEditParser = PaymentEditParser(
        categories = categories.allCategories.first(),
        accounts = realAccounts(),
        type = row.type,
        alias = { categories.canonicalizeCategoryName(it, row.type) },
    )

    /** Every account the user can pick. */
    suspend fun realAccounts() = accounts.getAllAccountsList()

    suspend fun apply(id: Int, edit: PaymentEdit): Outcome {
        val before = transactions.getRawTransactionById(id)?.takeIf { !it.isDeleted } ?: return Outcome.Gone
        val type = edit.category?.type ?: edit.type ?: before.type
        val categoryId = when {
            edit.category != null -> edit.category.id
            // A category belongs to one type, so switching type needs a new one.
            type != before.type -> categories.findOrCreateCategory(
                categories.resolveCategoryName(edit.name ?: before.merchantName.orEmpty(), type), type
            )
            else -> before.categoryId
        }
        val edited = before.copy(
            amount = edit.amount ?: before.amount,
            type = type,
            categoryId = categoryId,
            accountId = edit.account?.id ?: before.accountId,
            merchantName = edit.name ?: before.merchantName,
            note = edit.note ?: before.note,
            // Keeps the time of day, so the payment still sorts where it did.
            transactionDate = edit.date?.let { it + before.transactionDate.drop(10) } ?: before.transactionDate,
        )
        if (edited == before) return Outcome.Same
        val stamp = nowIso()
        val after = edited.copy(
            updatedAt = stamp,
            // What the bank called it, so rules about that name still match.
            rawMerchant = before.rawMerchant ?: before.merchantName.takeIf { before.source != "manual" && before.source != "assistant" },
        ).markEdits(before)
        transactions.updateTransaction(after)

        var undo: EditUndo? = EditUndo(id, stamp, before)
        if (after.accountId != before.accountId) {
            val old = accounts.getAccountById(before.accountId)
            if (old?.type == UNASSIGNED_ACCOUNT_TYPE) {
                accounts.deleteAccount(old)
                undo = null
            }
        }
        return Outcome.Changed(before, undo)
    }

    /** False when the payment changed again since, or what it pointed at is gone. */
    suspend fun undo(encoded: String): Boolean {
        val row = EditUndo.idOf(encoded)?.let { transactions.getRawTransactionById(it) } ?: return false
        val restored = EditUndo.restore(encoded, row) ?: return false
        if (categories.getCategoryById(restored.categoryId) == null || accounts.getAccountById(restored.accountId) == null) return false
        transactions.updateTransaction(restored)
        return true
    }
}
