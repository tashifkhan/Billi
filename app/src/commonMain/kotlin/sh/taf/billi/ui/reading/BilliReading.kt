package sh.taf.billi.ui.reading

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.taf.billi.ui.components.BilliColors
import sh.taf.billi.ui.components.BilliMascot
import sh.taf.billi.ui.components.BilliMood
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.rememberReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** What Billi is looking at. */
internal sealed interface ReadingSubject {
    data class Photo(val preview: PhotoPreview) : ReadingSubject
    data class Note(val text: String) : ReadingSubject

    /** A PDF, a spreadsheet, or a photo this device can't show: a drawn page with [name] on top. */
    data class Page(val name: String) : ReadingSubject
    data class Voice(val bars: List<Float>) : ReadingSubject
}

/**
 * What's being read, as a tilted print that Billi leans over. It lands with a
 * shutter flash, then Billi climbs up behind it. While [reading], a pen goes
 * around the subject, the rest of the photo dims and sparkles come out; when
 * reading ends the ink lifts off. A tap makes Billi duck and come back.
 *
 * [scale] shrinks the whole thing and the room it takes, and animates.
 * [behind] is how many more files sit under the top one. Hidden from screen
 * readers: the caption next to it says what's going on.
 */
@Composable
internal fun BilliReading(
    subject: ReadingSubject,
    reading: Boolean,
    modifier: Modifier = Modifier,
    scale: Float = 1f,
    behind: Int = 0
) {
    val still = rememberReduceMotion()
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val size by animateFloatAsState(scale, spring(dampingRatio = 0.72f, stiffness = 260f), label = "print scale")

    val landed = remember { Animatable(if (still) 1f else 0f) }
    val flash = remember { Animatable(0f) }
    val peek = remember { Animatable(if (still) 1f else 0f) }
    val grip = remember { Animatable(if (still) 1f else 0f) }
    suspend fun climb() {
        scope.launch {
            delay(130)
            grip.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 500f))
        }
        peek.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 190f))
    }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        launch {
            flash.snapTo(0.9f)
            flash.animateTo(0f, tween(420, easing = FastOutSlowInEasing))
        }
        launch { landed.animateTo(1f, spring(dampingRatio = 0.66f, stiffness = 210f)) }
        delay(420)
        climb()
    }

    val ink = rememberInkClock(reading, still)
    val twinkle = rememberInfiniteTransition(label = "sparkles").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "twinkle"
    )
    var ducking by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clearAndSetSemantics {}
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout((placeable.width * size).roundToInt(), (placeable.height * size).roundToInt()) {
                    placeable.placeWithLayer(0, 0) {
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = size
                        scaleY = size
                    }
                }
            }
            // Room for the head above, and for the tilted corners around.
            .padding(top = HEAD_ROOM, start = 14.dp, end = 14.dp, bottom = 14.dp)
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val p = landed.value
                    rotationZ = TILT * p
                    val s = 1.14f - 0.14f * p
                    scaleX = s
                    scaleY = s
                    alpha = (p * 4f).coerceIn(0f, 1f)
                }
                .pointerInput(still) {
                    detectTapGestures {
                        if (ducking) return@detectTapGestures
                        haptics.click()
                        if (still) return@detectTapGestures
                        ducking = true
                        scope.launch {
                            launch { grip.animateTo(0f, tween(110)) }
                            peek.animateTo(0f, tween(170, easing = FastOutSlowInEasing))
                            delay(420)
                            climb()
                            ducking = false
                        }
                    }
                },
            contentAlignment = Alignment.TopCenter
        ) {
            // Clipped at the print's top edge, so Billi never shows below a short print.
            Box(
                Modifier
                    .offset(y = -(CAT * 0.6f) + 10.dp)
                    .size(width = CAT * 1.2f, height = CAT * 0.6f)
                    .clipToBounds(),
                contentAlignment = Alignment.TopCenter
            ) {
                // Taller than the box on purpose: the wallet stays behind the print.
                Box(Modifier.layout { measurable, constraints ->
                    val cat = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                    layout(cat.width, constraints.maxHeight) { cat.place(0, 0) }
                }) {
                    BilliMascot(
                        mood = if (reading) BilliMood.Peeking else BilliMood.Happy,
                        size = CAT,
                        animate = true,
                        interactive = false,
                        modifier = Modifier.graphicsLayer { translationY = (1f - peek.value) * CAT.toPx() * 0.62f }
                    )
                }
            }
            repeat(behind.coerceAtMost(2)) { i ->
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { rotationZ = (if (i == 0) 6f else -4.5f) * landed.value }
                        .shadow(3.dp, PRINT_SHAPE)
                        .background(if (i == 0) PAPER_UNDER else PAPER_UNDER_2, PRINT_SHAPE)
                )
            }
            Box(Modifier.shadow(10.dp, PRINT_SHAPE).background(PAPER, PRINT_SHAPE).padding(7.dp)) {
                Box(Modifier.clip(RoundedCornerShape(13.dp))) {
                    when (subject) {
                        is ReadingSubject.Photo -> PhotoFace(subject.preview, ink, twinkle::value)
                        is ReadingSubject.Note -> NoteFace(subject.text, ink)
                        is ReadingSubject.Page -> PageFace(subject.name, ink)
                        is ReadingSubject.Voice -> VoiceFace(subject.bars, ink)
                    }
                    Box(Modifier.matchParentSize().graphicsLayer { alpha = flash.value }.background(Color.White))
                }
            }
            Paws(grip::value)
        }
    }
}

