package sh.taf.billi.ui.subscriptions

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.painterResource
import sh.taf.billi.ui.components.BrandLogos
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sh.taf.billi.ui.components.rowTone
import sh.taf.billi.ui.theme.LocalBadgeShape
import kotlin.math.abs

/**
 * Brand colours for subscriptions common in India. Matched on whole words,
 * longest key first, the way PennyWise's BrandIcons does it, so "Slice"
 * doesn't match "lic" and "Swiggy One" doesn't match "swiggy".
 */
private val BRANDS: List<Pair<String, Color>> = listOf(
    "youtube premium" to Color(0xFFFF0033),
    "amazon prime" to Color(0xFF00A8E1),
    "prime video" to Color(0xFF00A8E1),
    "apple music" to Color(0xFFFA2D48),
    "google one" to Color(0xFF4285F4),
    "swiggy one" to Color(0xFFFC8019),
    "zomato gold" to Color(0xFFE23744),
    "jiocinema" to Color(0xFFD2008A),
    "jiohotstar" to Color(0xFF0F1014),
    "jiofiber" to Color(0xFF0A2885),
    "netflix" to Color(0xFFE50914),
    "spotify" to Color(0xFF1DB954),
    "youtube" to Color(0xFFFF0033),
    "hotstar" to Color(0xFF0F1014),
    "airtel" to Color(0xFFE40000),
    "jio" to Color(0xFF0A2885),
    "vi" to Color(0xFFEE2A24),
    "icloud" to Color(0xFF3693F3),
    "apple" to Color(0xFF1D1D1F),
    "google" to Color(0xFF4285F4),
    "microsoft" to Color(0xFF00A4EF),
    "chatgpt" to Color(0xFF10A37F),
    "openai" to Color(0xFF10A37F),
    "claude" to Color(0xFFD97757),
    "anthropic" to Color(0xFFD97757),
    "cursor" to Color(0xFF111111),
    "github" to Color(0xFF24292F),
    "notion" to Color(0xFF191919),
    "sonyliv" to Color(0xFF1A1A1A),
    "zee5" to Color(0xFF8230C6),
    "cultfit" to Color(0xFFFF3278),
    "audible" to Color(0xFFF8991C),
    "linkedin" to Color(0xFF0A66C2),
    "adobe" to Color(0xFFFA0F00)
).sortedByDescending { it.first.length }

/** The brand colour for [name], or null for a merchant Billi doesn't know. */
internal fun brandColor(name: String): Color? {
    val words = " " + name.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim() + " "
    val squashed = name.lowercase().filter { it.isLetterOrDigit() }
    return BRANDS.firstOrNull { (key, _) ->
        words.contains(" $key ") || (key.length >= 6 && !key.contains(' ') && squashed.startsWith(key))
    }?.second
}

/**
 * The merchant's logo in the shape picked in Appearance when Billi has one
 * ([BrandLogos], about 235 brands). Otherwise its first letter, on its brand
 * colour when Billi knows it, else on a theme tone that stays the same for that name.
 */
@Composable
internal fun MerchantBadge(name: String, size: Int = 48) {
    val logo = remember(name) { BrandLogos.find(name) }
    if (logo != null) {
        // The marks are square artwork with their own background; white shows
        // through the few with transparent corners.
        Image(
            painter = painterResource(logo),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size.dp).clip(LocalBadgeShape.current).background(Color.White)
        )
        return
    }
    val brand = brandColor(name)
    val tone = rowTone(abs(name.lowercase().hashCode()))
    val container = brand ?: tone.container
    val content = if (brand == null) tone.content else if (brand.luminance() > 0.6f) Color.Black else Color.White
    Box(
        Modifier.size(size.dp).clip(LocalBadgeShape.current).background(container),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
            color = content,
            fontWeight = FontWeight.Bold,
            fontSize = (size * 0.42f).sp,
            style = MaterialTheme.typography.titleMedium
        )
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
