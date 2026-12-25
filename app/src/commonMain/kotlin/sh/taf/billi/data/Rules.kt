package sh.taf.billi.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Update
import kotlinx.coroutines.flow.Flow

/**
 * One smart rule. Every condition that is set has to match; every action that
 * is set then applies. Lower [position] runs first, and for each action the
 * first matching rule wins. See [RuleEngine].
 */
@Entity(
    tableName = "rules",
    foreignKeys = [
        // A rule about a deleted account would otherwise start matching every account.
        ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("accountId"), Index(value = ["syncId"], unique = true)]
)
data class Rule(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    @ColumnInfo(defaultValue = "1") val enabled: Boolean = true,
    // Conditions
    /** A [MerchantMatch] id. Null when the merchant doesn't matter. */
    val merchantMatch: String? = null,
    val merchantText: String? = null,
    /** Inclusive. An exact amount has both ends equal. */
    val amountMin: Double? = null,
    val amountMax: Double? = null,
    val accountId: Int? = null,
    /** Text the bank's message has to contain. */
    val messageText: String? = null,
    /** "expense" or "income". */
    val type: String? = null,
    // Actions
    val setName: String? = null,
    val setCategoryName: String? = null,
    val setCategoryType: String? = null,
    /** An [IconRef]. */
    val setIcon: String? = null,
    /** A [RuleSubscription] id. */
    val subscription: String? = null,
    val createdAt: String,
    val updatedAt: String,
    /** Stable id shared by every device that syncs this row. Set by the sync triggers. */
    val syncId: String? = null,
    /** Last-write-wins clock for sync. Set by the sync triggers; don't write it from app code. */
    @ColumnInfo(defaultValue = "0") val syncStamp: Long = 0
) {
    private val hasMerchant: Boolean get() = !merchantText.isNullOrBlank() && MerchantMatch.fromId(merchantMatch) != null

    /** Conditions beyond the merchant's name. */
    private val isNarrow: Boolean
        get() = amountMin != null || amountMax != null || accountId != null || !messageText.isNullOrBlank() || type != null

    val hasCondition: Boolean get() = hasMerchant || amountMin != null || amountMax != null || !messageText.isNullOrBlank()

    val hasAction: Boolean
        get() = !setName.isNullOrBlank() || setCategoryName != null || setIcon != null || subscription != null

    /** Only "this merchant, whatever the payment". */
    val isMerchantOnly: Boolean get() = hasMerchant && !isNarrow

    /**
     * Icons and subscriptions belong to a merchant's name. A rule for only some
     * of a merchant's payments has to rename them first, or the rest would change too.
     */
    val needsNewName: Boolean get() = (setIcon != null || subscription != null) && setName.isNullOrBlank() && !isMerchantOnly

    fun matchesMerchant(name: String?): Boolean {
        val text = merchantText?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return true
        val value = name?.trim()?.lowercase() ?: return false
        return when (MerchantMatch.fromId(merchantMatch)) {
            MerchantMatch.IS -> value == text
            MerchantMatch.CONTAINS -> text in value
            MerchantMatch.STARTS -> value.startsWith(text)
            null -> true
        }
    }
}

enum class MerchantMatch(val id: String, val label: String) {
    IS("is", "Is"), CONTAINS("contains", "Contains"), STARTS("starts", "Starts with");

    companion object {
        fun fromId(id: String?): MerchantMatch? = entries.firstOrNull { it.id == id }
    }
}

enum class RuleSubscription(val id: String) {
    TRACK("track"), IGNORE("ignore");

    companion object {
        fun fromId(id: String?): RuleSubscription? = entries.firstOrNull { it.id == id }
    }
}

/** What a merchant's icon points at, stored as "kind:value". */
sealed interface IconRef {
    /** A bundled logo, by its key. */
    data class Brand(val key: String) : IconRef

    /** A category icon name or an emoji. */
    data class Symbol(val name: String) : IconRef

    /** A [MerchantImage]. */
    data class Image(val id: String) : IconRef

    fun encode(): String = when (this) {
        is Brand -> "brand:$key"
        is Symbol -> "symbol:$name"
        is Image -> "image:$id"
    }

