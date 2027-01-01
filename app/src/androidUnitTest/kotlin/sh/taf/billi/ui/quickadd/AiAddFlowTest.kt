package sh.taf.billi.ui.quickadd

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.statement.StatementSource
import sh.taf.billi.ui.reading.PhotoPreview
import sh.taf.billi.ui.reading.ReadingSubject
import sh.taf.billi.ui.reading.loadPhotoPreview
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.BilliTheme
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Writing, reading and reviewing on the add sheet's AI side, frame by frame.
 * Set READING_SHOTS_DIR to also write a picture of each step.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class AiAddFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private class Bytes(override val name: String, private val bytes: ByteArray) : StatementSource {
        override val mimeType: String? = null
        override suspend fun displayName() = name
        override suspend fun readBytes(maxBytes: Int) = bytes
        override suspend fun pdfText() = ""
    }

    /** A receipt lying a little crooked on a wooden table. */
    private fun receiptPhoto(): ByteArray {
        val bitmap = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(112, 78, 52))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(98, 66, 43)
        for (y in 0 until 1600 step 160) canvas.drawRect(0f, y.toFloat(), 1200f, y + 8f, paint)
        canvas.rotate(5f, 600f, 800f)
        paint.color = Color.rgb(246, 243, 236)
        canvas.drawRect(340f, 260f, 860f, 1340f, paint)
        paint.color = Color.rgb(50, 46, 42)
        paint.textSize = 64f
        canvas.drawText("CHAAYOS", 440f, 370f, paint)
        paint.textSize = 36f
        listOf("Masala chai   120", "Bun maska     90", "GST           30", "TOTAL        240").forEachIndexed { i, line ->
            canvas.drawText(line, 400f, 520f + i * 110f, paint)
        }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    private fun preview(): PhotoPreview = runBlocking { loadPhotoPreview(Bytes("receipt.jpg", receiptPhoto()))!! }

    private fun photoState(preview: PhotoPreview) = AiAddUiState(
        files = listOf(AttachedFile(1, Bytes("receipt.jpg", ByteArray(0)), "receipt.jpg", preview))
    )

    private val row = AiDraftRow(
        key = 1, selected = true, type = "expense", amountText = "240", title = "Chaayos", note = "",
        date = "2026-12-30", time = "10:30", categoryId = null, accountId = null, origin = "receipt.jpg"
    )

    private var state by mutableStateOf(AiAddUiState())
    private var cancelled = 0

    private fun show(first: AiAddUiState, dark: Boolean = false) {
        state = first
        // The reading loop never goes idle, so the test moves the clock itself.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BilliTheme(darkTheme = dark, palette = BilliPalette.fromId("billi")) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                        AiAddFlow(
                            state = state,
                            onCancel = { cancelled++ },
                            heading = { AiReviewHeading(it, onBack = {}, onSelectAll = {}) },
                        form = { Text("Form: ${it.note}") },
                            review = {
                                AiReviewStep(
                                    state = it, categories = emptyList(), accounts = emptyList(), currency = "₹",
                                    onUpdate = {}, onRemove = {}, onRefine = {}, onSave = {}
                                )
                            }
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(100)
    }

    private fun shot(name: String) {
        val dir = System.getenv("READING_SHOTS_DIR") ?: return
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(dir).apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun strip(name: String, vararg steps: Long) = steps.forEachIndexed { i, millis ->
        compose.mainClock.advanceTimeBy(millis)
        // Lays out what the clock changed. Without a picture nothing else would.
        compose.waitForIdle()
        shot("$name-$i")
    }

    @Test
    fun aPhotoStaysOnScreenFromReadingToReview() {
        val photo = photoState(preview())
        show(photo)
        compose.onNodeWithText("Form: ").assertIsDisplayed()

        state = photo.copy(busy = AiBusy.DRAFTING)
        strip("photo", 120, 200, 300, 400, 800, 900, 1200, 900)
        compose.onNodeWithText("Reading your image…").assertIsDisplayed()

        state = photo.copy(reviewing = true, rows = listOf(row, row.copy(key = 2, title = "Uber", amountText = "180")))
        strip("review", 120, 200, 250, 300, 400, 900)
        compose.onNodeWithText("Check 2 drafts").assertIsDisplayed()
        compose.onNodeWithText("Uber").assertIsDisplayed()
    }

    @Test
    fun stoppingGoesBackToTheForm() {
        show(AiAddUiState(note = "Lunch 240 at Chaayos yesterday\nUber 180 on my HDFC card", busy = AiBusy.DRAFTING), dark = true)
        strip("note", 900, 900, 1500, 800)
        compose.onNodeWithText("Reading your note…").assertIsDisplayed()
        compose.onNodeWithText("Stop").performClick()
        assertEquals(1, cancelled)
        state = state.copy(busy = null)
        compose.mainClock.advanceTimeBy(1500)
        compose.waitForIdle()
        compose.onNodeWithText("Reading your note…").assertDoesNotExist()
        compose.onNodeWithText("Form: Lunch", substring = true).assertIsDisplayed()
    }

    @Test
    fun aFileAndAVoiceNoteHaveTheirOwnPages() {
        show(AiAddUiState(files = List(3) { AttachedFile(it, Bytes("december.pdf", ByteArray(0)), "december.pdf") }, busy = AiBusy.DRAFTING))
        strip("pages", 2200, 1400)
        compose.onNodeWithText("Reading 3 files…").assertIsDisplayed()
        state = AiAddUiState(voice = VoiceClip(ByteArray(0), 4000, List(40) { (it * 7 % 10) / 10f }), busy = AiBusy.DRAFTING)
        strip("voice", 300)
        compose.onNodeWithText("Listening to your voice note…").assertIsDisplayed()
    }

    @Test
    fun thePhotoComesBeforeEverythingElse() {
        val preview = preview()
        assertNotNull("the receipt should stand out from the table", preview.outline)
        assertEquals(800, preview.image.height)
        val photo = photoState(preview)
        val mixed = photo.copy(
            note = "lunch",
            files = listOf(AttachedFile(0, Bytes("a.pdf", ByteArray(0)), "a.pdf")) + photo.files
        )
        assertEquals(ReadingSubject.Photo(preview), mixed.subject)
        assertEquals(ReadingSubject.Page("a.pdf"), mixed.copy(files = mixed.files.take(1)).subject)
        assertEquals(ReadingSubject.Note("lunch"), mixed.copy(files = emptyList()).subject)
        assertNull(AiAddUiState().subject)
    }

    @Test
    fun aBrokenPhotoHasNoPreview() = runBlocking {
        assertNull(loadPhotoPreview(Bytes("broken.jpg", byteArrayOf(1, 2, 3))))
    }
}
