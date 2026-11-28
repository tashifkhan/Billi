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
 * A split receipt as a one-page PDF, as tall as its content, in Billi's
 * Material 3 Expressive look: a ginger page with oversized shapes, a white
 * receipt with a scalloped edge, a hero card for the total, a segmented list
 * of who pays what, and a card asking to be paid back. People's badges use
 * the [BadgeShape] picked in Appearance.
 */
object AndroidReceiptRenderer {

    suspend fun render(context: Context, receipt: SplitReceipt, badge: BadgeShape): ByteArray =
        withContext(Dispatchers.Default) {
            val cat = ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)
            // Lay out once without a canvas to learn the height, then draw.
            val height = ReceiptLayout(receipt, badge, cat, null, 0).run()
            val document = PdfDocument()
            val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, height, 1).create())
            ReceiptLayout(receipt, badge, cat, page.canvas, height).run()
            document.finishPage(page)
            ByteArrayOutputStream().use { out ->
                document.writeTo(out)
                document.close()
                out.toByteArray()
            }
        }

    internal const val WIDTH = 400
}

private class ReceiptLayout(
    private val r: SplitReceipt,
    private val badge: BadgeShape,
    private val cat: Drawable?,
    private val canvas: Canvas?,
    private val pageHeight: Int
) {
    private val width = AndroidReceiptRenderer.WIDTH.toFloat()
    private val paperLeft = 18f
    private val paperRight = width - 18f
    private val paperTop = 22f
    private val left = 38f
    private val right = width - 38f
    private var y = 0f

    fun run(): Int {
        if (canvas != null) page()
        y = paperTop + 22f
        header()
        titleBlock()
        hero()
        if (r.items.isNotEmpty()) items()
        shares()
        payBack()
        footer()
        y += 18f // the scallops
        return (y + 24f).toInt()
    }

    // ── Page and paper ────────────────────────────────────────────────────

    private fun page() {
        val c = canvas ?: return
        c.drawColor(PRIMARY)
        // Oversized expressive shapes behind the receipt, peeking out at the edges.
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
            drawShape(COOKIE, RectF(left, y, left + size, y + size), fill(PRIMARY_CONTAINER))
            cat?.let {
                // The launcher foreground has a safe-zone margin, so draw it larger than the badge.
                val pad = size * 0.22f
                it.setBounds((left - pad).toInt(), (y - pad).toInt(), (left + size + pad).toInt(), (y + size + pad).toInt())
                it.draw(c)
            }
            c.drawText("Billi", left + size + 12f, y + 22f, text(19f, BLACK, ON_SURFACE))
            c.drawText("Split receipt", left + size + 12f, y + 38f, text(11.5f, MEDIUM, ON_SURFACE_VARIANT))
            chip(r.dateLabel, right, y + 12f, SURFACE_CONTAINER, ON_SURFACE_VARIANT, alignRight = true)
        }
        y += size + 30f
    }

    private fun titleBlock() {
        val paint = text(26f, BLACK, ON_SURFACE)
        wrap(r.title, paint, right - left, maxLines = 2).forEach { line ->
            canvas?.drawText(line, left, y + 6f, paint)
            y += 32f
        }
        y += 6f
    }

    private fun hero() {
        val top = y
        val bottom = top + 150f
        canvas?.let { c ->
            val card = RectF(left, top, right, bottom)
            c.save()
            c.clipPath(Path().apply { addRoundRect(card, 30f, 30f, Path.Direction.CW) })
            c.drawRect(card, fill(PRIMARY_CONTAINER))
            drawShape(SUNNY, RectF(right - 120f, top - 30f, right + 60f, top + 150f), fill(PRIMARY_CONTAINER_DEEP), rotate = 20f)
            drawShape(BURST, RectF(right - 70f, bottom - 62f, right - 18f, bottom - 10f), fill(PRIMARY), rotate = 0f)
            c.restore()

            c.drawText("Total", left + 22f, top + 34f, text(13f, MEDIUM, ON_PRIMARY_CONTAINER))
            val amount = text(44f, BLACK, ON_PRIMARY_CONTAINER).apply { letterSpacing = -0.02f }
            c.drawText(fit(r.money(r.total), amount, right - left - 44f), left + 20f, top + 86f, amount)

            val paid = if (r.paidBy == null) "Paid by me" else "Paid by ${r.paidBy}"
            val end = chip(paid, left + 22f, top + 108f, SURFACE, ON_PRIMARY_CONTAINER)
            chip(r.method, end + 8f, top + 108f, PRIMARY_CONTAINER_DEEP, ON_PRIMARY_CONTAINER)
        }
        y = bottom + 34f
    }

    // ── Lists ─────────────────────────────────────────────────────────────

    private fun items() {
        sectionTitle("On the bill")
        val name = text(13.5f, MEDIUM, ON_SURFACE)
        val price = text(13.5f, BOLD, ON_SURFACE)
        val who = text(10.5f, REGULAR, ON_SURFACE_VARIANT)
        val rows = r.items.size + if (r.charges > 0.004) 1 else 0
        r.items.forEachIndexed { index, item ->
            val tall = item.sharedBy.isNotEmpty()
            val h = if (tall) 54f else 44f
            segment(index, rows, h)
            val amount = r.money(item.amount)
            val amountWidth = price.measureText(amount)
            val baseline = if (tall) y + 23f else y + 27f
            canvas?.drawText(fit(item.name, name, right - left - amountWidth - 48f), left + 18f, baseline, name)
            if (tall) canvas?.drawText(fit(item.sharedBy.joinToString(", "), who, right - left - amountWidth - 48f), left + 18f, y + 40f, who)
            canvas?.drawText(amount, right - 18f - amountWidth, y + h / 2f + 5f, price)
            y += h + GAP
        }
        if (r.charges > 0.004) {
            segment(rows - 1, rows, 44f)
            val muted = text(13f, MEDIUM, ON_SURFACE_VARIANT)
            val amount = r.money(r.charges)
            canvas?.drawText("Tax and charges", left + 18f, y + 27f, muted)
            canvas?.drawText(amount, right - 18f - muted.measureText(amount), y + 27f, muted)
            y += 44f + GAP
        }
        y += 26f
    }

    private fun shares() {
        sectionTitle("Who pays what")
        val rows = r.shares.size + if (r.unassigned > 0.004) 1 else 0
        val name = text(15f, BOLD, ON_SURFACE)
        val tagPaint = text(10.5f, MEDIUM, ON_SURFACE_VARIANT)
        r.shares.forEachIndexed { index, share ->
            val h = 62f
            segment(index, rows, h)
            val center = y + h / 2f
            val tone = TONES[index % TONES.size]
            val (container, content) = if (share.isMe) ON_SURFACE to SURFACE else tone
            val size = 38f
            canvas?.let { c ->
                drawShape(badge.polygon, RectF(left + 14f, center - size / 2f, left + 14f + size, center + size / 2f), fill(container))
                val initial = share.name.take(1).uppercase()
                val initialPaint = text(15f, BLACK, content)
                c.drawText(initial, left + 14f + size / 2f - initialPaint.measureText(initial) / 2f, center + 5.5f, initialPaint)
            }
            val amount = r.money(share.amount)
            val pill = text(14.5f, BLACK, if (share.isMe) ON_SURFACE else ON_PRIMARY_CONTAINER)
            val pillWidth = pill.measureText(amount) + 24f
            canvas?.let { c ->
                val pillRect = RectF(right - 12f - pillWidth, center - 16f, right - 12f, center + 16f)
                c.drawRoundRect(pillRect, 16f, 16f, fill(if (share.isMe) SURFACE_CONTAINER_HIGH else PRIMARY_CONTAINER))
                c.drawText(amount, pillRect.left + 12f, center + 5f, pill)
            }
            val nameX = left + 14f + size + 14f
            val tag = when {
                share.name == r.payee && r.paidBy != null -> "Paid the bill"
                share.isMe -> "My share"
                else -> null
            }
            val nameMax = right - 12f - pillWidth - 12f - nameX
            val shownName = fit(share.name, name, nameMax)
            canvas?.drawText(shownName, nameX, if (tag != null) center - 1f else center + 5f, name)
            if (tag != null) canvas?.drawText(fit(tag, tagPaint, nameMax), nameX, center + 15f, tagPaint)
            y += h + GAP
        }
        if (r.unassigned > 0.004) {
            segment(rows - 1, rows, 48f)
            val muted = text(13f, MEDIUM, ON_SURFACE_VARIANT)
            val amount = r.money(r.unassigned)
            canvas?.drawText("Not split yet", left + 18f, y + 29f, muted)
            canvas?.drawText(amount, right - 18f - muted.measureText(amount), y + 29f, muted)
            y += 48f + GAP
        }
        y += 22f
    }

    private fun payBack() {
        val owing = r.owing
        if (owing.isEmpty()) return
        val top = y
        val heading = if (r.paidBy == null) "Please pay me back" else "Please pay ${r.paidBy} back"
        val body = text(12.5f, MEDIUM, ON_TERTIARY_CONTAINER)
        val lines = owing.map { "${it.name}  ·  ${r.money(it.amount)}" }
        val bottom = top + 62f + lines.size * 20f
        canvas?.let { c ->
            val card = RectF(left, top, right, bottom)
            c.save()
            c.clipPath(Path().apply { addRoundRect(card, 30f, 30f, Path.Direction.CW) })
            c.drawRect(card, fill(TERTIARY_CONTAINER))
            drawShape(CLOVER, RectF(right - 96f, top + 12f, right + 30f, top + 138f), fill(TERTIARY_CONTAINER_DEEP), rotate = 18f)
            c.restore()
            val headPaint = text(17f, BLACK, ON_TERTIARY_CONTAINER)
            c.drawText(fit(heading, headPaint, right - left - 90f), left + 22f, top + 34f, headPaint)
            lines.forEachIndexed { i, line ->
                c.drawText(fit(line, body, right - left - 90f), left + 22f, top + 58f + i * 20f, body)
            }
        }
        y = bottom + 30f
    }

    private fun footer() {
        val paint = text(10.5f, MEDIUM, ON_SURFACE_VARIANT)
        val line = "Split with Billi  ·  billi.taf.sh"
        canvas?.drawText(line, (width - paint.measureText(line)) / 2f, y, paint)
        y += 8f
    }

    // ── Pieces ────────────────────────────────────────────────────────────

    private fun sectionTitle(label: String) {
        canvas?.drawText(label, left + 4f, y, text(14f, BLACK, PRIMARY))
        y += 14f
    }

    /** One row of a segmented list: big outer corners, small inner ones, like the app's grouped cards. */
    private fun segment(index: Int, count: Int, height: Float) {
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
    private fun chip(label: String, x: Float, top: Float, container: Int, content: Int, alignRight: Boolean = false): Float {
        val paint = text(11.5f, BOLD, content)
        val w = paint.measureText(label) + 24f
        val l = if (alignRight) x - w else x
        canvas?.drawRoundRect(RectF(l, top, l + w, top + 26f), 13f, 13f, fill(container))
        canvas?.drawText(label, l + 12f, top + 17.5f, paint)
        return l + w
    }

    private fun drawShape(polygon: RoundedPolygon, bounds: RectF, paint: Paint, rotate: Float = 0f) {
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

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun text(size: Float, face: Typeface, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = face
        this.color = color
    }

    /** Word-wraps [value] into at most [maxLines] lines no wider than [max], the last one cut with "…". */
    private fun wrap(value: String, paint: Paint, max: Float, maxLines: Int): List<String> {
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
    private fun fit(value: String, paint: Paint, max: Float): String {
        if (paint.measureText(value) <= max) return value
        var end = value.length
        while (end > 1 && paint.measureText(value.take(end) + "…") > max) end--
        return value.take(end).trimEnd() + "…"
    }

    companion object {
        private const val GAP = 3f

        private val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        private val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        private val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
        private val BLACK: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)

        private val SUNNY = BadgeShape.Sunny.polygon
        private val COOKIE = BadgeShape.Cookie9.polygon
        private val CLOVER = BadgeShape.Clover.polygon
        private val BURST = BadgeShape.SoftBurst.polygon

        // The Billi light scheme: ginger primary, amber tertiary, warm surfaces.
        private const val PRIMARY = 0xFFB4560F.toInt()
        private const val PRIMARY_LIGHT = 0xFFC4692A.toInt()
        private const val PRIMARY_CONTAINER = 0xFFFFDCC5.toInt()
        private const val PRIMARY_CONTAINER_DEEP = 0xFFFFC8A3.toInt()
        private const val ON_PRIMARY_CONTAINER = 0xFF3A1700.toInt()
        private const val TERTIARY_CONTAINER = 0xFFFFDF9C.toInt()
        private const val TERTIARY_CONTAINER_DEEP = 0xFFFFD06E.toInt()
        private const val ON_TERTIARY_CONTAINER = 0xFF261A00.toInt()
        private const val SURFACE = 0xFFFFF8F3.toInt()
        private const val SURFACE_CONTAINER = 0xFFF8ECE4.toInt()
        private const val SURFACE_CONTAINER_HIGH = 0xFFEFE0D6.toInt()
        private const val ON_SURFACE = 0xFF221A15.toInt()
        private const val ON_SURFACE_VARIANT = 0xFF52443C.toInt()

        /** Badge container and initial colors, one per person in turn. */
        private val TONES = listOf(
            0xFFFFDCC5.toInt() to 0xFF7A3300.toInt(),
            0xFFFFDF9C.toInt() to 0xFF5C4300.toInt(),
            0xFFD8E8C8.toInt() to 0xFF2F4A1E.toInt(),
            0xFFF6D9E4.toInt() to 0xFF6B2C47.toInt(),
            0xFFD9E2FF.toInt() to 0xFF2A3F78.toInt()
        )
    }
}
