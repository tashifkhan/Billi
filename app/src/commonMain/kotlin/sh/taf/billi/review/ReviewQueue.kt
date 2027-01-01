package sh.taf.billi.review

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import sh.taf.billi.data.RuleEngine
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.UnrecognizedSms
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.CategoryRepository
import sh.taf.billi.data.repository.RuleRepository
import sh.taf.billi.data.repository.SmsInboxRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.data.repository.nowIso
import sh.taf.billi.notifications.AccountApproval

/**
 * Everything waiting for the user: payments with no account yet, new payments
 * with no name or filed under Other, and messages Billi couldn't read.
 * Answering or dismissing an item takes it off for good.
 */
class ReviewQueue(
    private val approval: AccountApproval,
    private val transactions: TransactionRepository,
    private val accounts: AccountRepository,
    private val categories: CategoryRepository,
    private val inbox: SmsInboxRepository,
    private val prefs: ReviewPrefs
) {
    /** Payments first, then messages, each newest first. */
    val items: Flow<List<ReviewItem>> = flow { emitAll(itemsSince(prefs.since)) }

    private fun itemsSince(since: String): Flow<List<ReviewItem>> = combine(
        approval.awaiting,
        transactions.unclearSince(since),
        categories.allCategories,
        categories.rules.rules,
        inbox.pendingUnrecognizedSms
    ) { awaiting, unclear, allCategories, rules, messages ->
        val other = allCategories.filter { it.name.equals(OTHER, ignoreCase = true) }.mapTo(HashSet()) { it.id }
        // A skipped message is asked about in full, however old it is.
        val kept = awaiting.map { it.transaction }.filter { it.keptFromMessage }
        val gaps = (unclear + kept).associateBy({ it.id }) { tx ->
            val needsName = tx.knownMerchant == null && !tx.setByHand(Transaction.NAME)
            // A rule that says Other is the user's own choice.
            val ruled = RuleEngine.evaluate(rules, RuleRepository.inputOf(tx)).category?.setCategoryName
            val needsCategory = tx.categoryId in other && !tx.setByHand(Transaction.CATEGORY) && !ruled.equals(OTHER, ignoreCase = true)
            needsName to needsCategory
        }
        val noAccount = awaiting.associateBy { it.transaction.id }
        val payments = (awaiting.map { it.transaction } + unclear)
            .distinctBy { it.id }
            .sortedByDescending { it.transactionDate }
            .mapNotNull { tx ->
                val (name, category) = gaps[tx.id] ?: (false to false)
                val account = noAccount[tx.id]
                if (account == null && !name && !category) null else ReviewItem.Payment(tx, account, name, category)
            }
        payments + messages.map { ReviewItem.Message(it) }
    }

    /** What the user settled for a saved payment. Null leaves that part as it is. */
    data class PaymentAnswer(
        val name: String? = null,
        val categoryId: Int? = null,
        val accountId: Int? = null,
        /** Send the app's payments to this account from now on. */
        val alwaysAccount: Boolean = false,
        /** Put this name in this category from now on. */
        val alwaysCategory: Boolean = false
    )

    /**
     * Saves [answer]. A name or category that was asked about counts as set by
     * the user even when it didn't change, so it isn't asked again. Returns the
     * rule made from it, if any.
     */
    suspend fun settle(item: ReviewItem.Payment, answer: PaymentAnswer): Int? {
        val raw = transactions.getRawTransactionById(item.transaction.id)?.takeIf { !it.isDeleted } ?: return null
        var rule: Int? = null
        if (item.needsName || item.needsCategory) {
            val name = answer.name?.trim()?.takeIf { it.isNotEmpty() } ?: raw.merchantName
            val category = answer.categoryId?.let { categories.getCategoryById(it) }
            val edited = raw.copy(
                merchantName = name,
                categoryId = category?.id ?: raw.categoryId,
                type = category?.type ?: raw.type,
                // The sender only stood in for the missing name.
                note = if (raw.keptFromMessage && answer.name != null) "" else raw.note,
                rawMerchant = raw.rawMerchant ?: raw.knownMerchant,
                updatedAt = nowIso()
            )
            val asked = listOfNotNull(
                Transaction.NAME.takeIf { item.needsName },
                Transaction.CATEGORY.takeIf { item.needsCategory }
            )
            transactions.updateTransaction(edited.markEdits(raw).confirm(asked))
            val merchant = edited.knownMerchant
            if (answer.alwaysCategory && category != null && merchant != null) {
                rule = categories.rules.saveCategory(merchant, category.name, category.type)
            }
        }
        if (answer.accountId != null) approval.assign(raw.id, answer.accountId, answer.alwaysAccount)
        return rule
    }

    suspend fun delete(item: ReviewItem.Payment) = transactions.deleteTransaction(item.transaction.id)

    /** The account to offer first. Only ever a suggestion. */
    suspend fun suggestedAccount(item: ReviewItem): Int? = when (item) {
        is ReviewItem.Payment -> approval.lastAccountFor(item.transaction.smsSender)
        is ReviewItem.Message -> approval.lastAccountFor(item.sms.sender)
    }

    /** A payment already in Billi that [sms] may be about: same amount and direction, within a day. */
    suspend fun alreadySaved(sms: UnrecognizedSms, amount: Double, type: String): Transaction? =
        transactions.findSimilarTransaction(amount, type, sms.dateIso, windowDays = 1)

    /**
     * Saves [sms] as a payment with what the user typed. False when something
     * else handled the message first, such as the AI reader.
     */
    suspend fun addPayment(
        sms: UnrecognizedSms,
        amount: Double,
        type: String,
        name: String,
        categoryId: Int?,
        accountId: Int
    ): Boolean {
        if (inbox.pendingUnrecognizedSms.first().none { it.id == sms.id }) return false
        val category = categoryId?.let { categories.getCategoryById(it) }?.id
            ?: categories.findOrCreateCategory(categories.resolveCategoryName(name, type), type)
        val now = nowIso()
        transactions.insertTransaction(
            Transaction(
                amount = amount,
                type = type,
                categoryId = category,
                accountId = accountId,
                note = "",
                transactionDate = sms.dateIso,
                createdAt = now,
                updatedAt = now,
                merchantName = name.trim(),
                smsBody = sms.body,
                smsSender = sms.sender,
                source = sms.source
            ).confirm(listOf(Transaction.NAME, Transaction.CATEGORY))
        )
        inbox.markUnrecognizedReviewed(sms.id)
        return true
    }

    /**
     * For a skipped message: puts it in the list under Other, with no name and
     * no account yet. It stays in the review as a payment until the user sorts
     * it. False, and the message goes on waiting, when its [amount] is unknown
     * or the payment seems to be in Billi already.
     */
    suspend fun keepAsOther(sms: UnrecognizedSms, amount: Double?, type: String): Boolean {
        if (amount == null || inbox.pendingUnrecognizedSms.first().none { it.id == sms.id }) return false
        if (alreadySaved(sms, amount, type) != null) return false
        val from = sms.senderName?.takeIf { it.isNotBlank() } ?: sms.sender
        val now = nowIso()
        transactions.insertTransaction(
            Transaction(
                amount = amount,
                type = type,
                categoryId = categories.findOrCreateCategory(OTHER, type),
                accountId = accounts.holdingAccount(from),
                // Shown in the list while there's no name.
                note = from,
                transactionDate = sms.dateIso,
                createdAt = now,
                updatedAt = now,
                smsBody = sms.body,
                smsSender = sms.sender,
                source = sms.source
            )
        )
        inbox.markUnrecognizedReviewed(sms.id)
        return true
    }

    suspend fun dismiss(messages: List<UnrecognizedSms>) = messages.forEach { inbox.markUnrecognizedReviewed(it.id) }

    private fun Transaction.confirm(fields: List<String>): Transaction =
        copy(manualFields = (manualFields.split(',').filter { it.isNotEmpty() } + fields).distinct().joinToString(","))

    companion object {
        const val OTHER = "Other"
    }
}
