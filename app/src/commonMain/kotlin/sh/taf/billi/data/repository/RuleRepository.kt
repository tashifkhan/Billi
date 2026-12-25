package sh.taf.billi.data.repository

import androidx.room3.withWriteTransaction
import kotlinx.coroutines.flow.Flow
import sh.taf.billi.data.AppDatabase
import sh.taf.billi.data.IconRef
import sh.taf.billi.data.MerchantImage
import sh.taf.billi.data.MerchantMatch
import sh.taf.billi.data.Rule
import sh.taf.billi.data.RuleEngine
import sh.taf.billi.data.RuleInput
import sh.taf.billi.data.RuleOutcome
import sh.taf.billi.data.RuleSubscription
import sh.taf.billi.data.SubscriptionDetector
import sh.taf.billi.data.SubscriptionOverride
import sh.taf.billi.data.SubscriptionStatus
import sh.taf.billi.data.Transaction
import sh.taf.billi.platform.randomHexId
import kotlin.io.encoding.Base64

/** What a rule would change on one saved payment. A null field stays as it is. */
data class PastChange(val payment: Transaction, val name: String?, val categoryName: String?, val categoryType: String?)

/** What a rule would do to saved payments. Nothing here has happened yet. */
data class PastEffect(
    /** Saved payments the rule matches. */
    val matches: Int = 0,
    val changes: List<PastChange> = emptyList(),
    /** Matching payments left alone because the user set that field by hand. */
    val keptByHand: Int = 0,
)

/**
 * Smart rules and the icons they set. Saving a rule only affects payments
 * imported from then on. Saved payments change when the user agrees to
 * [applyToPast], never as a side effect.
 */
class RuleRepository(private val db: AppDatabase) {

    private val dao = db.ruleDao()

    val rules: Flow<List<Rule>> = dao.observeAll()
    val images: Flow<List<MerchantImage>> = dao.observeImages()

    suspend fun evaluate(input: RuleInput): RuleOutcome = RuleEngine.evaluate(dao.getAll(), input)

    /**
     * Saves [rule] and returns its id. A new one goes first, so it beats older,
     * broader rules. [image] is the picture behind [IconRef.Image], when just picked.
     */
    suspend fun save(rule: Rule, image: ByteArray? = null): Int = db.withWriteTransaction {
        val now = nowIso()
        val before = if (rule.id == 0) null else dao.get(rule.id)
        val icon = image?.let { bytes ->
            val id = randomHexId()
            dao.insertImage(MerchantImage(imageId = id, data = Base64.encode(bytes), createdAt = now))
            IconRef.Image(id).encode()
        } ?: rule.setIcon
        val clean = rule.copy(
            merchantText = rule.merchantText?.trim()?.ifEmpty { null },
            messageText = rule.messageText?.trim()?.ifEmpty { null },
            setName = rule.setName?.trim()?.ifEmpty { null },
            setIcon = icon,
            updatedAt = now
        )
        val id = if (before == null) {
            val first = dao.getAll().minOfOrNull { it.position } ?: 0
            dao.insert(clean.copy(id = 0, position = first - 1, createdAt = now, syncId = null, syncStamp = 0)).toInt()
        } else {
            dao.update(clean.copy(createdAt = before.createdAt, syncId = before.syncId, syncStamp = before.syncStamp))
            before.id
        }
        dropImage(before?.setIcon)
        id
    }

    suspend fun setEnabled(id: Int, enabled: Boolean) {
        dao.get(id)?.let { dao.update(it.copy(enabled = enabled, updatedAt = nowIso())) }
    }

    /** Rewrites the order to match [ids], first to last. */
    suspend fun reorder(ids: List<Int>) = db.withWriteTransaction {
        val byId = dao.getAll().associateBy { it.id }
        ids.mapNotNull { byId[it] }.forEachIndexed { i, rule -> if (rule.position != i) dao.update(rule.copy(position = i)) }
    }

    /** Stops the rule. Payments it already changed keep what they have. */
    suspend fun delete(id: Int) = db.withWriteTransaction {
        val rule = dao.get(id) ?: return@withWriteTransaction
        dao.delete(id)
        // The old table's row would bring an imported rule back.
        rule.syncId?.let { db.merchantRenameDao().deleteBySyncId(it); db.merchantMappingDao().deleteBySyncId(it) }
        dropImage(rule.setIcon)
    }

    /** Deletes the picture [icon] points at once no rule uses it. */
    private suspend fun dropImage(icon: String?) {
        val ref = IconRef.parse(icon) as? IconRef.Image ?: return
        if (dao.getAll().none { it.setIcon == icon }) dao.deleteImage(ref.id)
    }

