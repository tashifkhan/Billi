package sh.taf.billi.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.rememberReduceMotion
import kotlin.random.Random

/**
 * Billi, the cat who is also a wallet. Every mood shares the logo's ears,
 * whiskers and wallet body, and changes the face, what's drawn on the
 * wallet, a paw, and what floats around it. Modelled on PatchWork's Patch:
 * one drawing, a pose per mood, and motion that fits the mood.
 */
enum class BilliMood {
    /** The logo: eyes closed in a smile. About, the nav rail. */
    Happy,

    /** One eye open, a couple of sparks. Setup done, something saved. */
    Wink,

    /** Wide eyes, a small "o". Reading messages, filters that match nothing. */
    Curious,

    /** Eyes shut, z's drifting up, breathing. Empty lists. */
    Sleepy,

    /** Looking up at a twinkle. AI at work. */
    Thinking,

    /** A padlock on the wallet, set brows. App lock and privacy. */
    Guarding,

    /** A paw up, waving. Onboarding welcome. */
    Hello,

    /** A tick on the wallet, hopping, confetti. Imports done, all settled. */
    Celebrating,

    /** Worried brows, a bead of sweat, a "!" on the wallet, trembling. Errors. */
    Oops,

    /** A coin drops into the wallet. Investments, SIPs. */
    Saving,

    /** A line going up on the wallet. Returns, analytics. */
    Growing,

    /** A magnifier on the wallet. Search, nothing found. */
    Searching,

    /** A renew loop on the wallet. Subscriptions. */
    Renewing,

    /** A plus on the wallet, grinning. Add the first thing. */
    Adding,

    /** Eyes down, looking at what's below. Leaning over a photo or page while AI reads it. */
    Peeking,

    /** Both paws over the eyes. Balances just got hidden. */
    NotLooking
}

private enum class Eyes { Open, Happy, Asleep, Up, Down, Wink, Covered }
private enum class Mouth { None, Smile, Grin, O, Flat, Small, Wobble }
private enum class Brows { None, Set, Worried }
private enum class Prop { None, Lock, Check, Alert, Coin, Chart, Magnifier, Renew, Plus }
private enum class Extra { None, Sparks, Twinkle, Zzz, Sweat, Confetti, FallingCoin }
private enum class Motion { Bob, Breathe, Sway, Hop, Tremble, Tilt }

private data class Pose(
    val eyes: Eyes,
    val mouth: Mouth = Mouth.None,
    val brows: Brows = Brows.None,
    val prop: Prop = Prop.None,
    val extra: Extra = Extra.None,
    val motion: Motion = Motion.Bob,
    val wave: Boolean = false
)

private fun poseOf(mood: BilliMood): Pose = when (mood) {
    BilliMood.Happy -> Pose(Eyes.Happy)
    BilliMood.Wink -> Pose(Eyes.Wink, Mouth.Smile, extra = Extra.Sparks)
    BilliMood.Curious -> Pose(Eyes.Open, Mouth.O, motion = Motion.Tilt)
    BilliMood.Sleepy -> Pose(Eyes.Asleep, Mouth.Small, extra = Extra.Zzz, motion = Motion.Breathe)
    BilliMood.Thinking -> Pose(Eyes.Up, Mouth.Flat, extra = Extra.Twinkle, motion = Motion.Tilt)
    BilliMood.Guarding -> Pose(Eyes.Open, Mouth.Smile, Brows.Set, Prop.Lock)
    BilliMood.Hello -> Pose(Eyes.Open, Mouth.Grin, extra = Extra.Sparks, motion = Motion.Sway, wave = true)
    BilliMood.Celebrating -> Pose(Eyes.Happy, Mouth.Grin, prop = Prop.Check, extra = Extra.Confetti, motion = Motion.Hop)
    BilliMood.Oops -> Pose(Eyes.Open, Mouth.Wobble, Brows.Worried, Prop.Alert, Extra.Sweat, Motion.Tremble)
    BilliMood.Saving -> Pose(Eyes.Happy, Mouth.Smile, prop = Prop.Coin, extra = Extra.FallingCoin)
    BilliMood.Growing -> Pose(Eyes.Open, Mouth.Smile, prop = Prop.Chart, extra = Extra.Sparks)
    BilliMood.Searching -> Pose(Eyes.Up, Mouth.O, prop = Prop.Magnifier, motion = Motion.Tilt)
    BilliMood.Renewing -> Pose(Eyes.Open, Mouth.Smile, prop = Prop.Renew)
    BilliMood.Adding -> Pose(Eyes.Open, Mouth.Grin, prop = Prop.Plus, extra = Extra.Sparks)
    BilliMood.Peeking -> Pose(Eyes.Down, motion = Motion.Tilt)
    BilliMood.NotLooking -> Pose(Eyes.Covered, Mouth.Smile)
}

