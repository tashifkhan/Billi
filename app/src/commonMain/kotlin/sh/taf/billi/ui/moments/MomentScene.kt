package sh.taf.billi.ui.moments

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.taf.billi.ui.components.BilliColors
import sh.taf.billi.ui.components.BilliMascot
import sh.taf.billi.ui.components.BilliMood
import sh.taf.billi.ui.components.HiddenMoneyMask
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.rememberReduceMotion
import sh.taf.billi.ui.reading.PAPER
import sh.taf.billi.ui.reading.PAPER_BAR
import sh.taf.billi.ui.reading.PAPER_TEXT

/**
 * Plays [moment] once, about two seconds, then calls [onDone]. Skipped under
 * reduce motion, and silent to screen readers: the app's own message says it.
 */
@Composable
internal fun MomentScene(moment: Moment, hideMoney: Boolean, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val done by rememberUpdatedState(onDone)
    if (rememberReduceMotion()) {
        LaunchedEffect(Unit) { done() }
        return
    }
    val shown = remember { Animatable(0f) }
    val ground = MaterialTheme.colorScheme.background
    Box(
        modifier
            .clearAndSetSemantics {}
            .size(STAGE)
            .graphicsLayer { alpha = shown.value }
            // A soft patch of background, so the scene reads over a busy list.
            .background(Brush.radialGradient(0f to ground, 0.62f to ground.copy(alpha = 0.97f), 1f to ground.copy(alpha = 0f)))
    ) {
        LaunchedEffect(Unit) { shown.animateTo(1f, tween(160)) }
        val end: suspend () -> Unit = {
            shown.animateTo(0f, tween(220))
            done()
        }
        when (moment) {
            is Moment.Tucked -> TuckedScene(moment, hideMoney, end)
            is Moment.Torn -> TornScene(moment, hideMoney, end)
        }
    }
}

private val STAGE = 320.dp
private val CAT = 132.dp
private val SLIP_WIDTH = 168.dp
private val SLIP_HEIGHT = 84.dp

/** Where Billi's head starts, from the top of the stage. */
private val CAT_TOP = 150.dp

/** The wallet's top edge on the left and right of the opening, in the mascot's 240-unit space. */
private const val MOUTH_LEFT = 137f / 240f
private const val MOUTH_RIGHT = 125f / 240f

/** The opening's centre, a little left of the middle because the clasp is on the right. */
private val MOUTH_SHIFT = (-4).dp

@Composable
private fun BoxScope.TuckedScene(moment: Moment.Tucked, hideMoney: Boolean, end: suspend () -> Unit) {
    val haptics = rememberHaptics()
    val rise = remember { Animatable(0f) }
    val slip = remember { Animatable(0f) }
    val fall = remember { Animatable(0f) }
    val coins = remember { Animatable(0f) }
    val gulp = remember { Animatable(1f) }
    var fed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch { rise.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 320f)) }
        delay(90)
        slip.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 340f))
        // Long enough to read the amount.
        delay(280)
        fall.animateTo(1f, tween(380, easing = FastOutLinearInEasing))
        haptics.tick()
        if (moment.coins) coins.animateTo(1f, tween(620, easing = LinearEasing))
        fed = true
        gulp.animateTo(0.86f, tween(90))
        gulp.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 420f))
        delay(420)
        end()
    }

    BilliMascot(
        mood = if (fed) BilliMood.Celebrating else BilliMood.Curious,
        size = CAT,
        animate = true,
        interactive = false,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset(y = CAT_TOP)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 1f)
                val p = rise.value
                translationY = (1f - p) * 40.dp.toPx()
                scaleX = p * (2f - gulp.value)
                scaleY = p * gulp.value
            }
    )
    // Everything dropping in is cut off along the wallet's top edge.
    Box(Modifier.fillMaxSize().drawWithContent {
        val cat = CAT.toPx()
        val top = CAT_TOP.toPx()
        val left = (size.width - cat) / 2f
        val above = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, top + cat * MOUTH_RIGHT)
            lineTo(left + cat, top + cat * MOUTH_RIGHT)
            lineTo(left, top + cat * MOUTH_LEFT)
            lineTo(0f, top + cat * MOUTH_LEFT)
            close()
        }
        clipPath(above) { this@drawWithContent.drawContent() }
    }) {
        Slip(
            moment,
            hideMoney,
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = 44.dp)
                .graphicsLayer {
                    val p = slip.value
                    val f = fall.value
                    alpha = (p * 2f).coerceIn(0f, 1f)
                    rotationZ = -5f * (1f - f)
                    translationX = MOUTH_SHIFT.toPx() * f
                    translationY = (1f - p) * -50.dp.toPx() + f * 168.dp.toPx()
                    // Narrow enough for the opening by the time it gets there.
                    val s = 1f - 0.62f * f
                    scaleX = s
                    scaleY = s
                }
        )
        if (moment.coins) {
            Canvas(Modifier.fillMaxSize()) {
                val p = coins.value
                if (p <= 0f || p >= 1f) return@Canvas
                repeat(COINS) { i ->
                    val t = ((p - i * 0.2f) / 0.6f).coerceIn(0f, 1f)
                    if (t <= 0f) return@repeat
                    val r = 11.dp.toPx()
                    val from = 40.dp.toPx()
                    val to = CAT_TOP.toPx() + CAT.toPx() * 0.72f
                    val centre = Offset(size.width / 2f + MOUTH_SHIFT.toPx() + (i - 1) * 15.dp.toPx(), from + (to - from) * t * t)
                    drawCircle(BilliColors.Spark, r, centre)
                    drawCircle(BilliColors.InkOnLight, r, centre, style = Stroke(2.dp.toPx()))
                    drawCircle(BilliColors.InkOnLight, r * 0.5f, centre, style = Stroke(1.4.dp.toPx()))
                }
            }
        }
    }
}

