package sh.taf.billi.ui.components.charts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import sh.taf.billi.ui.platform.rememberReduceMotion

/**
 * How much of a chart is drawn, 0 to 1. It runs when the chart first shows and
 * again when [data] changes, but not when a tab or a scrolled-off card comes
 * back with the same numbers. Read it while drawing. Always 1 under reduce motion.
 */
@Composable
internal fun rememberDrawIn(data: Any?, millis: Int = 850): State<Float> {
    val still = rememberReduceMotion()
    val key = data.hashCode()
    var drawn by rememberSaveable { mutableStateOf<Int?>(null) }
    val progress = remember(key) { Animatable(if (still || drawn == key) 1f else 0f) }
    LaunchedEffect(key) {
        progress.animateTo(1f, tween(millis, easing = LinearEasing))
        drawn = key
    }
    return progress.asState()
}

/** The share of [progress] that belongs to item [index] of [count], so bars and cells follow one another. */
internal fun staggered(progress: Float, index: Int, count: Int): Float {
    if (progress >= 1f) return 1f
    val start = if (count > 1) 0.55f * index / (count - 1) else 0f
    return FastOutSlowInEasing.transform(((progress - start) / 0.45f).coerceIn(0f, 1f))
}
