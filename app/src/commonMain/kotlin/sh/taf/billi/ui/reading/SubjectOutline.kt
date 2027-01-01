package sh.taf.billi.ui.reading

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sqrt

/** A point in a picture, 0 to 1 on each axis. */
data class OutlinePoint(val x: Float, val y: Float)

/**
 * Finds the thing in a photo, like a receipt on a table, and returns a line
 * around it. Runs on the device with no model: colours that match the
 * photo's edges count as background, and the biggest patch left is the
 * subject. Returns null when no one patch stands out, as with a screenshot.
 *
 * [argb] is a small copy of the photo, [width] by [height]. About 96 pixels
 * on the long side is enough.
 */
internal fun findSubjectOutline(argb: IntArray, width: Int, height: Int): List<OutlinePoint>? {
    if (width < 16 || height < 16 || argb.size < width * height) return null
    val distance = distanceFromBackground(argb, width, height)
    val cut = otsu(distance)
    // Too close in colour to tell apart from the background.
    if (cut < MIN_CONTRAST) return null

    var mask = BooleanArray(width * height) { distance[it] > cut }
    mask = erode(dilate(mask, width, height), width, height)
    val marked = mask.count { it }
    val subject = largestPatch(mask, width, height) ?: return null
    // Many scattered patches means texture or text, not one subject.
    if (subject.count { it } < marked * 0.6f) return null
    val filled = dilate(fillHoles(subject, width, height), width, height)
    val area = filled.count { it }
    if (area < width * height * MIN_AREA || area > width * height * MAX_AREA) return null
    if (!nearCentre(filled, width, height)) return null

    // Two cells out, so the pen goes around the subject and not over its edge.
    val edge = traceEdge(dilate(dilate(filled, width, height), width, height), width, height)
    if (edge.size < 12) return null
    val perimeter = edge.indices.sumOf { i ->
        val a = edge[i]
        val b = edge[(i + 1) % edge.size]
        hypot((a.first - b.first).toDouble(), (a.second - b.second).toDouble())
    }
    // 1 is a circle. A ragged blob scores high and would look like a scribble.
    if (perimeter * perimeter / (4 * PI * area) > MAX_RAGGEDNESS) return null
    return smooth(edge, width, height)
}

private const val MIN_CONTRAST = 34f
private const val MIN_AREA = 0.06f
private const val MAX_AREA = 0.88f
private const val MAX_RAGGEDNESS = 5.0

/** Each pixel's colour distance to the nearest of a few colours found along the photo's edges. */
private fun distanceFromBackground(argb: IntArray, width: Int, height: Int): FloatArray {
    val border = ArrayList<Int>()
    for (x in 0 until width) {
        border += argb[x]
        border += argb[(height - 1) * width + x]
    }
    for (y in 0 until height) {
        border += argb[y * width]
        border += argb[y * width + width - 1]
    }
    val byLight = border.sortedBy { red(it) + green(it) + blue(it) }
    val centres = listOf(0.1f, 0.5f, 0.9f).map { at ->
        val c = byLight[(at * (byLight.size - 1)).toInt()]
        floatArrayOf(red(c).toFloat(), green(c).toFloat(), blue(c).toFloat())
    }
    repeat(6) {
        val sums = Array(centres.size) { FloatArray(4) }
        for (c in border) {
            val sum = sums[centres.indices.minBy { colourDistance(c, centres[it]) }]
            sum[0] += red(c).toFloat()
            sum[1] += green(c).toFloat()
            sum[2] += blue(c).toFloat()
            sum[3] += 1f
        }
        centres.forEachIndexed { i, centre ->
            if (sums[i][3] > 0f) for (k in 0..2) centre[k] = sums[i][k] / sums[i][3]
        }
    }
    return FloatArray(width * height) { i -> centres.minOf { colourDistance(argb[i], it) } }
}

private fun red(c: Int) = (c shr 16) and 0xFF
private fun green(c: Int) = (c shr 8) and 0xFF
private fun blue(c: Int) = c and 0xFF

private fun colourDistance(c: Int, centre: FloatArray): Float {
    val r = red(c) - centre[0]
    val g = green(c) - centre[1]
    val b = blue(c) - centre[2]
    return sqrt(r * r + g * g + b * b)
}

/** Otsu's threshold: the value that best splits [values] into two groups. */
private fun otsu(values: FloatArray): Float {
    val bins = IntArray(256)
    for (v in values) bins[(v / MAX_DISTANCE * 255f).toInt().coerceIn(0, 255)]++
    val sumAll = bins.indices.sumOf { it.toDouble() * bins[it] }
    var below = 0
    var sumBelow = 0.0
    var best = 0.0
    var cut = 0
    for (i in bins.indices) {
        below += bins[i]
        if (below == 0) continue
        val above = values.size - below
        if (above == 0) break
        sumBelow += i.toDouble() * bins[i]
        val gap = sumBelow / below - (sumAll - sumBelow) / above
        val score = below.toDouble() * above * gap * gap
        if (score > best) {
            best = score
            cut = i
        }
    }
    // The middle of the winning bin's upper neighbour, back in colour distance.
    return (cut + 1) / 255f * MAX_DISTANCE
}