/** Fur and ink for the mascot. Ink turns light on dark backgrounds so the face stays visible. */
internal object BilliColors {
    val Ear = Color(0xFFE88C2E)
    val Body = Color(0xFFDC781B)
    val InkOnLight = Color(0xFF5E2F0E)
    val InkOnDark = Color(0xFFF6DCC4)
    val Spark = Color(0xFFF2B431)
    val Sweat = Color(0xFF8EC3E6)
    val Mint = Color(0xFF7CC8A4)
    val Rose = Color(0xFFE9879A)
}

/**
 * Draws Billi in [mood]. With [animate], Billi blinks now and then and moves
 * the way the mood suggests: a bob, a breath while asleep, a sway and a wave
 * hello, a hop when celebrating, a tremble on an error, a coin dropping into
 * the wallet when saving. With [interactive], a tap squishes Billi with a
 * haptic and a wink. Under the system's reduce-motion setting Billi stays
 * still. [contentDescription] is null for decoration next to a heading that
 * already says the same thing.
 */
@Composable
fun BilliMascot(
    mood: BilliMood,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    animate: Boolean = false,
    interactive: Boolean = animate,
    contentDescription: String? = null
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.4f
    val ink = if (dark) BilliColors.InkOnDark else BilliColors.InkOnLight
    val live = animate && !rememberReduceMotion()
    val pose = poseOf(mood)

    var blinking by remember { mutableStateOf(false) }
    var tapWink by remember { mutableStateOf(false) }
    val canBlink = pose.eyes == Eyes.Open || pose.eyes == Eyes.Up || pose.eyes == Eyes.Down ||
        pose.eyes == Eyes.Wink
    LaunchedEffect(live, canBlink) {
        if (!live || !canBlink) return@LaunchedEffect
        while (true) {
            delay(2600L + Random.nextLong(2400L))
            blinking = true
            delay(130L)
            blinking = false
        }
    }

    val eyes = when {
        tapWink -> Eyes.Wink
        blinking -> Eyes.Asleep
        else -> pose.eyes
    }
    val body = remember(pose, eyes, ink) { bodyVector(pose, eyes, ink) }
    val extras = remember(pose.extra, ink) { extrasVector(pose.extra, ink) }
    val paw = remember(pose.wave, ink) { if (pose.wave) pawVector(ink) else null }

    val t: State<Float>? = if (live) {
        rememberInfiniteTransition(label = "billi").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(periodOf(pose.motion), easing = FastOutSlowInEasing),
                RepeatMode.Reverse
            ),
            label = "billi_motion"
        )
    } else {
        null
    }
    // Extras run on their own clock, one way round, so z's and coins drift rather than bounce.
    val drift: State<Float>? = if (live && pose.extra != Extra.None) {
        rememberInfiniteTransition(label = "billi_extra").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(driftPeriod(pose.extra), easing = LinearEasing), RepeatMode.Restart),
            label = "billi_drift"
        )
    } else {
        null
    }

    val squish = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()

    val tap = if (interactive) {
        Modifier.pointerInput(live) {
            detectTapGestures {
                haptics.click()
                scope.launch {
                    if (live) {
                        squish.animateTo(0.86f, tween(90))
                        squish.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                    }
                }
                scope.launch {
                    tapWink = true
                    delay(650L)
                    tapWink = false
                }
            }
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .then(tap)
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                    role = Role.Image
                }
            }
            .graphicsLayer {
                val p = t?.value ?: 0f
                val s = squish.value
                transformOrigin = TransformOrigin(0.5f, 1f)
                scaleX = s
                scaleY = 2f - s
                when (pose.motion) {
                    Motion.Bob -> translationY = -this.size.height * 0.035f * p
                    Motion.Breathe -> {
                        scaleX = s * (1f + 0.02f * p)
                        scaleY = (2f - s) * (1f + 0.035f * p)
                    }
                    Motion.Sway -> rotationZ = -3f + 6f * p
                    Motion.Hop -> {
                        // Up and back down, landing a little squashed.
                        val h = if (p < 0.8f) p / 0.8f else 1f - (p - 0.8f) / 0.2f
                        translationY = -this.size.height * 0.09f * h
                        if (p < 0.15f) {
                            scaleX = s * (1f + 0.06f * (1f - p / 0.15f))
                            scaleY = (2f - s) * (1f - 0.06f * (1f - p / 0.15f))
                        }
                    }
                    Motion.Tremble -> rotationZ = -1.6f + 3.2f * p
                    Motion.Tilt -> {
                        rotationZ = -2.5f + 5f * p
                        translationY = -this.size.height * 0.02f * p
                    }
                }
            }
    ) {
        Image(imageVector = body, contentDescription = null, modifier = Modifier.fillMaxSize())
        if (paw != null) {
            Image(
                imageVector = paw,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Pivot at the shoulder, on the wallet's right edge.
                    transformOrigin = TransformOrigin(190f / 240f, 150f / 240f)
                    rotationZ = if (t != null) -14f + 28f * t.value else 0f
                }
            )
        }
        if (extras != null) {
            Image(
                imageVector = extras,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Standing still, a falling coin waits at the top; everything else rests mid-cycle.
                    val d = drift?.value ?: if (pose.extra == Extra.FallingCoin) 0f else 0.5f
                    when (pose.extra) {
                        Extra.Zzz -> {
                            translationY = -this.size.height * 0.08f * d
                            alpha = if (drift == null) 1f else 1f - d * d
                        }
                        Extra.Sparks, Extra.Twinkle, Extra.Confetti -> {
                            val pulse = if (drift == null) 1f else 0.75f + 0.25f * kotlin.math.sin(d * 2f * kotlin.math.PI.toFloat()).let { it * it }
                            scaleX = pulse
                            scaleY = pulse
                            alpha = if (drift == null) 1f else 0.6f + 0.4f * pulse
                        }
                        Extra.Sweat -> {
                            translationY = this.size.height * 0.05f * d
                            alpha = if (drift == null) 1f else 1f - d
                        }
                        Extra.FallingCoin -> {
                            // From above the head into the clasp, gone as it lands.
                            translationY = this.size.height * 0.56f * d
                            alpha = if (drift == null) 1f else if (d < 0.8f) 1f else (1f - d) / 0.2f
                        }
                        Extra.None -> Unit
                    }
                }
            )
        }
    }
}

