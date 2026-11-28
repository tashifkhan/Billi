package sh.taf.billi.export

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.drawable.Drawable
import sh.taf.billi.ui.theme.BadgeShape
import kotlin.math.abs

/**
 * One person's debt statement as a one-page PDF, as tall as their history:
 * where the balance stands, what went each way, every entry with the
 * balance after it, and how to settle up. See [ExpressivePdfLayout].
 */
object AndroidDebtStatementRenderer {
    suspend fun render(context: Context, statement: DebtStatement, badge: BadgeShape): ByteArray =
        ExpressivePdfLayout.render(context) { canvas, height, cat -> StatementLayout(statement, badge, cat, canvas, height) }

    internal fun bitmap(context: Context, statement: DebtStatement, badge: BadgeShape, scale: Float) =
        ExpressivePdfLayout.bitmap(context, scale) { canvas, height, cat -> StatementLayout(statement, badge, cat, canvas, height) }
}

private class StatementLayout(
    private val s: DebtStatement,
    badge: BadgeShape,
    cat: Drawable?,
    canvas: Canvas?,
    pageHeight: Int
) : ExpressivePdfLayout(canvas, pageHeight, cat, badge) {
    override val kind = "Debt statement"
    override val dateChip get() = s.generatedLabel

    override fun body() {
        titleBlock("${s.name} and me")
        hero()
        totals()
        history()
        settleUp()
    }

    private fun hero() {
        val top = y
        val bottom = top + 150f
        val theyOwe = s.balance > 0
        val (color, deep, ink) = when {
            s.settled -> Triple(SECONDARY_CONTAINER, 0xFFC2DBB0.toInt(), ON_SECONDARY_CONTAINER)
            theyOwe -> Triple(PRIMARY_CONTAINER, PRIMARY_CONTAINER_DEEP, ON_PRIMARY_CONTAINER)
            else -> Triple(TERTIARY_CONTAINER, TERTIARY_CONTAINER_DEEP, ON_TERTIARY_CONTAINER)
        }
        canvas?.let { c ->
            shapedCard(top, bottom, color, deep, SUNNY, RectF(right - 120f, top - 30f, right + 60f, top + 150f), 20f)
            badge(s.name, right - 46f, bottom - 44f, 52f, PRIMARY, SURFACE)
            c.drawText(s.headline, left + 22f, top + 34f, text(13f, MEDIUM, ink))
            val amount = text(44f, BLACK, ink).apply { letterSpacing = -0.02f }
            c.drawText(fit(s.money(abs(s.balance)), amount, right - left - 110f), left + 20f, top + 86f, amount)
            val count = if (s.lines.size == 1) "1 entry" else "${s.lines.size} entries"
            val end = chip(count, left + 22f, top + 108f, SURFACE, ink)
            s.sinceLabel?.let { chip("Since $it", end + 8f, top + 108f, deep, ink) }
        }
        y = bottom + 16f
    }

    /** What went each way, side by side. */
    private fun totals() {
        val top = y
        val h = 66f
        val mid = (left + right) / 2f
        canvas?.let { c ->
            c.drawRoundRect(RectF(left, top, mid - 3f, top + h), 22f, 22f, fill(SURFACE_CONTAINER))
            c.drawRoundRect(RectF(mid + 3f, top, right, top + h), 22f, 22f, fill(SURFACE_CONTAINER))
            val label = text(11f, MEDIUM, ON_SURFACE_VARIANT)
            val value = text(18f, BLACK, ON_SURFACE)
            c.drawText(fit("I lent or paid", label, mid - left - 32f), left + 16f, top + 25f, label)
            c.drawText(fit(s.money(s.lent), value, mid - left - 32f), left + 16f, top + 50f, value)
            c.drawText(fit("${s.name} paid back", label, right - mid - 32f), mid + 19f, top + 25f, label)
            c.drawText(fit(s.money(s.paidBack), value, right - mid - 32f), mid + 19f, top + 50f, value)
        }
        y = top + h + 32f
    }

    private fun history() {
        if (s.lines.isEmpty()) return
        sectionTitle("History")
        val label = text(13.5f, BOLD, ON_SURFACE)
        val date = text(10.5f, MEDIUM, ON_SURFACE_VARIANT)
        val after = text(10.5f, MEDIUM, ON_SURFACE_VARIANT)
        s.lines.forEachIndexed { index, line ->
            val h = 58f
            segment(index, s.lines.size, h)
            val up = line.amount >= 0
            val amount = (if (up) "+" else "−") + s.money(abs(line.amount))
            val pill = text(13.5f, BLACK, if (up) ON_PRIMARY_CONTAINER else ON_SECONDARY_CONTAINER)
            val pillWidth = pill.measureText(amount) + 22f
            canvas?.let { c ->
                val pillRect = RectF(right - 12f - pillWidth, y + 10f, right - 12f, y + 38f)
                c.drawRoundRect(pillRect, 14f, 14f, fill(if (up) PRIMARY_CONTAINER else SECONDARY_CONTAINER))
                c.drawText(amount, pillRect.left + 11f, y + 29f, pill)
                val balance = when {
                    abs(line.balanceAfter) < 0.005 -> "settled"
                    line.balanceAfter > 0 -> "owes ${s.money(line.balanceAfter)}"
                    else -> "I owe ${s.money(-line.balanceAfter)}"
                }
                c.drawText(balance, right - 12f - after.measureText(balance), y + 50f, after)
            }
            val textMax = right - 12f - pillWidth - 16f - (left + 18f)
            canvas?.drawText(fit(line.label, label, textMax), left + 18f, y + 25f, label)
            canvas?.drawText(line.dateLabel, left + 18f, y + 43f, date)
            y += h + GAP
        }
        y += 24f
    }

    private fun settleUp() {
        if (s.settled) return
        val top = y
        val bottom = top + 84f
        val heading = if (s.balance > 0) "Please pay me back" else "I'll pay you back"
        val body = if (s.balance > 0) "${s.money(s.balance)} settles us up." else "I owe you ${s.money(-s.balance)}."
        canvas?.let { c ->
            shapedCard(top, bottom, TERTIARY_CONTAINER, TERTIARY_CONTAINER_DEEP, CLOVER, RectF(right - 96f, top + 6f, right + 30f, top + 132f), 18f)
            val headPaint = text(17f, BLACK, ON_TERTIARY_CONTAINER)
            c.drawText(fit(heading, headPaint, right - left - 90f), left + 22f, top + 36f, headPaint)
            c.drawText(fit(body, text(12.5f, MEDIUM, ON_TERTIARY_CONTAINER), right - left - 90f), left + 22f, top + 60f, text(12.5f, MEDIUM, ON_TERTIARY_CONTAINER))
        }
        y = bottom + 30f
    }
}
