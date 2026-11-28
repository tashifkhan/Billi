package sh.taf.billi.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.graphics.shapes.RoundedPolygon

/**
 * The shape behind every icon and initial badge: categories, accounts, people,
 * settings rows. Picked once in Appearance, the way a launcher picks one icon
 * shape for every app. Pills, dots and progress bars stay round.
 */
enum class BadgeShape(val id: String, val label: String) {
    Circle("circle", "Circle"),
    Square("square", "Square"),
    Cookie4("cookie4", "4-sided cookie"),
    Cookie7("cookie7", "7-sided cookie"),
    Cookie9("cookie9", "9-sided cookie"),
    Arch("arch", "Arch"),
    Clover("clover", "Clover"),
    Flower("flower", "Flower"),
    Sunny("sunny", "Sunny"),
    SoftBurst("burst", "Burst"),
    Pentagon("pentagon", "Pentagon"),
    Gem("gem", "Gem");

    /** The Material polygon, for drawing outside Compose (PDF receipts, widgets). */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    val polygon: RoundedPolygon
        get() = when (this) {
            Circle -> MaterialShapes.Circle
            Square -> MaterialShapes.Square
            Cookie4 -> MaterialShapes.Cookie4Sided
            Cookie7 -> MaterialShapes.Cookie7Sided
            Cookie9 -> MaterialShapes.Cookie9Sided
            Arch -> MaterialShapes.Arch
            Clover -> MaterialShapes.Clover4Leaf
            Flower -> MaterialShapes.Flower
            Sunny -> MaterialShapes.Sunny
            SoftBurst -> MaterialShapes.SoftBurst
            Pentagon -> MaterialShapes.Pentagon
            Gem -> MaterialShapes.Gem
        }

    /** A true [CircleShape] for Circle, so borders and clips stay pixel-exact. */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun toShape(): Shape = if (this == Circle) CircleShape else polygon.toShape()

    companion object {
        fun fromId(id: String?): BadgeShape = entries.firstOrNull { it.id == id } ?: Circle
    }
}

/** The badge shape picked in Appearance. [BilliTheme] provides it. */
val LocalBadgeShape = staticCompositionLocalOf<Shape> { CircleShape }

/** The same pick as [LocalBadgeShape], for drawing it outside Compose. */
val LocalBadgeShapeStyle = staticCompositionLocalOf { BadgeShape.Circle }
