@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package sh.taf.billi.ui.review

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import sh.taf.billi.ui.components.BilliMascot
import sh.taf.billi.ui.components.BilliMood

/** Paper and its inks. Light in both themes, so on a dark page the receipt is the thing you look at. */
internal class PaperColors(val paper: Color, val ink: Color, val faded: Color, val accent: Color, val line: Color)

@Composable
internal fun paperColors(): PaperColors {
    val c = MaterialTheme.colorScheme
    val dark = c.background.luminance() < 0.4f
    val paper = if (dark) c.inverseSurface else c.surfaceContainerLowest
    val ink = if (dark) c.inverseOnSurface else c.onSurface
    return PaperColors(
        paper = paper,
        ink = ink,
        faded = ink.copy(alpha = 0.72f).compositeOver(paper),
        accent = if (dark) c.inversePrimary else c.primary,
        line = ink.copy(alpha = 0.28f).compositeOver(paper)
    )
}

/**
 * A light paper card with Billi looking over the top of it, paws on the edge.
 * [behind] more receipts wait under this one, up to two drawn.
 */
@Composable
internal fun Receipt(
    mood: BilliMood,
    modifier: Modifier = Modifier,
    behind: Int = 0,
    billi: Dp = 120.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = paperColors()
    // The part of the drawing above the paper: ears and face, not the wallet.
    val peek = billi * (121f / 240f)
    val fan = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { fan.animateTo(1f, spec) }

    Box(modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        BilliMascot(
            mood,
            Modifier.align(Alignment.TopCenter),
            // Still on purpose: the paper is what to look at.
            size = billi
        )
        for (sheet in behind.coerceIn(0, 2) downTo 1) {
            val dim = colors.accent.copy(alpha = 0.16f * sheet).compositeOver(colors.paper)
            Box(
                Modifier
                    .matchParentSize()
                    .padding(top = peek)
                    .graphicsLayer { rotationZ = (if (sheet == 1) 2.4f else -2.2f) * fan.value }
                    .background(dim, PaperShape)
            )
        }
        CompositionLocalProvider(LocalContentColor provides colors.ink) {
            Column(
                Modifier
                    .padding(top = peek)
                    .fillMaxWidth()
                    .shadow(6.dp, PaperShape, clip = false)
                    .background(colors.paper, PaperShape)
                    .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content
            )
        }
        val paw = (billi * 0.2f).coerceIn(20.dp, 26.dp)
        Row(
            Modifier.align(Alignment.TopCenter).offset(y = peek - paw * 0.32f),
            // Out past the whiskers, clear of the face.
            horizontalArrangement = Arrangement.spacedBy(billi * 0.78f - paw)
        ) { repeat(2) { Paw(paw) } }
    }
}

/** A mitten holding the paper's edge, in the mascot's own colours. */
@Composable
private fun Paw(width: Dp) = Canvas(Modifier.size(width = width, height = width * 0.72f)) {
    val round = CornerRadius(size.height * 0.45f)
    val edge = 1.75.dp.toPx()
    drawRoundRect(PAW_INK, cornerRadius = round)
    drawRoundRect(
        PAW_FUR, Offset(edge, edge), Size(size.width - 2 * edge, size.height - 2 * edge), CornerRadius(size.height * 0.45f - edge)
    )
    for (toe in listOf(0.36f, 0.64f)) {
        drawLine(
            PAW_INK, Offset(size.width * toe, size.height * 0.58f), Offset(size.width * toe, size.height - edge), edge, StrokeCap.Round
        )
    }
}

/** The dashed line a receipt tears along. */
@Composable
internal fun TearLine() {
    val line = paperColors().line
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        val dash = 6.dp.toPx()
        drawLine(
            line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height,
            StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(dash, dash))
        )
    }
}

/** "Paid with          Google Pay". [title] puts the weight on the label instead. */
@Composable
internal fun ReceiptLine(label: String, value: String, strong: Boolean = false, title: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (title) FontWeight.Bold else null,
            color = if (title) Color.Unspecified else paperColors().faded,
            modifier = Modifier.alignByBaseline()
        )
        Text(
            value,
            style = if (strong) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge,
            fontWeight = if (strong) FontWeight.Bold else if (title) null else FontWeight.SemiBold,
            color = if (title) paperColors().faded else Color.Unspecified,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f).alignByBaseline()
        )
    }
}

/** [body] with the characters in [range] marked, the way a highlighter pen would. */
@Composable
internal fun highlighted(body: String, range: IntRange?, accent: Color): AnnotatedString = buildAnnotatedString {
    if (range == null) append(body) else {
        append(body.substring(0, range.first))
        withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold, background = accent.copy(alpha = 0.14f))) {
            append(body.substring(range))
        }
        append(body.substring(range.last + 1))
    }
}

private val PaperShape = RoundedCornerShape(28.dp)
private val PAW_FUR = Color(0xFFE88C2E)
private val PAW_INK = Color(0xFF5E2F0E)