private const val TILT = -2.6f
private val CAT = 124.dp
private val HEAD_ROOM = 62.dp
private val PRINT_SHAPE = RoundedCornerShape(20.dp)

// Paper is light in both themes, so what's on it uses fixed inks too.
internal val PAPER = Color(0xFFFFFDF9)
private val PAPER_UNDER = Color(0xFFF1E9DD)
private val PAPER_UNDER_2 = Color(0xFFE6DBCB)
internal val PAPER_TEXT = Color(0xFF3B2A1C)
internal val PAPER_BAR = Color(0xFFE3D8C8)
private val PEN = BilliColors.Body

@Composable
private fun BoxScope.Paws(grip: () -> Float) {
    for (side in listOf(-1, 1)) {
        Canvas(
            Modifier
                .align(Alignment.TopCenter)
                .offset(x = 35.dp * side, y = (-5).dp)
                .size(width = 24.dp, height = 17.dp)
                .graphicsLayer {
                    val g = grip()
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    scaleX = g
                    scaleY = g
                }
        ) {
            val line = 2.2.dp.toPx()
            val inset = Offset(line / 2f, line / 2f)
            val body = Size(size.width - line, size.height - line)
            val round = androidx.compose.ui.geometry.CornerRadius(body.height / 2f)
            drawRoundRect(BilliColors.Ear, inset, body, round)
            drawRoundRect(BilliColors.InkOnLight, inset, body, round, style = Stroke(line))
            for (toe in listOf(0.37f, 0.63f)) {
                drawLine(
                    BilliColors.InkOnLight,
                    Offset(size.width * toe, size.height * 0.56f),
                    Offset(size.width * toe, size.height * 0.84f),
                    strokeWidth = line * 0.8f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            }
        }
    }
}

/** Where the pen is: ink shows from [tail] to [head], and [dim] is how far the background has faded. */
internal class InkClock(still: Boolean, reading: Boolean) {
    val tail = Animatable(0f)
    val head = Animatable(if (still && reading) 1f else 0f)
    val dim = Animatable(if (still && reading) 1f else 0f)
}

/** Draws, holds, lifts the ink from where it started, and goes again for as long as [reading] lasts. */
@Composable
private fun rememberInkClock(reading: Boolean, still: Boolean): InkClock {
    val clock = remember { InkClock(still, reading) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(reading, still) {
        suspend fun lift(millis: Int) {
            launch { clock.dim.animateTo(0f, tween(millis)) }
            clock.tail.animateTo(1f, tween(millis, easing = FastOutSlowInEasing))
            clock.head.snapTo(0f)
            clock.tail.snapTo(0f)
        }
        if (still) {
            clock.tail.snapTo(0f)
            clock.head.snapTo(if (reading) 1f else 0f)
            clock.dim.snapTo(if (reading) 1f else 0f)
            return@LaunchedEffect
        }
        if (!reading) {
            if (clock.head.value > 0f) lift(380)
            return@LaunchedEffect
        }
        // The first time, let the print land and Billi climb up.
        if (first) delay(850)
        first = false
        while (true) {
            clock.head.animateTo(1f, tween(1900, easing = FastOutSlowInEasing))
            clock.dim.animateTo(1f, tween(450))
            delay(3200)
            lift(700)
            delay(500)
        }
    }
    return clock
}

@Composable
private fun PhotoFace(preview: PhotoPreview, clock: InkClock, twinkle: () -> Float) {
    val image = preview.image
    // A till roll or a panorama is cropped to something print-shaped.
    val aspect = (image.width.toFloat() / image.height).coerceIn(0.62f, 1.5f)
    val height = if (aspect > 1f) 232.dp / aspect else 244.dp
    Box(
        Modifier.size(width = height * aspect, height = height).drawWithCache {
            val fit = maxOf(size.width / image.width, size.height / image.height)
            val shownWidth = image.width * fit
            val shownHeight = image.height * fit
            val left = (size.width - shownWidth) / 2f
            val top = (size.height - shownHeight) / 2f
            val loop = preview.outline
                ?.map { Offset(left + it.x * shownWidth, top + it.y * shownHeight) }
                // Cropping can push the line outside the print.
                ?.takeIf { points -> points.count { it.x in 0f..size.width && it.y in 0f..size.height } > points.size * 0.6f }
                ?: wobblyFrame(size)
            val outline = softLoop(loop)
            val trace = InkTrace(listOf(outline))
            val sparkles = sparkleSpots(loop, size)
            val line = 3.dp.toPx()
            onDrawBehind {
                drawImage(
                    image,
                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(shownWidth.roundToInt(), shownHeight.roundToInt()),
                    filterQuality = FilterQuality.Medium
                )
                val dim = clock.dim.value
                if (dim > 0f) {
                    clipPath(outline, ClipOp.Difference) { drawRect(DIMMED.copy(alpha = 0.58f * dim)) }
                }
                with(trace) { ink(clock.tail.value, clock.head.value, Color.White, line, Color.Black.copy(alpha = 0.18f)) }
                if (dim > 0f) sparkles.forEachIndexed { i, at -> sparkle(at, i, twinkle(), dim) }
            }
        }
    )
}

private val DIMMED = Color(0xFF2A1F2E)

/** For a photo with no clear subject: a loose frame just inside its edges. */
private fun wobblyFrame(size: Size): List<Offset> {
    val inset = size.minDimension * 0.09f
    val w = size.width / 2f - inset
    val h = size.height / 2f - inset
    return List(48) { i ->
        // Counted from the bottom left, clockwise. A squircle: a rectangle with soft corners.
        val angle = (0.75f + i / 48f * 2f) * PI.toFloat()
        fun side(v: Float) = if (v < 0) -kotlin.math.abs(v).let { kotlin.math.sqrt(kotlin.math.sqrt(it)) } else kotlin.math.sqrt(kotlin.math.sqrt(v))
        val drift = 1f + 0.012f * sin(angle * 3f)
        Offset(size.width / 2f + side(cos(angle)) * w * drift, size.height / 2f + side(sin(angle)) * h * drift)
    }
}

/** Up to five places outside [loop] with room for a sparkle. */
private fun sparkleSpots(loop: List<Offset>, size: Size): List<Offset> {
    val room = size.minDimension * 0.07f
    return listOf(
        0.86f to 0.4f, 0.13f to 0.24f, 0.9f to 0.72f, 0.12f to 0.62f, 0.8f to 0.12f,
        0.3f to 0.08f, 0.62f to 0.93f, 0.08f to 0.86f
    ).map { (x, y) -> Offset(x * size.width, y * size.height) }
        .filter { spot -> !inside(spot, loop) && loop.none { (it - spot).getDistance() < room } }
        .take(5)
}

private fun inside(p: Offset, loop: List<Offset>): Boolean {
    var hit = false
    for (i in loop.indices) {
        val a = loop[i]
        val b = loop[(i + 1) % loop.size]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) hit = !hit
    }
    return hit
}

private fun DrawScope.sparkle(at: Offset, index: Int, clock: Float, strength: Float) {
    val beat = sin(((clock + index * 0.37f) % 1f) * PI.toFloat())
    val r = (if (index % 2 == 0) 7.dp else 4.dp).toPx() * (0.4f + 0.6f * beat)
    val alpha = beat * strength
    if (index % 3 == 2) {
        drawCircle(BilliColors.Spark.copy(alpha = alpha), r * 0.6f, at, style = Stroke(1.6.dp.toPx()))
        return
    }
    val k = r * 0.18f
    val star = Path().apply {
        moveTo(at.x, at.y - r)
        quadraticTo(at.x + k, at.y - k, at.x + r, at.y)
        quadraticTo(at.x + k, at.y + k, at.x, at.y + r)
        quadraticTo(at.x - k, at.y + k, at.x - r, at.y)
        quadraticTo(at.x - k, at.y - k, at.x, at.y - r)
        close()
    }
    drawPath(star, (if (index % 2 == 0) Color.White else BilliColors.Spark).copy(alpha = alpha))
}

/** The note on paper, with the pen going under each line of it. */
@Composable
private fun NoteFace(text: String, clock: InkClock) {
    var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(Modifier.width(236.dp).heightIn(min = 112.dp).padding(horizontal = 18.dp, vertical = 20.dp)) {
        Text(
            text = text.trim(),
            style = MaterialTheme.typography.titleMedium,
            color = PAPER_TEXT,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { laidOut = it },
            modifier = Modifier.drawWithCache {
                val lines = laidOut?.let { result ->
                    List(result.lineCount) { i ->
                        val y = result.getLineBottom(i) - 1.dp.toPx()
                        handLine(Offset(result.getLineLeft(i), y), Offset(result.getLineRight(i), y), 2.5.dp.toPx())
                    }
                }.orEmpty()
                val trace = InkTrace(lines)
                onDrawBehind { with(trace) { ink(clock.tail.value, clock.head.value, PEN, 2.4.dp.toPx()) } }
            }
        )
    }
}

/** A drawn page of rows, with the pen circling the amount on some of them. */
@Composable
private fun PageFace(name: String, clock: InkClock) {
    Column(Modifier.width(184.dp).padding(horizontal = 16.dp, vertical = 18.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            color = PAPER_TEXT,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            Modifier.padding(top = 12.dp).size(width = 152.dp, height = 164.dp).drawWithCache {
                val row = size.height / ROWS.size
                val bar = 8.dp.toPx()
                val round = androidx.compose.ui.geometry.CornerRadius(bar / 2f)
                fun amount(i: Int): Rect {
                    val width = size.width * ROWS[i].second
                    val y = row * (i + 0.5f) - bar / 2f
                    return Rect(size.width - width - 6.dp.toPx(), y, size.width - 6.dp.toPx(), y + bar)
                }
                val rings = InkTrace(listOf(1, 3, 6).map { handRing(amount(it).inflate(6.dp.toPx()), 2.dp.toPx()) })
                onDrawBehind {
                    ROWS.forEachIndexed { i, (label, _) ->
                        val cost = amount(i)
                        drawRoundRect(PAPER_BAR, Offset(0f, cost.top), Size(size.width * label, bar), round)
                        drawRoundRect(PAPER_TEXT.copy(alpha = 0.45f), cost.topLeft, cost.size, round)
                    }
                    with(rings) { ink(clock.tail.value, clock.head.value, PEN, 2.4.dp.toPx()) }
                }
            }
        )
    }
}

/** Label and amount widths for the drawn page, as parts of its width. */
private val ROWS = listOf(0.5f to 0.16f, 0.36f to 0.22f, 0.56f to 0.14f, 0.42f to 0.2f, 0.3f to 0.16f, 0.52f to 0.18f, 0.4f to 0.24f)

/** The recording's own waveform, drawn in by the pen as if heard again. */
@Composable
private fun VoiceFace(bars: List<Float>, clock: InkClock) {
    Canvas(Modifier.size(width = 236.dp, height = 116.dp).padding(horizontal = 20.dp, vertical = 30.dp)) {
        if (bars.isEmpty()) return@Canvas
        val step = size.width / bars.size
        val bar = (step * 0.6f).coerceAtLeast(1f)
        bars.forEachIndexed { i, level ->
            val at = (i + 0.5f) / bars.size
            val tall = (bar + level * (size.height - bar)).coerceAtMost(size.height)
            drawRoundRect(
                color = if (at >= clock.tail.value && at <= clock.head.value) PEN else PAPER_BAR,
                topLeft = Offset(i * step, (size.height - tall) / 2f),
                size = Size(bar, tall),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bar / 2f)
            )
        }
    }
}