    // --- Rules made from one tap elsewhere in the app ---

    /** The rule about exactly [merchant] that already does [has], or a blank one for it. */
    private suspend fun ruleFor(merchant: String, has: (Rule) -> Boolean): Rule {
        val name = merchant.trim()
        return dao.getAll().firstOrNull {
            it.isMerchantOnly && it.merchantMatch == MerchantMatch.IS.id && it.merchantText.equals(name, ignoreCase = true) && has(it)
        } ?: Rule(merchantMatch = MerchantMatch.IS.id, merchantText = name, createdAt = "", updatedAt = "")
    }

    /** Always rename [rawName] to [displayName]. Renaming back to the same name drops the rename. Null when no rule is left. */
    suspend fun saveRename(rawName: String, displayName: String): Int? {
        val raw = rawName.trim()
        val display = displayName.trim()
        if (raw.isEmpty() || display.isEmpty()) return null
        val rule = ruleFor(raw) { it.setName != null }
        if (raw != display) return save(rule.copy(setName = display, enabled = true))
        if (rule.id == 0) return null
        val without = rule.copy(setName = null)
        if (without.hasAction) return save(without)
        delete(rule.id)
        return null
    }

    /** Always put [merchant] in a category. */
    suspend fun saveCategory(merchant: String, categoryName: String, categoryType: String): Int? {
        if (merchant.isBlank()) return null
        val rule = ruleFor(merchant) { it.setCategoryName != null && it.setCategoryType == categoryType }
        return save(rule.copy(setCategoryName = categoryName, setCategoryType = categoryType, enabled = true))
    }

    /** Always show [icon] for payments named [merchant]. Null goes back to the built-in icon. */
    suspend fun saveIcon(merchant: String, icon: IconRef?, image: ByteArray? = null) {
        val name = merchant.trim()
        if (name.isEmpty()) return
        // The rule that decides this name's icon now, else the one that gives the name.
        val all = dao.getAll()
        val rule = all.firstOrNull { it.setIcon != null && ownsIconOf(it, name) && namesOnly(it, name) }
            ?: all.firstOrNull { it.enabled && namesOnly(it, name) }
        if (icon == null && image == null) {
            if (rule?.setIcon == null) return
            val without = rule.copy(setIcon = null)
            if (without.hasAction) save(without) else delete(rule.id)
        } else {
            save((rule ?: ruleFor(name) { it.setName == null }).copy(setIcon = icon?.encode(), enabled = true), image)
        }
    }

    /** [rule] is about this one name, so changing its icon changes nothing else. */
    private fun namesOnly(rule: Rule, name: String): Boolean =
        rule.setName?.equals(name, ignoreCase = true)
            ?: (rule.isMerchantOnly && rule.merchantMatch == MerchantMatch.IS.id && rule.matchesMerchant(name))

    // --- Saved payments ---

    /** What [rules] would change on saved payments, with [rules] as given rather than as stored. */
    suspend fun pastEffect(rules: List<Rule>): PastEffect {
        val stored = dao.getAll()
        val all = rules.filter { it.id == 0 } + stored.map { s -> rules.firstOrNull { it.id == s.id } ?: s }
        val categories = db.categoryDao().getAllCategoriesList().associateBy { it.id }
        var matches = 0
        var kept = 0
        val changes = ArrayList<PastChange>()
        for (tx in dao.livePayments()) {
            val input = inputOf(tx)
            val outcome = RuleEngine.evaluate(all, input)
            if (rules.none { RuleEngine.fits(it, input, outcome.name?.setName) }) continue
            matches++
            val nameRule = outcome.name?.takeIf { it in rules }
            val categoryRule = outcome.category?.takeIf { it in rules }
            val name = nameRule?.setName?.takeIf { it != tx.merchantName }
            val current = categories[tx.categoryId]
            val category = categoryRule?.takeIf { it.setCategoryName != current?.name }
            val changeName = name?.takeIf { !tx.setByHand(Transaction.NAME) }
            val changeCategory = category?.takeIf { !tx.setByHand(Transaction.CATEGORY) }
            if ((name != null && changeName == null) || (category != null && changeCategory == null)) kept++
            if (changeName != null || changeCategory != null) {
                changes += PastChange(tx, changeName, changeCategory?.setCategoryName, changeCategory?.setCategoryType)
            }
        }
        return PastEffect(matches, changes, kept)
    }

    suspend fun pastEffectOf(ids: Collection<Int>): PastEffect = pastEffect(dao.getAll().filter { it.id in ids })

