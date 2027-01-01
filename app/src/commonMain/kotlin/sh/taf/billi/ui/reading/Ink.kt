package sh.taf.billi.ui.reading

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Pen strokes that can be drawn part way, one after the other, as if by hand. */
internal class InkTrace(paths: List<Path>) {
    private val strokes = paths.map { path -> PathMeasure().apply { setPath(path, false) } }
    private val total = strokes.sumOf { it.length.toDouble() }.toFloat()
    private val part = Path()

    /** Draws the ink between [tail] and [head], each 0 to 1 of the whole length. [halo] goes under it, a little wider. */
    fun DrawScope.ink(tail: Float, head: Float, color: Color, width: Float, halo: Color? = null) {
        if (head <= tail) return
        var before = 0f
        for (stroke in strokes) {
            val from = (tail * total - before).coerceIn(0f, stroke.length)
            val to = (head * total - before).coerceIn(0f, stroke.length)
            before += stroke.length
            if (to - from < 0.5f) continue
            part.reset()
            stroke.getSegment(from, to, part, true)
            if (halo != null) drawPath(part, halo, style = pen(width * 2f))
            drawPath(part, color, style = pen(width))
        }
    }

    private fun pen(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
}

/** A closed curve that passes near every point in [points]. */
internal fun softLoop(points: List<Offset>): Path = Path().apply {
    if (points.size < 3) return@apply
    fun mid(a: Offset, b: Offset) = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
    val start = mid(points.last(), points.first())
    moveTo(start.x, start.y)
    points.forEachIndexed { i, p ->
        val next = mid(p, points[(i + 1) % points.size])
        quadraticTo(p.x, p.y, next.x, next.y)
    }
    close()
}

/** An underline that rises a touch to the right and isn't quite straight. */
internal fun handLine(from: Offset, to: Offset, wobble: Float): Path = Path().apply {
    val width = to.x - from.x
    moveTo(from.x, from.y + wobble * 0.5f)
    cubicTo(
        from.x + width * 0.3f, from.y - wobble * 0.6f,
        from.x + width * 0.62f, to.y + wobble * 0.9f,
        to.x, to.y - wobble * 0.5f
    )
}

/** A circled word: an oval that overshoots where it started, the way a pen does. */
internal fun handRing(around: Rect, wobble: Float): Path = Path().apply {
    val steps = 28
    for (i in 0..steps) {
        val t = i / steps.toFloat()
        val angle = (-0.72f + t * 2.14f) * PI.toFloat()
        val grow = wobble * (t - 0.5f)
        val x = around.center.x + cos(angle) * (around.width / 2f + grow)
        val y = around.center.y + sin(angle) * (around.height / 2f + grow)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}
