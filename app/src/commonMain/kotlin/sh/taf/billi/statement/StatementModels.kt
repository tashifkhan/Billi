package sh.taf.billi.statement

/**
 * One row extracted from a bank / UPI statement (before user review & import).
 */
data class ExtractedTransaction(
    val date: String, // yyyy-MM-dd or ISO
    val amount: Double,
    val type: String, // expense | income
    val merchant: String,
    val currency: String = "INR",
    val reference: String? = null,
    val rawLine: String? = null,
    val categoryName: String? = null,
    val selected: Boolean = true,
    /** True when an already-logged transaction (SMS/manual) looks like the same payment. */
    val likelyDuplicate: Boolean = false,
    /** Human-readable hint about what it matched, e.g. "Matches SMS entry on 2026-07-04". */
    val duplicateNote: String? = null,
    /** The model thinks this merchant charges on a schedule. A hint only; see [recurringNote]. */
    val recurring: Boolean = false,
    /**
     * Set when the subscription detector agrees this row is a repeating charge,
     * e.g. "Looks like a monthly charge. 4 in this statement." Never imports a
     * subscription by itself; it shows under Suggested once the rows are saved.
     */
    val recurringNote: String? = null,
    /** The statement's own name for the merchant, once a rule changed [merchant]. */
    val rawMerchant: String? = null
)

data class StatementExtractionResult(
    val transactions: List<ExtractedTransaction>,
    val rawModelOutput: String = "",
    val chunksProcessed: Int = 1
)