private fun periodOf(motion: Motion): Int = when (motion) {
    Motion.Breathe -> 2400
    Motion.Sway -> 650
    Motion.Hop -> 900
    Motion.Tremble -> 130
    Motion.Tilt -> 2200
    Motion.Bob -> 1800
}

private fun driftPeriod(extra: Extra): Int = when (extra) {
    Extra.Zzz -> 2600
    Extra.Sweat -> 1600
    Extra.FallingCoin -> 1700
    else -> 2000
}

// ── Geometry, in the logo's 240×240 space ──────────────────────────────────

private const val EARS =
    "M 36 97 C 36 66, 44 33, 62 31 C 78 30, 92 43, 102 55 Q 120 49, 138 55 " +
        "C 148 43, 162 30, 178 31 C 196 33, 204 66, 204 97 C 204 101, 192 103, 190 98 " +
        "C 190 72, 183 49, 172 48 C 162 47, 151 58, 142 70 Q 120 63, 98 70 " +
        "C 89 58, 78 47, 68 48 C 57 49, 50 72, 50 98 C 48 103, 36 101, 36 97 Z"

private const val BODY =
    "M 42 150 Q 42 137.2, 56 136 L 170 126 C 184 125, 194 135, 194 150 L 155 150 " +
        "A 22 22 0 0 0 155 194 L 193 194 C 190 204, 183 210, 174 210 L 70 210 " +
        "A 28 28 0 0 1 42 182 Z"