    companion object {
        fun parse(text: String?): IconRef? {
            val value = text?.substringAfter(':', "")?.takeIf { it.isNotEmpty() } ?: return null
            return when (text.substringBefore(':')) {
                "brand" -> Brand(value)
                "symbol" -> Symbol(value)
                "image" -> Image(value)
                else -> null
            }
        }
    }
}

/** A picture the user imported as an icon: a small square, base64 so it syncs and backs up as text. */
@Entity(tableName = "merchant_images", indices = [Index(value = ["syncId"], unique = true)])
data class MerchantImage(
    /** Random, so it means the same picture on every device. */
    @PrimaryKey val imageId: String,
    val data: String,
    val createdAt: String,
    val syncId: String? = null,
    @ColumnInfo(defaultValue = "0") val syncStamp: Long = 0
)

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules ORDER BY position, id")
    fun observeAll(): Flow<List<Rule>>

    @Query("SELECT * FROM rules ORDER BY position, id")
    suspend fun getAll(): List<Rule>

    @Query("SELECT * FROM rules WHERE id = :id")
    suspend fun get(id: Int): Rule?

    @Insert
    suspend fun insert(rule: Rule): Long

    @Update
    suspend fun update(rule: Rule)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun delete(id: Int)

    @Query("UPDATE rules SET setCategoryName = :newName WHERE setCategoryName = :oldName AND setCategoryType = :type")
    suspend fun renameCategory(oldName: String, newName: String, type: String)

    @Query("SELECT * FROM merchant_images")
    fun observeImages(): Flow<List<MerchantImage>>

    @Insert
    suspend fun insertImage(image: MerchantImage)

    @Query("DELETE FROM merchant_images WHERE imageId = :imageId")
    suspend fun deleteImage(imageId: String)

    @Query("SELECT * FROM transactions WHERE isDeleted = 0 ORDER BY transactionDate DESC")
    suspend fun livePayments(): List<Transaction>
}

/** One payment as the rules see it. Unknown fields are null and match no condition about them. */
data class RuleInput(
    /** The bank's name for the merchant. */
    val merchant: String?,
    val type: String,
    val amount: Double? = null,
    val accountId: Int? = null,
    val message: String? = null,
    /** The name shown now, when it differs from [merchant]. */
    val shownName: String? = null,
)

/** The winning rule for each action, null when none matched. */
data class RuleOutcome(
    val name: Rule? = null,
    val category: Rule? = null,
    val subscription: Rule? = null,
)

/** Decides which rules apply to a payment. Pure. */
object RuleEngine {

    /**
     * Renames are picked first, from the bank's name. The other actions then also
     * match the new name, so "always put Swiggy in Food" covers a payment
     * another rule just renamed to Swiggy.
     */
    fun evaluate(rules: List<Rule>, input: RuleInput): RuleOutcome {
        val live = rules.filter { it.enabled && it.hasCondition }
        val given = listOfNotNull(input.merchant, input.shownName)
        val name = live.firstOrNull { !it.setName.isNullOrBlank() && matches(it, input, given) }
        val names = given + listOfNotNull(name?.setName)
        return RuleOutcome(
            name = name,
            category = live.firstOrNull { it.setCategoryName != null && it.setCategoryType == input.type && matches(it, input, names) },
            subscription = live.firstOrNull { it.subscription != null && matches(it, input, names) },
        )
    }

    /** [rule]'s own conditions fit, whether or not an earlier rule wins. [renamedTo] is the name another rule gives. */
    fun fits(rule: Rule, input: RuleInput, renamedTo: String? = null): Boolean =
        rule.hasCondition && matches(rule, input, listOfNotNull(input.merchant, input.shownName, renamedTo))

    private fun matches(rule: Rule, input: RuleInput, names: List<String>): Boolean {
        if (!rule.merchantText.isNullOrBlank() && names.none(rule::matchesMerchant)) return false
        if (rule.type != null && rule.type != input.type) return false
        if (rule.accountId != null && rule.accountId != input.accountId) return false
        if (rule.amountMin != null && (input.amount == null || input.amount < rule.amountMin - CENT)) return false
        if (rule.amountMax != null && (input.amount == null || input.amount > rule.amountMax + CENT)) return false
        val text = rule.messageText?.trim().orEmpty()
        return text.isEmpty() || input.message?.contains(text, ignoreCase = true) == true
    }

    private const val CENT = 0.005
}