private const val COINS = 3
private val PAPER_EDGE = Color(0xFFCDBFAC)

@Composable
private fun BoxScope.TornScene(moment: Moment.Torn, hideMoney: Boolean, end: suspend () -> Unit) {
    val haptics = rememberHaptics()
    val slip = remember { Animatable(0f) }
    val tear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        slip.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 380f))
        delay(160)
        // A small pull first, then it gives.
        tear.animateTo(0.12f, tween(200, easing = FastOutSlowInEasing))
        haptics.tick()
        coroutineScope {
            launch {
                delay(420)
                end()
            }
            tear.animateTo(1f, tween(640, easing = FastOutSlowInEasing))
        }
    }
    for (side in listOf(-1f, 1f)) {
        Slip(
            moment,
            hideMoney,
            Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    val p = slip.value
                    val t = tear.value
                    alpha = (p * 2f).coerceIn(0f, 1f)
                    scaleX = 0.8f + 0.2f * p
                    scaleY = scaleX
                    transformOrigin = TransformOrigin(0.5f, 1f)
                    rotationZ = side * 26f * t
                    translationX = side * 34.dp.toPx() * t
                    translationY = 90.dp.toPx() * t * t
                }
                .clip(if (side < 0) LEFT_HALF else RIGHT_HALF)
        )
    }
}

private val LEFT_HALF = half(left = true)
private val RIGHT_HALF = half(left = false)

/** One side of a slip torn down the middle. Both sides share the same ragged edge. */
private fun half(left: Boolean): Shape = GenericShape { size, _ ->
    val edge = if (left) 0f else size.width
    moveTo(edge, 0f)
    val steps = 9
    for (i in 0..steps) {
        val jag = if (i % 2 == 0) 0.03f else -0.025f
        lineTo(size.width * (0.53f - 0.06f * i / steps + jag), size.height * i / steps)
    }
    lineTo(edge, size.height)
    close()
}

/** A till receipt: a zigzag bottom edge, what it was, and how much. */
@Composable
private fun Slip(moment: Moment, hideMoney: Boolean, modifier: Modifier) {
    Column(
        modifier
            .size(SLIP_WIDTH, SLIP_HEIGHT)
            .shadow(8.dp, RECEIPT)
            .background(PAPER, RECEIPT)
            // The torn halves lose their shadow, so the edge has to hold up on a pale screen.
            .border(1.dp, PAPER_EDGE, RECEIPT)
            .drawBehind {
                val y = size.height * 0.44f
                drawLine(
                    PAPER_BAR,
                    Offset(12.dp.toPx(), y),
                    Offset(size.width - 12.dp.toPx(), y),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
                )
            }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = moment.title,
            style = MaterialTheme.typography.labelLarge,
            color = PAPER_TEXT,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(SLIP_WIDTH)
        )
        if (hideMoney && moment.isMoney) {
            HiddenMoneyMask(Modifier.padding(top = 18.dp), size = 12.dp, baseColor = PAPER_TEXT)
            return@Column
        }
        Text(
            text = moment.amount ?: "✓",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = PAPER_TEXT,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 11.dp)
        )
    }
}

private val RECEIPT: Shape = GenericShape { size, _ ->
    val teeth = 12
    val tooth = size.width / teeth
    val depth = size.height * 0.06f
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height - depth)
    for (i in teeth - 1 downTo 0) {
        lineTo(tooth * (i + 0.5f), size.height)
        lineTo(tooth * i, size.height - depth)
    }
    close()
}