private const val MAX_DISTANCE = 442f

private fun dilate(mask: BooleanArray, w: Int, h: Int) = BooleanArray(w * h) { i ->
    val x = i % w
    val y = i / w
    mask[i] || (x > 0 && mask[i - 1]) || (x < w - 1 && mask[i + 1]) || (y > 0 && mask[i - w]) || (y < h - 1 && mask[i + w])
}

private fun erode(mask: BooleanArray, w: Int, h: Int) = BooleanArray(w * h) { i ->
    val x = i % w
    val y = i / w
    mask[i] && (x == 0 || mask[i - 1]) && (x == w - 1 || mask[i + 1]) && (y == 0 || mask[i - w]) && (y == h - 1 || mask[i + w])
}

/** Every cell reachable from [starts] through cells where [open] is true. */
private fun flood(starts: List<Int>, w: Int, h: Int, seen: BooleanArray, open: (Int) -> Boolean): List<Int> {
    val queue = ArrayList<Int>()
    fun visit(i: Int) {
        if (!seen[i] && open(i)) {
            seen[i] = true
            queue += i
        }
    }
    starts.forEach(::visit)
    var at = 0
    while (at < queue.size) {
        val i = queue[at++]
        val x = i % w
        if (x > 0) visit(i - 1)
        if (x < w - 1) visit(i + 1)
        if (i >= w) visit(i - w)
        if (i < w * (h - 1)) visit(i + w)
    }
    return queue
}

private fun largestPatch(mask: BooleanArray, w: Int, h: Int): BooleanArray? {
    val seen = BooleanArray(w * h)
    var best: List<Int> = emptyList()
    for (i in mask.indices) {
        if (!mask[i] || seen[i]) continue
        val patch = flood(listOf(i), w, h, seen) { mask[it] }
        if (patch.size > best.size) best = patch
    }
    if (best.isEmpty()) return null
    return BooleanArray(w * h).also { out -> best.forEach { out[it] = true } }
}

/** Text on a receipt leaves holes in it. Anything the outside can't reach is part of the subject. */
private fun fillHoles(mask: BooleanArray, w: Int, h: Int): BooleanArray {
    val rim = (0 until w).flatMap { listOf(it, (h - 1) * w + it) } + (0 until h).flatMap { listOf(it * w, it * w + w - 1) }
    val outside = BooleanArray(w * h)
    flood(rim, w, h, outside) { !mask[it] }
    return BooleanArray(w * h) { !outside[it] }
}

private fun nearCentre(mask: BooleanArray, w: Int, h: Int): Boolean {
    var sumX = 0.0
    var sumY = 0.0
    var n = 0
    for (i in mask.indices) if (mask[i]) {
        sumX += i % w
        sumY += i / w
        n++
    }
    return sumX / n / w in 0.25..0.75 && sumY / n / h in 0.2..0.8
}

private val AROUND = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)

/** Walks clockwise around the one patch in [mask], cell by cell (Moore neighbour tracing). */
private fun traceEdge(mask: BooleanArray, w: Int, h: Int): List<Pair<Int, Int>> {
    fun on(x: Int, y: Int) = x in 0 until w && y in 0 until h && mask[y * w + x]
    val first = mask.indexOfFirst { it }
    if (first < 0) return emptyList()
    val start = first % w to first / w
    val out = ArrayList<Pair<Int, Int>>()
    var at = start
    var facing = 0
    do {
        out += at
        // Start looking just behind the left shoulder, and turn right until there's a cell.
        val from = (facing + 6) % 8
        val turn = (0 until 8).firstOrNull { k ->
            val (dx, dy) = AROUND[(from + k) % 8]
            on(at.first + dx, at.second + dy)
        } ?: break
        facing = (from + turn) % 8
        at = at.first + AROUND[facing].first to at.second + AROUND[facing].second
    } while (at != start && out.size < w * h)
    return out
}

/** Averages out the pixel steps, and starts the line at the bottom left where a hand would. */
private fun smooth(edge: List<Pair<Int, Int>>, w: Int, h: Int): List<OutlinePoint> {
    val n = edge.size
    val reach = (n / 45).coerceIn(1, 6)
    val soft = List(n) { i ->
        var x = 0f
        var y = 0f
        for (k in -reach..reach) {
            val p = edge[(i + k + n) % n]
            x += p.first + 0.5f
            y += p.second + 0.5f
        }
        OutlinePoint(x / (2 * reach + 1) / w, y / (2 * reach + 1) / h)
    }
    val step = (n / 48).coerceAtLeast(1)
    val start = soft.indices.maxBy { soft[it].y - soft[it].x }
    return (0 until n step step).map { soft[(start + it) % n] }
}
