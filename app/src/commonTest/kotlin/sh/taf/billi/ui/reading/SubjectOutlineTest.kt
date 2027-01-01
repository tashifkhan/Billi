package sh.taf.billi.ui.reading

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubjectOutlineTest {
    private val w = 72
    private val h = 96

    private fun picture(colour: (x: Int, y: Int) -> Int): IntArray {
        val noise = Random(7)
        return IntArray(w * h) { i ->
            val c = colour(i % w, i / w)
            val n = noise.nextInt(-6, 7)
            fun channel(shift: Int) = (((c shr shift) and 0xFF) + n).coerceIn(0, 255) shl shift
            (0xFF shl 24) or channel(16) or channel(8) or channel(0)
        }
    }

    private fun receipt(x: Int, y: Int) = x in 20..51 && y in 14..81

    @Test
    fun aReceiptOnATableGetsALineAroundIt() {
        val photo = picture { x, y ->
            when {
                // Lines of print inside the paper.
                receipt(x, y) && y % 6 == 0 && x in 25..45 -> 0x303030
                receipt(x, y) -> 0xF4F1EA
                else -> 0x6B4A30
            }
        }
        val line = assertNotNull(findSubjectOutline(photo, w, h))
        assertTrue(line.size > 20)
        // Just outside the paper's own edges, by no more than five cells.
        assertTrue(line.minOf { it.x } * w in 15f..20f, "left ${line.minOf { it.x } * w}")
        assertTrue(line.maxOf { it.x } * w in 52f..57f, "right ${line.maxOf { it.x } * w}")
        assertTrue(line.minOf { it.y } * h in 9f..14f, "top ${line.minOf { it.y } * h}")
        assertTrue(line.maxOf { it.y } * h in 82f..87f, "bottom ${line.maxOf { it.y } * h}")
        // The pen starts at the bottom left.
        assertTrue(line.first().x < 0.5f && line.first().y > 0.5f)
    }

    @Test
    fun aScreenshotHasNoSubject() {
        val rows = picture { x, y -> if (y % 8 < 2 && x in 6..50) 0x404040 else 0xFFFFFF }
        assertNull(findSubjectOutline(rows, w, h))
    }

    @Test
    fun aFlatPictureHasNoSubject() {
        assertNull(findSubjectOutline(picture { _, _ -> 0x808080 }, w, h))
        assertNull(findSubjectOutline(IntArray(4), 2, 2))
    }

    @Test
    fun aSmallThingInTheCornerIsIgnored() {
        val photo = picture { x, y -> if (x in 2..9 && y in 2..9) 0xFFFFFF else 0x203040 }
        assertNull(findSubjectOutline(photo, w, h))
    }
}
