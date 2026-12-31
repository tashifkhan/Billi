package sh.taf.billi.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.File
import sh.taf.billi.data.TransactionWithDetails
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.data.demo.DemoData
import sh.taf.billi.data.repository.AccountRepository
import sh.taf.billi.data.repository.DebtRepository
import sh.taf.billi.data.repository.SettingsRepository
import sh.taf.billi.data.repository.TransactionRepository
import sh.taf.billi.testing.inMemoryDatabase

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class StatementExportTest {
    private class MemorySink : ExportSink {
        lateinit var data: ByteArray
        var closed = false
        override suspend fun write(bytes: ByteArray) { data = bytes }
        override fun close() { closed = true }
    }

    @Test
    fun exportsOneDemoAccountToBothFormats() = runBlocking {
        val db = inMemoryDatabase()
        try {
            DemoData.seed(db)
            val accounts = AccountRepository(db)
            val transactions = TransactionRepository(db, accounts, DebtRepository(db))
            val account = accounts.allAccounts.first().first { it.id == 2 }
            val rows = transactions.allTransactions.first()
            val statement = AccountStatement(account, rows, "₹")
            // Robolectric has no native PdfDocument writer. Draw the real pages to bitmap canvases.
            val pages = mutableListOf<Bitmap>()
            val renderer = object : PdfStatementRenderer {
                override suspend fun render(
                    currency: String, txList: List<TransactionWithDetails>, statement: AccountStatement?
                ): ByteArray {
                    assertEquals(account.id, statement?.account?.id)
                    assertEquals(rows.count { it.accountId == account.id }, txList.size)
                    assertTrue(txList.all { it.accountId == account.id })
                    AndroidPdfStatementRenderer().drawPages(currency, txList, statement) { info, draw ->
                        val page = Bitmap.createBitmap(info.pageWidth * 2, info.pageHeight * 2, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(page)
                        canvas.drawColor(Color.WHITE)
                        canvas.scale(2f, 2f)
                        draw(canvas)
                        pages.add(page)
                    }
                    return byteArrayOf(pages.size.toByte())
                }
            }
            val exporter = TransactionExporter(transactions, SettingsRepository(db), renderer)
            val csv = MemorySink()
            val pdf = MemorySink()
            assertTrue(exporter.writeCsv(csv, statement))
            assertTrue(exporter.writePdf(pdf, statement))
            assertTrue(csv.closed && pdf.closed)
            assertTrue(pages.isNotEmpty())
            assertEquals(pages.size, pdf.data.single().toInt())
            assertTrue(pages.all { it.getPixel(90, 246) != Color.WHITE })
            val ids = csv.data.decodeToString().lineSequence().drop(1).filter { it.isNotBlank() }
                .map { it.substringBefore(',').toInt() }.toList()
            assertTrue(ids.isNotEmpty() && ids.size < rows.size)
            assertEquals(rows.filter { it.accountId == account.id }.map { it.id }.sorted(), ids.sorted())
            System.getenv("STATEMENT_SAMPLE_DIR")?.let { dir ->
                pages.forEachIndexed { index, page ->
                    File(dir, "page-$index.png").outputStream().use {
                        page.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                File(dir, "statement.csv").writeBytes(csv.data)
            }
            Unit
        } finally {
            db.close()
        }
    }
}
