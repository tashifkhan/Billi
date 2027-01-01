package sh.taf.billi.ui.reading

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.rememberReduceMotion

internal enum class InkMark { Underline, Ring }

/** A pen mark drawn on the content once, [delayMillis] after it shows. Already there under reduce motion. */
@Composable
internal fun Modifier.inkMark(mark: InkMark, color: Color, delayMillis: Int = 250): Modifier {
    val still = rememberReduceMotion()
    var played by rememberSaveable { mutableStateOf(false) }
    val pen = remember { Animatable(if (played || still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (played || still) return@LaunchedEffect
        delay(delayMillis.toLong())
        pen.animateTo(1f, tween(if (mark == InkMark.Ring) 700 else 460, easing = FastOutSlowInEasing))
        played = true
    }
    return drawWithCache {
        val path = when (mark) {
            InkMark.Underline -> {
                val y = size.height + 1.dp.toPx()
                handLine(Offset(1f, y), Offset(size.width - 1f, y), 3.dp.toPx())
            }
            InkMark.Ring -> handRing(
                Rect(Offset.Zero, size).inflate(5.dp.toPx()).let {
                    // An oval cuts the corners of the text, so it needs more room at the ends.
                    Rect(it.left - 4.dp.toPx(), it.top, it.right + 4.dp.toPx(), it.bottom)
                },
                3.dp.toPx()
            )
        }
        val trace = InkTrace(listOf(path))
        val width = 2.2.dp.toPx()
        onDrawBehind { with(trace) { ink(0f, pen.value, color, width) } }
    }
}

/**
 * A rubber stamp, tilted. With [thump] it comes down on the page with a
 * haptic; without, it's simply there, as on a page that was stamped earlier.
 * Hidden from screen readers, so the text next to it has to say the same.
 */
@Composable
internal fun InkStamp(text: String, color: Color, thump: Boolean, modifier: Modifier = Modifier) {
    val still = rememberReduceMotion()
    val haptics = rememberHaptics()
    val down = remember { Animatable(if (thump && !still) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (down.value == 1f) return@LaunchedEffect
        delay(260)
        down.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 700f)) {
            // The first time it reaches the paper, not each bounce after.
            if (value >= 1f && velocity > 1f) haptics.longPress()
        }
    }
    Box(
        modifier
            .clearAndSetSemantics {}
            .graphicsLayer {
                val p = down.value
                rotationZ = -11f - 9f * (1f - p)
                val s = 1f + 0.9f * (1f - p)
                scaleX = s
                scaleY = s
                alpha = (p * 1.6f).coerceIn(0f, 1f) * 0.88f
            }
            .drawBehind {
                val line = 2.4.dp.toPx()
                val gap = 3.5.dp.toPx()
                drawRoundRect(color, style = Stroke(line), cornerRadius = CornerRadius(9.dp.toPx()))
                drawRoundRect(
                    color,
                    topLeft = Offset(gap, gap),
                    size = Size(size.width - gap * 2, size.height - gap * 2),
                    style = Stroke(line * 0.4f),
                    cornerRadius = CornerRadius(6.dp.toPx())
                )
            }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
            color = color,
            maxLines = 1
        )
    }
}
