package sh.taf.billi.ui.components

import org.jetbrains.compose.resources.DrawableResource

/**
 * Finds a merchant's brand mark, ported from PennyWise's BrandIcons lookup.
 * Keys match on whole words only and the longest key wins, so "Slice" doesn't
 * get LIC's logo, "South Indian Bank" doesn't get Indian Bank's, and "cred"
 * never fires on "credit". Names are also tried with spaces and dots squashed
 * out, so "NETFLIX.COM" and "Cult.fit" find "netflix" and "cultfit".
 */
object BrandLogos {

    private val cache = HashMap<String, DrawableResource?>()

    fun find(merchant: String): DrawableResource? {
        if (merchant.isBlank()) return null
        cache[merchant]?.let { return it }
        if (cache.containsKey(merchant)) return null
        val found = lookup(merchant)
        if (cache.size > 1024) cache.clear()
        cache[merchant] = found
        return found
    }

    private fun lookup(merchant: String): DrawableResource? {
        val spaced = merchant.lowercase().replace(Regex("[^a-z0-9&']+"), " ").trim()
        val squashed = merchant.lowercase().replace(Regex("[^a-z0-9 ]+"), "")
        for (name in listOf(spaced, squashed)) {
            BRAND_LOGOS.entries
                .filter { (key, _) -> name.containsWord(key) }
                .maxByOrNull { (key, _) -> key.length }
                ?.let { return it.value }
        }
        return null
    }

    /** True when [key] sits in this string with no letter or digit right before or after it. */
    internal fun String.containsWord(key: String): Boolean {
        var index = indexOf(key)
        while (index >= 0) {
            val before = index - 1
            val after = index + key.length
            val boundaryBefore = before < 0 || !this[before].isLetterOrDigit()
            val boundaryAfter = after >= length || !this[after].isLetterOrDigit()
            if (boundaryBefore && boundaryAfter) return true
            index = indexOf(key, index + 1)
        }
        return false
    }
}
