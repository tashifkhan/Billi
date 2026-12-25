package sh.taf.billi.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import sh.taf.billi.data.SubscriptionService
import sh.taf.billi.ui.theme.LocalBadgeShape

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

    /** Every bundled logo by its key, in alphabetical order, for the icon picker. One key per logo. */
    val all: List<Pair<String, DrawableResource>> by lazy {
        (BRAND_LOGOS + SERVICE_LOGOS).toList().distinctBy { it.second }.sortedBy { it.first }
    }

    fun byKey(key: String): DrawableResource? = BRAND_LOGOS[key] ?: SERVICE_LOGOS[key]

    /** By the words in the name, else by the service a run-together name stands for ("ANTHROPICCLAUDESUB"). */
    private fun lookup(merchant: String): DrawableResource? =
        byWords(merchant) ?: SubscriptionService.find(merchant)?.let { byWords(it.displayName) }

    private fun byWords(merchant: String): DrawableResource? {
        val spaced = merchant.lowercase().replace(Regex("[^a-z0-9&']+"), " ").trim()
        val squashed = merchant.lowercase().replace(Regex("[^a-z0-9 ]+"), "")
        for (name in listOf(spaced, squashed)) {
            (BRAND_LOGOS.entries + SERVICE_LOGOS.entries)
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

/**
 * A brand mark in the badge shape picked in Appearance. The marks are square
 * artwork with their own background; white shows through the few with
 * transparent corners.
 */
@Composable
fun BrandLogoBadge(logo: DrawableResource, size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(logo),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(LocalBadgeShape.current).background(Color.White)
    )
}
