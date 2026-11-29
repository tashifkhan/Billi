package sh.taf.billi.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Two stacked coins, the app's mark for debts. Drawn as a filled 24dp glyph so it sits
 * beside the Material Rounded tab icons. The back coin is a crescent with a 1.2dp gap
 * around the front one, so the shape reads at any tint. ic_widget_debts.xml is the
 * same path for the Glance widget.
 */
val DebtIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Debt",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(DEBT_ICON_PATH),
        fill = SolidColor(Color.Black)
    ).build()
}

/** Back coin crescent (r=7 at 15,12, cut by r=8.2 at 9,12), then the front coin (r=7 at 9,12). */
private const val DEBT_ICON_PATH =
    "M13.52,5.16A7,7 0,1 1,13.52 18.84A8.2,8.2 0,0 0,13.52 5.16Z" +
        "M2,12A7,7 0,1 1,16 12A7,7 0,1 1,2 12Z"