private const val CLASP =
    "M 155 158 L 194 158 A 4 4 0 0 1 198 162 L 198 182 A 4 4 0 0 1 194 186 L 155 186 " +
        "A 14 14 0 0 1 155 158 Z M 155 165.5 A 6.5 6.5 0 1 0 155 178.5 A 6.5 6.5 0 1 0 155 165.5 Z"

private val WHISKERS = listOf(
    "M 20 110 Q 33 111, 46 115",
    "M 20 131 Q 32.5 127.5, 45 126",
    "M 220 110 Q 207 111, 194 115",
    "M 220 131 Q 207.5 127.5, 195 126"
)

private const val EYE_LEFT_CLOSED = "M 74 111 C 77 97, 97 97, 100 111"
private const val EYE_RIGHT_CLOSED = "M 140 111 C 143 97, 163 97, 166 111"
private const val EYE_LEFT_ASLEEP = "M 74 104 C 78 113, 96 113, 100 104"
private const val EYE_RIGHT_ASLEEP = "M 140 104 C 144 113, 162 113, 166 104"

private fun circle(cx: Float, cy: Float, r: Float) =
    "M ${cx - r} $cy A $r $r 0 1 0 ${cx + r} $cy A $r $r 0 1 0 ${cx - r} $cy Z"

/** A four-point sparkle centered at [cx], [cy]. */
private fun sparkle(cx: Float, cy: Float, r: Float): String {
    val k = r * 0.16f
    return "M $cx ${cy - r} Q ${cx + k} ${cy - k} ${cx + r} $cy Q ${cx + k} ${cy + k} $cx ${cy + r} " +
        "Q ${cx - k} ${cy + k} ${cx - r} $cy Q ${cx - k} ${cy - k} $cx ${cy - r} Z"
}

/** A rupee sign centered near [cx], [cy], sized to sit inside a coin of radius [r]. */
private fun rupee(cx: Float, cy: Float, r: Float): String {
    val w = r * 0.55f
    val top = cy - r * 0.55f
    val mid = cy - r * 0.15f
    return "M ${cx - w} $top L ${cx + w} $top M ${cx - w} $mid L ${cx + w} $mid " +
        "M ${cx - w * 0.6f} $top Q ${cx + w * 0.9f} $top, ${cx + w * 0.4f} ${cy + r * 0.12f} " +
        "Q ${cx + w * 0.1f} ${cy + r * 0.2f}, ${cx - w * 0.6f} ${cy + r * 0.2f} L ${cx + w * 0.5f} ${cy + r * 0.62f}"
}

private class Pen(val builder: ImageVector.Builder, val ink: Color) {
    fun fill(d: String, color: Color, evenOdd: Boolean = false) {
        builder.addPath(
            pathData = addPathNodes(d),
            fill = SolidColor(color),
            pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero
        )
    }

