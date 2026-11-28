package sh.taf.billi.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.drawable.Drawable
import sh.taf.billi.ui.theme.BadgeShape

/**
 * A split receipt as a one-page PDF, as tall as its content: a hero card for
 * the total, the items when it was itemised, a segmented list of who pays
 * what, and a card asking to be paid back. See [ExpressivePdfLayout].
 */
object AndroidReceiptRenderer {
    suspend fun render(context: Context, receipt: SplitReceipt, badge: BadgeShape): ByteArray =
        ExpressivePdfLayout.render(context) { canvas, height, cat -> ReceiptLayout(receipt, badge, cat, canvas, height) }

    internal fun bitmap(context: Context, receipt: SplitReceipt, badge: BadgeShape, scale: Float) =
        ExpressivePdfLayout.bitmap(context, scale) { canvas, height, cat -> ReceiptLayout(receipt, badge, cat, canvas, height) }
}

private class ReceiptLayout(
    private val r: SplitReceipt,
    badge: BadgeShape,
    cat: Drawable?,
    canvas: Canvas?,
    pageHeight: Int
) : ExpressivePdfLayout(canvas, pageHeight, cat, badge) {
    override val kind = "Split receipt"
    override val dateChip get() = r.dateLabel

    override fun body() {
        titleBlock(r.title)
        hero()
        if (r.items.isNotEmpty()) items()
        shares()
        payBack()
    }

    private fun hero() {
        val top = y
        val bottom = top + 150f
        canvas?.let { c ->
            shapedCard(top, bottom, PRIMARY_CONTAINER, PRIMARY_CONTAINER_DEEP, SUNNY, RectF(right - 120f, top - 30f, right + 60f, top + 150f), 20f)
            drawShape(BURST, RectF(right - 70f, bottom - 62f, right - 18f, bottom - 10f), fill(PRIMARY))

            c.drawText("Total", left + 22f, top + 34f, text(13f, MEDIUM, ON_PRIMARY_CONTAINER))
            val amount = text(44f, BLACK, ON_PRIMARY_CONTAINER).apply { letterSpacing = -0.02f }
            c.drawText(fit(r.money(r.total), amount, right - left - 44f), left + 20f, top + 86f, amount)

            val paid = if (r.paidBy == null) "Paid by me" else "Paid by ${r.paidBy}"
            val end = chip(paid, left + 22f, top + 108f, SURFACE, ON_PRIMARY_CONTAINER)
            chip(r.method, end + 8f, top + 108f, PRIMARY_CONTAINER_DEEP, ON_PRIMARY_CONTAINER)
        }
        y = bottom + 34f
    }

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
            val (container, content) = if (share.isMe) ON_SURFACE to SURFACE else TONES[index % TONES.size]
            val size = 38f
            badge(share.name, left + 14f + size / 2f, center, size, container, content)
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
            canvas?.drawText(fit(share.name, name, nameMax), nameX, if (tag != null) center - 1f else center + 5f, name)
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
            shapedCard(top, bottom, TERTIARY_CONTAINER, TERTIARY_CONTAINER_DEEP, CLOVER, RectF(right - 96f, top + 12f, right + 30f, top + 138f), 18f)
            val headPaint = text(17f, BLACK, ON_TERTIARY_CONTAINER)
            c.drawText(fit(heading, headPaint, right - left - 90f), left + 22f, top + 34f, headPaint)
            lines.forEachIndexed { i, line ->
                c.drawText(fit(line, body, right - left - 90f), left + 22f, top + 58f + i * 20f, body)
            }
        }
        y = bottom + 30f
    }
}
