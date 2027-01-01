package sh.taf.billi.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import sh.taf.billi.ui.components.BilliMascot
import sh.taf.billi.ui.components.BilliMood
import sh.taf.billi.ui.platform.rememberReduceMotion

/**
 * Billi pops up over the edge for a moment when balances are switched: paws
 * over the eyes when they're [hidden], a look around when they're back. Takes
 * no room in the layout, and hangs [below] under its own corner.
 */
@Composable
internal fun PrivacyPeek(hidden: Boolean, below: Dp, modifier: Modifier = Modifier) {
    if (rememberReduceMotion()) return
    var last by remember { mutableStateOf(hidden) }
    var visiting by remember { mutableStateOf(false) }
    val up = remember { Animatable(0f) }
    LaunchedEffect(hidden) {
        // Only when it changes, not each time Home opens.
        if (hidden == last && !visiting) return@LaunchedEffect
        last = hidden
        visiting = true
        up.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f))
        delay(1100)
        up.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
        visiting = false
    }
    if (!visiting) return
    val spot = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier
            .layout { measurable, _ ->
                val width = CAT.roundToPx()
                val height = (CAT * SHOWN).roundToPx()
                val placeable = measurable.measure(Constraints.fixed(width, height))
                // Zero tall, so the amount's row keeps its height.
                layout(width, 0) { placeable.place(0, below.roundToPx() - height) }
            }
            .clipToBounds()
            // Billi is orange and so are some cards, so there's a light spot behind.
            .drawBehind {
                val r = size.width / 2f
                drawCircle(spot, r * up.value.coerceIn(0f, 1f), Offset(r, size.height * 0.84f))
            }
    ) {
        BilliMascot(
            mood = if (hidden) BilliMood.NotLooking else BilliMood.Curious,
            size = CAT,
            animate = true,
            interactive = false,
            modifier = Modifier
                .layout { measurable, constraints ->
                    // Taller than the box on purpose: the rest of the wallet stays below the edge.
                    val cat = measurable.measure(Constraints.fixed(CAT.roundToPx(), CAT.roundToPx()))
                    layout(constraints.maxWidth, constraints.maxHeight) { cat.place(0, 0) }
                }
                .graphicsLayer { translationY = (1f - up.value) * (CAT * SHOWN).toPx() }
        )
    }
}

private val CAT = 72.dp

/** How much of Billi shows, from the ears down. */
private const val SHOWN = 0.66f
