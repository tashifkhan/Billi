package sh.taf.billi.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.roundToInt

/*
 * Charts for the widgets. Glance can't draw paths, so each is a white bitmap
 * tinted by a Glance ColorFilter, which keeps light and dark mode right. A
 * two-color chart is two bitmaps stacked in a Box.
 */

/** A full ring: the track behind a progress ring. */
internal fun ringTrackBitmap(sizePx: Int, strokePx: Float): Bitmap =
    cached("ring_track_${sizePx}_$strokePx") { ring(sizePx, strokePx, 1f) }

/** The filled part of a progress ring, from 12 o'clock, clockwise. Rounded ends. */
internal fun ringProgressBitmap(sizePx: Int, strokePx: Float, fraction: Float): Bitmap {
    // Whole percents are plenty and keep the cache small.
    val percent = (fraction.coerceIn(0f, 1f) * 100).roundToInt()
    return cached("ring_${sizePx}_${strokePx}_$percent") { ring(sizePx, strokePx, percent / 100f) }
}

private fun ring(sizePx: Int, strokePx: Float, fraction: Float): Bitmap {
    val size = sizePx.coerceAtLeast(2)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    if (fraction <= 0f) return bitmap
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
    }
    val half = strokePx / 2f
    val oval = RectF(half, half, size - half, size - half)
    if (fraction >= 1f) {
        Canvas(bitmap).drawOval(oval, paint)
    } else {
        Canvas(bitmap).drawArc(oval, -90f, 360f * fraction, false, paint)
    }
    return bitmap
}

/**
 * A running-total sparkline over [values], as a line with a soft area under
 * it (the area is translucent white, so the tint shows it lighter). The last
 * point gets a dot. [max] sets the top of the chart, so two lines can share a
 * scale.
 */
internal fun sparklineBitmap(
    values: List<Double>,
    widthPx: Int,
    heightPx: Int,
    strokePx: Float,
    max: Double = values.maxOrNull() ?: 0.0,
    area: Boolean = true,
    dot: Boolean = true
): Bitmap {
    val w = widthPx.coerceAtLeast(2)
    val h = heightPx.coerceAtLeast(2)
    val key = "spark_${w}x${h}_${strokePx}_${area}_${dot}_${max}_${values.joinToString(",") { it.roundToInt().toString() }}"
    return cached(key) {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (values.size < 2 || max <= 0.0) return@cached bitmap
        val canvas = Canvas(bitmap)
        val pad = strokePx * 1.6f
        val stepX = (w - pad * 2) / (values.size - 1)
        fun x(i: Int) = pad + i * stepX
        fun y(v: Double) = (h - pad - (v / max).toFloat().coerceIn(0f, 1f) * (h - pad * 2))
        val line = Path().apply {
            moveTo(x(0), y(values[0]))
            for (i in 1 until values.size) {
                // Smooth the steps with a midpoint curve so it reads as a trend, not a staircase.
                val px = x(i - 1)
                val py = y(values[i - 1])
                val cx = (px + x(i)) / 2f
                cubicTo(cx, py, cx, y(values[i]), x(i), y(values[i]))
            }
        }
        if (area) {
            val fill = Path(line).apply {
                lineTo(x(values.size - 1), h.toFloat())
                lineTo(x(0), h.toFloat())
                close()
            }
            canvas.drawPath(fill, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(56, 255, 255, 255) })
        }
        canvas.drawPath(line, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })
        if (dot) {
            canvas.drawCircle(x(values.size - 1), y(values.last()), strokePx * 1.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
        bitmap
    }
}
