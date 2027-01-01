package sh.taf.billi.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.review.ReviewViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * On the right of Home's top bar while payments or messages wait for the
 * user. Opens the review. Gone once none are waiting.
 */
@Composable
fun ReviewBadge(visible: Boolean, onOpen: () -> Unit, viewModel: ReviewViewModel = koinViewModel()) {
    val items by viewModel.items.collectAsState()
    val waiting = items.orEmpty().size
    val haptics = rememberHaptics()
    AnimatedVisibility(
        visible = visible && waiting > 0,
        enter = scaleIn(initialScale = 0.6f) + fadeIn(),
        exit = scaleOut(targetScale = 0.6f) + fadeOut()
    ) {
        // Never shows 0 while it fades away.
        val count = waiting.coerceAtLeast(1)
        Box(
            Modifier
                // With the bar's own 4dp, the ring ends where the cards below do.
                .padding(end = 8.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "Review", role = Role.Button) { haptics.click(); onOpen() }
                .semantics { contentDescription = "$count to review" },
            contentAlignment = Alignment.Center
        ) {
            CountBadge(count)
        }
    }
}

/** The count in a slowly turning ring of dots. Every few seconds it flips to "!" and back. */
@Composable
private fun CountBadge(count: Int) {
    val color = MaterialTheme.colorScheme.primary
    val turning = rememberInfiniteTransition(label = "review_badge")
    val turn = turning.animateFloat(
        0f, 360f, infiniteRepeatable(tween(TURN_MS, easing = LinearEasing), RepeatMode.Restart), label = "turn"
    )
    val phase = turning.animateFloat(
        0f, 1f, infiniteRepeatable(tween(FLIP_MS, easing = LinearEasing), RepeatMode.Restart), label = "flip"
    )
    val alert by remember { derivedStateOf { phase.value > 0.72f } }
    // The button's label already says the number.
    Box(Modifier.size(40.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        // Turned on its layer, so the dots aren't drawn again every frame.
        Canvas(Modifier.size(40.dp).graphicsLayer { rotationZ = turn.value }) {
            val dot = 1.5.dp.toPx()
            val radius = size.minDimension / 2f - dot
            repeat(DOTS) { i ->
                val angle = 2.0 * PI * i / DOTS
                drawCircle(color, dot, center + Offset((cos(angle) * radius).toFloat(), (sin(angle) * radius).toFloat()))
            }
        }
        AnimatedContent(
            targetState = if (alert) "!" else if (count > 99) "99+" else count.toString(),
            transitionSpec = {
                (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut())
            },
            label = "review_count"
        ) { text ->
            Text(
                text,
                style = if (text.length > 2) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}

private const val DOTS = 16
private const val TURN_MS = 9_000
private const val FLIP_MS = 4_500
