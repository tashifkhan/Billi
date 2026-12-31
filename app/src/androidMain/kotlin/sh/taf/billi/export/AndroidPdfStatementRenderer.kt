package sh.taf.billi.export

import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import sh.taf.billi.data.TransactionWithDetails
import sh.taf.billi.ui.format.formatMoneyAmount
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** The multi-page A4 PDF statement, drawn with Android's PdfDocument. */
class AndroidPdfStatementRenderer : PdfStatementRenderer {
    override suspend fun render(
        currency: String,
        txList: List<TransactionWithDetails>,
        statement: AccountStatement?
    ): ByteArray = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        try {
            drawPages(currency, txList, statement) { info, draw ->
                val page = document.startPage(info)
                try {
                    draw(page.canvas)
                } finally {
                    document.finishPage(page)
                }
            }
            ByteArrayOutputStream().also { document.writeTo(it) }.toByteArray()
        } finally {
            document.close()
        }
    }

    internal fun drawPages(
        currency: String,
        txList: List<TransactionWithDetails>,
        statement: AccountStatement?,
        drawPage: (PdfDocument.PageInfo, (Canvas) -> Unit) -> Unit
    ) {
        val pageWidth = 595 // A4
        val pageHeight = 842
        val margin = 40f
        val rowHeight = 24f
        val headerHeight = 35f
        val yStart = 140f
        val rowsPerPage =
            ((pageHeight - yStart - headerHeight - margin) / rowHeight).toInt().coerceAtLeast(1)

        val brandColor = android.graphics.Color.parseColor("#0B6E4F")
        val chunks =
            if (txList.isEmpty()) listOf(emptyList()) else txList.chunked(rowsPerPage)

        chunks.forEachIndexed { pageIndex, pageTxList ->
            val pageInfo = PdfDocument.PageInfo
                .Builder(pageWidth, pageHeight, pageIndex + 1)
                .create()
            drawPage(pageInfo) { canvas ->
                val paint = android.graphics.Paint().apply {
                    isAntiAlias = true
                }
                val textPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.BLACK
                    textSize = 10f
                    isAntiAlias = true
                    typeface = android.graphics.Typeface.create(
                        "sans-serif",
                        android.graphics.Typeface.NORMAL
                    )
                }
                val boldTextPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.BLACK
                    textSize = 10f
                    isAntiAlias = true
                    typeface = android.graphics.Typeface.create(
                        "sans-serif",
                        android.graphics.Typeface.BOLD
                    )
                }
                val titlePaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.parseColor("#121212")
                    textSize = 24f
                    isAntiAlias = true
                    typeface = android.graphics.Typeface.create(
                        "sans-serif",
                        android.graphics.Typeface.BOLD
                    )
                }
                val subtitlePaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.GRAY
                    textSize = 10f
                    isAntiAlias = true
                }

                if (statement != null) {
                    val name = android.text.TextUtils.ellipsize(
                        statement.account.name, android.text.TextPaint(titlePaint),
                        pageWidth - 2 * margin, android.text.TextUtils.TruncateAt.END
                    ).toString()
                    canvas.drawText(name, margin, 48f, titlePaint)
                    val generated = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
                    canvas.drawText(
                        "Account statement  /  ${statement.period}  /  ${txList.size} transactions  /  Generated $generated",
                        margin, 67f, subtitlePaint
                    )
                    listOf(
                        "Income" to statement.income,
                        "Expenses" to statement.expenses,
                        "Current balance" to statement.account.currentBalance
                    ).forEachIndexed { index, (label, amount) ->
                        val x = margin + index * 172f
                        canvas.drawText(label, x, 92f, subtitlePaint)
                        canvas.drawText(formatMoneyAmount(currency, amount), x, 108f, boldTextPaint)
                    }
                    paint.color = brandColor
                    canvas.drawRect(margin, 122f, pageWidth - margin, 125f, paint)
                } else if (pageIndex == 0) {
                    canvas.drawText("PAISA", margin, 54f, titlePaint)
                    val generatedAt = SimpleDateFormat(
                        "yyyy-MM-dd HH:mm:ss",
                        Locale.getDefault()
                    ).format(Date())
                    canvas.drawText(
                        "Generated on: $generatedAt",
                        margin,
                        78f,
                        subtitlePaint
                    )
                    canvas.drawText(
                        "Total Transactions: ${txList.size}",
                        margin,
                        92f,
                        subtitlePaint
                    )
                    paint.color = brandColor
                    canvas.drawRect(margin, 116f, pageWidth - margin, 120f, paint)
                } else {
                    canvas.drawText(
                        "PAISA - Transactions Statement (Page ${pageIndex + 1})",
                        margin,
                        44f,
                        boldTextPaint
                    )
                    paint.color = brandColor
                    canvas.drawRect(margin, 52f, pageWidth - margin, 54f, paint)
                }

                val headerY = if (statement != null || pageIndex == 0) yStart else 70f
                paint.color = android.graphics.Color.parseColor("#EEEEEE")
                canvas.drawRect(
                    margin,
                    headerY,
                    pageWidth - margin,
                    headerY + headerHeight,
                    paint
                )

                val colDateX = margin + 5f
                val colTimeX = margin + 75f
                val colAccountX = margin + 135f
                val colCategoryX = margin + 235f
                val colTypeX = margin + 345f
                val colAmountX = margin + 425f

                val headerTextY = headerY + 22f
                canvas.drawText("Date", colDateX, headerTextY, boldTextPaint)
                canvas.drawText("Time", colTimeX, headerTextY, boldTextPaint)
                canvas.drawText(if (statement == null) "Account" else "Description", colAccountX, headerTextY, boldTextPaint)
                canvas.drawText("Category", colCategoryX, headerTextY, boldTextPaint)
                canvas.drawText("Type", colTypeX, headerTextY, boldTextPaint)
                canvas.drawText(
                    "Amount ($currency)",
                    colAmountX,
                    headerTextY,
                    boldTextPaint
                )

                var currentY = headerY + headerHeight
                pageTxList.forEachIndexed { index, tx ->
                    if (index % 2 == 0) {
                        paint.color = android.graphics.Color.parseColor("#F9F9F9")
                        canvas.drawRect(
                            margin,
                            currentY,
                            pageWidth - margin,
                            currentY + rowHeight,
                            paint
                        )
                    }

                    val rowTextY = currentY + 16f
                    val parts = tx.transactionDate.split("T")
                    val datePart = parts.getOrNull(0).orEmpty()
                    val timePart = parts.getOrNull(1)?.take(5).orEmpty()

                    canvas.drawText(datePart, colDateX, rowTextY, textPaint)
                    canvas.drawText(timePart, colTimeX, rowTextY, textPaint)
                    canvas.drawText(
                        if (statement == null) truncateForPdf(tx.accountName, 12)
                        else android.text.TextUtils.ellipsize(
                            tx.merchantName?.takeIf { it.isNotBlank() } ?: tx.note.replace('\n', ' '),
                            android.text.TextPaint(textPaint), 95f, android.text.TextUtils.TruncateAt.END
                        ).toString(),
                        colAccountX,
                        rowTextY,
                        textPaint
                    )
                    canvas.drawText(
                        truncateForPdf(tx.categoryName, 15),
                        colCategoryX,
                        rowTextY,
                        textPaint
                    )

                    val typePaint = android.graphics.Paint(textPaint).apply {
                        color = if (tx.type.equals("income", ignoreCase = true)) {
                            android.graphics.Color.parseColor("#00796B")
                        } else {
                            android.graphics.Color.parseColor("#D32F2F")
                        }
                        typeface = android.graphics.Typeface.create(
                            "sans-serif",
                            android.graphics.Typeface.BOLD
                        )
                    }
                    canvas.drawText(
                        tx.type.uppercase(),
                        colTypeX,
                        rowTextY,
                        typePaint
                    )
                    canvas.drawText(
                        String.format(
                            Locale.getDefault(),
                            "%s%.2f",
                            currency,
                            tx.amount
                        ),
                        colAmountX,
                        rowTextY,
                        textPaint
                    )

                    currentY += rowHeight
                }

                val footerY = pageHeight - 20f
                canvas.drawText(
                    "Page ${pageIndex + 1} of ${chunks.size}",
                    pageWidth - margin - 60f,
                    footerY,
                    subtitlePaint
                )
            }
        }
    }

    private fun truncateForPdf(value: String, maxLen: Int): String =
        if (value.length > maxLen) value.take(maxLen - 2) + ".." else value
}
