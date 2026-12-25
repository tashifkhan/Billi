package sh.taf.billi.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import org.jetbrains.compose.resources.decodeToImageBitmap
import sh.taf.billi.data.IconRef
import sh.taf.billi.data.MerchantImage
import sh.taf.billi.data.Rule
import sh.taf.billi.data.repository.RuleRepository
import sh.taf.billi.ui.theme.LocalBadgeShape
import kotlin.io.encoding.Base64

/** The icons the user's rules set, by merchant name. BilliApp keeps one in [LocalMerchantIcons]. */
class MerchantIcons(rules: List<Rule> = emptyList(), images: List<MerchantImage> = emptyList()) {
    private val iconRules = rules.filter { it.enabled && it.setIcon != null }
    private val pictures = images.associate { it.imageId to it.data }
    private val found = HashMap<String, IconRef?>()
    private val bitmaps = HashMap<String, ImageBitmap?>()

    /** The icon the first matching rule sets for payments named [name]. */
    fun find(name: String?): IconRef? {
        if (name.isNullOrBlank() || iconRules.isEmpty()) return null
        return found.getOrPut(name) { IconRef.parse(iconRules.firstOrNull { RuleRepository.ownsIconOf(it, name.trim()) }?.setIcon) }
    }

    /** Null while a synced rule's picture hasn't arrived, or when it can't be read. */
    fun picture(id: String): ImageBitmap? = bitmaps.getOrPut(id) {
        pictures[id]?.let { runCatching { Base64.decode(it).decodeToImageBitmap() }.getOrNull() }
    }
}

val LocalMerchantIcons = staticCompositionLocalOf { MerchantIcons() }

/**
 * The one place that decides a merchant's icon: the user's own, then a bundled
 * logo, then whatever [fallback] draws. [names] are tried in order, for a plan
 * that is shown under a tidier name than its payments have.
 */
@Composable
fun MerchantIcon(names: List<String?>, size: Dp, modifier: Modifier = Modifier, fallback: @Composable () -> Unit) {
    val icons = LocalMerchantIcons.current
    val own = names.firstNotNullOfOrNull { icons.find(it) }
    if (own != null && IconRefBadge(own, size, modifier)) return
    val logo = remember(names) { names.firstNotNullOfOrNull { name -> name?.let(BrandLogos::find) } }
    if (logo != null) BrandLogoBadge(logo, size, modifier) else fallback()
}

/** Draws [ref] and returns true, or draws nothing when what it points at is missing. */
@Composable
fun IconRefBadge(ref: IconRef, size: Dp, modifier: Modifier = Modifier): Boolean {
    when (ref) {
        is IconRef.Brand -> BrandLogoBadge(BrandLogos.byKey(ref.key) ?: return false, size, modifier)
        is IconRef.Symbol -> CategoryBadge(iconName = ref.name, categoryName = "", colorHex = null, modifier = modifier, size = size)
        is IconRef.Image -> PictureBadge(LocalMerchantIcons.current.picture(ref.id) ?: return false, size, modifier)
    }
    return true
}

@Composable
fun PictureBadge(picture: ImageBitmap, size: Dp, modifier: Modifier = Modifier) {
    Image(
        bitmap = picture,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(LocalBadgeShape.current).background(Color.White)
    )
}
