package sh.taf.billi.ui.reading

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.taf.billi.ui.platform.rememberReduceMotion

/** A faded band that crosses the text again and again, for something still being worked out. */
@Composable
internal fun Modifier.readingShimmer(): Modifier {
    if (rememberReduceMotion()) return this
    val sweep = rememberInfiniteTransition(label = "reading shimmer").animateFloat(
        initialValue = -0.3f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(tween(1900, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep"
    )
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val centre = sweep.value * size.width
            val half = size.width * 0.22f
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Black, 0.5f to Color.Black.copy(alpha = 0.2f), 1f to Color.Black,
                    startX = centre - half, endX = centre + half
                ),
                blendMode = BlendMode.DstIn
            )
        }
}

/**
 * A heading that wipes in from the left, then gets a pen underline. Plays
 * once, and waits [delayMillis] first. Nothing moves under reduce motion.
 */
@Composable
internal fun RevealTitle(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineSmall,
    color: Color = Color.Unspecified,
    penColor: Color = MaterialTheme.colorScheme.primary,
    textAlign: TextAlign? = null,
    delayMillis: Int = 0
) {
    val still = rememberReduceMotion()
    var played by rememberSaveable { mutableStateOf(false) }
    val done = played || still
    val wipe = remember { Animatable(if (done) 1f else 0f) }
    val pen = remember { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (played || still) return@LaunchedEffect
        delay(delayMillis.toLong())
        launch {
            delay(300)
            pen.animateTo(1f, tween(460, easing = FastOutSlowInEasing))
            played = true
        }
        wipe.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
    }
    Text(
        text = text,
        style = style,
        color = color,
        fontWeight = FontWeight.Bold,
        textAlign = textAlign,
        modifier = modifier
            .drawWithCache {
                val width = 2.6.dp.toPx()
                val y = size.height + 3.dp.toPx()
                val line = InkTrace(listOf(handLine(Offset(1f, y), Offset(size.width - 1f, y), 3.dp.toPx())))
                onDrawBehind { with(line) { ink(0f, pen.value, penColor, width) } }
            }
            .graphicsLayer {
                compositingStrategy = if (wipe.value < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
            }
            .drawWithContent {
                drawContent()
                val p = wipe.value
                if (p < 1f) {
                    val soft = size.width * 0.3f
                    val edge = (size.width + soft) * p
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = edge - soft, endX = edge),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
    )
}

/** Text where a pen underlines each of [words] in turn, once. A word that wraps isn't marked. */
@Composable
internal fun InkedText(text: String, words: List<String>, style: TextStyle, modifier: Modifier = Modifier, delayMillis: Int = 0) {
    val still = rememberReduceMotion()
    val penColor = MaterialTheme.colorScheme.primary
    var played by rememberSaveable { mutableStateOf(false) }
    val pen = remember { Animatable(if (played || still) 1f else 0f) }
    var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(Unit) {
        if (played || still) return@LaunchedEffect
        delay(delayMillis.toLong())
        pen.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        played = true
    }
    Text(
        text = text,
        style = style,
        onTextLayout = { laidOut = it },
        modifier = modifier.drawWithCache {
            val lines = laidOut?.let { result ->
                words.mapNotNull { word ->
                    val from = text.indexOf(word)
                    if (from < 0) return@mapNotNull null
                    val first = result.getBoundingBox(from)
                    val last = result.getBoundingBox(from + word.length - 1)
                    if (first.top != last.top) return@mapNotNull null
                    handLine(Offset(first.left, first.bottom), Offset(last.right, last.bottom), 2.dp.toPx())
                }
            }.orEmpty()
            val trace = InkTrace(lines)
            val width = 2.2.dp.toPx()
            onDrawBehind { with(trace) { ink(0f, pen.value, penColor, width) } }
        }
    )
}

/** A whole number that runs up from zero the first time it shows. */
@Composable
internal fun CountUpText(value: Int, style: TextStyle, modifier: Modifier = Modifier, delayMillis: Int = 0) {
    val still = rememberReduceMotion()
    var played by rememberSaveable { mutableStateOf(false) }
    val shown = remember { Animatable(if (played || still) value.toFloat() else 0f) }
    LaunchedEffect(value) {
        if (still || played) {
            shown.snapTo(value.toFloat())
        } else {
            delay(delayMillis.toLong())
            shown.animateTo(value.toFloat(), tween(700, easing = FastOutSlowInEasing))
            played = true
        }
    }
    Text(text = shown.value.toInt().toString(), style = style, fontWeight = FontWeight.SemiBold, modifier = modifier)
}

/** One line of bold text that rolls to its next value, for a total that changes with a filter. */
@Composable
internal fun RollingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val still = rememberReduceMotion()
    AnimatedContent(
        targetState = text,
        modifier = modifier,
        transitionSpec = {
            if (still) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (slideInVertically(spring(dampingRatio = 0.62f, stiffness = 430f)) { it / 2 } + fadeIn(tween(110))) togetherWith
                    (slideOutVertically(tween(140)) { -it / 2 } + fadeOut(tween(90))) using SizeTransform(clip = false)
            }
        },
        label = "rolling text"
    ) { shown ->
        Text(
            text = shown,
            style = style,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