    fun stroke(d: String, width: Float, color: Color = ink) {
        builder.addPath(
            pathData = addPathNodes(d),
            stroke = SolidColor(color),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }
}

private fun canvas(name: String) = ImageVector.Builder(
    name = name,
    defaultWidth = 240.dp,
    defaultHeight = 240.dp,
    viewportWidth = 240f,
    viewportHeight = 240f
)

private fun bodyVector(pose: Pose, eyes: Eyes, ink: Color): ImageVector {
    val b = canvas("Billi")
    val pen = Pen(b, ink)
    val glint = if (ink == BilliColors.InkOnLight) Color.White else BilliColors.InkOnLight

    fun openEye(cx: Float, cy: Float) {
        pen.fill(circle(cx, cy, 9f), ink)
        // Catchlights, so open eyes read as eyes at small sizes.
        pen.fill(circle(cx + 3.5f, cy - 3.5f, 2.8f), glint)
    }

    pen.fill(EARS, BilliColors.Ear)
    WHISKERS.forEach { pen.stroke(it, 6.5f) }
    pen.fill(BODY, BilliColors.Body)
    pen.fill(CLASP, BilliColors.Body, evenOdd = true)

    when (eyes) {
        Eyes.Happy -> {
            pen.stroke(EYE_LEFT_CLOSED, 7.5f)
            pen.stroke(EYE_RIGHT_CLOSED, 7.5f)
        }
        Eyes.Asleep -> {
            pen.stroke(EYE_LEFT_ASLEEP, 7.5f)
            pen.stroke(EYE_RIGHT_ASLEEP, 7.5f)
        }
        Eyes.Open -> {
            openEye(87f, 105f)
            openEye(153f, 105f)
        }
        Eyes.Up -> {
            openEye(91f, 101f)
            openEye(157f, 101f)
        }
        Eyes.Down -> {
            // The catchlight sits low, so the eye looks down and not just lower.
            for (cx in listOf(84f, 150f)) {
                pen.fill(circle(cx, 109f, 9f), ink)
                pen.fill(circle(cx - 2.5f, 113f, 2.8f), glint)
            }
        }
        Eyes.Covered -> for (side in listOf(-1f, 1f)) {
            // An arm up from the wallet, then the mitten over the eye. Outline first, fur on top.
            val x = 120f + 33f * side
            val arm = "M ${120f + 52f * side} 142 L $x 108"
            pen.stroke(arm, 25f)
            pen.fill(circle(x, 105f, 19f), ink)
            pen.stroke(arm, 18f, BilliColors.Ear)
            pen.fill(circle(x, 105f, 15.5f), BilliColors.Ear)
            for (toe in listOf(-6f, 0f, 6f)) pen.stroke("M ${x + toe} 91 L ${x + toe} 98", 3f)
        }
        Eyes.Wink -> {
            pen.stroke(EYE_LEFT_CLOSED, 7.5f)
            openEye(153f, 105f)
        }
    }

    when (pose.brows) {
        Brows.None -> Unit
        Brows.Set -> {
            pen.stroke("M 74 86 L 98 92", 5.5f)
            pen.stroke("M 166 86 L 142 92", 5.5f)
        }
        Brows.Worried -> {
            pen.stroke("M 76 92 L 98 85", 5.5f)
            pen.stroke("M 164 92 L 142 85", 5.5f)
        }
    }

    when (pose.mouth) {
        Mouth.None -> Unit
        Mouth.Smile -> pen.stroke("M 110 116 Q 115 123, 120 117.5 Q 125 123, 130 116", 4.5f)
        Mouth.Grin -> {
            pen.fill("M 108 115 Q 120 133, 132 115 Z", ink)
            pen.fill("M 114 122.5 Q 120 128, 126 122.5 Q 120 120, 114 122.5 Z", BilliColors.Rose)
        }
        Mouth.O -> pen.fill(circle(120f, 120f, 4.8f), ink)
        Mouth.Flat -> pen.stroke("M 113 120 L 127 120", 4.5f)
        Mouth.Small -> pen.stroke("M 115 119 Q 120 123, 125 119", 4f)
        Mouth.Wobble -> pen.stroke("M 107 121 Q 111 116, 115 121 Q 120 126, 125 121 Q 129 116, 133 121", 4f)
    }

    // What's drawn on the front of the wallet, in ink so it reads on the orange.
    when (pose.prop) {
        Prop.None -> Unit
        Prop.Lock -> {
            pen.stroke("M 102 162 L 102 152 A 8 8 0 0 1 118 152 L 118 162", 4.5f)
            pen.fill(
                "M 99 160 L 121 160 A 3 3 0 0 1 124 163 L 124 183 A 3 3 0 0 1 121 186 L 99 186 " +
                    "A 3 3 0 0 1 96 183 L 96 163 A 3 3 0 0 1 99 160 Z",
                ink
            )
            pen.fill(circle(110f, 171f, 3.5f), BilliColors.Body)
            pen.fill("M 108.5 172 L 111.5 172 L 112 179 L 108 179 Z", BilliColors.Body)
        }
        Prop.Check -> pen.stroke("M 84 174 L 97 187 L 120 160", 8f)
        Prop.Alert -> {
            pen.stroke("M 102 157 L 102 178", 8f)
            pen.fill(circle(102f, 191f, 4.5f), ink)
        }
        Prop.Coin -> {
            pen.stroke(circle(100f, 174f, 18f), 4.5f)
            pen.stroke(rupee(100f, 174f, 18f), 3.8f)
        }
        Prop.Chart -> {
            pen.stroke("M 68 194 L 88 176 L 103 186 L 128 160", 6.5f)
            pen.stroke("M 114 160 L 128 160 L 128 174", 6.5f)
        }
        Prop.Magnifier -> {
            pen.stroke(circle(96f, 170f, 12f), 6f)
            pen.stroke("M 105 179 L 118 192", 8f)
        }
        Prop.Renew -> {
            pen.stroke("M 85 170 A 17 17 0 0 1 117 166", 5.5f)
            pen.stroke("M 117 154 L 118 166 L 106 167", 5.5f)
            pen.stroke("M 117 180 A 17 17 0 0 1 85 184", 5.5f)
            pen.stroke("M 85 196 L 84 184 L 96 183", 5.5f)
        }
        Prop.Plus -> pen.stroke("M 101 160 L 101 190 M 86 175 L 116 175", 8f)
    }
    return b.build()
}

/** What floats around Billi. A separate layer so it can drift on its own clock. */
private fun extrasVector(extra: Extra, ink: Color): ImageVector? {
    if (extra == Extra.None) return null
    val b = canvas("BilliExtras")
    val pen = Pen(b, ink)
    when (extra) {
        Extra.Sparks -> {
            pen.fill(sparkle(214f, 36f, 13f), BilliColors.Spark)
            pen.fill(sparkle(28f, 52f, 8f), BilliColors.Spark)
        }
        Extra.Twinkle -> {
            pen.fill(sparkle(220f, 36f, 14f), BilliColors.Spark)
            pen.fill(sparkle(200f, 10f, 8f), BilliColors.Spark)
        }
        Extra.Zzz -> {
            pen.stroke("M 196 12 L 212 12 L 196 28 L 212 28", 5f)
            pen.stroke("M 219 2 L 229 2 L 219 12 L 229 12", 4f)
        }
        Extra.Sweat -> pen.fill("M 34 70 Q 44 84, 34 92 Q 24 84, 34 70 Z", BilliColors.Sweat)
        Extra.Confetti -> {
            pen.fill(sparkle(214f, 36f, 13f), BilliColors.Spark)
            pen.fill(sparkle(26f, 50f, 9f), BilliColors.Spark)
            pen.fill(circle(200f, 70f, 5f), BilliColors.Mint)
            pen.fill(circle(40f, 18f, 4.5f), BilliColors.Rose)
            pen.fill("M 112 14 L 124 10 L 126 16 L 114 20 Z", BilliColors.Mint)
            pen.fill("M 160 6 L 170 12 L 166 17 L 156 11 Z", BilliColors.Rose)
            pen.fill("M 70 8 L 79 4 L 82 10 L 73 14 Z", BilliColors.Spark)
        }
        Extra.FallingCoin -> {
            // Starts above and right of the right ear, and falls toward the clasp.
            pen.fill(circle(214f, 16f, 12f), BilliColors.Spark)
            pen.stroke(circle(214f, 16f, 12f), 3f)
            pen.stroke(rupee(214f, 16f, 12f), 2.4f)
        }
        Extra.None -> Unit
    }
    return b.build()
}

/** A raised paw from the wallet's top-right corner, for waving: a short arm and a round mitten. */
private fun pawVector(ink: Color): ImageVector {
    val b = canvas("BilliPaw")
    val pen = Pen(b, ink)
    val arm = "M 182 140 L 204 106"
    // Outline first, then the fur over it, so the arm reads as one rounded limb.
    pen.stroke(arm, 22f)
    pen.stroke(arm, 15f, BilliColors.Ear)
    pen.fill(circle(207f, 100f, 16f), ink)
    pen.fill(circle(207f, 100f, 12.5f), BilliColors.Ear)
    // Toe lines.
    pen.stroke("M 201 91 L 202 97", 3f)
    pen.stroke("M 208 89 L 208 96", 3f)
    pen.stroke("M 215 91 L 214 97", 3f)
    return b.build()
}