    /** Changes saved payments to what the rules [ids] say. Call only after the user agreed. Returns how many changed. */
    suspend fun applyToPast(ids: Collection<Int>, categoryIdFor: suspend (name: String, type: String) -> Int): Int =
        db.withWriteTransaction {
            val changes = pastEffectOf(ids).changes
            val now = nowIso()
            val renamed = LinkedHashMap<String, String>()
            for (change in changes) {
                val tx = change.payment
                val categoryId = change.categoryName?.let { categoryIdFor(it, change.categoryType ?: tx.type) } ?: tx.categoryId
                db.transactionDao().updateTransaction(
                    tx.copy(
                        merchantName = change.name ?: tx.merchantName,
                        // The bank's name, for rows saved before it was kept.
                        rawMerchant = tx.rawMerchant ?: tx.merchantName,
                        categoryId = categoryId,
                        updatedAt = now
                    )
                )
                val old = tx.merchantName
                if (change.name != null && !old.isNullOrBlank()) {
                    renamed[SubscriptionDetector.key(tx.currency, old)] = SubscriptionDetector.key(tx.currency, change.name)
                }
            }
            movePlans(renamed)
            changes.size
        }

    /** A plan's decision follows its merchant when a rename moved every one of its payments. */
    internal suspend fun movePlans(renamed: Map<String, String>) {
        if (renamed.isEmpty()) return
        val still = dao.livePayments().mapNotNullTo(HashSet()) { tx ->
            tx.merchantName?.takeIf { it.isNotBlank() }?.let { SubscriptionDetector.key(tx.currency, it) }
        }
        val plans = db.subscriptionDao()
        for ((old, new) in renamed) {
            if (old == new || old in still) continue
            val decision = plans.getOverride(old) ?: continue
            if (plans.getOverride(new) == null) {
                plans.insert(decision.copy(key = new, updatedAt = nowIso(), syncId = null, syncStamp = 0))
            }
            plans.delete(old)
        }
    }

    /** Records what [rule] says about a merchant's subscription, unless the user already decided. */
    suspend fun noteSubscription(rule: Rule?, currency: String, merchant: String?) {
        val status = when (RuleSubscription.fromId(rule?.subscription)) {
            RuleSubscription.TRACK -> SubscriptionStatus.CONFIRMED
            RuleSubscription.IGNORE -> SubscriptionStatus.DISMISSED
            null -> return
        }
        val key = SubscriptionDetector.key(currency, merchant?.takeIf { it.isNotBlank() } ?: return)
        val plans = db.subscriptionDao()
        if (plans.getOverride(key) == null) {
            plans.insert(SubscriptionOverride(key = key, status = status.id, updatedAt = nowIso()))
        }
    }

    /** Applies a just-saved rule's subscription choice to merchants already in the list. It changes no payment. */
    suspend fun decideSubscriptions(id: Int) = db.withWriteTransaction {
        val rule = dao.get(id)?.takeIf { it.subscription != null && it.enabled } ?: return@withWriteTransaction
        val all = dao.getAll()
        val keys = dao.livePayments()
            .filter { RuleEngine.evaluate(all, inputOf(it)).subscription?.id == id }
            // With a rename, only payments that already carry the new name belong to the plan.
            .filter { rule.setName == null || it.merchantName.equals(rule.setName, ignoreCase = true) }
            .mapNotNullTo(LinkedHashSet()) { tx -> tx.merchantName?.takeIf { it.isNotBlank() }?.let { tx.currency to it } }
        for ((currency, name) in keys) {
            // The user just chose this, so it replaces an older decision but keeps its name and period.
            val plans = db.subscriptionDao()
            val status = if (rule.subscription == RuleSubscription.TRACK.id) SubscriptionStatus.CONFIRMED else SubscriptionStatus.DISMISSED
            val decided = plans.getOverride(SubscriptionDetector.key(currency, name))
            if (decided == null) noteSubscription(rule, currency, name)
            else if (decided.status != status.id) plans.update(decided.copy(status = status.id, updatedAt = nowIso()))
        }
    }

    companion object {
        /** [rule]'s icon is the one shown for payments named [name]. */
        fun ownsIconOf(rule: Rule, name: String): Boolean =
            rule.setName?.equals(name, ignoreCase = true) ?: (rule.isMerchantOnly && rule.matchesMerchant(name))

        internal fun inputOf(tx: Transaction) = RuleInput(
            merchant = tx.rawMerchant ?: tx.merchantName,
            type = tx.type,
            amount = tx.amount,
            accountId = tx.accountId,
            message = tx.smsBody,
            shownName = tx.merchantName
        )
    }
}
