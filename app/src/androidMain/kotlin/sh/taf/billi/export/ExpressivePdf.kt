package sh.taf.billi.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfDocument
import androidx.core.content.ContextCompat
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import sh.taf.billi.R
import sh.taf.billi.ui.theme.BadgeShape
import java.io.ByteArrayOutputStream

/**
 * The drawing kit for Billi's shareable PDFs (split receipts, debt
 * statements), in the app's Material 3 Expressive look: a ginger page with
 * oversized shapes, a white sheet with a scalloped bottom edge, the cat in the
 * Appearance badge shape, chips, tonal cards and segmented lists.
 *
 * A layout runs twice: once without a canvas to measure its height, then
 * again to draw on a page exactly that tall.
 */
internal abstract class ExpressivePdfLayout(
    protected val canvas: Canvas?,
    protected val pageHeight: Int,
    protected val cat: Drawable?,
    protected val badge: BadgeShape
) {
    protected val width = PDF_WIDTH.toFloat()
    protected val paperLeft = 18f
    protected val paperRight = width - 18f
    protected val paperTop = 22f
    protected val left = 38f
    protected val right = width - 38f
    protected var y = 0f

    /** Draws (or measures) everything between the header and the footer. */
    protected abstract fun body()

    /** The words under "Billi" in the header. */
    protected abstract val kind: String

    /** The chip at the header's right. */
    protected abstract val dateChip: String

    fun run(): Int {
        if (canvas != null) page()
        y = paperTop + 22f
        header()
        body()
        footer()
        y += 18f // the scallops
        return (y + 24f).toInt()
    }

    // ── Page, header, footer ──────────────────────────────────────────────

    private fun page() {
        val c = canvas ?: return
        c.drawColor(PRIMARY)
        // Oversized expressive shapes behind the sheet, peeking out at the edges.
        drawShape(SUNNY, RectF(width - 150f, -70f, width + 90f, 170f), fill(PRIMARY_LIGHT), rotate = 12f)
        drawShape(COOKIE, RectF(-110f, pageHeight - 230f, 130f, pageHeight + 10f), fill(PRIMARY_LIGHT), rotate = -8f)
        drawShape(CLOVER, RectF(-40f, pageHeight * 0.42f, 40f, pageHeight * 0.42f + 80f), fill(PRIMARY_LIGHT))

        val bottom = pageHeight - 24f
        val scallop = 9f
        val paper = Path().apply {
            moveTo(paperLeft, paperTop + 28f)
            quadTo(paperLeft, paperTop, paperLeft + 28f, paperTop)
            lineTo(paperRight - 28f, paperTop)
            quadTo(paperRight, paperTop, paperRight, paperTop + 28f)
            lineTo(paperRight, bottom - scallop)
            // Scalloped bottom edge: a row of half-cookies, right to left.
            val count = ((paperRight - paperLeft) / (scallop * 2)).toInt()
            val step = (paperRight - paperLeft) / count
            var x = paperRight
            repeat(count) {
                arcTo(RectF(x - step, bottom - scallop - step / 2f, x, bottom - scallop + step / 2f), 0f, 180f, false)
                x -= step
            }
            close()
        }
        c.drawPath(paper, fill(SURFACE))
    }

    private fun header() {
        val size = 46f
        canvas?.let { c ->
            drawShape(badge.polygon, RectF(left, y, left + size, y + size), fill(PRIMARY_CONTAINER))
            cat?.let {
                // The launcher foreground has a safe-zone margin, so draw it larger than the badge.
                val pad = size * 0.22f
                it.setBounds((left - pad).toInt(), (y - pad).toInt(), (left + size + pad).toInt(), (y + size + pad).toInt())
                it.draw(c)
            }
            c.drawText("Billi", left + size + 12f, y + 22f, text(19f, BLACK, ON_SURFACE))
            c.drawText(kind, left + size + 12f, y + 38f, text(11.5f, MEDIUM, ON_SURFACE_VARIANT))
            chip(dateChip, right, y + 12f, SURFACE_CONTAINER, ON_SURFACE_VARIANT, alignRight = true)
        }
        y += size + 30f
    }

    private fun footer() {
        val paint = text(10.5f, MEDIUM, ON_SURFACE_VARIANT)
        val line = "Made with Billi  ·  billi.taf.sh"
        canvas?.drawText(line, (width - paint.measureText(line)) / 2f, y, paint)
        y += 8f
    }

    // ── Pieces ────────────────────────────────────────────────────────────

    protected fun titleBlock(title: String) {
        val paint = text(26f, BLACK, ON_SURFACE)
        wrap(title, paint, right - left, maxLines = 2).forEach { line ->
            canvas?.drawText(line, left, y + 6f, paint)
            y += 32f
        }
        y += 6f
    }

    protected fun sectionTitle(label: String) {
        canvas?.drawText(label, left + 4f, y, text(14f, BLACK, PRIMARY))
        y += 14f
    }

    /** One row of a segmented list: big outer corners, small inner ones, like the app's grouped cards. */
    protected fun segment(index: Int, count: Int, height: Float) {
        val c = canvas ?: return
        val outer = 24f
        val inner = 6f
        val top = if (index == 0) outer else inner
        val bottom = if (index == count - 1) outer else inner
        val path = Path().apply {
            addRoundRect(
                RectF(left, y, right, y + height),
                floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom),
                Path.Direction.CW
            )
        }
        c.drawPath(path, fill(SURFACE_CONTAINER))
    }

    /** A pill with [label] starting at [x] (or ending there, when [alignRight]). Returns its far edge. */
    protected fun chip(label: String, x: Float, top: Float, container: Int, content: Int, alignRight: Boolean = false): Float {
        val paint = text(11.5f, BOLD, content)
        val w = paint.measureText(label) + 24f
        val l = if (alignRight) x - w else x
        canvas?.drawRoundRect(RectF(l, top, l + w, top + 26f), 13f, 13f, fill(container))
        canvas?.drawText(label, l + 12f, top + 17.5f, paint)
        return l + w
    }

    /** A tonal card with a big decorative [shape] in one corner, clipped to the card. */
    protected fun shapedCard(top: Float, bottom: Float, color: Int, shapeColor: Int, shape: RoundedPolygon, shapeBounds: RectF, rotate: Float) {
        val c = canvas ?: return
        val card = RectF(left, top, right, bottom)
        c.save()
        c.clipPath(Path().apply { addRoundRect(card, 30f, 30f, Path.Direction.CW) })
        c.drawRect(card, fill(color))
        drawShape(shape, shapeBounds, fill(shapeColor), rotate)
        c.restore()
    }

    /** A letter on the Appearance badge shape. */
    protected fun badge(initial: String, cx: Float, cy: Float, size: Float, container: Int, content: Int) {
        val c = canvas ?: return
        drawShape(badge.polygon, RectF(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f), fill(container))
        val paint = text(size * 0.4f, BLACK, content)
        val letter = initial.take(1).uppercase()
        c.drawText(letter, cx - paint.measureText(letter) / 2f, cy + size * 0.145f, paint)
    }

    protected fun drawShape(polygon: RoundedPolygon, bounds: RectF, paint: Paint, rotate: Float = 0f) {
        val c = canvas ?: return
        val path = polygon.toPath()
        val own = RectF().also { path.computeBounds(it, true) }
        val matrix = Matrix().apply {
            setRectToRect(own, bounds, Matrix.ScaleToFit.FILL)
            if (rotate != 0f) postRotate(rotate, bounds.centerX(), bounds.centerY())
        }
        path.transform(matrix)
        c.drawPath(path, paint)
    }

    protected fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    protected fun text(size: Float, face: Typeface, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = face
        this.color = color
    }

    /** Word-wraps [value] into at most [maxLines] lines no wider than [max], the last one cut with "…". */
    protected fun wrap(value: String, paint: Paint, max: Float, maxLines: Int): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        val words = value.split(Regex("\\s+")).filter { it.isNotEmpty() }
        for ((index, word) in words.withIndex()) {
            val next = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(next) <= max || current.isEmpty()) {
                current = next
                continue
            }
            lines += current
            current = word
            if (lines.size == maxLines - 1) {
                current = words.drop(index).joinToString(" ")
                break
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines.map { fit(it, paint, max) }
    }

    /** [value] cut with "…" to fit [max]. */
    protected fun fit(value: String, paint: Paint, max: Float): String {
        if (paint.measureText(value) <= max) return value
        var end = value.length
        while (end > 1 && paint.measureText(value.take(end) + "…") > max) end--
        return value.take(end).trimEnd() + "…"
    }

    companion object {
        const val PDF_WIDTH = 400
        const val GAP = 3f

        val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
        val BLACK: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)

        val SUNNY = BadgeShape.Sunny.polygon
        val COOKIE = BadgeShape.Cookie9.polygon
        val CLOVER = BadgeShape.Clover.polygon
        val BURST = BadgeShape.SoftBurst.polygon

        // The Billi light scheme: ginger primary, amber tertiary, warm surfaces.
        const val PRIMARY = 0xFFB4560F.toInt()
        const val PRIMARY_LIGHT = 0xFFC4692A.toInt()
        const val PRIMARY_CONTAINER = 0xFFFFDCC5.toInt()
        const val PRIMARY_CONTAINER_DEEP = 0xFFFFC8A3.toInt()
        const val ON_PRIMARY_CONTAINER = 0xFF3A1700.toInt()
        const val TERTIARY_CONTAINER = 0xFFFFDF9C.toInt()
        const val TERTIARY_CONTAINER_DEEP = 0xFFFFD06E.toInt()
        const val ON_TERTIARY_CONTAINER = 0xFF261A00.toInt()
        const val SECONDARY_CONTAINER = 0xFFD8E8C8.toInt()
        const val ON_SECONDARY_CONTAINER = 0xFF1F3612.toInt()
        const val SURFACE = 0xFFFFF8F3.toInt()
        const val SURFACE_CONTAINER = 0xFFF8ECE4.toInt()
        const val SURFACE_CONTAINER_HIGH = 0xFFEFE0D6.toInt()
        const val ON_SURFACE = 0xFF221A15.toInt()
        const val ON_SURFACE_VARIANT = 0xFF52443C.toInt()
        const val GREEN = 0xFF1E7A3C.toInt()
        const val RED = 0xFFB3261E.toInt()

        /** Badge container and initial colors, one per person in turn. */
        val TONES = listOf(
            0xFFFFDCC5.toInt() to 0xFF7A3300.toInt(),
            0xFFFFDF9C.toInt() to 0xFF5C4300.toInt(),
            0xFFD8E8C8.toInt() to 0xFF2F4A1E.toInt(),
            0xFFF6D9E4.toInt() to 0xFF6B2C47.toInt(),
            0xFFD9E2FF.toInt() to 0xFF2A3F78.toInt()
        )

        /** The same drawing on a bitmap, for screenshot tests. */
        fun bitmap(context: Context, scale: Float, layout: (canvas: Canvas?, height: Int, cat: Drawable?) -> ExpressivePdfLayout): android.graphics.Bitmap {
            val cat = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)
            val height = layout(null, 0, cat).run()
            val bitmap = android.graphics.Bitmap.createBitmap((PDF_WIDTH * scale).toInt(), (height * scale).toInt(), android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap).apply { scale(scale, scale) }
            layout(canvas, height, cat).run()
            return bitmap
        }

        /** Measures [layout], then draws it on one page exactly that tall. */
        suspend fun render(context: Context, layout: (canvas: Canvas?, height: Int, cat: Drawable?) -> ExpressivePdfLayout): ByteArray =
            withContext(Dispatchers.Default) {
                val cat = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)
                val height = layout(null, 0, cat).run()
                val document = PdfDocument()
                val page = document.startPage(PdfDocument.PageInfo.Builder(PDF_WIDTH, height, 1).create())
                layout(page.canvas, height, cat).run()
                document.finishPage(page)
                ByteArrayOutputStream().use { out ->
                    document.writeTo(out)
                    document.close()
                    out.toByteArray()
                }
            }
    }
}
