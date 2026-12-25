package sh.taf.billi.data.repository

import androidx.room3.withWriteTransaction
import sh.taf.billi.data.AppDatabase
import sh.taf.billi.data.Category
import sh.taf.billi.data.RuleInput
import sh.taf.billi.data.RuleOutcome
import sh.taf.billi.sms.CategoryMapping
import kotlinx.coroutines.flow.Flow

/** Categories, and which one a merchant gets. */
class CategoryRepository(private val db: AppDatabase) {

    val rules = RuleRepository(db)

    private val categoryDao = db.categoryDao()
    private val transactionDao = db.transactionDao()

    // --- CATEGORIES ---
    val allCategories: Flow<List<Category>> = categoryDao.getAllCategories()

    fun getCategoriesByType(type: String): Flow<List<Category>> =
        categoryDao.getCategoriesByType(type)

    suspend fun getCategoryById(id: Int): Category? = categoryDao.getCategoryById(id)

    suspend fun insertCategory(category: Category): Long = categoryDao.insertCategory(category)

    /** Rules name their category, so a renamed one takes them along. */
    suspend fun updateCategory(category: Category) = db.withWriteTransaction {
        val old = categoryDao.getCategoryById(category.id)
        categoryDao.updateCategory(category)
        if (old != null && old.name != category.name) db.ruleDao().renameCategory(old.name, category.name, old.type)
    }

    suspend fun deleteCategory(category: Category): Boolean {
        val count = transactionDao.getTransactionCountForCategory(category.id)
        if (count > 0) return false
        categoryDao.deleteCategory(category)
        return true
    }

    /**
     * Resolve a category by name+type, creating a lightweight default if missing.
     * Used by SMS import when merchant mapping produces a category not yet seeded.
     */
    suspend fun findOrCreateCategory(name: String, type: String): Int {
        val canonical = canonicalizeCategoryName(name, type)
        categoryDao.getCategoryByName(canonical, type)?.let { return it.id }
        // Fallbacks for legacy / alias names
        val aliases = buildList {
            add(canonical)
            add(name)
            CATEGORY_ALIASES[name.lowercase()]?.let { add(it) }
            if (type == "income") add("Income")
            add("Other")
        }.distinct()
        for (alias in aliases) {
            categoryDao.getCategoryByName(alias, type)?.let { return it.id }
        }
        val id = categoryDao.insertCategory(
            Category(
                name = canonical,
                type = type,
                icon = "more_horiz",
                color = if (type == "income") "#BFFCC6" else "#E8AEB2",
                isDefault = false,
                orderIndex = 99
            )
        )
        return id.toInt()
    }

    /** Map historical / PennyWise names onto seeded Billi categories. */
    fun canonicalizeCategoryName(name: String, type: String): String {
        if (type == "income") return name
        return CATEGORY_ALIASES[name.lowercase()] ?: name
    }

    // --- SMART RULES ---

    /** The name to show for [merchantName] going by rules about the name alone. */
    suspend fun displayNameFor(merchantName: String): String {
        val name = merchantName.trim()
        if (name.isEmpty()) return merchantName
        return rules.evaluate(RuleInput(merchant = name, type = "expense")).name?.setName ?: name
    }

    /** The category for a merchant's name alone: the user's rules first, then keywords. */
    suspend fun resolveCategoryName(merchantName: String, transactionType: String): String {
        val type = if (transactionType.equals("income", ignoreCase = true)) "income" else "expense"
        return categoryFor(rules.evaluate(RuleInput(merchant = merchantName, type = type)), merchantName, type)
    }

    /** The category [outcome] picked, else the keyword one for [merchantName]. */
    fun categoryFor(outcome: RuleOutcome, merchantName: String, type: String): String =
        canonicalizeCategoryName(
            outcome.category?.setCategoryName ?: CategoryMapping.determineCategory(merchantName, type.uppercase()),
            type
        )

    private companion object {
        val CATEGORY_ALIASES = mapOf(
            "transportation" to "Transport",
            "transport" to "Transport",
            "healthcare" to "Health & Fitness",
            "health" to "Health & Fitness",
            "fitness" to "Health & Fitness",
            "health & fitness" to "Health & Fitness",
            "mobile" to "Bills & Utilities",
            "food" to "Food & Dining",
            "dining" to "Food & Dining",
            "food & dining" to "Food & Dining",
            "grocery" to "Groceries",
            "utilities" to "Bills & Utilities",
            "bills" to "Bills & Utilities",
            "others" to "Other",
            "uncategorized" to "Other"
        )
    }
}
